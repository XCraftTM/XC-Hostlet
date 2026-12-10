//! Control port: authenticates phones, manages tunnel registrations and dispatches forwards.

use std::net::SocketAddr;

use tokio::io::BufReader;
use tokio::net::TcpStream;
use tokio::sync::mpsc;
use tokio::time::timeout;

use crate::eventlog;
use crate::forward::open_forward;
use crate::protocol::{
    CONTROL_IDLE, ClientMsg, FORWARD_KINDS, HANDSHAKE_TIMEOUT, MAX_PENDING_PER_TUNNEL, Owners, ServerMsg, Shared, Tunnel, check_device,
    random_hex, read_line, save_owners, send, valid_name,
};

pub async fn handle_control(shared: Shared, stream: TcpStream, peer: SocketAddr) {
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
            if let Some((_, tx)) = waiting
                && let Ok(stream) = reader.into_inner().reunite(write)
            {
                let _ = tx.send(stream);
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
            eventlog::write(&format!(
                "+ {host} from {peer} ({})",
                if device.is_empty() { &verifier[..12] } else { device.as_str() }
            ));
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
