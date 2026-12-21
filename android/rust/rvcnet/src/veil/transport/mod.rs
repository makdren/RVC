//! Transport adapters for VWP/1: QUIC, TLS-Reality, WSS, HTTP/3 MASQUE, and staggered Happy Eyeballs fallback.

pub mod fallback;
pub mod masque;
pub mod quic;
pub mod reality;
pub mod utls;
pub mod wss;

use std::pin::Pin;
use std::task::{Context, Poll};
use tokio::io::{AsyncRead, AsyncWrite, ReadBuf};

pub trait TransportIo: AsyncRead + AsyncWrite + Send + Unpin {}
impl<T: AsyncRead + AsyncWrite + Send + Unpin> TransportIo for T {}

pub struct TransportConn {
    pub stream: Pin<Box<dyn TransportIo>>,
    pub remote: String,
}

impl AsyncRead for TransportConn {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<std::io::Result<()>> {
        Pin::new(&mut self.stream).poll_read(cx, buf)
    }
}

impl AsyncWrite for TransportConn {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &[u8],
    ) -> Poll<std::io::Result<usize>> {
        Pin::new(&mut self.stream).poll_write(cx, buf)
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<std::io::Result<()>> {
        Pin::new(&mut self.stream).poll_flush(cx)
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<std::io::Result<()>> {
        Pin::new(&mut self.stream).poll_shutdown(cx)
    }
}

#[derive(Clone)]
pub enum DialerKind {
    Quic,
    Wss(wss::WssConfig),
    Reality(reality::RealityConfig),
    Masque(masque::MasqueConfig),
}

impl DialerKind {
    pub async fn dial(
        &self,
        addr: &str,
        adapter: Option<&str>,
    ) -> Result<TransportConn, String> {
        match self {
            DialerKind::Quic => quic::dial(addr, adapter).await,
            DialerKind::Wss(cfg) => wss::dial(addr, cfg, adapter).await,
            DialerKind::Reality(cfg) => reality::dial(addr, cfg, adapter).await,
            DialerKind::Masque(cfg) => masque::dial(addr, cfg, adapter).await,
        }
    }
}
