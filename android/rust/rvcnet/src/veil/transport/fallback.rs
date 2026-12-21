//! Staggered Happy Eyeballs FallbackDialer (AttemptDelay = 250ms).

use std::collections::HashSet;
use std::sync::Mutex;
use std::time::Duration;

use tokio::task::JoinSet;

use super::{DialerKind, TransportConn};

const ATTEMPT_DELAY: Duration = Duration::from_millis(250);

#[derive(Clone)]
pub struct DialerOption {
    pub label: String,
    pub addr: String,
    pub dialer: DialerKind,
}

#[derive(Debug, Clone)]
pub struct Backend {
    pub label: String,
    pub addr: String,
    pub index: usize,
}

pub struct FallbackDialer {
    options: Vec<DialerOption>,
    held: Mutex<HashSet<usize>>,
}

impl FallbackDialer {
    pub fn new(options: Vec<DialerOption>) -> Self {
        Self {
            options,
            held: Mutex::new(HashSet::new()),
        }
    }

    pub fn hold_back(&self, b: &Backend) {
        self.held.lock().unwrap().insert(b.index);
    }

    #[allow(dead_code)]
    pub fn release(&self) {
        self.held.lock().unwrap().clear();
    }

    fn order(&self) -> (Vec<usize>, usize) {
        let mut held = self.held.lock().unwrap();
        if held.len() >= self.options.len() {
            held.clear();
        }
        let mut order = Vec::with_capacity(self.options.len());
        let mut later = Vec::new();
        for i in 0..self.options.len() {
            if held.contains(&i) {
                later.push(i);
            } else {
                order.push(i);
            }
        }
        let ready = order.len();
        order.extend(later);
        (order, ready)
    }

    pub async fn dial(
        &self,
        adapter: Option<&str>,
    ) -> Result<(TransportConn, Backend), String> {
        if self.options.is_empty() {
            return Err("transport: no backends configured".to_string());
        }
        let (order, ready) = self.order();
        let adapter_owned = adapter.map(|s| s.to_string());

        let mut set: JoinSet<(Backend, Result<TransportConn, String>)> = JoinSet::new();
        let mut started = 0usize;
        let mut last_err: Option<String>;

        let spawn_next = |idx: usize,
                          set: &mut JoinSet<(Backend, Result<TransportConn, String>)>| {
            let opt_idx = order[idx];
            let opt = self.options[opt_idx].clone();
            let adp = adapter_owned.clone();
            let b = Backend {
                label: opt.label,
                addr: opt.addr.clone(),
                index: opt_idx,
            };
            set.spawn(async move {
                let res = opt.dialer.dial(&opt.addr, adp.as_deref()).await;
                (b, res)
            });
        };

        spawn_next(started, &mut set);
        started += 1;

        let stagger = tokio::time::sleep(ATTEMPT_DELAY);
        tokio::pin!(stagger);

        loop {
            let may_start = started < order.len() && (started != ready || set.is_empty());
            tokio::select! {
                _ = &mut stagger, if may_start => {
                    spawn_next(started, &mut set);
                    started += 1;
                    stagger.as_mut().reset(tokio::time::Instant::now() + ATTEMPT_DELAY);
                }
                res = set.join_next(), if !set.is_empty() => {
                    match res {
                        Some(Ok((backend, Ok(conn)))) => {
                            set.abort_all();
                            return Ok((conn, backend));
                        }
                        Some(Ok((_backend, Err(e)))) => {
                            last_err = Some(e);
                            if started < order.len() && (started != ready || set.is_empty()) {
                                spawn_next(started, &mut set);
                                started += 1;
                                stagger.as_mut().reset(tokio::time::Instant::now() + ATTEMPT_DELAY);
                            } else if set.is_empty() {
                                return Err(format!(
                                    "all transports failed: {}",
                                    last_err.unwrap_or_else(|| "unknown error".to_string())
                                ));
                            }
                        }
                        Some(Err(join_err)) => {
                            last_err = Some(join_err.to_string());
                            if set.is_empty() && started >= order.len() {
                                return Err(format!(
                                    "all transports failed: {}",
                                    last_err.unwrap_or_else(|| "unknown error".to_string())
                                ));
                            }
                        }
                        None => {}
                    }
                }
            }
        }
    }
}
