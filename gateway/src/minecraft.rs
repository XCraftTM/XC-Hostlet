//! Public Minecraft Java port: reads the handshake hostname and splices players to phones.

use std::time::Duration;

use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;
use tokio::sync::oneshot;
use tokio::time::timeout;

use crate::protocol::{ACCEPT_TIMEOUT, HANDSHAKE_TIMEOUT, Shared, random_hex};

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

pub async fn handle_player(shared: Shared, mut stream: TcpStream) {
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
    let phone = if notify.try_send((id.clone(), None)).is_ok() {
        timeout(ACCEPT_TIMEOUT, rx).await.ok().and_then(Result::ok)
    } else {
        None
    };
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

#[cfg(test)]
mod tests {
    use super::{packet, string, varint, write_varint};

    #[test]
    fn varint_roundtrips_and_rejects_overflow() {
        for v in [0u32, 1, 127, 128, 25565, 16_384, 2_097_151] {
            let mut buf = Vec::new();
            write_varint(&mut buf, v);
            let mut pos = 0;
            assert_eq!(varint(&buf, &mut pos), Some(v as i32));
            assert_eq!(pos, buf.len());
        }
        // 5 continuation bytes exceed VarInt length.
        let mut pos = 0;
        assert_eq!(varint(&[0x80, 0x80, 0x80, 0x80, 0x80], &mut pos), None);
    }

    #[test]
    fn packet_and_string_frame_lengths() {
        let s = string("hello");
        assert_eq!(s, b"\x05hello");
        let p = packet(0, &s);
        let mut pos = 0;
        let len = varint(&p, &mut pos).unwrap() as usize;
        assert_eq!(len, p.len() - pos);
        assert_eq!(varint(&p, &mut pos), Some(0));
        assert_eq!(&p[pos..], b"\x05hello");
    }
}
