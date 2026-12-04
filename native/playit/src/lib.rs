//! playit.gg tunnel agent for XC Hostlet, driven from Kotlin over JNI.
//!
//! Kotlin does the account side (claim flow, creating tunnels) over playit's HTTP API; this
//! library only runs the agent that carries the players' connections: it keeps the agent
//! connected with the secret key, reloads the tunnel list (which local port each tunnel goes
//! to) every few seconds and reports its state as JSON.
//!
//! JNI class: `dev.xcrafttm.hostlet.tunnel.PlayitNative`
//!   start(secret: String, apiUrl: String)   starts (or restarts) the agent
//!   stop()                                  stops it
//!   state(): String                         {"running", "connected", "error", "tunnels": [...], "stats"}

use std::sync::{Arc, Mutex, OnceLock};
use std::time::Duration;

use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::jstring;
use playit_agent_core::network::origin_lookup::OriginLookup;
use playit_agent_core::network::tcp::tcp_settings::TcpSettings;
use playit_agent_core::network::udp::udp_settings::UdpSettings;
use playit_agent_core::playit_agent::{PlayitAgent, PlayitAgentSettings};
use playit_api_client::PlayitApi;
use serde::Serialize;
use tokio::runtime::Runtime;
use tokio_util::sync::CancellationToken;

#[derive(Serialize, Default, Clone)]
struct TunnelState {
    id: String,
    name: String,
    address: String,
    tunnel_type: Option<String>,
    local: Option<String>,
    disabled: Option<String>,
}

#[derive(Serialize, Default, Clone)]
struct AgentState {
    running: bool,
    connected: bool,
    error: Option<String>,
    agent_id: Option<String>,
    account_status: Option<String>,
    tunnels: Vec<TunnelState>,
    pending: Vec<String>,
    notices: Vec<String>,
    bytes_in: u64,
    bytes_out: u64,
    active_tcp: u64,
    active_udp: u64,
}

struct Handle {
    cancel: CancellationToken,
}

fn runtime() -> &'static Runtime {
    static RT: OnceLock<Runtime> = OnceLock::new();
    RT.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .thread_name("playit")
            .enable_all()
            .build()
            .expect("tokio runtime")
    })
}

fn state() -> &'static Arc<Mutex<AgentState>> {
    static STATE: OnceLock<Arc<Mutex<AgentState>>> = OnceLock::new();
    STATE.get_or_init(|| Arc::new(Mutex::new(AgentState::default())))
}

fn handle() -> &'static Mutex<Option<Handle>> {
    static HANDLE: OnceLock<Mutex<Option<Handle>>> = OnceLock::new();
    HANDLE.get_or_init(|| Mutex::new(None))
}

fn set_state(f: impl FnOnce(&mut AgentState)) {
    if let Ok(mut s) = state().lock() {
        f(&mut s);
    }
}

fn stop_agent() {
    if let Some(h) = handle().lock().ok().and_then(|mut h| h.take()) {
        h.cancel.cancel();
    }
    set_state(|s| {
        s.running = false;
        s.connected = false;
    });
}

fn start_agent(secret: String, api_url: String) {
    stop_agent();
    let cancel = CancellationToken::new();
    if let Ok(mut h) = handle().lock() {
        *h = Some(Handle { cancel: cancel.clone() });
    }
    set_state(|s| {
        *s = AgentState { running: true, ..Default::default() };
    });
    runtime().spawn(run_forever(secret, api_url, cancel));
}

/// Keeps the agent connected; transient failures (no network, DNS) are retried with backoff.
async fn run_forever(secret: String, api_url: String, cancel: CancellationToken) {
    let lookup = Arc::new(OriginLookup::default());
    let mut backoff = 2u64;
    while !cancel.is_cancelled() {
        let api = PlayitApi::create(api_url.clone(), Some(secret.clone()));
        if let Ok(data) = api.v1_agents_rundata().await {
            lookup.update_from_run_data(&data).await;
        }
        let settings = PlayitAgentSettings {
            api_url: api_url.clone(),
            secret_key: secret.clone(),
            tcp_settings: TcpSettings::default(),
            udp_settings: UdpSettings::default(),
        };
        let agent = tokio::select! {
            _ = cancel.cancelled() => break,
            r = tokio::time::timeout(Duration::from_secs(30), PlayitAgent::new(settings, lookup.clone())) => r,
        };
        let agent = match agent {
            Ok(Ok(agent)) => agent,
            Ok(Err(e)) => {
                set_state(|s| { s.connected = false; s.error = Some(format!("{e:?}")); });
                if wait(&cancel, backoff).await { break; }
                backoff = (backoff * 2).min(60);
                continue;
            }
            Err(_) => {
                set_state(|s| { s.connected = false; s.error = Some("timeout connecting to playit.gg".into()); });
                if wait(&cancel, backoff).await { break; }
                backoff = (backoff * 2).min(60);
                continue;
            }
        };
        backoff = 2;
        set_state(|s| { s.connected = true; s.error = None; });
        let stats = agent.stats();
        let agent_cancel = agent.cancellation_token();
        let mut task = tokio::spawn(agent.run());
        let mut tick = tokio::time::interval(Duration::from_secs(4));
        loop {
            tokio::select! {
                _ = cancel.cancelled() => { agent_cancel.cancel(); break; }
                _ = &mut task => {
                    set_state(|s| { s.connected = false; s.error = Some("agent stopped, reconnecting".into()); });
                    break;
                }
                _ = tick.tick() => {
                    match api.v1_agents_rundata().await {
                        Ok(data) => {
                            lookup.update_from_run_data(&data).await;
                            let snap = stats.snapshot();
                            set_state(|s| {
                                s.agent_id = Some(data.agent_id.to_string());
                                s.account_status = Some(format!("{:?}", data.permissions.account_status));
                                s.tunnels = data.tunnels.iter().map(|t| TunnelState {
                                    id: t.id.to_string(),
                                    name: t.name.clone(),
                                    address: t.display_address.clone(),
                                    tunnel_type: t.tunnel_type.clone(),
                                    local: {
                                        let f = |n: &str| t.agent_config.fields.iter().find(|a| a.name == n).map(|a| a.value.clone());
                                        match (f("local_ip"), f("local_port")) {
                                            (Some(ip), Some(port)) => Some(format!("{ip}:{port}")),
                                            (Some(ip), None) => Some(ip),
                                            _ => None,
                                        }
                                    },
                                    disabled: t.disabled_reason.as_ref().map(|r| r.to_string()),
                                }).collect();
                                s.pending = data.pending.iter().map(|p| format!("{}: {}", p.name, p.status_msg)).collect();
                                s.notices = data.notices.iter().map(|n| n.message.to_string()).collect();
                                s.bytes_in = snap.bytes_in;
                                s.bytes_out = snap.bytes_out;
                                s.active_tcp = snap.active_tcp as u64;
                                s.active_udp = snap.active_udp as u64;
                            });
                        }
                        Err(e) => set_state(|s| s.error = Some(format!("{e:?}"))),
                    }
                }
            }
        }
        let _ = tokio::time::timeout(Duration::from_secs(5), task).await;
    }
    set_state(|s| { s.running = false; s.connected = false; });
}

/// Sleeps `secs` seconds; true when cancelled meanwhile.
async fn wait(cancel: &CancellationToken, secs: u64) -> bool {
    tokio::select! {
        _ = cancel.cancelled() => true,
        _ = tokio::time::sleep(Duration::from_secs(secs)) => false,
    }
}

fn string(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(|s| s.into()).unwrap_or_default()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_xcrafttm_hostlet_tunnel_PlayitNative_start(
    mut env: JNIEnv, _class: JClass, secret: JString, api_url: JString,
) {
    let secret = string(&mut env, &secret);
    let api_url = string(&mut env, &api_url);
    start_agent(secret, api_url);
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_xcrafttm_hostlet_tunnel_PlayitNative_stop(_env: JNIEnv, _class: JClass) {
    stop_agent();
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_xcrafttm_hostlet_tunnel_PlayitNative_state(env: JNIEnv, _class: JClass) -> jstring {
    let json = state().lock().map(|s| serde_json::to_string(&*s).unwrap_or_default()).unwrap_or_default();
    env.new_string(json).map(|s| s.into_raw()).unwrap_or(std::ptr::null_mut())
}
