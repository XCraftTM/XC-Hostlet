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

use std::collections::HashMap;
use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;

use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use tokio::io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader};
use tokio::net::{TcpListener, TcpStream, UdpSocket};
use tokio::sync::{Mutex, mpsc, oneshot};
use tokio::time::timeout;

const HANDSHAKE_TIMEOUT: Duration = Duration::from_secs(8);
const ACCEPT_TIMEOUT: Duration = Duration::from_secs(10);
const CONTROL_IDLE: Duration = Duration::from_secs(60);
const MAX_PENDING_PER_TUNNEL: usize = 64;
const MAX_UDP_CLIENTS: usize = 2048;
const FORWARD_KINDS: [&str; 2] = ["bedrock", "voice"];

struct Config {
    domain: String,
    public_port: u16,
    dev_code: String,
    data_dir: String,
    app: attest::AppIdentity,
    /// Ports handed out for Bedrock and voice chat.
    ports: std::ops::RangeInclusive<u16>,
    /// Where the forward listeners bind, e.g. "0.0.0.0".
    bind_ip: String,
    /// The shared Bedrock port (0 = off).
    bedrock_port: u16,
}

struct Tunnel {
    /// Tells the control connection that a connection waits under this id (and for which forward).
    notify: mpsc::Sender<(String, Option<String>)>,
    session: u64,
}

/// The UDP side of one forward.
struct UdpForward {
    socket: Arc<UdpSocket>,
    /// Where the phone was last seen.
    phone: Option<SocketAddr>,
    clients: HashMap<SocketAddr, u32>,
    addrs: HashMap<u32, SocketAddr>,
    next_client: u32,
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
    /// "name/kind" -> port, kept so an address never changes
    ports: HashMap<String, u16>,
    /// token -> running UDP forward
    udp: HashMap<[u8; 8], UdpForward>,
    next_session: u64,
}

type Shared = Arc<(Config, Mutex<State>)>;

/// The connection log: which phone connected when and from which address. It holds personal data,
/// so it is kept in one file per day (UTC) and files older than a fixed number of days are deleted.
mod eventlog {
    use std::io::Write;
    use std::sync::OnceLock;
    use std::time::{SystemTime, UNIX_EPOCH};

    static CONFIG: OnceLock<(String, u64)> = OnceLock::new();

    pub fn init(dir: String, days: u64) {
        let _ = std::fs::create_dir_all(&dir);
        let _ = CONFIG.set((dir, days.max(1)));
    }

    fn now() -> u64 {
        SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0)
    }

    /// The calendar date of a day counted from 1970-01-01, as `YYYY-MM-DD`.
    pub fn date(day: i64) -> String {
        let z = day + 719_468;
        let era = z.div_euclid(146_097);
        let doe = z.rem_euclid(146_097);
        let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        let mp = (5 * doy + 2) / 153;
        let d = doy - (153 * mp + 2) / 5 + 1;
        let m = if mp < 10 { mp + 3 } else { mp - 9 };
        let y = yoe + era * 400 + if m <= 2 { 1 } else { 0 };
        format!("{y:04}-{m:02}-{d:02}")
    }

    pub fn write(line: &str) {
        let Some((dir, _)) = CONFIG.get() else { return };
        let t = now();
        let path = format!("{dir}/{}.log", date((t / 86_400) as i64));
        if let Ok(mut f) = std::fs::OpenOptions::new().create(true).append(true).open(path) {
            let s = t % 86_400;
            let _ = writeln!(f, "{:02}:{:02}:{:02} {line}", s / 3600, s % 3600 / 60, s % 60);
        }
    }

    /// Deletes the files of days that lie further back than the configured number of days.
    pub fn prune() {
        let Some((dir, days)) = CONFIG.get() else { return };
        let oldest = date((now() / 86_400) as i64 - *days as i64);
        let Ok(entries) = std::fs::read_dir(dir) else { return };
        for e in entries.flatten() {
            let name = e.file_name().to_string_lossy().into_owned();
            if let Some(day) = name.strip_suffix(".log") {
                if day.len() == 10 && day < oldest.as_str() {
                    let _ = std::fs::remove_file(e.path());
                }
            }
        }
    }
}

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
    Forward { kind: String },
    Ping,
}

#[derive(Serialize)]
#[serde(tag = "t", rename_all = "lowercase")]
enum ServerMsg<'a> {
    Challenge { nonce: &'a str, version: u32 },
    Ok { host: &'a str, port: u16, #[serde(skip_serializing_if = "is_zero")] bedrock: u16 },
    Error { code: &'a str },
    Conn { id: &'a str, #[serde(skip_serializing_if = "Option::is_none")] kind: Option<&'a str> },
    Forward { kind: &'a str, port: u16, token: &'a str },
    Pong,
}

fn is_zero(v: &u16) -> bool {
    *v == 0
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
    #[serde(default)]
    ports: HashMap<String, u16>,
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
    if send(&mut write, &ServerMsg::Challenge { nonce: &nonce, version: 3 }).await.is_err() {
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
            let (tx, mut rx) = mpsc::channel::<(String, Option<String>)>(MAX_PENDING_PER_TUNNEL);
            let notify = tx.clone();
            // Forwards of this session; they end with it.
            let mut forwards: Vec<([u8; 8], Vec<tokio::task::JoinHandle<()>>)> = Vec::new();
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
                    println!("* new device {}", &verifier[..12]);
                    eventlog::write(&format!("* new device {} \"{device}\" ({how})", &verifier[..12]));
                    st.devices.insert(verifier.clone(), format!("{how}; {device}"));
                }
                let owners = Owners { names: st.names.clone(), devices: st.devices.clone(), ports: st.ports.clone() };
                save_owners(&shared, &owners).await;
                st.next_session += 1;
                session = st.next_session;
                // A newer connection of the owner replaces an older one (e.g. after a network change).
                st.tunnels.insert(name.clone(), Tunnel { notify: tx, session });
            }
            let host = format!("{name}.{}", cfg.domain);
            // Who connected from where is personal data: it goes to the dated log only (see eventlog).
            println!("+ {host}");
            eventlog::write(&format!("+ {host} from {peer} ({})", if device.is_empty() { &verifier[..12] } else { device.as_str() }));
            if send(&mut write, &ServerMsg::Ok { host: &host, port: cfg.public_port, bedrock: cfg.bedrock_port }).await.is_ok() {
                loop {
                    line.clear();
                    tokio::select! {
                        id = rx.recv() => match id {
                            Some((id, kind)) => if send(&mut write, &ServerMsg::Conn { id: &id, kind: kind.as_deref() }).await.is_err() { break },
                            None => break, // replaced by a newer session
                        },
                        msg = timeout(CONTROL_IDLE, read_line(&mut reader, &mut line)) => match msg {
                            Ok(Some(ClientMsg::Ping)) => if send(&mut write, &ServerMsg::Pong).await.is_err() { break },
                            Ok(Some(ClientMsg::Forward { kind })) => {
                                if !FORWARD_KINDS.contains(&kind.as_str()) || forwards.len() >= FORWARD_KINDS.len() { continue }
                                let opened = open_forward(&shared, &name, &kind, notify.clone()).await;
                                let (port, token) = match opened {
                                    Some((port, token, tasks)) => { forwards.push((token, tasks)); (port, hex::encode(token)) }
                                    None => (0, String::new()),
                                };
                                if port != 0 { println!("+ {host} {kind} on port {port}"); }
                                if send(&mut write, &ServerMsg::Forward { kind: &kind, port, token: &token }).await.is_err() { break }
                            }
                            Ok(Some(_)) => {}
                            _ => break,
                        },
                    }
                }
            }
            let mut st = shared.1.lock().await;
            for (token, tasks) in forwards {
                st.udp.remove(&token);
                tasks.iter().for_each(|t| t.abort());
            }
            if st.tunnels.get(&name).is_some_and(|t| t.session == session) {
                st.tunnels.remove(&name);
                println!("- {host}");
                eventlog::write(&format!("- {host}"));
            }
        }
        ClientMsg::Ping | ClientMsg::Forward { .. } => {}
    }
}

// --------------------------------------------------------------------------------- forwards

/// Gives `name` its port for `kind` and starts listening there. Returns port, relay token and the
/// listener tasks, or `None` when no port is free or it cannot be bound.
async fn open_forward(shared: &Shared, name: &str, kind: &str, notify: mpsc::Sender<(String, Option<String>)>) -> Option<(u16, [u8; 8], Vec<tokio::task::JoinHandle<()>>)> {
    let cfg = &shared.0;
    let key = format!("{name}/{kind}");
    let port = {
        let mut st = shared.1.lock().await;
        match st.ports.get(&key) {
            Some(p) if cfg.ports.contains(p) => *p,
            _ => {
                let used: std::collections::HashSet<u16> = st.ports.values().copied().collect();
                let port = cfg.ports.clone().find(|p| !used.contains(p))?;
                st.ports.insert(key.clone(), port);
                let owners = Owners { names: st.names.clone(), devices: st.devices.clone(), ports: st.ports.clone() };
                save_owners(shared, &owners).await;
                port
            }
        }
    };
    let token: [u8; 8] = rand::random();
    let mut tasks = Vec::new();
    // After a reconnect the phone's previous session may still hold the port for a moment.
    let mut bound = UdpSocket::bind((cfg.bind_ip.as_str(), port)).await;
    for _ in 0..15 {
        if bound.is_ok() {
            break;
        }
        tokio::time::sleep(Duration::from_millis(200)).await;
        bound = UdpSocket::bind((cfg.bind_ip.as_str(), port)).await;
    }
    let udp = match bound {
        Ok(s) => Arc::new(s),
        Err(e) => {
            println!("! cannot bind udp {port} for {key}: {e}");
            return None;
        }
    };
    if kind == "bedrock" {
        // Bedrock's first contact is over TCP (signaling), on the same port number.
        let mut listener = TcpListener::bind((cfg.bind_ip.as_str(), port)).await;
        for _ in 0..15 {
            if listener.is_ok() {
                break;
            }
            tokio::time::sleep(Duration::from_millis(200)).await;
            listener = TcpListener::bind((cfg.bind_ip.as_str(), port)).await;
        }
        match listener {
            Ok(listener) => {
                let (shared, name, kind) = (shared.clone(), name.to_string(), kind.to_string());
                tasks.push(tokio::spawn(async move {
                    while let Ok((stream, _)) = listener.accept().await {
                        tokio::spawn(handle_forwarded(shared.clone(), stream, name.clone(), kind.clone(), notify.clone(), Vec::new()));
                    }
                }));
            }
            Err(e) => {
                println!("! cannot bind tcp {port} for {key}: {e}");
                return None;
            }
        }
    }
    shared.1.lock().await.udp.insert(token, UdpForward { socket: udp.clone(), phone: None, clients: HashMap::new(), addrs: HashMap::new(), next_client: 1 });
    // Players -> phone.
    let (shared2, relay) = (shared.clone(), RELAY.get().cloned());
    tasks.push(tokio::spawn(async move {
        let Some(relay) = relay else { return };
        let mut buf = vec![0u8; 12 + 2048];
        buf[..8].copy_from_slice(&token);
        loop {
            let Ok((n, from)) = udp.recv_from(&mut buf[12..]).await else { break };
            let (phone, client) = {
                let mut st = shared2.1.lock().await;
                let Some(f) = st.udp.get_mut(&token) else { break };
                let Some(phone) = f.phone else { continue };
                let client = match f.clients.get(&from) {
                    Some(c) => *c,
                    None => {
                        if f.clients.len() >= MAX_UDP_CLIENTS {
                            f.clients.clear();
                            f.addrs.clear();
                        }
                        let c = f.next_client;
                        f.next_client = f.next_client.wrapping_add(1).max(1);
                        f.clients.insert(from, c);
                        f.addrs.insert(c, from);
                        c
                    }
                };
                (phone, client)
            };
            buf[8..12].copy_from_slice(&client.to_be_bytes());
            let _ = relay.send_to(&buf[..12 + n], phone).await;
        }
    }));
    Some((port, token, tasks))
}

static RELAY: std::sync::OnceLock<Arc<UdpSocket>> = std::sync::OnceLock::new();

/// Phones -> players: unwraps what phones send to the relay socket.
async fn run_relay(shared: Shared, relay: Arc<UdpSocket>) {
    let mut buf = vec![0u8; 12 + 2048];
    loop {
        let Ok((n, from)) = relay.recv_from(&mut buf).await else { continue };
        if n < 12 {
            continue;
        }
        let token: [u8; 8] = buf[..8].try_into().unwrap_or_default();
        let client = u32::from_be_bytes(buf[8..12].try_into().unwrap_or_default());
        let target = {
            let mut st = shared.1.lock().await;
            let Some(f) = st.udp.get_mut(&token) else { continue };
            f.phone = Some(from);
            if client == 0 { None } else { f.addrs.get(&client).map(|a| (f.socket.clone(), *a)) }
        };
        match target {
            Some((socket, addr)) => { let _ = socket.send_to(&buf[12..n], addr).await; }
            // Keep-alive: answer so the phone knows the path works.
            None if client == 0 => { let _ = relay.send_to(&buf[..12], from).await; }
            None => {}
        }
    }
}

/// A TCP connection to a forwarded port: hand it to the phone like a player.
async fn handle_forwarded(shared: Shared, mut stream: TcpStream, name: String, kind: String, notify: mpsc::Sender<(String, Option<String>)>, first: Vec<u8>) {
    let _ = stream.set_nodelay(true);
    let id = random_hex(16);
    let (tx, rx) = oneshot::channel();
    shared.1.lock().await.pending.insert(id.clone(), (name, tx));
    let phone = if notify.try_send((id.clone(), Some(kind))).is_ok() { timeout(ACCEPT_TIMEOUT, rx).await.ok().and_then(Result::ok) } else { None };
    let Some(mut phone) = phone else {
        shared.1.lock().await.pending.remove(&id);
        return;
    };
    let _ = phone.set_nodelay(true);
    if !first.is_empty() && phone.write_all(&first).await.is_err() {
        return;
    }
    let _ = tokio::io::copy_bidirectional(&mut stream, &mut phone).await;
}

/// The host a HTTP request names, lower case and without a port; `None` until the header block is complete.
fn http_host(head: &[u8]) -> Option<String> {
    let text = std::str::from_utf8(head).ok()?;
    let end = text.find("\r\n\r\n")?;
    text[..end].split("\r\n").skip(1).find_map(|line| {
        let (key, value) = line.split_once(':')?;
        if !key.trim().eq_ignore_ascii_case("host") {
            return None;
        }
        let value = value.trim();
        let host = if value.starts_with('[') { value } else { value.rsplit_once(':').map_or(value, |(h, p)| if p.bytes().all(|b| b.is_ascii_digit()) { h } else { value }) };
        Some(host.trim_end_matches('.').to_ascii_lowercase())
    })
}

async fn http_error(mut stream: TcpStream, status: &str, text: &str) {
    let _ = stream.write_all(format!("HTTP/1.1 {status}\r\nContent-Type: text/plain\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{text}", text.len()).as_bytes()).await;
    let _ = stream.shutdown().await;
}

/// A Bedrock client on the shared port: route its HTTP signaling by the Host header.
async fn handle_bedrock(shared: Shared, mut stream: TcpStream) {
    let mut head = Vec::with_capacity(1024);
    let mut chunk = [0u8; 1024];
    let host = loop {
        match timeout(HANDSHAKE_TIMEOUT, stream.read(&mut chunk)).await {
            Ok(Ok(n)) if n > 0 => head.extend_from_slice(&chunk[..n]),
            _ => return,
        }
        if let Some(host) = http_host(&head) {
            break host;
        }
        if head.len() > 8192 || head.windows(4).any(|w| w == b"\r\n\r\n") {
            return http_error(stream, "400 Bad Request", "no host").await;
        }
    };
    let suffix = format!(".{}", shared.0.domain);
    let Some(name) = host.strip_suffix(&suffix).map(str::to_owned) else {
        return http_error(stream, "404 Not Found", "No server with this address.").await;
    };
    let notify = shared.1.lock().await.tunnels.get(&name).map(|t| t.notify.clone());
    match notify {
        Some(notify) => handle_forwarded(shared, stream, name, "bedrock".into(), notify, head).await,
        None => http_error(stream, "503 Service Unavailable", "This server is offline right now.").await,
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
    let phone = if notify.try_send((id.clone(), None)).is_ok() { timeout(ACCEPT_TIMEOUT, rx).await.ok().and_then(Result::ok) } else { None };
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
                .split(',').map(|d| d.trim().replace(':', "").to_ascii_lowercase()).filter(|d| !d.is_empty()).collect(),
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
        .await.ok().and_then(|b| serde_json::from_slice(&b).ok()).unwrap_or_default();
    println!(
        "hostlet-gateway: players on {public} (*.{}), phones on {control}, extra ports {}-{} (tcp+udp), {} names, {} devices, app {} ({} signing key(s)), dev code {}",
        config.domain, config.ports.start(), config.ports.end(), owners.names.len(), owners.devices.len(), config.app.package, config.app.digests.len(),
        if config.dev_code.is_empty() { "off" } else { "on" },
    );
    let shared: Shared = Arc::new((config, Mutex::new(State { names: owners.names, devices: owners.devices, ports: owners.ports, ..Default::default() })));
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

#[cfg(test)]
mod tests {
    use super::eventlog;

    #[test]
    fn log_dates() {
        assert_eq!(eventlog::date(0), "1970-01-01");
        assert_eq!(eventlog::date(19_782), "2024-02-29");
        assert_eq!(eventlog::date(20_795), "2026-12-08");
    }
}
