//! Extra TCP/UDP port forwarding (Bedrock cross-play, voice chat) and shared Bedrock HTTP routing.

use std::collections::HashMap;
use std::sync::{Arc, OnceLock};
use std::time::Duration;

use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream, UdpSocket};
use tokio::sync::{mpsc, oneshot};
use tokio::time::timeout;

use crate::protocol::{ACCEPT_TIMEOUT, HANDSHAKE_TIMEOUT, MAX_UDP_CLIENTS, Owners, Shared, UdpForward, random_hex, save_owners};

pub static RELAY: OnceLock<Arc<UdpSocket>> = OnceLock::new();

/// Gives `name` its port for `kind` and starts listening there. Returns port, relay token and the
/// listener tasks, or `None` when no port is free or it cannot be bound.
pub async fn open_forward(
    shared: &Shared,
    name: &str,
    kind: &str,
    notify: mpsc::Sender<(String, Option<String>)>,
) -> Option<(u16, [u8; 8], Vec<tokio::task::JoinHandle<()>>)> {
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
    shared.1.lock().await.udp.insert(
        token,
        UdpForward { socket: udp.clone(), phone: None, clients: HashMap::new(), addrs: HashMap::new(), next_client: 1 },
    );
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

/// Phones -> players: unwraps what phones send to the relay socket.
pub async fn run_relay(shared: Shared, relay: Arc<UdpSocket>) {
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
            Some((socket, addr)) => {
                let _ = socket.send_to(&buf[12..n], addr).await;
            }
            // Keep-alive: answer so the phone knows the path works.
            None if client == 0 => {
                let _ = relay.send_to(&buf[..12], from).await;
            }
            None => {}
        }
    }
}

/// A TCP connection to a forwarded port: hand it to the phone like a player.
async fn handle_forwarded(
    shared: Shared,
    mut stream: TcpStream,
    name: String,
    kind: String,
    notify: mpsc::Sender<(String, Option<String>)>,
    first: Vec<u8>,
) {
    let _ = stream.set_nodelay(true);
    let id = random_hex(16);
    let (tx, rx) = oneshot::channel();
    shared.1.lock().await.pending.insert(id.clone(), (name, tx));
    let phone = if notify.try_send((id.clone(), Some(kind))).is_ok() {
        timeout(ACCEPT_TIMEOUT, rx).await.ok().and_then(Result::ok)
    } else {
        None
    };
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
pub fn http_host(head: &[u8]) -> Option<String> {
    let text = std::str::from_utf8(head).ok()?;
    let end = text.find("\r\n\r\n")?;
    text[..end].split("\r\n").skip(1).find_map(|line| {
        let (key, value) = line.split_once(':')?;
        if !key.trim().eq_ignore_ascii_case("host") {
            return None;
        }
        let value = value.trim();
        let host = if value.starts_with('[') {
            value
        } else {
            value
                .rsplit_once(':')
                .map_or(value, |(h, p)| if p.bytes().all(|b| b.is_ascii_digit()) { h } else { value })
        };
        Some(host.trim_end_matches('.').to_ascii_lowercase())
    })
}

async fn http_error(mut stream: TcpStream, status: &str, text: &str) {
    let _ = stream
        .write_all(
            format!("HTTP/1.1 {status}\r\nContent-Type: text/plain\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{text}", text.len())
                .as_bytes(),
        )
        .await;
    let _ = stream.shutdown().await;
}

/// A Bedrock client on the shared port: route its HTTP signaling by the Host header.
pub async fn handle_bedrock(shared: Shared, mut stream: TcpStream) {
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

#[cfg(test)]
mod tests {
    use super::http_host;

    #[test]
    fn http_host_extracts_and_normalizes_host_header() {
        let req = b"GET /v1/join HTTP/1.1\r\nHost: Erik.Srv.Example.Dev.:19132\r\n\r\n";
        assert_eq!(http_host(req).as_deref(), Some("erik.srv.example.dev"));
        let lower = b"POST / HTTP/1.1\r\nhost: play.example.dev\r\nContent-Length: 0\r\n\r\n";
        assert_eq!(http_host(lower).as_deref(), Some("play.example.dev"));
        let ipv6 = b"GET / HTTP/1.1\r\nHost: [::1]:19132\r\n\r\n";
        assert_eq!(http_host(ipv6).as_deref(), Some("[::1]:19132"));
    }

    #[test]
    fn http_host_requires_complete_headers_and_host_line() {
        assert_eq!(http_host(b"GET / HTTP/1.1\r\nHost: a.dev\r\n"), None);
        assert_eq!(http_host(b"GET / HTTP/1.1\r\nUser-Agent: test\r\n\r\n"), None);
    }
}
