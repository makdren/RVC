//! QUIC transport adapter for VWP/1 (ALPN "h3", 16 MiB stream / 24 MiB conn windows).

use std::net::SocketAddr;
use std::pin::Pin;
use std::sync::Arc;
use std::task::{Context, Poll};
use std::time::Duration;

use rustls::client::danger::{HandshakeSignatureValid, ServerCertVerified, ServerCertVerifier};
use rustls::pki_types::{CertificateDer, ServerName, UnixTime};
use rustls::{DigitallySignedStruct, SignatureScheme};
use tokio::io::{AsyncRead, AsyncWrite, ReadBuf};

use super::TransportConn;
use crate::veil::win_physical;

const QUIC_ALPN: &[u8] = b"h3";
const DIAL_TIMEOUT: Duration = Duration::from_secs(15);

#[derive(Debug)]
pub struct InsecureVerifier;

impl ServerCertVerifier for InsecureVerifier {
    fn verify_server_cert(
        &self,
        _end_entity: &CertificateDer<'_>,
        _intermediates: &[CertificateDer<'_>],
        _server_name: &ServerName<'_>,
        _ocsp_response: &[u8],
        _now: UnixTime,
    ) -> Result<ServerCertVerified, rustls::Error> {
        Ok(ServerCertVerified::assertion())
    }

    fn verify_tls12_signature(
        &self,
        _message: &[u8],
        _cert: &CertificateDer<'_>,
        _dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, rustls::Error> {
        Ok(HandshakeSignatureValid::assertion())
    }

    fn verify_tls13_signature(
        &self,
        _message: &[u8],
        _cert: &CertificateDer<'_>,
        _dss: &DigitallySignedStruct,
    ) -> Result<HandshakeSignatureValid, rustls::Error> {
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

pub fn default_transport_config() -> quinn::TransportConfig {
    let mut cfg = quinn::TransportConfig::default();
    cfg.max_idle_timeout(Some(Duration::from_secs(90).try_into().unwrap()));
    cfg.keep_alive_interval(Some(Duration::from_secs(15)));
    cfg.stream_receive_window((16u32 << 20).into());
    cfg.receive_window((24u32 << 20).into());
    cfg.max_concurrent_bidi_streams(1024u32.into());
    cfg.max_concurrent_uni_streams(0u32.into());
    cfg
}

pub fn quic_client_config(
    sni_alpn: Vec<Vec<u8>>,
    insecure: bool,
) -> Result<quinn::ClientConfig, String> {
    #[allow(deprecated)]
    let provider = Arc::new(rustls::crypto::ring::default_provider());
    let builder = rustls::ClientConfig::builder_with_provider(provider)
        .with_protocol_versions(&[&rustls::version::TLS13])
        .map_err(|e| format!("quic tls versions: {e}"))?;

    let mut tls = if insecure {
        builder
            .dangerous()
            .with_custom_certificate_verifier(Arc::new(InsecureVerifier))
            .with_no_client_auth()
    } else {
        let mut roots = rustls::RootCertStore::empty();
        roots.add_parsable_certificates(webpki_root_certs::TLS_SERVER_ROOT_CERTS.iter().cloned());
        builder.with_root_certificates(roots).with_no_client_auth()
    };
    tls.alpn_protocols = sni_alpn;

    let quic_tls = quinn::crypto::rustls::QuicClientConfig::try_from(tls)
        .map_err(|e| format!("quic crypto config: {e}"))?;
    let mut client_cfg = quinn::ClientConfig::new(Arc::new(quic_tls));
    client_cfg.transport_config(Arc::new(default_transport_config()));
    Ok(client_cfg)
}

pub struct QuinnBiStream {
    pub send: quinn::SendStream,
    pub recv: quinn::RecvStream,
    pub conn: quinn::Connection,
    pub _endpoint: Option<quinn::Endpoint>,
}

impl Drop for QuinnBiStream {
    fn drop(&mut self) {
        let _ = self.send.finish();
        let conn = self.conn.clone();
        if let Ok(handle) = tokio::runtime::Handle::try_current() {
            handle.spawn(async move {
                tokio::time::sleep(Duration::from_millis(100)).await;
                conn.close(0u32.into(), b"");
            });
        } else {
            conn.close(0u32.into(), b"");
        }
    }
}

impl AsyncRead for QuinnBiStream {
    fn poll_read(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &mut ReadBuf<'_>,
    ) -> Poll<std::io::Result<()>> {
        Pin::new(&mut self.recv).poll_read(cx, buf)
    }
}

impl AsyncWrite for QuinnBiStream {
    fn poll_write(
        mut self: Pin<&mut Self>,
        cx: &mut Context<'_>,
        buf: &[u8],
    ) -> Poll<std::io::Result<usize>> {
        Pin::new(&mut self.send).poll_write(cx, buf).map_err(std::io::Error::other)
    }

    fn poll_flush(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<std::io::Result<()>> {
        Pin::new(&mut self.send).poll_flush(cx).map_err(std::io::Error::other)
    }

    fn poll_shutdown(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<std::io::Result<()>> {
        Pin::new(&mut self.send).poll_shutdown(cx).map_err(std::io::Error::other)
    }
}

pub async fn dial(addr: &str, adapter: Option<&str>) -> Result<TransportConn, String> {
    let target: SocketAddr = tokio::time::timeout(DIAL_TIMEOUT, tokio::net::lookup_host(addr))
        .await
        .map_err(|_| "quic: dns lookup timed out".to_string())?
        .map_err(|e| format!("quic: resolve {addr}: {e}"))?
        .next()
        .ok_or_else(|| format!("quic: no addresses for {addr}"))?;

    let udp = win_physical::bind_udp_for(target, adapter)
        .map_err(|e| format!("quic: bind udp: {e}"))?;

    let runtime = Arc::new(quinn::TokioRuntime);
    let mut endpoint = quinn::Endpoint::new(
        quinn::EndpointConfig::default(),
        None,
        udp,
        runtime,
    )
    .map_err(|e| format!("quic: endpoint: {e}"))?;
    endpoint.set_default_client_config(quic_client_config(vec![QUIC_ALPN.to_vec()], true)?);

    let host = addr
        .rsplit_once(':')
        .map(|(h, _)| h.trim_matches(|c| c == '[' || c == ']'))
        .filter(|h| !h.is_empty() && h.parse::<std::net::IpAddr>().is_err())
        .unwrap_or("localhost");

    let conn = tokio::time::timeout(DIAL_TIMEOUT, async {
        let connecting = endpoint
            .connect(target, host)
            .map_err(|e| format!("quic connect: {e}"))?;
        connecting.await.map_err(|e| format!("quic handshake: {e}"))
    })
    .await
    .map_err(|_| "quic: dial timed out".to_string())??;

    let (send, recv) = conn
        .open_bi()
        .await
        .map_err(|e| format!("quic open stream: {e}"))?;

    Ok(TransportConn {
        stream: Box::pin(QuinnBiStream {
            send,
            recv,
            conn,
            _endpoint: Some(endpoint),
        }),
        remote: target.to_string(),
    })
}
