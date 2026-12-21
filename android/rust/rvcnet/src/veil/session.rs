//! VWP/1 multiplexed encrypted session, stream flow control, keep-alive, and stall detection.

use std::future::Future;
use std::collections::{HashMap, VecDeque};
use std::io;
use std::pin::Pin;
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicU32, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::task::{Context, Poll, Waker};
use std::time::{Duration, Instant};

use bytes::Bytes;
use serde::{Deserialize, Deserializer};

fn null_default<'de, D, T>(deserializer: D) -> Result<T, D::Error>
where
    T: Default + Deserialize<'de>,
    D: Deserializer<'de>,
{
    Ok(Option::<T>::deserialize(deserializer)?.unwrap_or_default())
}
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt, ReadBuf};
use tokio::sync::{mpsc, watch};

use super::config::ClientNode;
use super::crypto::{AeadState, Established, TransportCipher};
use super::frame::{
    self, parse_frame, put_header, StreamType, TargetAddr, FLAG_END_STREAM, FLAG_STOP_SENDING,
    HEADER_SIZE, MAX_PADDING, TYPE_CONTROL, TYPE_PADDING_ONLY, TYPE_PING, TYPE_PONG,
    TYPE_STREAM_CLOSE, TYPE_STREAM_DATA, TYPE_STREAM_OPEN, TYPE_WINDOW_UPDATE,
};
use super::mimicry::MimicryShaper;
use super::transport::TransportConn;

pub const DEFAULT_STREAM_RECV_BUFFER: u32 = 1 << 18; // 256 KiB
pub const MAX_STREAM_RECV_BUFFER: u32 = 16 << 20; // 16 MiB
const MIN_SHRUNK_WINDOW: u32 = DEFAULT_STREAM_RECV_BUFFER / 4;
const STREAM_DATA_CHUNK: usize = 14 * 1024;
const MAX_WRITE_BATCH: usize = 64 * 1024;
const MIN_USEFUL_CREDIT: i64 = 2048;
const MAX_CIPHERTEXT_SIZE: usize = 32 * 1024;
const EARLY_PAD_FRAMES: usize = 6;
const EARLY_PAD_MAX: usize = 1024;

pub const DEFAULT_KEEP_ALIVE: Duration = Duration::from_secs(20);
const KEEP_ALIVE_MISSES: u32 = 3;
const DEFAULT_STALL_FLOOR: Duration = Duration::from_secs(4);

#[derive(Debug, Clone, Deserialize)]
pub struct ControlHello {
    pub state: String,
    #[serde(default, deserialize_with = "null_default")]
    pub nodes: Vec<ClientNode>,
    #[serde(default, deserialize_with = "null_default")]
    pub nodes_digest: String,
    #[serde(default, deserialize_with = "null_default")]
    pub load: HashMap<String, i64>,
}

struct OutFrame {
    frame_type: u8,
    flags: u8,
    stream_id: u32,
    payload: Vec<u8>,
    padding: usize,
}

struct StreamRx {
    chunks: VecDeque<Bytes>,
    queued_bytes: usize,
    fin: bool,
    dropped: bool,
    err: Option<String>,
    window: u32,
    base_window: u32,
    consumed: u32,
    growth: u32,
    grown: u32,
    shrink: u32,
    gone: bool,
    epoch_start: Option<Instant>,
    epoch_bytes: u32,
    epoch_low: u32,
    waker: Option<Waker>,
}

struct StreamTx {
    credit: i64,
    initial_window: u32,
    waker: Option<Waker>,
}

struct StreamInner {
    id: u32,
    rx: Mutex<StreamRx>,
    tx: Mutex<StreamTx>,
    tx_closed: AtomicBool,
    sess: Arc<Session>,
}

pub struct VeilStream {
    inner: Arc<StreamInner>,
    early_frames: usize,
    pending_write: Option<(usize, Pin<Box<dyn Future<Output = Result<(), String>> + Send>>)>,
}

pub struct Session {
    cipher: TransportCipher,
    shaper: Option<MimicryShaper>,
    max_window: u32,
    recv_budget: i64,
    rx_grown: AtomicI64,
    next_outbound: AtomicU32,
    streams: Mutex<HashMap<u32, Arc<StreamInner>>>,
    data_tx: mpsc::Sender<OutFrame>,
    ctrl_tx: mpsc::UnboundedSender<OutFrame>,
    closed: AtomicBool,
    close_cause: Mutex<Option<String>>,
    done_tx: watch::Sender<bool>,
    done_rx: watch::Receiver<bool>,
    start: Instant,
    srtt_ns: AtomicU64,
    last_recv_ns: AtomicU64,
    last_queued_ns: Arc<AtomicU64>,
    bytes_in: AtomicU64,
    bg_tasks: Mutex<Vec<tokio::task::JoinHandle<()>>>,
}

impl Session {
    pub fn start(
        conn: TransportConn,
        est: Established,
        shaper: Option<MimicryShaper>,
        recv_budget: u32,
        keep_alive: Option<Duration>,
    ) -> Arc<Self> {
        let max_win = if recv_budget > 0 {
            (recv_budget / 2).max(DEFAULT_STREAM_RECV_BUFFER)
        } else {
            MAX_STREAM_RECV_BUFFER
        };
        let (data_tx, data_rx) = mpsc::channel::<OutFrame>(64);
        let (ctrl_tx, ctrl_rx) = mpsc::unbounded_channel::<OutFrame>();
        let (done_tx, done_rx) = watch::channel(false);
        let last_queued_ns = Arc::new(AtomicU64::new(0));
        let start = Instant::now();

        let sess = Arc::new(Self {
            cipher: est.cipher,
            shaper,
            max_window: max_win,
            recv_budget: recv_budget as i64,
            rx_grown: AtomicI64::new(0),
            next_outbound: AtomicU32::new(1), // client stream IDs are odd
            streams: Mutex::new(HashMap::new()),
            data_tx,
            ctrl_tx,
            closed: AtomicBool::new(false),
            close_cause: Mutex::new(None),
            done_tx,
            done_rx,
            start,
            srtt_ns: AtomicU64::new(0),
            last_recv_ns: AtomicU64::new(0),
            last_queued_ns: last_queued_ns.clone(),
            bytes_in: AtomicU64::new(0),
            bg_tasks: Mutex::new(Vec::new()),
        });

        let (rd, wr) = tokio::io::split(conn);
        let send_aead = AeadState::new(est.send_key, est.cipher);
        let recv_aead = AeadState::new(est.recv_key, est.cipher);

        let sess_w = sess.clone();
        let w_handle = tokio::spawn(async move {
            writer_loop(wr, send_aead, data_rx, ctrl_rx, sess_w).await;
        });

        let sess_r = sess.clone();
        let r_handle = tokio::spawn(async move {
            reader_loop(rd, recv_aead, sess_r).await;
        });

        let mut tasks = vec![w_handle, r_handle];
        if let Some(ka) = keep_alive {
            let sess_k = sess.clone();
            tasks.push(tokio::spawn(async move {
                keep_alive_loop(sess_k, ka).await;
            }));
        }
        *sess.bg_tasks.lock().unwrap() = tasks;
        sess
    }

    pub fn cipher(&self) -> TransportCipher {
        self.cipher
    }

    pub fn is_closed(&self) -> bool {
        self.closed.load(Ordering::Acquire)
    }

    pub fn close_cause(&self) -> Option<String> {
        self.close_cause.lock().unwrap().clone()
    }

    pub fn bytes_received(&self) -> u64 {
        self.bytes_in.load(Ordering::Relaxed)
    }

    pub fn subscribe_done(&self) -> watch::Receiver<bool> {
        self.done_rx.clone()
    }

    pub async fn wait_done(&self) {
        let mut rx = self.done_rx.clone();
        while !*rx.borrow() {
            if rx.changed().await.is_err() {
                break;
            }
        }
    }

    pub fn shutdown(&self, cause: Option<String>) {
        if self.closed.swap(true, Ordering::AcqRel) {
            return;
        }
        *self.close_cause.lock().unwrap() = cause.clone();
        let _ = self.done_tx.send(true);

        let live: Vec<Arc<StreamInner>> = {
            let mut map = self.streams.lock().unwrap();
            let v: Vec<_> = map.values().cloned().collect();
            map.clear();
            v
        };
        let err_msg = cause.unwrap_or_else(|| "session closed".to_string());
        for st in live {
            st.abort(&err_msg);
        }
        for h in self.bg_tasks.lock().unwrap().drain(..) {
            h.abort();
        }
    }

    pub async fn open_stream(
        self: &Arc<Self>,
        target: TargetAddr,
        stream_type: StreamType,
    ) -> Result<VeilStream, String> {
        if self.is_closed() {
            return Err("session closed".to_string());
        }
        let id = self.next_outbound.fetch_add(2, Ordering::Relaxed);
        let initial_window = DEFAULT_STREAM_RECV_BUFFER.min(self.max_window.max(DEFAULT_STREAM_RECV_BUFFER));
        let payload = frame::encode_stream_open(stream_type, initial_window, &target)?;

        let inner = Arc::new(StreamInner {
            id,
            rx: Mutex::new(StreamRx {
                chunks: VecDeque::new(),
                queued_bytes: 0,
                fin: false,
                dropped: false,
                err: None,
                window: initial_window,
                base_window: initial_window,
                consumed: 0,
                growth: 0,
                grown: 0,
                shrink: 0,
                gone: false,
                epoch_start: None,
                epoch_bytes: 0,
                epoch_low: u32::MAX,
                waker: None,
            }),
            tx: Mutex::new(StreamTx {
                credit: initial_window as i64,
                initial_window,
                waker: None,
            }),
            tx_closed: AtomicBool::new(false),
            sess: self.clone(),
        });

        self.streams.lock().unwrap().insert(id, inner.clone());

        if self
            .ctrl_tx
            .send(OutFrame {
                frame_type: TYPE_STREAM_OPEN,
                flags: 0,
                stream_id: id,
                payload,
                padding: 0,
            })
            .is_err()
        {
            self.remove_stream(id);
            return Err("session closed".to_string());
        }

        Ok(VeilStream {
            inner,
            early_frames: 0,
            pending_write: None,
        })
    }

    pub async fn control_hello(self: &Arc<Self>, nodes_digest: &str) -> Result<ControlHello, String> {
        let mut st = self
            .open_stream(TargetAddr::control_target(), StreamType::Control)
            .await?;
        let req = serde_json::json!({
            "op": "hello",
            "nodes_digest": nodes_digest,
        });
        let mut line = serde_json::to_vec(&req).map_err(|e| e.to_string())?;
        line.push(b'\n');
        st.write_all(&line).await.map_err(|e| e.to_string())?;
        st.flush().await.map_err(|e| e.to_string())?;

        let mut resp = Vec::with_capacity(512);
        let mut buf = [0u8; 2048];
        loop {
            let n = st.read(&mut buf).await.map_err(|e| e.to_string())?;
            if n == 0 {
                break;
            }
            resp.extend_from_slice(&buf[..n]);
            if resp.contains(&b'\n') || resp.len() > 256 * 1024 {
                break;
            }
        }
        if resp.is_empty() {
            return Err("control: no answer".to_string());
        }
        let line_slice = resp.split(|&b| b == b'\n').next().unwrap_or(&resp);
        if let Ok(val) = serde_json::from_slice::<serde_json::Value>(line_slice) {
            if let Some(err) = val.get("error").and_then(|e| e.as_str()) {
                return Err(err.to_string());
            }
        }
        serde_json::from_slice::<ControlHello>(line_slice).map_err(|e| format!("control json: {e}"))
    }

    fn remove_stream(&self, id: u32) {
        let st = self.streams.lock().unwrap().remove(&id);
        if let Some(s) = st {
            s.release_growth();
        }
    }

    fn reserve_growth(&self, want: u32) -> u32 {
        if self.recv_budget <= 0 {
            return want;
        }
        loop {
            let held = self.rx_grown.load(Ordering::Relaxed);
            let avail = (self.recv_budget - held).max(0);
            let take = (want as i64).min(avail);
            if take <= 0 {
                return 0;
            }
            if self
                .rx_grown
                .compare_exchange(held, held + take, Ordering::Relaxed, Ordering::Relaxed)
                .is_ok()
            {
                return take as u32;
            }
        }
    }

    fn send_ping(&self) {
        let nanos = self.start.elapsed().as_nanos() as u64;
        let _ = self.ctrl_tx.send(OutFrame {
            frame_type: TYPE_PING,
            flags: 0,
            stream_id: 0,
            payload: nanos.to_be_bytes().to_vec(),
            padding: 0,
        });
    }

    fn handle_pong(&self, payload: &[u8]) {
        if payload.len() != 8 {
            return;
        }
        let sent = u64::from_be_bytes(payload.try_into().unwrap());
        let now = self.start.elapsed().as_nanos() as u64;
        let sample = now.saturating_sub(sent);
        if sample > 60_000_000_000 {
            return;
        }
        let sample = sample.max(1);
        let old = self.srtt_ns.load(Ordering::Relaxed);
        if old == 0 {
            self.srtt_ns.store(sample, Ordering::Relaxed);
        } else {
            self.srtt_ns
                .store(old - old / 8 + sample / 8, Ordering::Relaxed);
        }
    }
}

impl StreamInner {
    fn deliver(&self, payload: &[u8], fin: bool) {
        let mut rx = self.rx.lock().unwrap();
        if rx.err.is_some() || rx.dropped || (rx.fin && !payload.is_empty()) {
            return;
        }
        let mut overrun = false;
        if !payload.is_empty() {
            if (rx.queued_bytes as u64) + (payload.len() as u64) > (rx.window as u64) {
                overrun = true;
                rx.err = Some("stream: peer exceeded flow-control window".to_string());
                rx.chunks.clear();
                rx.queued_bytes = 0;
            } else {
                if rx.epoch_start.is_none() {
                    rx.epoch_start = Some(Instant::now());
                }
                rx.queued_bytes += payload.len();
                rx.chunks.push_back(Bytes::copy_from_slice(payload));
            }
        }
        if fin {
            rx.fin = true;
        }
        let waker = rx.waker.take();
        let tx_closed = self.tx_closed.load(Ordering::Acquire);
        drop(rx);

        if let Some(w) = waker {
            w.wake();
        }
        if overrun {
            self.abort_local_tx();
            let _ = self.sess.ctrl_tx.send(OutFrame {
                frame_type: TYPE_STREAM_CLOSE,
                flags: 0,
                stream_id: self.id,
                payload: Vec::new(),
                padding: 0,
            });
            self.sess.remove_stream(self.id);
            return;
        }
        if fin && tx_closed {
            self.sess.remove_stream(self.id);
        }
    }

    fn add_credit(&self, inc: u32) {
        let mut tx = self.tx.lock().unwrap();
        tx.credit += inc as i64;
        if let Some(w) = tx.waker.take() {
            w.wake();
        }
    }

    fn release_growth(&self) {
        let n = {
            let mut rx = self.rx.lock().unwrap();
            let n = rx.grown;
            rx.grown = 0;
            rx.gone = true;
            n
        };
        if n > 0 {
            self.sess.rx_grown.fetch_sub(n as i64, Ordering::Relaxed);
        }
    }

    fn abort(&self, msg: &str) {
        let waker = {
            let mut rx = self.rx.lock().unwrap();
            if rx.err.is_none() {
                rx.err = Some(msg.to_string());
            }
            rx.waker.take()
        };
        if let Some(w) = waker {
            w.wake();
        }
        self.abort_local_tx();
    }

    fn abort_local_tx(&self) {
        self.tx_closed.store(true, Ordering::Release);
        let mut tx = self.tx.lock().unwrap();
        if let Some(w) = tx.waker.take() {
            w.wake();
        }
    }

    fn consumed_locked(&self, rx: &mut StreamRx, n: usize) -> u32 {
        rx.consumed = rx.consumed.saturating_add(n as u32);
        rx.epoch_bytes = rx.epoch_bytes.saturating_add(n as u32);
        rx.epoch_low = rx.epoch_low.min(rx.queued_bytes as u32);
        if rx.epoch_bytes >= rx.window / 2 {
            let now = Instant::now();
            if rx.epoch_low == 0 {
                rx.shrink = 0;
                if rx.window < self.sess.max_window && !rx.gone {
                    if let Some(start) = rx.epoch_start {
                        let rtt = Duration::from_nanos(self.sess.srtt_ns.load(Ordering::Relaxed));
                        if !rtt.is_zero() && now.saturating_duration_since(start) < rtt * 2 {
                            let want = rx.window.min(self.sess.max_window - rx.window);
                            let free = want.min(rx.base_window.saturating_sub(rx.window));
                            let grow = free + self.sess.reserve_growth(want - free);
                            rx.window += grow;
                            rx.growth += grow;
                            rx.grown += grow - free;
                        }
                    }
                }
            } else if rx.epoch_low >= rx.window / 2 {
                let target_min = rx.window.min(MIN_SHRUNK_WINDOW);
                rx.shrink = (rx.window / 2).min(rx.window - target_min);
            }
            rx.epoch_start = Some(now);
            rx.epoch_bytes = 0;
            rx.epoch_low = u32::MAX;
        }
        let w = rx.shrink.min(rx.consumed);
        if w > 0 {
            let back = w.min(rx.grown);
            rx.shrink -= w;
            rx.consumed -= w;
            rx.window -= w;
            rx.grown -= back;
            if back > 0 {
                self.sess.rx_grown.fetch_sub(back as i64, Ordering::Relaxed);
            }
        }
        if rx.consumed < rx.window / 4 && rx.growth == 0 {
            return 0;
        }
        let emit = rx.consumed + rx.growth;
        rx.consumed = 0;
        rx.growth = 0;
        emit
    }
}

impl VeilStream {
    pub fn close_read(&self) {
        let stop = {
            let mut rx = self.inner.rx.lock().unwrap();
            let stop = !rx.fin && !rx.dropped && rx.err.is_none();
            rx.dropped = true;
            rx.chunks.clear();
            rx.queued_bytes = 0;
            if let Some(w) = rx.waker.take() {
                w.wake();
            }
            stop
        };
        if self.inner.tx_closed.load(Ordering::Acquire) {
            if stop {
                let _ = self.inner.sess.ctrl_tx.send(OutFrame {
                    frame_type: TYPE_STREAM_CLOSE,
                    flags: FLAG_STOP_SENDING,
                    stream_id: self.inner.id,
                    payload: Vec::new(),
                    padding: 0,
                });
            }
            self.inner.sess.remove_stream(self.inner.id);
        }
    }

    pub async fn write_datagram(&mut self, payload: &[u8]) -> Result<(), String> {
        if payload.len() > 65535 {
            return Err("datagram too large".to_string());
        }
        let mut buf = Vec::with_capacity(2 + payload.len());
        buf.extend_from_slice(&(payload.len() as u16).to_be_bytes());
        buf.extend_from_slice(payload);
        self.write_all(&buf).await.map_err(|e| e.to_string())
    }

    pub async fn read_datagram(&mut self, out: &mut [u8]) -> Result<usize, String> {
        let mut hdr = [0u8; 2];
        self.read_exact(&mut hdr).await.map_err(|e| e.to_string())?;
        let n = u16::from_be_bytes(hdr) as usize;
        if n == 0 || n > out.len() {
            return Err(format!("invalid datagram len {n}"));
        }
        self.read_exact(&mut out[..n])
            .await
            .map_err(|e| e.to_string())?;
        Ok(n)
    }
}

impl Drop for VeilStream {
    fn drop(&mut self) {
        if !self.inner.tx_closed.swap(true, Ordering::AcqRel) {
            let (all_done, stop) = {
                let mut rx = self.inner.rx.lock().unwrap();
                let all_done = rx.fin || rx.dropped;
                let stop = rx.dropped && !rx.fin && rx.err.is_none();
                rx.dropped = true;
                rx.chunks.clear();
                rx.queued_bytes = 0;
                (all_done, stop)
            };
            let flags = if stop { FLAG_STOP_SENDING } else { 0 };
            let _ = self.inner.sess.ctrl_tx.send(OutFrame {
                frame_type: TYPE_STREAM_CLOSE,
                flags,
                stream_id: self.inner.id,
                payload: Vec::new(),
                padding: 0,
            });
            if all_done {
                self.inner.sess.remove_stream(self.inner.id);
            }
        }
        self.close_read();
    }
}

impl AsyncRead for VeilStream {
    fn poll_read(
        self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<io::Result<()>> {
        if buf.remaining() == 0 {
            return Poll::Ready(Ok(()));
        }
        let mut rx = self.inner.rx.lock().unwrap();
        if rx.queued_bytes > 0 {
            let mut copied = 0usize;
            while buf.remaining() > 0 {
                let (take, empty_front) = {
                    let Some(front) = rx.chunks.front_mut() else {
                        break;
                    };
                    let take = front.len().min(buf.remaining());
                    buf.put_slice(&front[..take]);
                    let empty_front = if take == front.len() {
                        true
                    } else {
                        let _ = front.split_to(take);
                        false
                    };
                    (take, empty_front)
                };
                copied += take;
                rx.queued_bytes -= take;
                if empty_front {
                    rx.chunks.pop_front();
                }
            }
            let emit = self.inner.consumed_locked(&mut rx, copied);
            drop(rx);
            if emit > 0 {
                let _ = self.inner.sess.ctrl_tx.send(OutFrame {
                    frame_type: TYPE_WINDOW_UPDATE,
                    flags: 0,
                    stream_id: self.inner.id,
                    payload: emit.to_be_bytes().to_vec(),
                    padding: 0,
                });
            }
            return Poll::Ready(Ok(()));
        }
        if rx.fin || rx.dropped {
            return Poll::Ready(Ok(()));
        }
        if let Some(err) = &rx.err {
            return Poll::Ready(Err(io::Error::new(io::ErrorKind::BrokenPipe, err.clone())));
        }
        rx.waker = Some(cx.waker().clone());
        Poll::Pending
    }
}

impl AsyncWrite for VeilStream {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &[u8],
    ) -> Poll<io::Result<usize>> {
        if let Some((done_n, mut fut)) = self.pending_write.take() {
            match fut.as_mut().poll(cx) {
                Poll::Ready(Ok(())) => {
                    if done_n > 0 {
                        return Poll::Ready(Ok(done_n));
                    }
                }
                Poll::Ready(Err(e)) => {
                    return Poll::Ready(Err(io::Error::new(io::ErrorKind::BrokenPipe, e)));
                }
                Poll::Pending => {
                    self.pending_write = Some((done_n, fut));
                    return Poll::Pending;
                }
            }
        }
        if self.inner.tx_closed.load(Ordering::Acquire) || self.inner.sess.is_closed() {
            return Poll::Ready(Err(io::Error::new(
                io::ErrorKind::BrokenPipe,
                "stream closed",
            )));
        }
        if buf.is_empty() {
            return Poll::Ready(Ok(0));
        }

        let want = buf.len().min(MAX_WRITE_BATCH);
        let avail = {
            let mut tx = self.inner.tx.lock().unwrap();
            let floor = (want as i64)
                .min(MIN_USEFUL_CREDIT)
                .min(((tx.initial_window / 2) as i64).max(1));
            if tx.credit < floor {
                tx.waker = Some(cx.waker().clone());
                return Poll::Pending;
            }
            let n = want.min(tx.credit as usize);
            tx.credit -= n as i64;
            n
        };

        let mut frames = Vec::new();
        let shaper = self.inner.sess.shaper.clone();

        if let Some(sh) = &shaper {
            let n = avail.min(STREAM_DATA_CHUNK);
            let target = sh.pad_target(n);
            let pad = target.saturating_sub(n).min(MAX_PADDING);
            let delay = sh.next_delay();
            frames.push(OutFrame {
                frame_type: TYPE_STREAM_DATA,
                flags: 0,
                stream_id: self.inner.id,
                payload: buf[..n].to_vec(),
                padding: pad,
            });
            let data_tx = self.inner.sess.data_tx.clone();
            let fut = async move {
                if !delay.is_zero() {
                    tokio::time::sleep(delay).await;
                }
                for f in frames {
                    data_tx.send(f).await.map_err(|_| "session closed".to_string())?;
                }
                Ok(())
            };
            let mut pinned = Box::pin(fut);
            return match pinned.as_mut().poll(cx) {
                Poll::Ready(Ok(())) => Poll::Ready(Ok(n)),
                Poll::Ready(Err(e)) => Poll::Ready(Err(io::Error::new(io::ErrorKind::BrokenPipe, e))),
                Poll::Pending => {
                    self.pending_write = Some((n, pinned));
                    Poll::Pending
                }
            };
        } else {
            let mut offset = 0usize;
            while offset < avail && self.early_frames < EARLY_PAD_FRAMES {
                let mut n = avail - offset;
                if n > 64 && (rand::random::<u8>() % 3) == 0 {
                    n = 32 + (rand::random::<usize>() % (n - 32));
                }
                n = n.min(STREAM_DATA_CHUNK - EARLY_PAD_MAX);
                let pad = rand::random::<usize>() % (EARLY_PAD_MAX + 1);
                frames.push(OutFrame {
                    frame_type: TYPE_STREAM_DATA,
                    flags: 0,
                    stream_id: self.inner.id,
                    payload: buf[offset..offset + n].to_vec(),
                    padding: pad,
                });
                self.early_frames += 1;
                offset += n;
            }
            while offset < avail {
                let n = (avail - offset).min(STREAM_DATA_CHUNK);
                frames.push(OutFrame {
                    frame_type: TYPE_STREAM_DATA,
                    flags: 0,
                    stream_id: self.inner.id,
                    payload: buf[offset..offset + n].to_vec(),
                    padding: 0,
                });
                offset += n;
            }

            // Fast non-blocking send if channel has capacity.
            let mut idx = 0usize;
            while idx < frames.len() {
                if self.inner.sess.data_tx.capacity() == 0 {
                    break;
                }
                // Reserve permit
                match self.inner.sess.data_tx.try_send(OutFrame {
                    frame_type: frames[idx].frame_type,
                    flags: frames[idx].flags,
                    stream_id: frames[idx].stream_id,
                    payload: std::mem::take(&mut frames[idx].payload),
                    padding: frames[idx].padding,
                }) {
                    Ok(()) => idx += 1,
                    Err(mpsc::error::TrySendError::Closed(_)) => {
                        return Poll::Ready(Err(io::Error::new(
                            io::ErrorKind::BrokenPipe,
                            "session closed",
                        )));
                    }
                    Err(mpsc::error::TrySendError::Full(f)) => {
                        frames[idx] = f;
                        break;
                    }
                }
            }
            if idx == frames.len() {
                return Poll::Ready(Ok(avail));
            }
            // Fallback: spawn/await remaining frames? Wait: if we return Pending, caller calls poll_write again,
            // so we must NOT return Pending after partially sending unless we track it.
            // Simplest & 100% sound: return Ok(sent_so_far) if idx > 0! If idx == 0, refund credit and wait on reserve.
            if idx > 0 {
                let rem: usize = frames[idx..].iter().map(|f| f.payload.len()).sum();
                let actually_sent = avail - rem;
                if rem > 0 {
                    let mut tx = self.inner.tx.lock().unwrap();
                    tx.credit += rem as i64;
                }
                return Poll::Ready(Ok(actually_sent));
            }
            // idx == 0: channel full -> refund credit and schedule wake via tokio::task::yield_now / reserve future
            {
                let mut tx = self.inner.tx.lock().unwrap();
                tx.credit += avail as i64;
            }
            let data_tx = self.inner.sess.data_tx.clone();
            let mut fut = Box::pin(async move {
                let _ = data_tx.reserve().await;
                Ok(())
            });
            let _ = fut.as_mut().poll(cx);
            self.pending_write = Some((0, fut));
            Poll::Pending
        }
    }

    fn poll_flush(self: Pin<&mut Self>, _cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Poll::Ready(Ok(()))
    }

    fn poll_shutdown(self: Pin<&mut Self>, _cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        if !self.inner.tx_closed.swap(true, Ordering::AcqRel) {
            let all_done = {
                let rx = self.inner.rx.lock().unwrap();
                rx.fin || rx.dropped
            };
            let _ = self.inner.sess.ctrl_tx.send(OutFrame {
                frame_type: TYPE_STREAM_CLOSE,
                flags: 0,
                stream_id: self.inner.id,
                payload: Vec::new(),
                padding: 0,
            });
            if all_done {
                self.inner.sess.remove_stream(self.inner.id);
            }
        }
        Poll::Ready(Ok(()))
    }
}

async fn writer_loop(
    mut wr: tokio::io::WriteHalf<TransportConn>,
    mut aead: AeadState,
    mut data_rx: mpsc::Receiver<OutFrame>,
    mut ctrl_rx: mpsc::UnboundedReceiver<OutFrame>,
    sess: Arc<Session>,
) {
    let mut batch = Vec::with_capacity(64 * 1024);
    let mut rec_buf = Vec::with_capacity(32 * 1024);

    let seal_one = |f: OutFrame,
                    aead: &mut AeadState,
                    batch: &mut Vec<u8>,
                    rec_buf: &mut Vec<u8>|
     -> Result<(), String> {
        let plain_len = HEADER_SIZE + f.payload.len() + f.padding;
        if plain_len + 16 > MAX_CIPHERTEXT_SIZE {
            return Err(format!("secure: plaintext too large: {plain_len}"));
        }
        rec_buf.clear();
        rec_buf.resize(plain_len, 0);
        put_header(
            rec_buf,
            f.frame_type,
            f.flags,
            f.stream_id,
            f.payload.len(),
            f.padding,
        );
        rec_buf[HEADER_SIZE..HEADER_SIZE + f.payload.len()].copy_from_slice(&f.payload);
        aead.encrypt_in_place(rec_buf)?;
        batch.extend_from_slice(&(rec_buf.len() as u32).to_be_bytes());
        batch.extend_from_slice(rec_buf);
        Ok(())
    };

    loop {
        batch.clear();
        let first = tokio::select! {
            biased;
            c = ctrl_rx.recv() => match c {
                Some(f) => f,
                None => break,
            },
            d = data_rx.recv() => match d {
                Some(f) => f,
                None => break,
            },
        };

        sess.last_queued_ns
            .store(sess.start.elapsed().as_nanos() as u64, Ordering::Relaxed);
        if let Err(e) = seal_one(first, &mut aead, &mut batch, &mut rec_buf) {
            sess.shutdown(Some(e));
            break;
        }

        while batch.len() < 256 * 1024 {
            if let Ok(c) = ctrl_rx.try_recv() {
                if let Err(e) = seal_one(c, &mut aead, &mut batch, &mut rec_buf) {
                    sess.shutdown(Some(e));
                    return;
                }
            } else if let Ok(d) = data_rx.try_recv() {
                if let Err(e) = seal_one(d, &mut aead, &mut batch, &mut rec_buf) {
                    sess.shutdown(Some(e));
                    return;
                }
            } else {
                break;
            }
        }

        if let Err(e) = wr.write_all(&batch).await {
            sess.shutdown(Some(format!("secure: write: {e}")));
            break;
        }
        if let Err(e) = wr.flush().await {
            sess.shutdown(Some(format!("secure: flush: {e}")));
            break;
        }
    }
}

async fn reader_loop(
    mut rd: tokio::io::ReadHalf<TransportConn>,
    mut aead: AeadState,
    sess: Arc<Session>,
) {
    let mut hdr = [0u8; 4];
    let mut buf = Vec::with_capacity(32 * 1024);
    loop {
        if let Err(e) = rd.read_exact(&mut hdr).await {
            let cause = if e.kind() == io::ErrorKind::UnexpectedEof {
                None
            } else {
                Some(format!("secure: read: {e}"))
            };
            sess.shutdown(cause);
            break;
        }
        let n = u32::from_be_bytes(hdr) as usize;
        if n == 0 || n > MAX_CIPHERTEXT_SIZE {
            sess.shutdown(Some(format!("secure: invalid ciphertext len {n}")));
            break;
        }
        buf.resize(n, 0);
        if let Err(e) = rd.read_exact(&mut buf).await {
            sess.shutdown(Some(format!("secure: read body: {e}")));
            break;
        }
        if let Err(e) = aead.decrypt_in_place(&mut buf) {
            sess.shutdown(Some(e));
            break;
        }
        sess.last_recv_ns
            .store(sess.start.elapsed().as_nanos() as u64, Ordering::Relaxed);
        sess.bytes_in.fetch_add((n + 4) as u64, Ordering::Relaxed);

        let (frame, _) = match parse_frame(&buf) {
            Ok(v) => v,
            Err(e) => {
                sess.shutdown(Some(format!("decode frame: {e}")));
                break;
            }
        };

        match frame.frame_type {
            TYPE_STREAM_DATA => {
                let st = sess.streams.lock().unwrap().get(&frame.stream_id).cloned();
                if let Some(st) = st {
                    st.deliver(frame.payload, (frame.flags & FLAG_END_STREAM) != 0);
                }
            }
            TYPE_WINDOW_UPDATE => {
                if frame.payload.len() < 4 {
                    sess.shutdown(Some("decode window update: short payload".to_string()));
                    break;
                }
                let inc = u32::from_be_bytes(frame.payload[..4].try_into().unwrap());
                if inc == 0 {
                    sess.shutdown(Some("decode window update: zero increment".to_string()));
                    break;
                }
                let st = sess.streams.lock().unwrap().get(&frame.stream_id).cloned();
                if let Some(st) = st {
                    st.add_credit(inc);
                }
            }
            TYPE_STREAM_CLOSE => {
                let st = sess.streams.lock().unwrap().get(&frame.stream_id).cloned();
                if let Some(st) = st {
                    st.deliver(&[], true);
                    if (frame.flags & FLAG_STOP_SENDING) != 0 {
                        st.abort_local_tx();
                        sess.remove_stream(frame.stream_id);
                    }
                }
            }
            TYPE_PING => {
                let _ = sess.ctrl_tx.send(OutFrame {
                    frame_type: TYPE_PONG,
                    flags: 0,
                    stream_id: 0,
                    payload: frame.payload.to_vec(),
                    padding: 0,
                });
            }
            TYPE_PONG => {
                sess.handle_pong(frame.payload);
            }
            TYPE_CONTROL | TYPE_PADDING_ONLY | TYPE_STREAM_OPEN => {}
            other => {
                sess.shutdown(Some(format!("unknown frame type {other:#04x}")));
                break;
            }
        }
    }
}

async fn keep_alive_loop(sess: Arc<Session>, keep_alive: Duration) {
    sess.send_ping();
    let mut ka = tokio::time::interval(keep_alive);
    ka.tick().await;
    let mut chk = tokio::time::interval(Duration::from_secs(1));
    chk.tick().await;

    let mut probe_at_ns: u64 = 0;
    let mut quiet_at_ns: u64 = 0;

    loop {
        tokio::select! {
            _ = ka.tick() => {
                if sess.is_closed() {
                    return;
                }
                sess.send_ping();
                let now_ns = sess.start.elapsed().as_nanos() as u64;
                let last_recv = sess.last_recv_ns.load(Ordering::Relaxed);
                let silent = Duration::from_nanos(now_ns.saturating_sub(last_recv));
                if silent > keep_alive * KEEP_ALIVE_MISSES {
                    sess.shutdown(Some("session: keep-alive timeout".to_string()));
                    return;
                }
            }
            _ = chk.tick() => {
                if sess.is_closed() {
                    return;
                }
                let now_ns = sess.start.elapsed().as_nanos() as u64;
                let last_recv = sess.last_recv_ns.load(Ordering::Relaxed);
                let last_send = sess.last_queued_ns.load(Ordering::Relaxed);
                let srtt = Duration::from_nanos(sess.srtt_ns.load(Ordering::Relaxed));
                let stall_after = (srtt * 4).max(DEFAULT_STALL_FLOOR);
                let stall_ns = stall_after.as_nanos() as u64;

                if probe_at_ns != 0 && last_recv >= probe_at_ns {
                    probe_at_ns = 0;
                    quiet_at_ns = last_recv;
                } else if probe_at_ns != 0 && now_ns.saturating_sub(probe_at_ns) > stall_ns {
                    sess.shutdown(Some("session: path stalled (peer stopped answering)".to_string()));
                    return;
                } else if probe_at_ns == 0
                    && now_ns.saturating_sub(last_recv) > stall_ns
                    && (last_send > last_recv || last_recv > quiet_at_ns)
                {
                    probe_at_ns = now_ns;
                    sess.send_ping();
                }
            }
        }
    }
}
