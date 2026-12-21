//! Authenticated local loopback SOCKS5 server (TCP CONNECT + UDP ASSOCIATE).

use std::collections::HashMap;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr, SocketAddr};
use std::sync::Arc;
use std::time::{Duration, Instant};

use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream, UdpSocket};
use tokio::sync::{watch, Mutex};

use super::frame::{StreamType, TargetAddr};
use super::session::{Session, VeilStream};

const SOCKS5_VERSION: u8 = 0x05;
const METHOD_NONE: u8 = 0x00;
const METHOD_AUTH: u8 = 0x02;
const METHOD_FAIL: u8 = 0xFF;

const AUTH_VERSION: u8 = 0x01;
const AUTH_OK: u8 = 0x00;
const AUTH_FAIL: u8 = 0x01;

const CMD_CONNECT: u8 = 0x01;
const CMD_UDP_ASSOC: u8 = 0x03;

const ATYP_IPV4: u8 = 0x01;
const ATYP_DOMAIN: u8 = 0x03;
const ATYP_IPV6: u8 = 0x04;

const REP_SUCCESS: u8 = 0x00;
const REP_GENERAL_FAILURE: u8 = 0x01;
const REP_CMD_NOT_SUPP: u8 = 0x07;
const REP_ATYP_NOT_SUPP: u8 = 0x08;

const NEGOTIATION_TIMEOUT: Duration = Duration::from_secs(15);
const WAIT_SESSION_TIMEOUT: Duration = Duration::from_secs(8);
const UDP_FLOW_IDLE_TIMEOUT: Duration = Duration::from_secs(90);
const MAX_UDP_FLOWS: usize = 256;

pub async fn serve(
    listener: TcpListener,
    sess_rx: watch::Receiver<Option<Arc<Session>>>,
    user: String,
    pass: String,
    mut stop_rx: watch::Receiver<bool>,
) {
    let user = Arc::new(user);
    let pass = Arc::new(pass);
    loop {
        tokio::select! {
            _ = stop_rx.changed() => {
                if *stop_rx.borrow() {
                    return;
                }
            }
            accepted = listener.accept() => {
                let Ok((stream, _)) = accepted else {
                    return;
                };
                let _ = stream.set_nodelay(true);
                let rx = sess_rx.clone();
                let u = user.clone();
                let p = pass.clone();
                let sr = stop_rx.clone();
                tokio::spawn(async move {
                    handle_conn(stream, rx, &u, &p, sr).await;
                });
            }
        }
    }
}

fn ct_eq(a: &[u8], b: &[u8]) -> bool {
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

async fn write_reply(c: &mut TcpStream, rep: u8, bind_port: u16) {
    let mut pkt = [0u8; 10];
    pkt[0] = SOCKS5_VERSION;
    pkt[1] = rep;
    pkt[2] = 0x00;
    pkt[3] = ATYP_IPV4;
    pkt[4..8].copy_from_slice(&[127, 0, 0, 1]);
    pkt[8..10].copy_from_slice(&bind_port.to_be_bytes());
    let _ = c.write_all(&pkt).await;
    let _ = c.flush().await;
}

async fn negotiate(
    c: &mut TcpStream,
    want_user: &str,
    want_pass: &str,
) -> Result<(u8, TargetAddr), ()> {
    let mut hdr = [0u8; 2];
    c.read_exact(&mut hdr).await.map_err(|_| ())?;
    if hdr[0] != SOCKS5_VERSION || hdr[1] == 0 {
        return Err(());
    }
    let mut methods = vec![0u8; hdr[1] as usize];
    c.read_exact(&mut methods).await.map_err(|_| ())?;

    let require_auth = !want_user.is_empty() || !want_pass.is_empty();
    let chosen = if require_auth {
        if methods.contains(&METHOD_AUTH) {
            METHOD_AUTH
        } else {
            METHOD_FAIL
        }
    } else if methods.contains(&METHOD_NONE) {
        METHOD_NONE
    } else {
        METHOD_FAIL
    };

    if chosen == METHOD_FAIL {
        let _ = c.write_all(&[SOCKS5_VERSION, METHOD_FAIL]).await;
        return Err(());
    }
    c.write_all(&[SOCKS5_VERSION, chosen])
        .await
        .map_err(|_| ())?;

    if require_auth {
        let mut vh = [0u8; 2];
        c.read_exact(&mut vh).await.map_err(|_| ())?;
        if vh[0] != AUTH_VERSION {
            let _ = c.write_all(&[AUTH_VERSION, AUTH_FAIL]).await;
            return Err(());
        }
        let mut ubuf = vec![0u8; vh[1] as usize];
        c.read_exact(&mut ubuf).await.map_err(|_| ())?;
        let mut pl = [0u8; 1];
        c.read_exact(&mut pl).await.map_err(|_| ())?;
        let mut pbuf = vec![0u8; pl[0] as usize];
        c.read_exact(&mut pbuf).await.map_err(|_| ())?;
        if !ct_eq(&ubuf, want_user.as_bytes()) || !ct_eq(&pbuf, want_pass.as_bytes()) {
            let _ = c.write_all(&[AUTH_VERSION, AUTH_FAIL]).await;
            return Err(());
        }
        c.write_all(&[AUTH_VERSION, AUTH_OK])
            .await
            .map_err(|_| ())?;
    }

    let mut req = [0u8; 4];
    c.read_exact(&mut req).await.map_err(|_| ())?;
    if req[0] != SOCKS5_VERSION {
        return Err(());
    }
    if req[1] != CMD_CONNECT && req[1] != CMD_UDP_ASSOC {
        write_reply(c, REP_CMD_NOT_SUPP, 0).await;
        return Err(());
    }

    let target = match req[3] {
        ATYP_IPV4 => {
            let mut b = [0u8; 6];
            c.read_exact(&mut b).await.map_err(|_| ())?;
            let ip = Ipv4Addr::new(b[0], b[1], b[2], b[3]);
            let port = u16::from_be_bytes([b[4], b[5]]);
            TargetAddr::Ip(IpAddr::V4(ip), port)
        }
        ATYP_IPV6 => {
            let mut b = [0u8; 18];
            c.read_exact(&mut b).await.map_err(|_| ())?;
            let mut oct = [0u8; 16];
            oct.copy_from_slice(&b[..16]);
            let port = u16::from_be_bytes([b[16], b[17]]);
            TargetAddr::Ip(IpAddr::V6(Ipv6Addr::from(oct)), port)
        }
        ATYP_DOMAIN => {
            let mut dl = [0u8; 1];
            c.read_exact(&mut dl).await.map_err(|_| ())?;
            let dlen = dl[0] as usize;
            let mut b = vec![0u8; dlen + 2];
            c.read_exact(&mut b).await.map_err(|_| ())?;
            let host = String::from_utf8_lossy(&b[..dlen]).into_owned();
            let port = u16::from_be_bytes([b[dlen], b[dlen + 1]]);
            TargetAddr::Domain(host, port)
        }
        _ => {
            write_reply(c, REP_ATYP_NOT_SUPP, 0).await;
            return Err(());
        }
    };
    Ok((req[1], target))
}

async fn wait_session(rx: &mut watch::Receiver<Option<Arc<Session>>>) -> Option<Arc<Session>> {
    let deadline = tokio::time::Instant::now() + WAIT_SESSION_TIMEOUT;
    loop {
        if let Some(s) = rx.borrow().clone() {
            if !s.is_closed() {
                return Some(s);
            }
        }
        match tokio::time::timeout_at(deadline, rx.changed()).await {
            Ok(Ok(())) => continue,
            _ => return None,
        }
    }
}

async fn handle_conn(
    mut c: TcpStream,
    mut sess_rx: watch::Receiver<Option<Arc<Session>>>,
    want_user: &str,
    want_pass: &str,
    stop_rx: watch::Receiver<bool>,
) {
    let Ok(Ok((cmd, target))) = tokio::time::timeout(
        NEGOTIATION_TIMEOUT,
        negotiate(&mut c, want_user, want_pass),
    )
    .await
    else {
        return;
    };

    match cmd {
        CMD_CONNECT => {
            let Some(sess) = wait_session(&mut sess_rx).await else {
                write_reply(&mut c, REP_GENERAL_FAILURE, 0).await;
                return;
            };
            let Ok(mut st) = sess.open_stream(target, StreamType::Reliable).await else {
                write_reply(&mut c, REP_GENERAL_FAILURE, 0).await;
                return;
            };
            write_reply(&mut c, REP_SUCCESS, 0).await;
            let _ = tokio::io::copy_bidirectional(&mut c, &mut st).await;
        }
        CMD_UDP_ASSOC => {
            handle_udp_associate(c, sess_rx, stop_rx).await;
        }
        _ => {
            write_reply(&mut c, REP_CMD_NOT_SUPP, 0).await;
        }
    }
}

struct UdpFlow {
    stream: Arc<Mutex<VeilStream>>,
    last_active: Arc<Mutex<Instant>>,
    task: tokio::task::JoinHandle<()>,
}

async fn handle_udp_associate(
    mut tcp_ctrl: TcpStream,
    mut sess_rx: watch::Receiver<Option<Arc<Session>>>,
    mut stop_rx: watch::Receiver<bool>,
) {
    let Ok(udp) = UdpSocket::bind("127.0.0.1:0").await else {
        write_reply(&mut tcp_ctrl, REP_GENERAL_FAILURE, 0).await;
        return;
    };
    let Ok(local_addr) = udp.local_addr() else {
        write_reply(&mut tcp_ctrl, REP_GENERAL_FAILURE, 0).await;
        return;
    };
    let udp = Arc::new(udp);
    write_reply(&mut tcp_ctrl, REP_SUCCESS, local_addr.port()).await;

    let flows: Arc<Mutex<HashMap<String, UdpFlow>>> = Arc::new(Mutex::new(HashMap::new()));
    let client_addr: Arc<Mutex<Option<SocketAddr>>> = Arc::new(Mutex::new(None));

    let flows_gc = flows.clone();
    let gc_task = tokio::spawn(async move {
        let mut interval = tokio::time::interval(Duration::from_secs(15));
        loop {
            interval.tick().await;
            let now = Instant::now();
            let mut map = flows_gc.lock().await;
            let mut to_remove = Vec::new();
            for (k, f) in map.iter() {
                if now.duration_since(*f.last_active.lock().await) > UDP_FLOW_IDLE_TIMEOUT {
                    to_remove.push(k.clone());
                }
            }
            for k in to_remove {
                if let Some(f) = map.remove(&k) {
                    f.task.abort();
                }
            }
        }
    });

    let mut udp_buf = vec![0u8; 65536];
    let mut tcp_buf = [0u8; 64];

    loop {
        tokio::select! {
            _ = stop_rx.changed() => {
                if *stop_rx.borrow() {
                    break;
                }
            }
            r = tcp_ctrl.read(&mut tcp_buf) => {
                if matches!(r, Ok(0) | Err(_)) {
                    break;
                }
            }
            r = udp.recv_from(&mut udp_buf) => {
                let Ok((n, src)) = r else {
                    break;
                };
                *client_addr.lock().await = Some(src);
                let Some((target, payload)) = parse_socks5_udp(&udp_buf[..n]) else {
                    continue;
                };
                let key = format!("{target:?}");
                let existing = {
                    let map = flows.lock().await;
                    map.get(&key).map(|f| (f.stream.clone(), f.last_active.clone()))
                };
                if let Some((st, last)) = existing {
                    *last.lock().await = Instant::now();
                    let _ = st.lock().await.write_datagram(payload).await;
                    continue;
                }
                let Some(sess) = wait_session(&mut sess_rx).await else {
                    continue;
                };
                let Ok(mut st) = sess.open_stream(target.clone(), StreamType::Datagram).await else {
                    continue;
                };
                if st.write_datagram(payload).await.is_err() {
                    continue;
                }
                let st_arc = Arc::new(Mutex::new(st));
                let last_arc = Arc::new(Mutex::new(Instant::now()));

                let st_r = st_arc.clone();
                let last_r = last_arc.clone();
                let udp_r = udp.clone();
                let client_r = client_addr.clone();
                let flows_r = flows.clone();
                let key_r = key.clone();
                let target_r = target.clone();
                let task = tokio::spawn(async move {
                    let mut dgram = vec![0u8; 65536];
                    loop {
                        let res = {
                            let mut guard = st_r.lock().await;
                            guard.read_datagram(&mut dgram).await
                        };
                        let Ok(dn) = res else {
                            break;
                        };
                        *last_r.lock().await = Instant::now();
                        if let Some(dst) = *client_r.lock().await {
                            let pkt = encode_socks5_udp(&target_r, &dgram[..dn]);
                            let _ = udp_r.send_to(&pkt, dst).await;
                        }
                    }
                    flows_r.lock().await.remove(&key_r);
                });

                let mut map = flows.lock().await;
                if map.len() >= MAX_UDP_FLOWS {
                    if let Some(first_k) = map.keys().next().cloned() {
                        if let Some(old) = map.remove(&first_k) {
                            old.task.abort();
                        }
                    }
                }
                map.insert(key, UdpFlow { stream: st_arc, last_active: last_arc, task });
            }
        }
    }

    gc_task.abort();
    let mut map = flows.lock().await;
    for (_, f) in map.drain() {
        f.task.abort();
    }
}

fn parse_socks5_udp(pkt: &[u8]) -> Option<(TargetAddr, &[u8])> {
    if pkt.len() < 4 || pkt[2] != 0 {
        // Ignore fragmented UDP
        return None;
    }
    match pkt[3] {
        ATYP_IPV4 => {
            if pkt.len() < 10 {
                return None;
            }
            let ip = Ipv4Addr::new(pkt[4], pkt[5], pkt[6], pkt[7]);
            let port = u16::from_be_bytes([pkt[8], pkt[9]]);
            Some((TargetAddr::Ip(IpAddr::V4(ip), port), &pkt[10..]))
        }
        ATYP_IPV6 => {
            if pkt.len() < 22 {
                return None;
            }
            let mut oct = [0u8; 16];
            oct.copy_from_slice(&pkt[4..20]);
            let port = u16::from_be_bytes([pkt[20], pkt[21]]);
            Some((TargetAddr::Ip(IpAddr::V6(Ipv6Addr::from(oct)), port), &pkt[22..]))
        }
        ATYP_DOMAIN => {
            if pkt.len() < 5 {
                return None;
            }
            let dlen = pkt[4] as usize;
            if pkt.len() < 7 + dlen {
                return None;
            }
            let host = String::from_utf8_lossy(&pkt[5..5 + dlen]).into_owned();
            let port = u16::from_be_bytes([pkt[5 + dlen], pkt[6 + dlen]]);
            Some((TargetAddr::Domain(host, port), &pkt[7 + dlen..]))
        }
        _ => None,
    }
}

fn encode_socks5_udp(src: &TargetAddr, payload: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(24 + payload.len());
    out.extend_from_slice(&[0x00, 0x00, 0x00]);
    match src {
        TargetAddr::Ip(IpAddr::V4(ip), port) => {
            out.push(ATYP_IPV4);
            out.extend_from_slice(&ip.octets());
            out.extend_from_slice(&port.to_be_bytes());
        }
        TargetAddr::Ip(IpAddr::V6(ip), port) => {
            out.push(ATYP_IPV6);
            out.extend_from_slice(&ip.octets());
            out.extend_from_slice(&port.to_be_bytes());
        }
        TargetAddr::Domain(host, port) => {
            let hb = host.as_bytes();
            let len = hb.len().min(255);
            out.push(ATYP_DOMAIN);
            out.push(len as u8);
            out.extend_from_slice(&hb[..len]);
            out.extend_from_slice(&port.to_be_bytes());
        }
    }
    out.extend_from_slice(payload);
    out
}
