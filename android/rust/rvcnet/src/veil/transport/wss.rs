//! WebSocket-over-TLS transport adapter for VWP/1.

use std::io;
use std::pin::Pin;
use std::sync::Arc;
use std::task::{Context, Poll};
use std::time::Duration;

use futures_util::{Sink, Stream};
use shaped_rustls::client::danger::{HandshakeSignatureValid, ServerCertVerified, ServerCertVerifier};
use shaped_rustls::pki_types::{CertificateDer, ServerName, UnixTime};
use shaped_rustls::{ClientConfig, DigitallySignedStruct, RootCertStore, SignatureScheme};
use tokio::io::{AsyncRead, AsyncWrite, ReadBuf};
use tokio_tungstenite::tungstenite::client::IntoClientRequest;
use tokio_tungstenite::tungstenite::Message;
use tokio_tungstenite::WebSocketStream;

use super::utls::{Fingerprint, ShapedTlsStream, VeilClientHelloCustomizer};
use super::TransportConn;
use crate::veil::win_physical;

const DIAL_TIMEOUT: Duration = Duration::from_secs(20);

#[derive(Debug, Clone)]
pub struct WssConfig {
    pub sni: String,
    pub path: String,
    pub insecure: bool,
    pub fingerprint: Fingerprint,
}

#[derive(Debug)]
struct ShapedInsecureVerifier;

impl ServerCertVerifier for ShapedInsecureVerifier {
    fn verify_server_cert(
        &self,
        _end_entity: &CertificateDer<'_>,
        _intermediates: &[CertificateDer<'_>],
        _server_name: &ServerName<'_>,
        _ocsp_response: &[u8],
        _now: UnixTime,
    ) -> Result<ServerCertVerified, shaped_rustls::Error> {
        Ok(ServerCertVerified::assertion())
    }

    fn verify_tls12_signature(
        &self,
        _message: &[u8],
        _cert: &CertificateDer<'_>,
        _dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, shaped_rustls::Error> {
        Ok(HandshakeSignatureValid::assertion())
    }

    fn verify_tls13_signature(
        &self,
        _message: &[u8],
        _cert: &CertificateDer<'_>,
        _dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, shaped_rustls::Error> {
        Ok(HandshakeSignatureValid::assertion())
    }

    fn supported_verify_schemes(&self) -> Vec<SignatureScheme> {
        vec![
            SignatureScheme::RSA_PKCS1_SHA256,
            SignatureScheme::ECDSA_NISTP256_SHA256,
            SignatureScheme::RSA_PKCS1_SHA384,
            SignatureScheme::ECDSA_NISTP384_SHA384,
            SignatureScheme::RSA_PSS_SHA256,
            SignatureScheme::RSA_PSS_SHA384,
            SignatureScheme::RSA_PSS_SHA512,
            SignatureScheme::ED25519,
        ]
    }
}

pub struct WssConn {
    ws: WebSocketStream<ShapedTlsStream>,
    read_buf: Vec<u8>,
    read_pos: usize,
    eof: bool,
}

impl AsyncRead for WssConn {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<io::Result<()>> {
        loop {
            if self.read_pos < self.read_buf.len() {
                let avail = &self.read_buf[self.read_pos..];
                let n = avail.len().min(buf.remaining());
                buf.put_slice(&avail[..n]);
                self.read_pos += n;
                if self.read_pos >= self.read_buf.len() {
                    self.read_buf.clear();
                    self.read_pos = 0;
                }
                return Poll::Ready(Ok(()));
            }
            if self.eof {
                return Poll::Ready(Ok(()));
            }
            match Pin::new(&mut self.ws).poll_next(cx) {
                Poll::Ready(Some(Ok(Message::Binary(data)))) => {
                    self.read_buf = data.to_vec();
                    self.read_pos = 0;
                }
                Poll::Ready(Some(Ok(Message::Text(txt)))) => {
                    self.read_buf = txt.as_bytes().to_vec();
                    self.read_pos = 0;
                }
                Poll::Ready(Some(Ok(Message::Close(_)))) | Poll::Ready(None) => {
                    self.eof = true;
                    return Poll::Ready(Ok(()));
                }
                Poll::Ready(Some(Ok(_))) => {
                    // Ping/Pong/Frame handled by tungstenite
                    continue;
                }
                Poll::Ready(Some(Err(e))) => {
                    return Poll::Ready(Err(io::Error::other(e.to_string())));
                }
                Poll::Pending => return Poll::Pending,
            }
        }
    }
}

impl AsyncWrite for WssConn {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &[u8],
    ) -> Poll<io::Result<usize>> {
        match Pin::new(&mut self.ws).poll_ready(cx) {
            Poll::Ready(Ok(())) => {
                Pin::new(&mut self.ws)
                    .start_send(Message::Binary(buf.to_vec().into()))
                    .map_err(|e| io::Error::other(e.to_string()))?;
                Poll::Ready(Ok(buf.len()))
            }
            Poll::Ready(Err(e)) => Poll::Ready(Err(io::Error::other(e.to_string()))),
            Poll::Pending => Poll::Pending,
        }
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.ws)
            .poll_flush(cx)
            .map_err(|e| io::Error::other(e.to_string()))
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<io::Result<()>> {
        Pin::new(&mut self.ws)
            .poll_close(cx)
            .map_err(|e| io::Error::other(e.to_string()))
    }
}

pub async fn dial(
    addr: &str,
    cfg: &WssConfig,
    adapter: Option<&str>,
) -> Result<TransportConn, String> {
    let host = addr
        .rsplit_once(':')
        .map(|(h, _)| h.trim_matches(|c| c == '[' || c == ']'))
        .ok_or_else(|| format!("wsstr: invalid addr {addr}"))?;
    let sni = if cfg.sni.is_empty() { host } else { cfg.sni.as_str() };
    let path = if cfg.path.is_empty() {
        "/"
    } else if cfg.path.starts_with('/') {
        cfg.path.as_str()
    } else {
        // normalize leading slash via format below
        cfg.path.as_str()
    };

    let tcp = win_physical::connect_tcp(addr, DIAL_TIMEOUT, adapter)
        .await
        .map_err(|e| format!("wsstr: tcp dial: {e}"))?;
    let remote = tcp
        .peer_addr()
        .map(|a| a.to_string())
        .unwrap_or_else(|_| addr.to_string());

    let provider = Arc::new(shaped_rustls::crypto::ring::default_provider());
    let builder = ClientConfig::builder_with_provider(provider)
        .with_protocol_versions(&[&shaped_rustls::version::TLS13, &shaped_rustls::version::TLS12])
        .map_err(|e| format!("wsstr: tls versions: {e}"))?;

    let mut tls_cfg = if cfg.insecure {
        builder
            .dangerous()
            .with_custom_certificate_verifier(Arc::new(ShapedInsecureVerifier))
            .with_no_client_auth()
    } else {
        let mut roots = RootCertStore::empty();
        roots.add_parsable_certificates(
            webpki_root_certs::TLS_SERVER_ROOT_CERTS
                .iter()
                .map(|c| CertificateDer::from(c.as_ref().to_vec())),
        );
        builder.with_root_certificates(roots).with_no_client_auth()
    };
    tls_cfg.alpn_protocols = vec![b"http/1.1".to_vec()];
    if cfg.fingerprint != Fingerprint::Off {
        tls_cfg.client_hello_customizer = Some(Arc::new(VeilClientHelloCustomizer {
            session_id: None,
        }));
    }

    let tls_stream = tokio::time::timeout(
        DIAL_TIMEOUT,
        ShapedTlsStream::connect(tcp, Arc::new(tls_cfg), sni),
    )
    .await
    .map_err(|_| "wsstr: tls handshake timed out".to_string())??;

    let norm_path = if path.starts_with('/') {
        path.to_string()
    } else {
        format!("/{path}")
    };
    let uri = format!("wss://{addr}{norm_path}");
    let mut req = uri
        .into_client_request()
        .map_err(|e| format!("wsstr: build request: {e}"))?;
    req.headers_mut().insert(
        "Origin",
        format!("https://{sni}")
            .parse()
            .map_err(|e| format!("wsstr: origin header: {e}"))?,
    );
    req.headers_mut().insert(
        "User-Agent",
        cfg.fingerprint
            .user_agent()
            .parse()
            .map_err(|e| format!("wsstr: ua header: {e}"))?,
    );

    let (ws, _) = tokio::time::timeout(
        DIAL_TIMEOUT,
        tokio_tungstenite::client_async(req, tls_stream),
    )
    .await
    .map_err(|_| "wsstr: ws handshake timed out".to_string())?
    .map_err(|e| format!("wsstr: ws dial: {e}"))?;

    Ok(TransportConn {
        stream: Box::pin(WssConn {
            ws,
            read_buf: Vec::new(),
            read_pos: 0,
            eof: false,
        }),
        remote,
    })
}
