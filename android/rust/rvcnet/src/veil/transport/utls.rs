//! Browser ClientHello shaping via `shaped-rustls` + async TLS stream with corked write batching.

use std::io::{self, Read, Write};
use std::pin::Pin;
use std::sync::Arc;
use std::task::{Context, Poll};

use shaped_rustls::client::{
    ClientHelloContext, ClientHelloCustomizer, ClientHelloPlan, ClientHelloSessionId,
};
use shaped_rustls::{ClientConfig, ClientConnection, Error as RustlsError};
use tokio::io::{AsyncRead, AsyncWrite, ReadBuf};
use tokio::net::TcpStream;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Fingerprint {
    Chrome,
    Firefox,
    Safari,
    Ios,
    Android11,
    Rotate,
    Off,
}

impl Fingerprint {
    pub fn parse(s: &str, allow_random: bool) -> Result<Self, String> {
        match s.trim().to_ascii_lowercase().as_str() {
            "" | "chrome" | "edge" => Ok(Self::Chrome),
            "firefox" => Ok(Self::Firefox),
            "safari" => Ok(Self::Safari),
            "ios" => Ok(Self::Ios),
            "android11" => Ok(Self::Android11),
            "rotate" => Ok(Self::Rotate),
            "off" => Ok(Self::Off),
            "random" | "randomized" if allow_random => Ok(Self::Rotate),
            other => Err(format!("unsupported fingerprint {other:?}")),
        }
    }

    pub fn resolve_concrete(self) -> Self {
        match self {
            Self::Rotate => match rand::random::<u8>() % 3 {
                0 => Self::Chrome,
                1 => Self::Firefox,
                _ => Self::Safari,
            },
            other => other,
        }
    }

    pub fn user_agent(self) -> &'static str {
        match self.resolve_concrete() {
            Self::Firefox => "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:136.0) Gecko/20100101 Firefox/136.0",
            Self::Safari => "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.3 Safari/605.1.15",
            Self::Ios => "Mozilla/5.0 (iPhone; CPU iPhone OS 18_3 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1",
            Self::Android11 => "okhttp/4.12.0",
            _ => "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36",
        }
    }
}

#[derive(Debug)]
pub struct VeilClientHelloCustomizer {
    pub session_id: Option<[u8; 32]>,
}

impl ClientHelloCustomizer for VeilClientHelloCustomizer {
    fn build_client_hello_plan(
        &self,
        _context: ClientHelloContext<'_>,
    ) -> Result<Option<ClientHelloPlan>, RustlsError> {
        let mut plan = ClientHelloPlan::new();
        if let Some(sid) = self.session_id {
            plan = plan.with_session_id(ClientHelloSessionId::try_from(sid.to_vec())?);
        }
        Ok(Some(plan))
    }
}

/// Async wrapper around `shaped_rustls::ClientConnection` + `tokio::net::TcpStream`
/// with corked TLS record coalescing on writes.
pub struct ShapedTlsStream {
    pub tcp: TcpStream,
    pub conn: ClientConnection,
    write_buf: Vec<u8>,
    write_pos: usize,
    plain_buf: Vec<u8>,
    plain_pos: usize,
    read_eof: bool,
}

impl ShapedTlsStream {
    pub async fn connect(
        mut tcp: TcpStream,
        config: Arc<ClientConfig>,
        sni: &str,
    ) -> Result<Self, String> {
        let server_name = shaped_rustls::pki_types::ServerName::try_from(sni.to_owned())
            .map_err(|_| format!("invalid SNI {sni:?}"))?;
        let mut conn =
            ClientConnection::new(config, server_name).map_err(|e| format!("tls init: {e}"))?;

        let mut tls_buf = Vec::with_capacity(4096);
        let mut read_buf = [0u8; 4096];

        while conn.is_handshaking() {
            while conn.wants_write() {
                tls_buf.clear();
                conn.write_tls(&mut tls_buf)
                    .map_err(|e| format!("tls write: {e}"))?;
                if !tls_buf.is_empty() {
                    use tokio::io::AsyncWriteExt;
                    tcp.write_all(&tls_buf)
                        .await
                        .map_err(|e| format!("tcp write during tls handshake: {e}"))?;
                }
            }
            if !conn.is_handshaking() {
                break;
            }
            if conn.wants_read() {
                use tokio::io::AsyncReadExt;
                let n = tcp
                    .read(&mut read_buf)
                    .await
                    .map_err(|e| format!("tcp read during tls handshake: {e}"))?;
                if n == 0 {
                    return Err("tls handshake: unexpected EOF".to_string());
                }
                let mut slice = &read_buf[..n];
                while !slice.is_empty() {
                    let rd = conn
                        .read_tls(&mut slice)
                        .map_err(|e| format!("tls read: {e}"))?;
                    if rd == 0 {
                        break;
                    }
                    conn.process_new_packets()
                        .map_err(|e| format!("tls packet: {e}"))?;
                }
            }
        }
        // Flush any final handshake flight (e.g., Finished).
        while conn.wants_write() {
            tls_buf.clear();
            conn.write_tls(&mut tls_buf)
                .map_err(|e| format!("tls write: {e}"))?;
            if !tls_buf.is_empty() {
                use tokio::io::AsyncWriteExt;
                tcp.write_all(&tls_buf)
                    .await
                    .map_err(|e| format!("tcp write after tls handshake: {e}"))?;
            }
        }

        Ok(Self {
            tcp,
            conn,
            write_buf: Vec::with_capacity(16 * 1024),
            write_pos: 0,
            plain_buf: Vec::with_capacity(32 * 1024),
            plain_pos: 0,
            read_eof: false,
        })
    }

    pub fn negotiated_alpn(&self) -> Option<&[u8]> {
        self.conn.alpn_protocol()
    }

    fn drain_write_buf(&mut self, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        while self.write_pos < self.write_buf.len() {
            match Pin::new(&mut self.tcp).poll_write(cx, &self.write_buf[self.write_pos..]) {
                Poll::Ready(Ok(0)) => {
                    return Poll::Ready(Err(io::Error::new(
                        io::ErrorKind::WriteZero,
                        "tcp write zero",
                    )));
                }
                Poll::Ready(Ok(n)) => self.write_pos += n,
                Poll::Ready(Err(e)) => return Poll::Ready(Err(e)),
                Poll::Pending => return Poll::Pending,
            }
        }
        self.write_buf.clear();
        self.write_pos = 0;
        Poll::Ready(Ok(()))
    }
}

impl ShapedTlsStream {
    fn drain_plain(&mut self) -> io::Result<()> {
        let mut tmp = [0u8; 16 * 1024];
        loop {
            match self.conn.reader().read(&mut tmp) {
                Ok(0) => break,
                Ok(n) => {
                    if self.plain_pos > 0 && self.plain_pos == self.plain_buf.len() {
                        self.plain_buf.clear();
                        self.plain_pos = 0;
                    }
                    self.plain_buf.extend_from_slice(&tmp[..n]);
                }
                Err(e) if e.kind() == io::ErrorKind::WouldBlock => break,
                Err(e) => return Err(e),
            }
        }
        Ok(())
    }
}

impl AsyncRead for ShapedTlsStream {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<io::Result<()>> {
        loop {
            let _ = self.drain_plain()?;
            if self.plain_pos < self.plain_buf.len() {
                let avail = &self.plain_buf[self.plain_pos..];
                let n = avail.len().min(buf.remaining());
                buf.put_slice(&avail[..n]);
                self.plain_pos += n;
                if self.plain_pos >= self.plain_buf.len() {
                    self.plain_buf.clear();
                    self.plain_pos = 0;
                }
                return Poll::Ready(Ok(()));
            }

            if self.read_eof {
                return Poll::Ready(Ok(()));
            }

            let mut raw = [0u8; 8192];
            let mut rb = ReadBuf::new(&mut raw);
            match Pin::new(&mut self.tcp).poll_read(cx, &mut rb) {
                Poll::Ready(Ok(())) => {
                    let filled = rb.filled();
                    if filled.is_empty() {
                        self.read_eof = true;
                        return Poll::Ready(Ok(()));
                    }
                    let mut slice = filled;
                    while !slice.is_empty() {
                        let rd = self.conn.read_tls(&mut slice)?;
                        if rd == 0 {
                            break;
                        }
                        let state = self
                            .conn
                            .process_new_packets()
                            .map_err(|e| io::Error::new(io::ErrorKind::InvalidData, e))?;
                        if state.peer_has_closed() {
                            self.read_eof = true;
                        }
                        let _ = self.drain_plain()?;
                    }
                }
                Poll::Ready(Err(e)) => return Poll::Ready(Err(e)),
                Poll::Pending => return Poll::Pending,
            }
        }
    }
}

impl AsyncWrite for ShapedTlsStream {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &[u8],
    ) -> Poll<io::Result<usize>> {
        if let Poll::Pending = self.drain_write_buf(cx)? {
            return Poll::Pending;
        }
        let n = self.conn.writer().write(buf)?;
        while self.conn.wants_write() {
            let this = &mut *self;
            this.conn.write_tls(&mut this.write_buf)?;
        }
        let _ = self.drain_write_buf(cx)?;
        Poll::Ready(Ok(n))
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        while self.conn.wants_write() {
            let this = &mut *self;
            this.conn.write_tls(&mut this.write_buf)?;
        }
        match self.drain_write_buf(cx) {
            Poll::Ready(Ok(())) => Pin::new(&mut self.tcp).poll_flush(cx),
            other => other,
        }
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        self.conn.send_close_notify();
        while self.conn.wants_write() {
            let this = &mut *self;
            this.conn.write_tls(&mut this.write_buf)?;
        }
        match self.drain_write_buf(cx) {
            Poll::Ready(Ok(())) => Pin::new(&mut self.tcp).poll_shutdown(cx),
            other => other,
        }
    }
}
