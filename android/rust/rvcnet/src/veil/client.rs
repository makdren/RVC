//! Veil NodePicker, reconnect loop, control hello loop, and 2-pass delay probe.

use std::collections::{HashMap, HashSet};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use rustls::pki_types::ServerName;
use tokio::io::{AsyncBufReadExt, AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt, BufReader};
use tokio::sync::{mpsc, watch};
use url::Url;

use super::config::{
    decode_key_32, decode_sharelink, derive_keypair, nodes_digest, ClientConfig, ClientNode,
    ClientServer,
};
use super::crypto::{handshake_initiator, Device};
use super::frame::{StreamType, TargetAddr};
use super::mimicry::MimicryShaper;
use super::session::{Session, DEFAULT_KEEP_ALIVE};
use super::transport::fallback::{Backend, DialerOption, FallbackDialer};
use super::transport::masque::MasqueConfig;
use super::transport::reality::{derive_auth_secret, RealityConfig};
use super::transport::utls::Fingerprint;
use super::transport::wss::WssConfig;
use super::transport::DialerKind;
use super::win_physical;

const HANDSHAKE_TIMEOUT: Duration = Duration::from_secs(10);
const STABLE_SESSION: Duration = Duration::from_secs(30);
const HELLO_INTERVAL: Duration = Duration::from_secs(30 * 60);
const LIMITED_HELLO_INTERVAL: Duration = Duration::from_secs(30);
const HELLO_TIMEOUT: Duration = Duration::from_secs(15);
const PROBE_TIMEOUT: Duration = Duration::from_secs(2);
const DEFAULT_TEST_URL: &str = "https://www.gstatic.com/generate_204";

pub fn build_fallback(
    servers: &[ClientServer],
    server_static_pub: &[u8; 32],
) -> Result<FallbackDialer, String> {
    let mut options = Vec::with_capacity(servers.len());
    for (i, s) in servers.iter().enumerate() {
        let t = s.transport_type();
        let kind = match t.as_str() {
            "quic" => DialerKind::Quic,
            "wss" => {
                let fp = Fingerprint::parse(&s.fingerprint, true)
                    .map_err(|e| format!("servers[{i}]: {e}"))?;
                DialerKind::Wss(WssConfig {
                    sni: s.sni.clone(),
                    path: s.path.clone(),
                    insecure: s.insecure_skip_verify(),
                    fingerprint: fp,
                })
            }
            "reality" => {
                let fp_raw = s.fingerprint.trim().to_ascii_lowercase();
                if fp_raw == "random" || fp_raw == "randomized" {
                    return Err(format!(
                        "servers[{i}]: reality: fingerprint {:?} is not supported",
                        s.fingerprint
                    ));
                }
                let fp = if fp_raw == "off" {
                    Fingerprint::Chrome
                } else {
                    Fingerprint::parse(&s.fingerprint, false)
                        .map_err(|e| format!("servers[{i}]: {e}"))?
                };
                let secret = derive_auth_secret(server_static_pub)
                    .map_err(|e| format!("servers[{i}]: {e}"))?;
                DialerKind::Reality(RealityConfig {
                    secret,
                    sni: s.sni.clone(),
                    fingerprint: fp,
                })
            }
            "masque" => DialerKind::Masque(MasqueConfig {
                proxy_addr: s.addr.clone(),
                path: s.path.clone(),
                sni: s.sni.clone(),
                insecure: s.insecure_skip_verify(),
            }),
            other => return Err(format!("servers[{i}]: unknown transport type {other:?}")),
        };
        options.push(DialerOption {
            label: t,
            addr: s.addr.clone(),
            dialer: kind,
        });
    }
    Ok(FallbackDialer::new(options))
}

struct NodePicker {
    pinned_id: String,
    nodes: Mutex<Vec<ClientNode>>,
    failed: Mutex<HashSet<String>>,
    load: Mutex<HashMap<String, i64>>,
    latency: Mutex<HashMap<String, Duration>>,
    probed: AtomicBool,
    current: Mutex<Option<String>>,
}

impl NodePicker {
    fn new(nodes: Vec<ClientNode>, pinned_id: String) -> Self {
        Self {
            pinned_id,
            nodes: Mutex::new(nodes),
            failed: Mutex::new(HashSet::new()),
            load: Mutex::new(HashMap::new()),
            latency: Mutex::new(HashMap::new()),
            probed: AtomicBool::new(false),
            current: Mutex::new(None),
        }
    }

    fn candidates(&self) -> Vec<ClientNode> {
        let nodes = self.nodes.lock().unwrap();
        if !self.pinned_id.is_empty() {
            let matched: Vec<_> = nodes
                .iter()
                .filter(|n| n.id == self.pinned_id)
                .cloned()
                .collect();
            if !matched.is_empty() {
                return matched;
            }
        }
        nodes.clone()
    }

    async fn next(&self, adapter: Option<&str>) -> Result<ClientNode, String> {
        let cands = self.candidates();
        if cands.is_empty() {
            return Err("no node to connect to".to_string());
        }
        {
            let cur = self.current.lock().unwrap();
            let failed = self.failed.lock().unwrap();
            if let Some(cur_id) = cur.as_deref() {
                if !failed.contains(cur_id) {
                    if let Some(n) = cands.iter().find(|n| n.id == cur_id) {
                        return Ok(n.clone());
                    }
                }
            }
        }

        let need_probe = cands.len() > 1 && !self.probed.load(Ordering::Relaxed);
        if need_probe {
            let mut lat = HashMap::new();
            let mut futs = tokio::task::JoinSet::new();
            for n in &cands {
                let node = n.clone();
                let adp = adapter.map(|s| s.to_string());
                futs.spawn(async move {
                    let d = probe_node(&node, adp.as_deref()).await;
                    (node.id, d)
                });
            }
            while let Some(res) = futs.join_next().await {
                if let Ok((id, Some(d))) = res {
                    lat.insert(id, d);
                }
            }
            *self.latency.lock().unwrap() = lat;
            self.probed.store(true, Ordering::Relaxed);
        }

        let mut failed = self.failed.lock().unwrap();
        let mut left: Vec<ClientNode> = cands
            .iter()
            .filter(|n| !failed.contains(&n.id))
            .cloned()
            .collect();
        if left.is_empty() {
            failed.clear();
            left = cands;
        }
        let lat = self.latency.lock().unwrap();
        let load = self.load.lock().unwrap();
        left.sort_by(|a, b| {
            match (lat.get(&a.id), lat.get(&b.id)) {
                (Some(la), Some(lb)) => la.cmp(lb).then_with(|| {
                    load.get(&a.id).copied().unwrap_or(0).cmp(&load.get(&b.id).copied().unwrap_or(0))
                }),
                (Some(_), None) => std::cmp::Ordering::Less,
                (None, Some(_)) => std::cmp::Ordering::Greater,
                (None, None) => std::cmp::Ordering::Equal,
            }
        });
        let best = left.into_iter().next().unwrap();
        *self.current.lock().unwrap() = Some(best.id.clone());
        Ok(best)
    }

    fn fail(&self, node_id: &str) {
        self.failed.lock().unwrap().insert(node_id.to_string());
    }

    fn forget_failures(&self) {
        self.failed.lock().unwrap().clear();
    }

    fn set_load(&self, load: HashMap<String, i64>) {
        *self.load.lock().unwrap() = load;
    }

    fn set_nodes(&self, nodes: Vec<ClientNode>) {
        *self.nodes.lock().unwrap() = nodes;
    }

    fn nodes_digest(&self) -> String {
        let nodes = self.nodes.lock().unwrap();
        nodes_digest(&nodes)
    }
}

async fn probe_node(node: &ClientNode, adapter: Option<&str>) -> Option<Duration> {
    let tcp_srv = node.servers.iter().find(|s| {
        let t = s.transport_type();
        t == "reality" || t == "wss"
    });
    if let Some(s) = tcp_srv {
        let start = Instant::now();
        if win_physical::connect_tcp(&s.addr, PROBE_TIMEOUT, adapter)
            .await
            .is_ok()
        {
            return Some(start.elapsed());
        }
        return None;
    }
    None
}

#[derive(Debug, Clone, Default)]
pub struct BridgeStatus {
    pub connected: bool,
    pub transport: String,
    pub remote: String,
    pub device_limit: bool,
    pub last_error: Option<String>,
}

pub enum BridgeEvent {
    Connected { transport: String, remote: String },
    HelloOk,
    DeviceLimit,
    Error(String),
}

pub struct RunConfig {
    pub cfg: ClientConfig,
    pub node_id: String,
    pub device_id: String,
    pub device_name: String,
    pub recv_budget: u32,
    pub windows_adapter: Option<String>,
}

pub async fn run_client(
    run_cfg: RunConfig,
    sess_tx: watch::Sender<Option<Arc<Session>>>,
    status: Arc<Mutex<BridgeStatus>>,
    event_tx: mpsc::UnboundedSender<BridgeEvent>,
    mut stop_rx: watch::Receiver<bool>,
) {
    let Ok((local_priv, local_pub)) = derive_keypair(&run_cfg.cfg.static_key_inline_b64) else {
        let msg = "invalid client static key".to_string();
        status.lock().unwrap().last_error = Some(msg.clone());
        let _ = event_tx.send(BridgeEvent::Error(msg));
        return;
    };
    let device = Device::from_platform(&run_cfg.device_id, &run_cfg.device_name, &local_pub);
    let shaper = MimicryShaper::from_name(&run_cfg.cfg.mimicry);
    let picker = Arc::new(NodePicker::new(run_cfg.cfg.node_list(), run_cfg.node_id.clone()));

    let mut dialers: HashMap<String, (ClientNode, [u8; 32], Arc<FallbackDialer>)> = HashMap::new();
    let mut backoff = Duration::from_secs(1);
    let max_backoff = Duration::from_secs(30);

    loop {
        if *stop_rx.borrow() {
            return;
        }

        let node = tokio::select! {
            _ = stop_rx.changed() => return,
            res = picker.next(run_cfg.windows_adapter.as_deref()) => match res {
                Ok(n) => n,
                Err(e) => {
                    status.lock().unwrap().last_error = Some(e.clone());
                    let _ = event_tx.send(BridgeEvent::Error(e));
                    tokio::time::sleep(backoff).await;
                    backoff = (backoff * 2).min(max_backoff);
                    continue;
                }
            }
        };

        let (server_pub, fb) = if let Some((cached_node, pub_k, fb)) = dialers.get(&node.id) {
            if cached_node == &node {
                (*pub_k, fb.clone())
            } else {
                match decode_key_32(&node.server_static_key_b64)
                    .and_then(|pk| build_fallback(&node.servers, &pk).map(|fb| (pk, Arc::new(fb))))
                {
                    Ok((pk, fb)) => {
                        dialers.insert(node.id.clone(), (node.clone(), pk, fb.clone()));
                        (pk, fb)
                    }
                    Err(e) => {
                        picker.fail(&node.id);
                        status.lock().unwrap().last_error = Some(e.clone());
                        let _ = event_tx.send(BridgeEvent::Error(e));
                        continue;
                    }
                }
            }
        } else {
            match decode_key_32(&node.server_static_key_b64)
                .and_then(|pk| build_fallback(&node.servers, &pk).map(|fb| (pk, Arc::new(fb))))
            {
                Ok((pk, fb)) => {
                    dialers.insert(node.id.clone(), (node.clone(), pk, fb.clone()));
                    (pk, fb)
                }
                Err(e) => {
                    picker.fail(&node.id);
                    status.lock().unwrap().last_error = Some(e.clone());
                    let _ = event_tx.send(BridgeEvent::Error(e));
                    continue;
                }
            }
        };

        let dial_res = tokio::select! {
            _ = stop_rx.changed() => return,
            r = fb.dial(run_cfg.windows_adapter.as_deref()) => r,
        };
        let (mut conn, backend): (_, Backend) = match dial_res {
            Ok(v) => v,
            Err(e) => {
                picker.fail(&node.id);
                status.lock().unwrap().last_error = Some(e.clone());
                let _ = event_tx.send(BridgeEvent::Error(e));
                tokio::select! {
                    _ = stop_rx.changed() => return,
                    _ = tokio::time::sleep(backoff) => {}
                }
                backoff = (backoff * 2).min(max_backoff);
                continue;
            }
        };

        let remote_addr = conn.remote.clone();
        let hs_res = tokio::select! {
            _ = stop_rx.changed() => return,
            r = tokio::time::timeout(
                HANDSHAKE_TIMEOUT,
                handshake_initiator(&mut conn, local_priv, server_pub, device.as_ref()),
            ) => r,
        };
        let est = match hs_res {
            Ok(Ok(e)) => e,
            Ok(Err(e)) => {
                fb.hold_back(&backend);
                picker.fail(&node.id);
                status.lock().unwrap().last_error = Some(e.clone());
                let _ = event_tx.send(BridgeEvent::Error(e));
                tokio::select! {
                    _ = stop_rx.changed() => return,
                    _ = tokio::time::sleep(backoff) => {}
                }
                backoff = (backoff * 2).min(max_backoff);
                continue;
            }
            Err(_) => {
                fb.hold_back(&backend);
                picker.fail(&node.id);
                let msg = "session handshake timed out".to_string();
                status.lock().unwrap().last_error = Some(msg.clone());
                let _ = event_tx.send(BridgeEvent::Error(msg));
                tokio::select! {
                    _ = stop_rx.changed() => return,
                    _ = tokio::time::sleep(backoff) => {}
                }
                backoff = (backoff * 2).min(max_backoff);
                continue;
            }
        };

        let sess = Session::start(
            conn,
            est,
            shaper.clone(),
            run_cfg.recv_budget,
            Some(DEFAULT_KEEP_ALIVE),
        );
        let up_at = Instant::now();
        let _ = sess_tx.send(Some(sess.clone()));
        {
            let mut st = status.lock().unwrap();
            st.connected = true;
            st.transport = backend.label.clone();
            st.remote = remote_addr.clone();
        }
        let _ = event_tx.send(BridgeEvent::Connected {
            transport: backend.label.clone(),
            remote: remote_addr,
        });

        let limited = Arc::new(AtomicBool::new(false));
        let sess_h = sess.clone();
        let picker_h = picker.clone();
        let status_h = status.clone();
        let event_h = event_tx.clone();
        let limited_h = limited.clone();
        let hello_task = tokio::spawn(async move {
            let mut first_hello = true;
            loop {
                let sent = picker_h.nodes_digest();
                if let Ok(Ok(h)) = tokio::time::timeout(HELLO_TIMEOUT, sess_h.control_hello(&sent)).await {
                    if h.state == "limited" {
                        if !limited_h.swap(true, Ordering::Relaxed) {
                            let mut st = status_h.lock().unwrap();
                            st.device_limit = true;
                            st.last_error = Some("Достигнут лимит устройств Veil".to_string());
                            let _ = event_h.send(BridgeEvent::DeviceLimit);
                        }
                    } else if first_hello {
                        let _ = event_h.send(BridgeEvent::HelloOk);
                    }
                    first_hello = false;
                    if h.nodes_digest != sent && !h.nodes.is_empty() {
                        picker_h.set_nodes(h.nodes);
                    }
                    picker_h.set_load(h.load);
                }
                let wait = if limited_h.load(Ordering::Relaxed) {
                    LIMITED_HELLO_INTERVAL
                } else {
                    HELLO_INTERVAL
                };
                tokio::time::sleep(wait).await;
            }
        });

        tokio::select! {
            _ = stop_rx.changed() => {
                hello_task.abort();
                let _ = sess_tx.send(None);
                sess.shutdown(None);
                return;
            }
            _ = sess.wait_done() => {}
        }

        hello_task.abort();
        let _ = sess_tx.send(None);
        status.lock().unwrap().connected = false;
        let lived = up_at.elapsed();

        if let Some(cause) = sess.close_cause() {
            status.lock().unwrap().last_error = Some(cause.clone());
            let _ = event_tx.send(BridgeEvent::Error(cause.clone()));
            if cause.contains("stalled") || cause.contains("keep-alive timeout") {
                fb.hold_back(&backend);
            }
        }

        if lived >= STABLE_SESSION {
            backoff = Duration::from_secs(1);
            picker.forget_failures();
        } else {
            picker.fail(&node.id);
            backoff = (backoff * 2).min(max_backoff);
        }

        tokio::select! {
            _ = stop_rx.changed() => return,
            _ = tokio::time::sleep(backoff) => {}
        }
    }
}

pub async fn measure_delay(
    link: &str,
    node_id: &str,
    device_id: &str,
    device_name: &str,
    test_url: &str,
    windows_adapter: Option<&str>,
) -> Result<i64, String> {
    let url_str = if test_url.trim().is_empty() {
        DEFAULT_TEST_URL
    } else {
        test_url.trim()
    };
    let parsed_url = Url::parse(url_str).map_err(|e| format!("invalid url: {e}"))?;
    let is_https = parsed_url.scheme().eq_ignore_ascii_case("https");
    let host = parsed_url
        .host_str()
        .ok_or_else(|| "url has no host".to_string())?
        .to_string();
    let port = parsed_url
        .port_or_known_default()
        .ok_or_else(|| "url has no port".to_string())?;
    let path_q = match parsed_url.query() {
        Some(q) => format!("{}?{q}", parsed_url.path()),
        None => parsed_url.path().to_string(),
    };
    let host_header = match parsed_url.port() {
        Some(p) => format!("{host}:{p}"),
        None => host.clone(),
    };

    let cfg = decode_sharelink(link)?;
    let (local_priv, local_pub) = derive_keypair(&cfg.static_key_inline_b64)?;
    let picker = NodePicker::new(cfg.node_list(), node_id.to_string());
    let node = tokio::time::timeout(Duration::from_secs(4), picker.next(windows_adapter))
        .await
        .map_err(|_| "node pick timed out".to_string())??;
    let server_pub = decode_key_32(&node.server_static_key_b64)?;
    let fb = build_fallback(&node.servers, &server_pub)?;

    let (mut conn, _) = tokio::time::timeout(Duration::from_secs(5), fb.dial(windows_adapter))
        .await
        .map_err(|_| "dial timed out".to_string())??;

    let device = Device::from_platform(device_id, device_name, &local_pub);
    let est = tokio::time::timeout(
        Duration::from_secs(5),
        handshake_initiator(&mut conn, local_priv, server_pub, device.as_ref()),
    )
    .await
    .map_err(|_| "handshake timed out".to_string())??;

    let sess = Session::start(conn, est, None, 0, None);
    let target = if let Ok(ip) = host.parse::<std::net::IpAddr>() {
        TargetAddr::Ip(ip, port)
    } else {
        TargetAddr::Domain(host.clone(), port)
    };

    let mut best_ms: Option<i64> = None;
    let mut last_err: Option<String> = None;

    for pass in 0..2 {
        let begin = Instant::now();
        let res = tokio::time::timeout(
            Duration::from_secs(5),
            single_http_get(&sess, &target, is_https, &host, &host_header, &path_q),
        )
        .await;
        match res {
            Ok(Ok(status_code)) if status_code == 200 || status_code == 204 => {
                let d = (begin.elapsed().as_millis() as i64).max(1);
                best_ms = Some(best_ms.map_or(d, |b| b.min(d)));
            }
            Ok(Ok(code)) => {
                last_err = Some(format!("HTTP {code}"));
            }
            Ok(Err(e)) => {
                last_err = Some(e);
                if pass == 0 {
                    break;
                }
            }
            Err(_) => {
                last_err = Some("http probe timed out".to_string());
                if pass == 0 {
                    break;
                }
            }
        }
    }

    sess.shutdown(None);
    best_ms.ok_or_else(|| last_err.unwrap_or_else(|| "delay failed".to_string()))
}

async fn single_http_get(
    sess: &Arc<Session>,
    target: &TargetAddr,
    is_https: bool,
    host: &str,
    host_header: &str,
    path_q: &str,
) -> Result<u16, String> {
    let stream = sess.open_stream(target.clone(), StreamType::Reliable).await?;
    if is_https {
        let mut roots = rustls::RootCertStore::empty();
        roots.add_parsable_certificates(webpki_root_certs::TLS_SERVER_ROOT_CERTS.iter().cloned());
        #[allow(deprecated)]
        let provider = Arc::new(rustls::crypto::ring::default_provider());
        let tls_cfg = rustls::ClientConfig::builder_with_provider(provider)
            .with_safe_default_protocol_versions()
            .map_err(|e| e.to_string())?
            .with_root_certificates(roots)
            .with_no_client_auth();
        let connector = tokio_rustls::TlsConnector::from(Arc::new(tls_cfg));
        let sni = ServerName::try_from(host.to_string()).map_err(|_| "invalid host".to_string())?;
        let mut tls = connector
            .connect(sni, stream)
            .await
            .map_err(|e| format!("tls: {e}"))?;
        http_get_over(&mut tls, host_header, path_q).await
    } else {
        let mut plain = stream;
        http_get_over(&mut plain, host_header, path_q).await
    }
}

async fn http_get_over<S: AsyncRead + AsyncWrite + Unpin>(
    io: &mut S,
    host_header: &str,
    path_q: &str,
) -> Result<u16, String> {
    let req = format!(
        "GET {path_q} HTTP/1.1\r\nHost: {host_header}\r\nUser-Agent: rvcnet\r\nConnection: close\r\n\r\n"
    );
    io.write_all(req.as_bytes())
        .await
        .map_err(|e| e.to_string())?;
    io.flush().await.map_err(|e| e.to_string())?;

    let mut reader = BufReader::new(io);
    let mut status_line = String::new();
    reader
        .read_line(&mut status_line)
        .await
        .map_err(|e| e.to_string())?;
    let code = status_line
        .split_whitespace()
        .nth(1)
        .and_then(|s| s.parse::<u16>().ok())
        .ok_or_else(|| format!("bad status line: {status_line:?}"))?;
    let mut drain = [0u8; 1024];
    while let Ok(n) = reader.read(&mut drain).await {
        if n == 0 {
            break;
        }
    }
    Ok(code)
}
