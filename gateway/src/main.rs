//! XC Hostlet gateway.
//!
//! Players connect to `<name>.<domain>:25565`. The gateway reads the hostname from the Minecraft
//! handshake and hands the connection to the phone that registered `<name>`: the phone keeps one
//! outbound control connection open (works behind any NAT) and opens one more outbound
//! connection per player, which the gateway splices with the player's.
//!
//! Control protocol (TCP, one JSON object per line):
//!   S: {"t":"challenge","nonce":"<hex>","version":3}
//!   C: {"t":"register","name":"erik","key":"<base64 SPKI>","sig":"<base64 ECDSA over hostlet-register:nonce:name>",
//!       "chain":["<base64 DER>",...],"dev":"<sha256(nonce:dev code)>"}
//!   S: {"t":"ok","host":"erik.srv.example.dev","port":25565}  |  {"t":"error","code":"..."}
//!   S: {"t":"conn","id":"<hex>"}        a player is waiting
//!   C: {"t":"ping"}  S: {"t":"pong"}    every 15 s
//! Data connection (same port): C: {"t":"accept","id":"<hex>"} then raw bytes both ways.
//!
//! Extra ports (Bedrock cross-play, voice chat): these protocols carry no hostname, so a server
//! gets a port of its own from HOSTLET_PORTS, the same one every time.
//!   C: {"t":"forward","kind":"bedrock"}                      on the control connection
//!   S: {"t":"forward","kind":"bedrock","port":26004,"token":"<hex>"}   port 0 = none free
//! TCP connections to that port are announced like players, as {"t":"conn","id":..,"kind":..}.
//! Bedrock's first contact is HTTP and names the host, so all servers also share one well-known
//! port (HOSTLET_BEDROCK, 19132): the gateway reads the Host header and hands the connection to
//! that server's "bedrock" forward. Players then only type the address. The game traffic itself
//! (UDP) still uses the server's own port, which Geyser announces to the client.
//! UDP goes through the relay socket (the control port, UDP). Every datagram between phone and
//! gateway is `token (8 bytes) | client (4 bytes, big endian) | payload`; the gateway numbers the
//! remote addresses per forward. Client 0 without payload is the phone's keep-alive, which also
//! tells the gateway where the phone is (behind its NAT).
//!
//! Who may register: only the real app on real hardware. The phone's key lives in its secure
//! hardware and comes with an Android Key Attestation certificate chain; the gateway checks that
//! the chain ends at Google's hardware attestation root, that the key is hardware-backed
//! (emulators are not) and that it was created by our app (package name + signing certificate).
//! A name belongs to the first device key that registers it (DATA/owners.json).
//! HOSTLET_DEV_CODE allows registering without attestation (emulators, development).

mod attest;
mod control;
mod eventlog;
mod forward;
mod minecraft;
mod protocol;

use std::sync::Arc;
use std::time::Duration;

use tokio::net::{TcpListener, UdpSocket};
use tokio::sync::Mutex;

use crate::control::handle_control;
use crate::forward::{RELAY, handle_bedrock, run_relay};
use crate::minecraft::handle_player;
use crate::protocol::{Config, Owners, Shared, State};

fn env(name: &str, default: &str) -> String {
    std::env::var(name).ok().filter(|v| !v.is_empty()).unwrap_or_else(|| default.to_string())
}

#[tokio::main]
async fn main() -> std::io::Result<()> {
    let public = env("HOSTLET_PUBLIC", "0.0.0.0:25565");
    let control = env("HOSTLET_CONTROL", "0.0.0.0:25564");
    // Bedrock players of all servers; "off" disables the shared port.
    let bedrock = env("HOSTLET_BEDROCK", "0.0.0.0:19132");
    let bedrock = if bedrock == "off" { String::new() } else { bedrock };
    let config = Config {
        domain: env("HOSTLET_DOMAIN", "srv.example.dev").trim_matches('.').to_ascii_lowercase(),
        public_port: env("HOSTLET_PUBLIC_PORT", public.rsplit(':').next().unwrap_or("25565")).parse().unwrap_or(25565),
        dev_code: std::env::var("HOSTLET_DEV_CODE").unwrap_or_default(),
        data_dir: env("HOSTLET_DATA", "/data"),
        ports: {
            let range = env("HOSTLET_PORTS", "26000-26199");
            let (a, b) = range.split_once('-').unwrap_or((&range, &range));
            let (a, b): (u16, u16) = (a.trim().parse().unwrap_or(26000), b.trim().parse().unwrap_or(26199));
            a.min(b)..=a.max(b)
        },
        bind_ip: public.rsplit_once(':').map(|(ip, _)| ip.to_string()).unwrap_or_else(|| "0.0.0.0".into()),
        bedrock_port: bedrock.rsplit(':').next().and_then(|p| p.parse().ok()).unwrap_or(0),
        app: attest::AppIdentity {
            package: env("HOSTLET_APP_PACKAGE", "dev.xcrafttm.hostlet"),
            digests: env("HOSTLET_APP_DIGESTS", "6c9282d0a3fac0671d5e24e8e7b172c1b2cc727a7c213b154fb95c87f805454a")
                .split(',')
                .map(|d| d.trim().replace(':', "").to_ascii_lowercase())
                .filter(|d| !d.is_empty())
                .collect(),
        },
    };
    tokio::fs::create_dir_all(&config.data_dir).await?;
    eventlog::init(format!("{}/logs", config.data_dir), env("HOSTLET_LOG_DAYS", "14").parse().unwrap_or(14));
    tokio::spawn(async {
        loop {
            eventlog::prune();
            tokio::time::sleep(Duration::from_secs(6 * 60 * 60)).await;
        }
    });
    let owners: Owners = tokio::fs::read(format!("{}/owners.json", config.data_dir))
        .await
        .ok()
        .and_then(|b| serde_json::from_slice(&b).ok())
        .unwrap_or_default();
    println!(
        "hostlet-gateway: players on {public} (*.{}), phones on {control}, extra ports {}-{} (tcp+udp), {} names, {} devices, app {} ({} signing key(s)), dev code {}",
        config.domain,
        config.ports.start(),
        config.ports.end(),
        owners.names.len(),
        owners.devices.len(),
        config.app.package,
        config.app.digests.len(),
        if config.dev_code.is_empty() { "off" } else { "on" },
    );
    let shared: Shared = Arc::new((
        config,
        Mutex::new(State { names: owners.names, devices: owners.devices, ports: owners.ports, ..Default::default() }),
    ));
    let relay = Arc::new(UdpSocket::bind(&control).await?);
    let _ = RELAY.set(relay.clone());
    tokio::spawn(run_relay(shared.clone(), relay));
    let public = TcpListener::bind(&public).await?;
    let control = TcpListener::bind(&control).await?;
    if !bedrock.is_empty() {
        let listener = TcpListener::bind(&bedrock).await?;
        let shared = shared.clone();
        println!("bedrock players on {bedrock} (tcp, routed by host name)");
        tokio::spawn(async move {
            while let Ok((stream, _)) = listener.accept().await {
                tokio::spawn(handle_bedrock(shared.clone(), stream));
            }
        });
    }
    loop {
        tokio::select! {
            Ok((stream, _)) = public.accept() => { tokio::spawn(handle_player(shared.clone(), stream)); }
            Ok((stream, peer)) = control.accept() => { tokio::spawn(handle_control(shared.clone(), stream, peer)); }
            _ = tokio::signal::ctrl_c() => return Ok(()),
        }
    }
}
