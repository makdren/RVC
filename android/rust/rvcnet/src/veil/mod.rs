//! Embedded Veil (`VWP/1`) client module for RVC (Android + Windows).

pub mod config;
pub mod crypto;
pub mod frame;
pub mod mimicry;
pub mod session;
pub mod socks5;
pub mod transport;
pub mod win_physical;
pub mod client;
#[cfg(test)]
mod tests;

use std::collections::HashMap;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::Duration;

use serde::{Deserialize, Serialize};
use tokio::net::TcpListener;
use tokio::sync::{mpsc, watch};

use client::{run_client, BridgeEvent, BridgeStatus, RunConfig};
use config::decode_sharelink;
use session::Session;

const CONNECT_TIMEOUT: Duration = Duration::from_secs(15);

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VeilStartRequest {
    pub link: String,
    #[serde(default)]
    pub node: String,
    #[serde(default)]
    pub device_id: String,
    #[serde(default)]
    pub device_name: String,
    #[serde(default)]
    pub user: String,
    #[serde(default)]
    pub pass: String,
    #[serde(default)]
    pub mobile_limits: bool,
    #[serde(default)]
    pub windows_adapter: String,
}

#[derive(Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VeilStartReply {
    pub ok: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub handle: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub port: Option<u16>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub transport: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub remote: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<String>,
    #[serde(default)]
    pub device_limit: bool,
}

#[derive(Debug, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VeilStatusReply {
    pub ok: bool,
    pub running: bool,
    pub connected: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub transport: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub remote: Option<String>,
    pub device_limit: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub error: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VeilDelayRequest {
    pub link: String,
    #[serde(default)]
    pub node: String,
    #[serde(default)]
    pub device_id: String,
    #[serde(default)]
    pub device_name: String,
    #[serde(default)]
    pub url: String,
    #[serde(default)]
    pub windows_adapter: String,
}

struct BridgeHandle {
    stop_tx: watch::Sender<bool>,
    status: Arc<Mutex<BridgeStatus>>,
    tasks: Mutex<Vec<tokio::task::JoinHandle<()>>>,
}

impl BridgeHandle {
    fn stop(&self) {
        let _ = self.stop_tx.send(true);
        for h in self.tasks.lock().unwrap().drain(..) {
            h.abort();
        }
    }
}

fn registry() -> &'static Mutex<HashMap<i64, Arc<BridgeHandle>>> {
    static REG: OnceLock<Mutex<HashMap<i64, Arc<BridgeHandle>>>> = OnceLock::new();
    REG.get_or_init(|| Mutex::new(HashMap::new()))
}

static NEXT_HANDLE: AtomicI64 = AtomicI64::new(1);

pub fn version() -> String {
    "Veil 0.7.0-rust".to_string()
}

pub fn start_json(request: &str) -> String {
    let req: VeilStartRequest = match serde_json::from_str(request) {
        Ok(r) => r,
        Err(e) => {
            return serde_json::to_string(&VeilStartReply {
                ok: false,
                handle: None,
                port: None,
                transport: None,
                remote: None,
                error: Some(format!("veil request: {e}")),
                device_limit: false,
            })
            .unwrap();
        }
    };

    let reply = crate::runtime().block_on(start_async(req));
    serde_json::to_string(&reply).unwrap_or_else(|e| crate::error_json(e))
}

async fn start_async(req: VeilStartRequest) -> VeilStartReply {
    let cfg = match decode_sharelink(&req.link) {
        Ok(c) => c,
        Err(e) => {
            return VeilStartReply {
                ok: false,
                handle: None,
                port: None,
                transport: None,
                remote: None,
                error: Some(format!("veil config: {e}")),
                device_limit: false,
            };
        }
    };

    let listener = match TcpListener::bind("127.0.0.1:0").await {
        Ok(l) => l,
        Err(e) => {
            return VeilStartReply {
                ok: false,
                handle: None,
                port: None,
                transport: None,
                remote: None,
                error: Some(format!("veil socks5 listen: {e}")),
                device_limit: false,
            };
        }
    };
    let port = listener.local_addr().map(|a| a.port()).unwrap_or(0);

    let (stop_tx, stop_rx) = watch::channel(false);
    let (sess_tx, sess_rx) = watch::channel::<Option<Arc<Session>>>(None);
    let status = Arc::new(Mutex::new(BridgeStatus::default()));
    let (event_tx, mut event_rx) = mpsc::unbounded_channel();

    let socks_task = tokio::spawn(socks5::serve(
        listener,
        sess_rx,
        req.user,
        req.pass,
        stop_rx.clone(),
    ));

    let has_device_id = !req.device_id.is_empty();
    let run_cfg = RunConfig {
        cfg,
        node_id: req.node,
        device_id: req.device_id,
        device_name: req.device_name,
        recv_budget: if req.mobile_limits { 4 << 20 } else { 0 },
        windows_adapter: (!req.windows_adapter.trim().is_empty()).then_some(req.windows_adapter),
    };

    let client_task = tokio::spawn(run_client(
        run_cfg,
        sess_tx,
        status.clone(),
        event_tx,
        stop_rx,
    ));

    let handle_id = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
    let bridge = Arc::new(BridgeHandle {
        stop_tx,
        status: status.clone(),
        tasks: Mutex::new(vec![socks_task, client_task]),
    });

    let wait_res = tokio::time::timeout(CONNECT_TIMEOUT, async {
        while let Some(ev) = event_rx.recv().await {
            match ev {
                BridgeEvent::Connected { transport, remote } => {
                    if has_device_id {
                        let grace = tokio::time::sleep(Duration::from_millis(150));
                        tokio::pin!(grace);
                        loop {
                            tokio::select! {
                                _ = &mut grace => return Ok((transport, remote)),
                                next = event_rx.recv() => match next {
                                    Some(BridgeEvent::DeviceLimit) => {
                                        return Err((true, "Достигнут лимит устройств Veil".to_string()));
                                    }
                                    Some(BridgeEvent::HelloOk) => return Ok((transport, remote)),
                                    Some(_) => {}
                                    None => return Ok((transport, remote)),
                                }
                            }
                        }
                    }
                    return Ok((transport, remote));
                }
                BridgeEvent::DeviceLimit => {
                    return Err((true, "Достигнут лимит устройств Veil".to_string()));
                }
                BridgeEvent::HelloOk | BridgeEvent::Error(_) => {}
            }
        }
        let err = status
            .lock()
            .unwrap()
            .last_error
            .clone()
            .unwrap_or_else(|| "не удалось подключиться к Veil".to_string());
        Err((false, err))
    })
    .await;

    match wait_res {
        Ok(Ok((transport, remote))) => {
            registry().lock().unwrap().insert(handle_id, bridge);
            VeilStartReply {
                ok: true,
                handle: Some(handle_id),
                port: Some(port),
                transport: Some(transport),
                remote: Some(remote),
                error: None,
                device_limit: false,
            }
        }
        Ok(Err((device_limit, err))) => {
            bridge.stop();
            VeilStartReply {
                ok: false,
                handle: None,
                port: None,
                transport: None,
                remote: None,
                error: Some(err),
                device_limit,
            }
        }
        Err(_) => {
            let st = status.lock().unwrap().clone();
            let err = st
                .last_error
                .unwrap_or_else(|| "таймаут подключения Veil".to_string());
            bridge.stop();
            VeilStartReply {
                ok: false,
                handle: None,
                port: None,
                transport: None,
                remote: None,
                error: Some(err),
                device_limit: st.device_limit,
            }
        }
    }
}

pub fn stop(handle: i64) -> bool {
    let b = registry().lock().unwrap().remove(&handle);
    if let Some(bridge) = b {
        bridge.stop();
        true
    } else {
        false
    }
}

pub fn stop_all() {
    let all: Vec<_> = {
        let mut map = registry().lock().unwrap();
        map.drain().map(|(_, v)| v).collect()
    };
    for bridge in all {
        bridge.stop();
    }
}

pub fn status_json(handle: i64) -> String {
    let b = registry().lock().unwrap().get(&handle).cloned();
    let reply = match b {
        Some(bridge) => {
            let st = bridge.status.lock().unwrap().clone();
            VeilStatusReply {
                ok: true,
                running: true,
                connected: st.connected,
                transport: (!st.transport.is_empty()).then_some(st.transport),
                remote: (!st.remote.is_empty()).then_some(st.remote),
                device_limit: st.device_limit,
                error: st.last_error,
            }
        }
        None => VeilStatusReply {
            ok: false,
            running: false,
            connected: false,
            transport: None,
            remote: None,
            device_limit: false,
            error: Some("session not found".to_string()),
        },
    };
    serde_json::to_string(&reply).unwrap_or_else(|e| crate::error_json(e))
}

pub fn delay_json(request: &str) -> i64 {
    let Ok(req) = serde_json::from_str::<VeilDelayRequest>(request) else {
        return -1;
    };
    let adp = (!req.windows_adapter.trim().is_empty()).then_some(req.windows_adapter.as_str());
    crate::runtime()
        .block_on(client::measure_delay(
            &req.link,
            &req.node,
            &req.device_id,
            &req.device_name,
            &req.url,
            adp,
        ))
        .unwrap_or(-1)
}
