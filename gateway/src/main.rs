//! XC Hostlet gateway.
//!
//! Players connect to `<name>.<domain>:25565`. The gateway reads the hostname from the Minecraft
//! handshake and hands the connection to the phone that registered `<name>`: the phone keeps one
//! outbound control connection open (works behind any NAT) and opens one more outbound
//! connection per player, which the gateway splices with the player's.
//!
//! Control protocol (TCP, one JSON object per line):
//!   S: {"t":"challenge","nonce":"<hex>","version":2}
//!   C: {"t":"register","name":"erik","key":"<base64 SPKI>","sig":"<base64 ECDSA over hostlet-register:nonce:name>",
//!       "chain":["<base64 DER>",...],"dev":"<sha256(nonce:dev code)>"}
//!   S: {"t":"ok","host":"erik.srv.example.dev","port":25565}  |  {"t":"error","code":"..."}
//!   S: {"t":"conn","id":"<hex>"}        a player is waiting
//!   C: {"t":"ping"}  S: {"t":"pong"}    every 15 s
//! Data connection (same port): C: {"t":"accept","id":"<hex>"} then raw bytes both ways.
//!
//! Who may register: only the real app on real hardware. The phone's key lives in its secure
//! hardware and comes with an Android Key Attestation certificate chain; the gateway checks that
//! the chain ends at Google's hardware attestation root, that the key is hardware-backed
//! (emulators are not) and that it was created by our app (package name + signing certificate).
//! A name belongs to the first device key that registers it (DATA/owners.json).
//! HOSTLET_DEV_CODE allows registering without attestation (emulators, development).

mod attest;

use std::collections::HashMap;
use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;

use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use tokio::io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader};
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{Mutex, mpsc, oneshot};
use tokio::time::timeout;

const HANDSHAKE_TIMEOUT: Duration = Duration::from_secs(8);
const ACCEPT_TIMEOUT: Duration = Duration::from_secs(10);
const CONTROL_IDLE: Duration = Duration::from_secs(60);
const MAX_PENDING_PER_TUNNEL: usize = 64;

struct Config {
    domain: String,
    public_port: u16,
    dev_code: String,
    data_dir: String,
    app: attest::AppIdentity,
}

struct Tunnel {
    /// Tells the control connection that a player waits under this id.
    notify: mpsc::Sender<String>,
    session: u64,
}

#[derive(Default)]
struct State {
    tunnels: HashMap<String, Tunnel>,
    /// Players waiting for the phone's data connection.
    pending: HashMap<String, (String, oneshot::Sender<TcpStream>)>,
    /// name -> hash of the owning device key
    names: HashMap<String, String>,
    /// hashes of device keys that passed attestation (or the dev code)
    devices: HashMap<String, String>,
    next_session: u64,
}

type Shared = Arc<(Config, Mutex<State>)>;

#[derive(Deserialize)]
#[serde(tag = "t", rename_all = "lowercase")]
enum ClientMsg {
    Register {
        name: String,
        key: String,
        sig: String,
        #[serde(default)] chain: Vec<String>,
        #[serde(default)] dev: String,
        /// What the phone calls itself, e.g. "samsung SM-S938B" (for the log, not verified).
        #[serde(default)] device: String,
    },
    Accept { id: String },
    Ping,
}

#[derive(Serialize)]
#[serde(tag = "t", rename_all = "lowercase")]
enum ServerMsg<'a> {
    Challenge { nonce: &'a str, version: u32 },
    Ok { host: &'a str, port: u16 },
    Error { code: &'a str },
    Conn { id: &'a str },
    Pong,
}

fn sha(parts: &[&str]) -> String {
    let mut h = Sha256::new();
    h.update(parts.join(":").as_bytes());
    hex::encode(h.finalize())
}

fn random_hex(bytes: usize) -> String {
    let v: Vec<u8> = (0..bytes).map(|_| rand::random::<u8>()).collect();
    hex::encode(v)
}

fn valid_name(name: &str) -> bool {
    (3..=32).contains(&name.len())
        && name.bytes().all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-')
        && !name.starts_with('-')
        && !name.ends_with('-')
}

async fn send(w: &mut (impl AsyncWriteExt + Unpin), msg: &ServerMsg<'_>) -> std::io::Result<()> {
    let mut line = serde_json::to_vec(msg).unwrap_or_default();
    line.push(b'\n');
    w.write_all(&line).await
}

#[derive(Serialize, Deserialize, Default)]
struct Owners {
    names: HashMap<String, String>,
    devices: HashMap<String, String>,
}

async fn save_owners(shared: &Shared, owners: &Owners) {
    let path = format!("{}/owners.json", shared.0.data_dir);
    if let Ok(json) = serde_json::to_vec_pretty(owners) {
        let tmp = format!("{path}.tmp");
        if tokio::fs::write(&tmp, json).await.is_ok() {
            let _ = tokio::fs::rename(&tmp, &path).await;
        }
    }
}

/// Checks a registration; returns the device key's hash and, for a new device, how it was verified.
async fn check_device(shared: &Shared, nonce: &str, name: &str, key: &str, sig: &str, chain: &[String], dev: &str) -> Result<(String, Option<String>), String> {
    use base64::Engine;
    let b64 = base64::engine::general_purpose::STANDARD;
    let spki = b64.decode(key).map_err(|_| "bad_key".to_string())?;
    let sig = b64.decode(sig).map_err(|_| "bad_sig".to_string())?;
    attest::verify_signature(&spki, format!("hostlet-register:{nonce}:{name}").as_bytes(), &sig).map_err(|_| "bad_sig".to_string())?;
    let key_hash = sha_bytes(&spki);
    if shared.1.lock().await.devices.contains_key(&key_hash) {
        return Ok((key_hash, None));
    }
    let cfg = &shared.0;
    if !cfg.dev_code.is_empty() && dev == sha(&[nonce, &cfg.dev_code]) {
        return Ok((key_hash, Some("dev".into())));
    }
    if chain.is_empty() {
        return Err("attest_required".into());
    }
    let chain: Vec<Vec<u8>> = chain.iter().map(|c| b64.decode(c)).collect::<Result<_, _>>().map_err(|_| "attest_failed".to_string())?;
    match attest::verify_chain(&chain, &spki, &cfg.app) {
        Ok(info) => Ok((key_hash, Some(info))),
        Err(reason) => {
            println!("! attestation refused for {name}: {reason}");
            Err(format!("attest_failed:{reason}"))
        }
    }
}

fn sha_bytes(data: &[u8]) -> String {
    let mut h = Sha256::new();
    h.update(data);
    hex::encode(h.finalize())
}

// ----------------------------------------------------------------------------- control port

async fn handle_control(shared: Shared, stream: TcpStream, peer: SocketAddr) {
    let _ = stream.set_nodelay(true);
    let (read, mut write) = stream.into_split();
    let mut reader = BufReader::new(read);
    let nonce = random_hex(16);
    if send(&mut write, &ServerMsg::Challenge { nonce: &nonce, version: 2 }).await.is_err() {
        return;
    }
    let mut line = String::new();
    let first = match timeout(HANDSHAKE_TIMEOUT, read_line(&mut reader, &mut line)).await {
        Ok(Some(msg)) => msg,
        _ => return,
    };
    match first {
        ClientMsg::Accept { id } => {
            // A data connection: hand the socket to the waiting player.
            let waiting = shared.1.lock().await.pending.remove(&id);
            if let Some((_, tx)) = waiting {
                if let Ok(stream) = reader.into_inner().reunite(write) {
                    let _ = tx.send(stream);
                }
            }
        }
        ClientMsg::Register { name, key, sig, chain, dev, device } => {
            let device: String = device.chars().filter(|c| c.is_ascii_graphic() || *c == ' ').take(40).collect();
            let cfg = &shared.0;
            if !valid_name(&name) {
                let _ = send(&mut write, &ServerMsg::Error { code: "bad_name" }).await;
                return;
            }
            let (verifier, new_device) = match check_device(&shared, &nonce, &name, &key, &sig, &chain, &dev).await {
                Ok(v) => v,
                Err(code) => {
                    let _ = send(&mut write, &ServerMsg::Error { code: &code }).await;
                    return;
                }
            };
            let (tx, mut rx) = mpsc::channel::<String>(MAX_PENDING_PER_TUNNEL);
            let session;
            {
                let mut st = shared.1.lock().await;
                match st.names.get(&name) {
                    Some(owner) if owner != &verifier => {
                        drop(st);
                        let _ = send(&mut write, &ServerMsg::Error { code: "name_taken" }).await;
                        return;
                    }
                    Some(_) => {}
                    None => {
                        st.names.insert(name.clone(), verifier.clone());
                    }
                }
                if let Some(how) = &new_device {
                    println!("* new device {} \"{device}\" ({how})", &verifier[..12]);
                    st.devices.insert(verifier.clone(), format!("{how}; {device}"));
                }
                let owners = Owners { names: st.names.clone(), devices: st.devices.clone() };
                save_owners(&shared, &owners).await;
                st.next_session += 1;
                session = st.next_session;
                // A newer connection of the owner replaces an older one (e.g. after a network change).
                st.tunnels.insert(name.clone(), Tunnel { notify: tx, session });
            }
            let host = format!("{name}.{}", cfg.domain);
            println!("+ {host} from {peer} ({})", if device.is_empty() { &verifier[..12] } else { device.as_str() });
            if send(&mut write, &ServerMsg::Ok { host: &host, port: cfg.public_port }).await.is_ok() {
                loop {
                    line.clear();
                    tokio::select! {
                        id = rx.recv() => match id {
                            Some(id) => if send(&mut write, &ServerMsg::Conn { id: &id }).await.is_err() { break },
                            None => break, // replaced by a newer session
                        },
                        msg = timeout(CONTROL_IDLE, read_line(&mut reader, &mut line)) => match msg {
                            Ok(Some(ClientMsg::Ping)) => if send(&mut write, &ServerMsg::Pong).await.is_err() { break },
                            Ok(Some(_)) => {}
                            _ => break,
                        },
                    }
                }
            }
            let mut st = shared.1.lock().await;
            if st.tunnels.get(&name).is_some_and(|t| t.session == session) {
                st.tunnels.remove(&name);
                println!("- {host}");
            }
        }
        ClientMsg::Ping => {}
    }
}

async fn read_line<R: AsyncBufReadExt + Unpin>(reader: &mut R, line: &mut String) -> Option<ClientMsg> {
    let n = reader.take(64 * 1024).read_line(line).await.ok()?;
    if n == 0 {
        return None;
    }
    serde_json::from_str(line.trim()).ok()
}

// ------------------------------------------------------------------------------ public port

/// Reads a VarInt from `buf` at `pos`.
fn varint(buf: &[u8], pos: &mut usize) -> Option<i32> {
    let mut value = 0i32;
    for i in 0..5 {
        let b = *buf.get(*pos)?;
        *pos += 1;
        value |= ((b & 0x7f) as i32) << (7 * i);
        if b & 0x80 == 0 {
            return Some(value);
        }
    }
    None
}

fn write_varint(out: &mut Vec<u8>, mut v: u32) {
    loop {
        let b = (v & 0x7f) as u8;
        v >>= 7;
        if v == 0 {
            out.push(b);
            return;
        }
        out.push(b | 0x80);
    }
}

struct Handshake {
    host: String,
    next_state: i32,
    /// Everything read so far (the handshake and whatever followed it).
    bytes: Vec<u8>,
}

/// Reads the Minecraft handshake packet; `None` for anything else.
async fn read_handshake(stream: &mut TcpStream) -> Option<Handshake> {
    let mut bytes = Vec::with_capacity(512);
    let mut chunk = [0u8; 512];
    loop {
        let mut pos = 0;
        if let Some(len) = varint(&bytes, &mut pos) {
            if !(3..=1024).contains(&len) {
                return None;
            }
            let end = pos + len as usize;
            if bytes.len() >= end {
                let packet = &bytes[..end];
                if varint(packet, &mut pos)? != 0 {
                    return None;
                }
                varint(packet, &mut pos)?; // protocol version
                let host_len = varint(packet, &mut pos)? as usize;
                let host = std::str::from_utf8(packet.get(pos..pos + host_len)?).ok()?;
                pos += host_len + 2; // port
                let next_state = varint(packet, &mut pos)?;
                // Forge appends "\0FML..." and SRV lookups leave a trailing dot.
                let host = host.split('\0').next()?.trim_end_matches('.').to_ascii_lowercase();
                return Some(Handshake { host, next_state, bytes });
            }
        }
        if bytes.len() > 2048 {
            return None;
        }
        let n = stream.read(&mut chunk).await.ok()?;
        if n == 0 {
            return None;
        }
        bytes.extend_from_slice(&chunk[..n]);
    }
}

fn packet(id: u32, body: &[u8]) -> Vec<u8> {
    let mut inner = Vec::new();
    write_varint(&mut inner, id);
    inner.extend_from_slice(body);
    let mut out = Vec::new();
    write_varint(&mut out, inner.len() as u32);
    out.extend_from_slice(&inner);
    out
}

fn string(s: &str) -> Vec<u8> {
    let mut out = Vec::new();
    write_varint(&mut out, s.len() as u32);
    out.extend_from_slice(s.as_bytes());
    out
}

/// Answers for a name nobody serves right now, so players see why instead of a timeout.
async fn answer_offline(mut stream: TcpStream, hs: &Handshake, known: bool) {
    let text = if known { "This server is offline right now." } else { "No server with this address." };
    if hs.next_state == 1 {
        let json = serde_json::json!({
            "version": { "name": "offline", "protocol": -1 },
            "players": { "max": 0, "online": 0 },
            "description": { "text": text, "color": "red" },
        });
        let _ = stream.write_all(&packet(0, &string(&json.to_string()))).await;
        // Echo the ping packet (id 1 + 8 bytes) if one follows.
        let mut buf = [0u8; 64];
        for _ in 0..2 {
            match timeout(Duration::from_secs(3), stream.read(&mut buf)).await {
                Ok(Ok(n)) if n >= 10 && buf[n - 9] == 1 => {
                    let _ = stream.write_all(&buf[n - 10..n]).await;
                    break;
                }
                Ok(Ok(n)) if n > 0 => continue,
                _ => break,
            }
        }
    } else {
        let json = serde_json::json!({ "text": text, "color": "red" });
        let _ = stream.write_all(&packet(0, &string(&json.to_string()))).await;
    }
    let _ = stream.shutdown().await;
}

async fn handle_player(shared: Shared, mut stream: TcpStream) {
    let _ = stream.set_nodelay(true);
    let Ok(Some(hs)) = timeout(HANDSHAKE_TIMEOUT, read_handshake(&mut stream)).await else { return };
    let suffix = format!(".{}", shared.0.domain);
    let Some(name) = hs.host.strip_suffix(&suffix).map(str::to_owned) else { return };

    let id = random_hex(16);
    let (tx, rx) = oneshot::channel();
    let notify = {
        let mut st = shared.1.lock().await;
        let Some(tunnel) = st.tunnels.get(&name) else {
            let known = st.names.contains_key(&name);
            drop(st);
            answer_offline(stream, &hs, known).await;
            return;
        };
        let notify = tunnel.notify.clone();
        st.pending.insert(id.clone(), (name.clone(), tx));
        notify
    };
    let phone = if notify.try_send(id.clone()).is_ok() { timeout(ACCEPT_TIMEOUT, rx).await.ok().and_then(Result::ok) } else { None };
    let Some(mut phone) = phone else {
        shared.1.lock().await.pending.remove(&id);
        answer_offline(stream, &hs, true).await;
        return;
    };
    let _ = phone.set_nodelay(true);
    if phone.write_all(&hs.bytes).await.is_err() {
        return;
    }
    let _ = tokio::io::copy_bidirectional(&mut stream, &mut phone).await;
}

// ------------------------------------------------------------------------------------- main

fn env(name: &str, default: &str) -> String {
    std::env::var(name).ok().filter(|v| !v.is_empty()).unwrap_or_else(|| default.to_string())
}

#[tokio::main]
async fn main() -> std::io::Result<()> {
    let public = env("HOSTLET_PUBLIC", "0.0.0.0:25565");
    let control = env("HOSTLET_CONTROL", "0.0.0.0:25564");
    let config = Config {
        domain: env("HOSTLET_DOMAIN", "srv.example.dev").trim_matches('.').to_ascii_lowercase(),
        public_port: env("HOSTLET_PUBLIC_PORT", public.rsplit(':').next().unwrap_or("25565")).parse().unwrap_or(25565),
        dev_code: std::env::var("HOSTLET_DEV_CODE").unwrap_or_default(),
        data_dir: env("HOSTLET_DATA", "/data"),
        app: attest::AppIdentity {
            package: env("HOSTLET_APP_PACKAGE", "dev.xcrafttm.hostlet"),
            digests: env("HOSTLET_APP_DIGESTS", "6c9282d0a3fac0671d5e24e8e7b172c1b2cc727a7c213b154fb95c87f805454a")
                .split(',').map(|d| d.trim().replace(':', "").to_ascii_lowercase()).filter(|d| !d.is_empty()).collect(),
        },
    };
    tokio::fs::create_dir_all(&config.data_dir).await?;
    let owners: Owners = tokio::fs::read(format!("{}/owners.json", config.data_dir))
        .await.ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
    println!(
        "hostlet-gateway: players on {public} (*.{}), phones on {control}, {} names, {} devices, app {} ({} signing key(s)), dev code {}",
        config.domain, owners.names.len(), owners.devices.len(), config.app.package, config.app.digests.len(),
        if config.dev_code.is_empty() { "off" } else { "on" },
    );
    let shared: Shared = Arc::new((config, Mutex::new(State { names: owners.names, devices: owners.devices, ..Default::default() })));
    let public = TcpListener::bind(&public).await?;
    let control = TcpListener::bind(&control).await?;
    loop {
        tokio::select! {
            Ok((stream, _)) = public.accept() => { tokio::spawn(handle_player(shared.clone(), stream)); }
            Ok((stream, peer)) = control.accept() => { tokio::spawn(handle_control(shared.clone(), stream, peer)); }
            _ = tokio::signal::ctrl_c() => return Ok(()),
        }
    }
}
