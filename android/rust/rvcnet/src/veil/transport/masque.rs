//! HTTP/3 MASQUE (RFC 9298 CONNECT-UDP) + nested QUIC transport adapter for VWP/1.

use std::collections::VecDeque;
use std::fmt;
use std::io;
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::pin::Pin;
use std::sync::{Arc, Mutex};
use std::task::{Context, Poll, Waker};
use std::time::Duration;

use bytes::{BufMut, Bytes, BytesMut};
use quinn::udp::{RecvMeta, Transmit};
use quinn::{AsyncUdpSocket, UdpPoller};
use tokio::io::AsyncReadExt;

use super::quic::{default_transport_config, quic_client_config, QuinnBiStream};
use super::TransportConn;
use crate::veil::win_physical;

const DIAL_TIMEOUT: Duration = Duration::from_secs(20);
const H3_ALPN: &[u8] = b"h3";

#[derive(Debug, Clone)]
pub struct MasqueConfig {
    pub proxy_addr: String,
    pub path: String,
    pub sni: String,
    pub insecure: bool,
}

fn trim_slash(p: &str) -> String {
    let p = p.trim();
    let p = p.trim_end_matches('/');
    if p.is_empty() || p == "/" {
        "/masque".to_string()
    } else if p.starts_with('/') {
        p.to_string()
    } else {
        format!("/{p}")
    }
}

fn encode_varint(v: u64, out: &mut Vec<u8>) {
    if v < (1 << 6) {
        out.push(v as u8);
    } else if v < (1 << 14) {
        out.extend_from_slice(&((v as u16) | (0x01 << 14)).to_be_bytes());
    } else if v < (1 << 30) {
        out.extend_from_slice(&((v as u32) | (0x02 << 30)).to_be_bytes());
    } else {
        out.extend_from_slice(&(v | (0x03 << 62)).to_be_bytes());
    }
}

fn encode_varint_mut(v: u64, out: &mut BytesMut) {
    if v < (1 << 6) {
        out.put_u8(v as u8);
    } else if v < (1 << 14) {
        out.put_u16((v as u16) | (0x01 << 14));
    } else if v < (1 << 30) {
        out.put_u32((v as u32) | (0x02 << 30));
    } else {
        out.put_u64(v | (0x03 << 62));
    }
}

fn decode_varint(b: &[u8]) -> Option<(u64, usize)> {
    if b.is_empty() {
        return None;
    }
    let first = b[0];
    let len = 1usize << (first >> 6);
    if b.len() < len {
        return None;
    }
    let mut val = (first & 0x3f) as u64;
    for &byte in &b[1..len] {
        val = (val << 8) | (byte as u64);
    }
    Some((val, len))
}

async fn read_varint_async<R: tokio::io::AsyncRead + Unpin>(r: &mut R) -> Result<u64, String> {
    let mut first = [0u8; 1];
    r.read_exact(&mut first)
        .await
        .map_err(|e| format!("h3 read varint: {e}"))?;
    let len = 1usize << (first[0] >> 6);
    let mut val = (first[0] & 0x3f) as u64;
    if len > 1 {
        let mut rest = [0u8; 7];
        r.read_exact(&mut rest[..len - 1])
            .await
            .map_err(|e| format!("h3 read varint tail: {e}"))?;
        for &byte in &rest[..len - 1] {
            val = (val << 8) | (byte as u64);
        }
    }
    Ok(val)
}

fn encode_qpack_int(prefix_bits: u8, prefix_mask: u8, mut val: usize, out: &mut Vec<u8>) {
    let max_prefix = (1usize << prefix_bits) - 1;
    if val < max_prefix {
        out.push(prefix_mask | (val as u8));
        return;
    }
    out.push(prefix_mask | (max_prefix as u8));
    val -= max_prefix;
    while val >= 128 {
        out.push(((val & 0x7f) as u8) | 0x80);
        val >>= 7;
    }
    out.push(val as u8);
}

fn encode_qpack_str(prefix_bits: u8, prefix_mask: u8, s: &[u8], out: &mut Vec<u8>) {
    encode_qpack_int(prefix_bits, prefix_mask, s.len(), out);
    out.extend_from_slice(s);
}

fn build_connect_udp_headers(authority: &str, path: &str) -> Vec<u8> {
    let mut block = Vec::with_capacity(128);
    // Required Insert Count = 0, Delta Base = 0
    block.push(0x00);
    block.push(0x00);
    // :method = CONNECT (static index 15) -> 11_001111 = 0xCF
    block.push(0xC0 | 15);
    // :scheme = https (static index 23) -> 11_010111 = 0xD7
    block.push(0xC0 | 23);
    // :authority (static index 0, literal value) -> 0101_0000 = 0x50
    block.push(0x50);
    encode_qpack_str(7, 0x00, authority.as_bytes(), &mut block);
    // :path (static index 1, literal value) -> 0101_0001 = 0x51
    block.push(0x51);
    encode_qpack_str(7, 0x00, path.as_bytes(), &mut block);
    // :protocol = connect-udp (literal name & value)
    encode_qpack_str(3, 0x20, b":protocol", &mut block);
    encode_qpack_str(7, 0x00, b"connect-udp", &mut block);
    // capsule-protocol = ?1
    encode_qpack_str(3, 0x20, b"capsule-protocol", &mut block);
    encode_qpack_str(7, 0x00, b"?1", &mut block);

    let mut frame = Vec::with_capacity(8 + block.len());
    encode_varint(0x01, &mut frame); // HEADERS frame
    encode_varint(block.len() as u64, &mut frame);
    frame.extend_from_slice(&block);
    frame
}

fn build_h3_settings_frame() -> Vec<u8> {
    let mut payload = Vec::with_capacity(16);
    // SETTINGS_ENABLE_CONNECT_PROTOCOL (0x08) = 1
    encode_varint(0x08, &mut payload);
    encode_varint(1, &mut payload);
    // SETTINGS_H3_DATAGRAM (0x33) = 1
    encode_varint(0x33, &mut payload);
    encode_varint(1, &mut payload);

    let mut out = Vec::with_capacity(4 + payload.len());
    encode_varint(0x00, &mut out); // Control stream type
    encode_varint(0x04, &mut out); // SETTINGS frame type
    encode_varint(payload.len() as u64, &mut out);
    out.extend_from_slice(&payload);
    out
}

fn check_h3_response_status(qpack_block: &[u8]) -> Result<(), String> {
    if qpack_block.len() < 3 {
        return Err("masquetr: short response header block".to_string());
    }
    // Check for static :status: 200 (index 25 -> 0xC0 | 25 = 0xD9) or literal "200".
    let body = &qpack_block[2..];
    if body.contains(&0xD9) || body.windows(3).any(|w| w == b"200") {
        return Ok(());
    }
    Err("masquetr: proxy did not return 200 OK".to_string())
}

struct MasqueDatagramQueue {
    packets: VecDeque<Bytes>,
    waker: Option<Waker>,
    closed: bool,
}

#[derive(Debug)]
struct MasqueIoPoller;

impl UdpPoller for MasqueIoPoller {
    fn poll_writable(self: Pin<&mut Self>, _cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Poll::Ready(Ok(()))
    }
}

struct MasqueUdpSocket {
    outer_conn: quinn::Connection,
    quarter_stream_id: u64,
    inner_addr: SocketAddr,
    local_addr: SocketAddr,
    queue: Arc<Mutex<MasqueDatagramQueue>>,
}

impl fmt::Debug for MasqueUdpSocket {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("MasqueUdpSocket")
            .field("quarter_stream_id", &self.quarter_stream_id)
            .finish()
    }
}

impl AsyncUdpSocket for MasqueUdpSocket {
    fn create_io_poller(self: Arc<Self>) -> Pin<Box<dyn UdpPoller>> {
        Box::pin(MasqueIoPoller)
    }

    fn try_send(&self, transmit: &Transmit<'_>) -> io::Result<()> {
        let mut buf = BytesMut::with_capacity(10 + transmit.contents.len());
        encode_varint_mut(self.quarter_stream_id, &mut buf);
        encode_varint_mut(0, &mut buf); // Context ID = 0
        buf.extend_from_slice(transmit.contents);
        self.outer_conn
            .send_datagram(buf.freeze())
            .map_err(|e| io::Error::other(e.to_string()))
    }

    fn poll_recv(
        &self,
        cx: &mut Context<'_>,
        bufs: &mut [io::IoSliceMut<'_>],
        meta: &mut [RecvMeta],
    ) -> Poll<io::Result<usize>> {
        let mut q = self.queue.lock().unwrap();
        let mut count = 0usize;
        while count < bufs.len() && count < meta.len() {
            let Some(pkt) = q.packets.pop_front() else {
                break;
            };
            let n = pkt.len().min(bufs[count].len());
            bufs[count][..n].copy_from_slice(&pkt[..n]);
            meta[count] = RecvMeta {
                addr: self.inner_addr,
                len: n,
                stride: n,
                ecn: None,
                dst_ip: Some(self.local_addr.ip()),
            };
            count += 1;
        }
        if count > 0 {
            return Poll::Ready(Ok(count));
        }
        if q.closed {
            return Poll::Ready(Err(io::Error::new(
                io::ErrorKind::UnexpectedEof,
                "masque tunnel closed",
            )));
        }
        q.waker = Some(cx.waker().clone());
        Poll::Pending
    }

    fn local_addr(&self) -> io::Result<SocketAddr> {
        Ok(self.local_addr)
    }
}

struct MasqueWrappedStream {
    inner: QuinnBiStream,
    _control_send: quinn::SendStream,
    _connect_send: quinn::SendStream,
    _connect_recv: quinn::RecvStream,
    outer_conn: quinn::Connection,
    _outer_endpoint: quinn::Endpoint,
    _bg_tasks: Vec<tokio::task::JoinHandle<()>>,
}

impl Drop for MasqueWrappedStream {
    fn drop(&mut self) {
        for h in &self._bg_tasks {
            h.abort();
        }
        let outer = self.outer_conn.clone();
        if let Ok(handle) = tokio::runtime::Handle::try_current() {
            handle.spawn(async move {
                tokio::time::sleep(Duration::from_millis(120)).await;
                outer.close(0u32.into(), b"");
            });
        } else {
            outer.close(0u32.into(), b"");
        }
    }
}

impl tokio::io::AsyncRead for MasqueWrappedStream {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &mut tokio::io::ReadBuf<'_>,
    ) -> Poll<io::Result<()>> {
        Pin::new(&mut self.inner).poll_read(cx, buf)
    }
}

impl tokio::io::AsyncWrite for MasqueWrappedStream {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &[u8],
    ) -> Poll<io::Result<usize>> {
        Pin::new(&mut self.inner).poll_write(cx, buf)
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.inner).poll_flush(cx)
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.inner).poll_shutdown(cx)
    }
}

pub async fn dial(
    addr: &str,
    cfg: &MasqueConfig,
    adapter: Option<&str>,
) -> Result<TransportConn, String> {
    let proxy_addr = if cfg.proxy_addr.is_empty() {
        addr
    } else {
        cfg.proxy_addr.as_str()
    };
    let target: SocketAddr = tokio::time::timeout(DIAL_TIMEOUT, tokio::net::lookup_host(proxy_addr))
        .await
        .map_err(|_| "masquetr: dns lookup timed out".to_string())?
        .map_err(|e| format!("masquetr: resolve {proxy_addr}: {e}"))?
        .next()
        .ok_or_else(|| format!("masquetr: no addresses for {proxy_addr}"))?;

    let udp = win_physical::bind_udp_for(target, adapter)
        .map_err(|e| format!("masquetr: bind udp: {e}"))?;

    let mut outer_cfg = quic_client_config(vec![H3_ALPN.to_vec()], cfg.insecure)?;
    let mut outer_tp = default_transport_config();
    outer_tp.max_concurrent_uni_streams(16u32.into());
    outer_tp.datagram_receive_buffer_size(Some(65536));
    outer_tp.datagram_send_buffer_size(65536);
    outer_tp.initial_mtu(1350);
    outer_tp.mtu_discovery_config(None);
    outer_cfg.transport_config(Arc::new(outer_tp));

    let mut outer_ep = quinn::Endpoint::new(
        quinn::EndpointConfig::default(),
        None,
        udp,
        Arc::new(quinn::TokioRuntime),
    )
    .map_err(|e| format!("masquetr: outer endpoint: {e}"))?;
    outer_ep.set_default_client_config(outer_cfg);

    let sni = if cfg.sni.is_empty() {
        proxy_addr
            .rsplit_once(':')
            .map(|(h, _)| h.trim_matches(|c| c == '[' || c == ']'))
            .unwrap_or("localhost")
    } else {
        cfg.sni.as_str()
    };

    let outer_conn = tokio::time::timeout(DIAL_TIMEOUT, async {
        outer_ep
            .connect(target, sni)
            .map_err(|e| format!("masquetr: outer connect: {e}"))?
            .await
            .map_err(|e| format!("masquetr: outer handshake: {e}"))
    })
    .await
    .map_err(|_| "masquetr: outer handshake timed out".to_string())??;

    // Open HTTP/3 control stream & send SETTINGS.
    let mut control_send = outer_conn
        .open_uni()
        .await
        .map_err(|e| format!("masquetr: open control stream: {e}"))?;
    control_send
        .write_all(&build_h3_settings_frame())
        .await
        .map_err(|e| format!("masquetr: send settings: {e}"))?;

    // Accept & drain server uni streams so peer SETTINGS don't stall.
    let outer_for_uni = outer_conn.clone();
    let uni_task = tokio::spawn(async move {
        while let Ok(mut recv) = outer_for_uni.accept_uni().await {
            tokio::spawn(async move {
                let mut buf = [0u8; 1024];
                while let Ok(Some(_)) = recv.read(&mut buf).await {}
            });
        }
    });

    // Open CONNECT-UDP bidi stream.
    let (mut connect_send, mut connect_recv) = outer_conn
        .open_bi()
        .await
        .map_err(|e| format!("masquetr: open connect stream: {e}"))?;
    let quarter_stream_id = connect_send.id().index();
    let req_path = format!("{}/127.0.0.1/1/", trim_slash(&cfg.path));
    let headers_frame = build_connect_udp_headers(proxy_addr, &req_path);
    connect_send
        .write_all(&headers_frame)
        .await
        .map_err(|e| format!("masquetr: send CONNECT-UDP: {e}"))?;

    // Read response HEADERS frame.
    tokio::time::timeout(DIAL_TIMEOUT, async {
        loop {
            let ftype = read_varint_async(&mut connect_recv).await?;
            let flen = read_varint_async(&mut connect_recv).await? as usize;
            if flen > 64 * 1024 {
                return Err("masquetr: oversized h3 response frame".to_string());
            }
            let mut body = vec![0u8; flen];
            connect_recv
                .read_exact(&mut body)
                .await
                .map_err(|e| format!("masquetr: read h3 frame: {e}"))?;
            if ftype == 0x01 {
                return check_h3_response_status(&body);
            }
        }
    })
    .await
    .map_err(|_| "masquetr: CONNECT-UDP response timed out".to_string())??;

    // Pump outer HTTP/3 datagrams into MasqueUdpSocket queue.
    let queue = Arc::new(Mutex::new(MasqueDatagramQueue {
        packets: VecDeque::with_capacity(64),
        waker: None,
        closed: false,
    }));
    let q_for_task = queue.clone();
    let outer_for_dgram = outer_conn.clone();
    let dgram_task = tokio::spawn(async move {
        while let Ok(dgram) = outer_for_dgram.read_datagram().await {
            let Some((qid, qlen)) = decode_varint(&dgram) else {
                continue;
            };
            if qid != quarter_stream_id {
                continue;
            }
            let Some((ctx_id, clen)) = decode_varint(&dgram[qlen..]) else {
                continue;
            };
            if ctx_id != 0 {
                continue;
            }
            let payload = dgram.slice(qlen + clen..);
            let mut q = q_for_task.lock().unwrap();
            if q.packets.len() < 512 {
                q.packets.push_back(payload);
            }
            if let Some(w) = q.waker.take() {
                w.wake();
            }
        }
        let mut q = q_for_task.lock().unwrap();
        q.closed = true;
        if let Some(w) = q.waker.take() {
            w.wake();
        }
    });

    let inner_addr: SocketAddr = SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), 1);
    let local_addr: SocketAddr = SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), 0);
    let sock = Arc::new(MasqueUdpSocket {
        outer_conn: outer_conn.clone(),
        quarter_stream_id,
        inner_addr,
        local_addr,
        queue,
    });

    let mut inner_cfg = quic_client_config(vec![H3_ALPN.to_vec()], true)?;
    let mut inner_tp = default_transport_config();
    inner_tp.initial_mtu(1200);
    inner_tp.mtu_discovery_config(None);
    inner_cfg.transport_config(Arc::new(inner_tp));

    let mut inner_ep = quinn::Endpoint::new_with_abstract_socket(
        quinn::EndpointConfig::default(),
        None,
        sock,
        Arc::new(quinn::TokioRuntime),
    )
    .map_err(|e| format!("masquetr: inner endpoint: {e}"))?;
    inner_ep.set_default_client_config(inner_cfg);

    let inner_conn = tokio::time::timeout(DIAL_TIMEOUT, async {
        inner_ep
            .connect(inner_addr, "localhost")
            .map_err(|e| format!("masquetr: inner connect: {e}"))?
            .await
            .map_err(|e| format!("masquetr: inner handshake: {e}"))
    })
    .await
    .map_err(|_| "masquetr: inner handshake timed out".to_string())??;

    let (inner_send, inner_recv) = inner_conn
        .open_bi()
        .await
        .map_err(|e| format!("masquetr: open inner stream: {e}"))?;

    Ok(TransportConn {
        stream: Box::pin(MasqueWrappedStream {
            inner: QuinnBiStream {
                send: inner_send,
                recv: inner_recv,
                conn: inner_conn,
                _endpoint: Some(inner_ep),
            },
            _control_send: control_send,
            _connect_send: connect_send,
            _connect_recv: connect_recv,
            outer_conn,
            _outer_endpoint: outer_ep,
            _bg_tasks: vec![uni_task, dgram_task],
        }),
        remote: target.to_string(),
    })
}
