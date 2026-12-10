//! Shared gateway state, control protocol messages, owner persistence and device verification.

use std::collections::HashMap;
use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;

use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use tokio::io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpStream, UdpSocket};
use tokio::sync::{Mutex, mpsc, oneshot};

use crate::attest;

pub const HANDSHAKE_TIMEOUT: Duration = Duration::from_secs(8);
pub const ACCEPT_TIMEOUT: Duration = Duration::from_secs(10);
pub const CONTROL_IDLE: Duration = Duration::from_secs(60);
pub const MAX_PENDING_PER_TUNNEL: usize = 64;
pub const MAX_UDP_CLIENTS: usize = 2048;
pub const FORWARD_KINDS: [&str; 2] = ["bedrock", "voice"];

pub struct Config {
    pub domain: String,
    pub public_port: u16,
    pub dev_code: String,
    pub data_dir: String,
    pub app: attest::AppIdentity,
    /// Ports handed out for Bedrock and voice chat.
    pub ports: std::ops::RangeInclusive<u16>,
    /// Where the forward listeners bind, e.g. "0.0.0.0".
    pub bind_ip: String,
    /// The shared Bedrock port (0 = off).
    pub bedrock_port: u16,
}

pub struct Tunnel {
    /// Tells the control connection that a connection waits under this id (and for which forward).
    pub notify: mpsc::Sender<(String, Option<String>)>,
    pub session: u64,
}

/// The UDP side of one forward.
pub struct UdpForward {
    pub socket: Arc<UdpSocket>,
    /// Where the phone was last seen.
    pub phone: Option<SocketAddr>,
    pub clients: HashMap<SocketAddr, u32>,
    pub addrs: HashMap<u32, SocketAddr>,
    pub next_client: u32,
}

#[derive(Default)]
pub struct State {
    pub tunnels: HashMap<String, Tunnel>,
    /// Players waiting for the phone's data connection.
    pub pending: HashMap<String, (String, oneshot::Sender<TcpStream>)>,
    /// name -> hash of the owning device key
    pub names: HashMap<String, String>,
    /// hashes of device keys that passed attestation (or the dev code)
    pub devices: HashMap<String, String>,
    /// "name/kind" -> port, kept so an address never changes
    pub ports: HashMap<String, u16>,
    /// token -> running UDP forward
    pub udp: HashMap<[u8; 8], UdpForward>,
    pub next_session: u64,
}

pub type Shared = Arc<(Config, Mutex<State>)>;

#[derive(Deserialize)]
#[serde(tag = "t", rename_all = "lowercase")]
pub enum ClientMsg {
    Register {
        name: String,
        key: String,
        sig: String,
        #[serde(default)]
        chain: Vec<String>,
        #[serde(default)]
        dev: String,
        /// What the phone calls itself, e.g. "samsung SM-S938B" (for the log, not verified).
        #[serde(default)]
        device: String,
    },
    Accept {
        id: String,
    },
    Forward {
        kind: String,
    },
    Ping,
}

#[derive(Serialize)]
#[serde(tag = "t", rename_all = "lowercase")]
pub enum ServerMsg<'a> {
    Challenge {
        nonce: &'a str,
        version: u32,
    },
    Ok {
        host: &'a str,
        port: u16,
        #[serde(skip_serializing_if = "is_zero")]
        bedrock: u16,
    },
    Error {
        code: &'a str,
    },
    Conn {
        id: &'a str,
        #[serde(skip_serializing_if = "Option::is_none")]
        kind: Option<&'a str>,
    },
    Forward {
        kind: &'a str,
        port: u16,
        token: &'a str,
    },
    Pong,
}

fn is_zero(v: &u16) -> bool {
    *v == 0
}

pub fn sha(parts: &[&str]) -> String {
    let mut h = Sha256::new();
    h.update(parts.join(":").as_bytes());
    hex::encode(h.finalize())
}

pub fn sha_bytes(data: &[u8]) -> String {
    let mut h = Sha256::new();
    h.update(data);
    hex::encode(h.finalize())
}

pub fn random_hex(bytes: usize) -> String {
    let v: Vec<u8> = (0..bytes).map(|_| rand::random::<u8>()).collect();
    hex::encode(v)
}

pub fn valid_name(name: &str) -> bool {
    (3..=32).contains(&name.len())
        && name.bytes().all(|b| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-')
        && !name.starts_with('-')
        && !name.ends_with('-')
}

pub async fn send(w: &mut (impl AsyncWriteExt + Unpin), msg: &ServerMsg<'_>) -> std::io::Result<()> {
    let mut line = serde_json::to_vec(msg).unwrap_or_default();
    line.push(b'\n');
    w.write_all(&line).await
}

pub async fn read_line<R: AsyncBufReadExt + Unpin>(reader: &mut R, line: &mut String) -> Option<ClientMsg> {
    let n = reader.take(64 * 1024).read_line(line).await.ok()?;
    if n == 0 {
        return None;
    }
    serde_json::from_str(line.trim()).ok()
}

#[derive(Serialize, Deserialize, Default)]
pub struct Owners {
    pub names: HashMap<String, String>,
    pub devices: HashMap<String, String>,
    #[serde(default)]
    pub ports: HashMap<String, u16>,
}

pub async fn save_owners(shared: &Shared, owners: &Owners) {
    let path = format!("{}/owners.json", shared.0.data_dir);
    if let Ok(json) = serde_json::to_vec_pretty(owners) {
        let tmp = format!("{path}.tmp");
        if tokio::fs::write(&tmp, json).await.is_ok() {
            let _ = tokio::fs::rename(&tmp, &path).await;
        }
    }
}

/// Checks a registration; returns the device key's hash and, for a new device, how it was verified.
pub async fn check_device(
    shared: &Shared,
    nonce: &str,
    name: &str,
    key: &str,
    sig: &str,
    chain: &[String],
    dev: &str,
) -> Result<(String, Option<String>), String> {
    use base64::Engine;
    let b64 = base64::engine::general_purpose::STANDARD;
    let spki = b64.decode(key).map_err(|_| "bad_key".to_string())?;
    let sig = b64.decode(sig).map_err(|_| "bad_sig".to_string())?;
    attest::verify_signature(&spki, format!("hostlet-register:{nonce}:{name}").as_bytes(), &sig)
        .map_err(|_| "bad_sig".to_string())?;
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
    let chain: Vec<Vec<u8>> = chain
        .iter()
        .map(|c| b64.decode(c))
        .collect::<Result<_, _>>()
        .map_err(|_| "attest_failed".to_string())?;
    match attest::verify_chain(&chain, &spki, &cfg.app) {
        Ok(info) => Ok((key_hash, Some(info))),
        Err(reason) => {
            println!("! attestation refused for {name}: {reason}");
            Err(format!("attest_failed:{reason}"))
        }
    }
}

#[cfg(test)]
mod tests {
    use super::{ClientMsg, ServerMsg, sha, valid_name};

    #[test]
    fn valid_names_follow_dns_label_rules() {
        assert!(valid_name("erik"));
        assert!(valid_name("my-server-1"));
        assert!(valid_name("abc"));
        assert!(valid_name(&"a".repeat(32)));
        assert!(!valid_name("ab"));
        assert!(!valid_name(&"a".repeat(33)));
        assert!(!valid_name("-lead"));
        assert!(!valid_name("trail-"));
        assert!(!valid_name("Upper"));
        assert!(!valid_name("with_underscore"));
        assert!(!valid_name("with.dot"));
    }

    #[test]
    fn sha_joins_with_colons() {
        assert_eq!(sha(&["nonce", "secret"]), sha(&["nonce:secret"]));
        assert_eq!(sha(&["a"]).len(), 64);
    }

    #[test]
    fn protocol_messages_serialize_and_parse() {
        let ping: ClientMsg = serde_json::from_str(r#"{"t":"ping"}"#).unwrap();
        assert!(matches!(ping, ClientMsg::Ping));
        let ok = serde_json::to_string(&ServerMsg::Ok { host: "a.b", port: 25565, bedrock: 0 }).unwrap();
        assert!(!ok.contains("bedrock"));
        let ok_b = serde_json::to_string(&ServerMsg::Ok { host: "a.b", port: 25565, bedrock: 19132 }).unwrap();
        assert!(ok_b.contains("\"bedrock\":19132"));
    }
}
