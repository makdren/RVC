//! TLS-Reality transport adapter for VWP/1:
//! - SessionID HMAC-SHA256 auth tag (`VEIL-REALITY-V1\0`)
//! - Certificate binding serial verification (`VEIL-REALITY-CERT-V1\0`)
//! - Active-spoofing browser mimicry fallback (`GET /` over h2 or HTTP/1.1)

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use hmac::{Hmac, Mac};
use rand::RngCore;
use sha2::{Digest, Sha256};
use shaped_rustls::client::danger::{HandshakeSignatureValid, ServerCertVerified, ServerCertVerifier};
use shaped_rustls::pki_types::{CertificateDer, ServerName, UnixTime};
use shaped_rustls::client::Resumption;
use shaped_rustls::{ClientConfig, DigitallySignedStruct, SignatureScheme};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use x509_parser::prelude::FromDer;

use super::utls::{Fingerprint, ShapedTlsStream, VeilClientHelloCustomizer};
use super::TransportConn;
use crate::veil::win_physical;

const TIME_BUCKET_SECONDS: u64 = 60;
const DIAL_TIMEOUT: Duration = Duration::from_secs(20);

#[derive(Debug, Clone)]
pub struct RealityConfig {
    pub secret: [u8; 32],
    pub sni: String,
    pub fingerprint: Fingerprint,
}

pub fn derive_auth_secret(server_static_pub: &[u8]) -> Result<[u8; 32], String> {
    if server_static_pub.len() < 16 {
        return Err("realitytr: auth secret too short".to_string());
    }
    let mut h = Sha256::new();
    h.update(b"VEIL-REALITY-V1\0");
    h.update(server_static_pub);
    Ok(h.finalize().into())
}

pub fn build_auth_session_id(secret: &[u8; 32]) -> [u8; 32] {
    let mut out = [0u8; 32];
    rand::thread_rng().fill_bytes(&mut out[..16]);
    let bucket = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
        / TIME_BUCKET_SECONDS;
    let mut mac = <Hmac<Sha256> as Mac>::new_from_slice(secret).expect("hmac key");
    mac.update(&out[..16]);
    mac.update(&bucket.to_be_bytes());
    let tag = mac.finalize().into_bytes();
    out[16..].copy_from_slice(&tag[..16]);
    out
}

pub fn cert_binding_serial(secret: &[u8; 32], spki_der: &[u8]) -> [u8; 16] {
    let mut mac = <Hmac<Sha256> as Mac>::new_from_slice(secret).expect("hmac key");
    mac.update(b"VEIL-REALITY-CERT-V1\0");
    mac.update(spki_der);
    let full = mac.finalize().into_bytes();
    let mut sum = [0u8; 16];
    sum.copy_from_slice(&full[..16]);
    sum[0] = (sum[0] & 0x7f) | 0x40;
    sum
}

pub fn verify_binding(secret: &[u8; 32], leaf_der: &[u8], total_certs: usize) -> bool {
    let Ok((_, cert)) = x509_parser::certificate::X509Certificate::from_der(leaf_der) else {
        return false;
    };
    let expected = cert_binding_serial(secret, cert.public_key().raw);
    let raw_serial = cert.raw_serial();
    let trimmed = if raw_serial.first() == Some(&0) && raw_serial.len() > 1 {
        &raw_serial[1..]
    } else {
        raw_serial
    };
    if trimmed == expected {
        return true;
    }
    // Legacy self-signed serial == 1
    total_certs == 1 && trimmed == [1u8]
}

#[derive(Debug)]
struct RealityCertVerifier {
    secret: [u8; 32],
    spoofed: Arc<AtomicBool>,
}

impl ServerCertVerifier for RealityCertVerifier {
    fn verify_server_cert(
        &self,
        end_entity: &CertificateDer<'_>,
        intermediates: &[CertificateDer<'_>],
        _server_name: &ServerName<'_>,
        _ocsp_response: &[u8],
        _now: UnixTime,
    ) -> Result<ServerCertVerified, shaped_rustls::Error> {
        if !verify_binding(&self.secret, end_entity.as_ref(), 1 + intermediates.len()) {
            self.spoofed.store(true, Ordering::Relaxed);
        }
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

pub async fn dial(
    addr: &str,
    cfg: &RealityConfig,
    adapter: Option<&str>,
) -> Result<TransportConn, String> {
    if cfg.sni.is_empty() {
        return Err("realitytr: SNI is required".to_string());
    }
    let tcp = win_physical::connect_tcp(addr, DIAL_TIMEOUT, adapter)
        .await
        .map_err(|e| format!("realitytr: tcp dial: {e}"))?;
    let remote = tcp
        .peer_addr()
        .map(|a| a.to_string())
        .unwrap_or_else(|_| addr.to_string());

    let session_id = build_auth_session_id(&cfg.secret);
    let spoofed = Arc::new(AtomicBool::new(false));

    let provider = Arc::new(shaped_rustls::crypto::ring::default_provider());
    let mut tls_cfg = ClientConfig::builder_with_provider(provider)
        .with_protocol_versions(&[&shaped_rustls::version::TLS13, &shaped_rustls::version::TLS12])
        .map_err(|e| format!("realitytr: tls versions: {e}"))?
        .dangerous()
        .with_custom_certificate_verifier(Arc::new(RealityCertVerifier {
            secret: cfg.secret,
            spoofed: spoofed.clone(),
        }))
        .with_no_client_auth();

    tls_cfg.resumption = Resumption::disabled();
    tls_cfg.alpn_protocols = vec![b"h2".to_vec(), b"http/1.1".to_vec()];
    tls_cfg.client_hello_customizer = Some(Arc::new(VeilClientHelloCustomizer {
        session_id: Some(session_id),
    }));

    let tls_stream = tokio::time::timeout(
        DIAL_TIMEOUT,
        ShapedTlsStream::connect(tcp, Arc::new(tls_cfg), &cfg.sni),
    )
    .await
    .map_err(|_| "realitytr: tls handshake timed out".to_string())??;

    if spoofed.load(Ordering::Relaxed) {
        let ua = cfg.fingerprint.user_agent();
        let _ = tokio::time::timeout(
            Duration::from_secs(8),
            browse_like_a_client(tls_stream, &cfg.sni, ua),
        )
        .await;
        return Err("realitytr: server certificate is not ours — handshake intercepted or relayed".to_string());
    }

    Ok(TransportConn {
        stream: Box::pin(tls_stream),
        remote,
    })
}

async fn browse_like_a_client(mut stream: ShapedTlsStream, host: &str, user_agent: &str) {
    let is_h2 = stream.negotiated_alpn() == Some(b"h2");
    if is_h2 {
        if let Ok((mut send_req, conn)) = h2::client::handshake(stream).await {
            tokio::spawn(async move {
                let _ = conn.await;
            });
            if let Ok(req) = http::Request::builder()
                .method(http::Method::GET)
                .uri(format!("https://{host}/"))
                .header("user-agent", user_agent)
                .header(
                    "accept",
                    "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
                )
                .header("accept-language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .body(())
            {
                if let Ok((resp_fut, _)) = send_req.send_request(req, true) {
                    if let Ok(resp) = resp_fut.await {
                        let mut body = resp.into_body();
                        let mut read = 0usize;
                        while read < 256 * 1024 {
                            match body.data().await {
                                Some(Ok(chunk)) => {
                                    read += chunk.len();
                                    let _ = body.flow_control().release_capacity(chunk.len());
                                }
                                _ => break,
                            }
                        }
                    }
                }
            }
        }
    } else {
        let req = format!(
            "GET / HTTP/1.1\r\nHost: {host}\r\nUser-Agent: {user_agent}\r\nAccept: text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8\r\nAccept-Language: ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7\r\nConnection: close\r\n\r\n"
        );
        if stream.write_all(req.as_bytes()).await.is_ok() {
            let _ = stream.flush().await;
            let mut buf = [0u8; 4096];
            let mut total = 0usize;
            while total < 256 * 1024 {
                match stream.read(&mut buf).await {
                    Ok(0) | Err(_) => break,
                    Ok(n) => total += n,
                }
            }
        }
    }
}
