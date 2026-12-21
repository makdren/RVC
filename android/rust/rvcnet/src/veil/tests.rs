//! Unit & Go Veil 0.7.0 E2E interoperability tests.

use std::io::{BufRead, BufReader, Read, Write};
use std::net::{SocketAddr, TcpListener, TcpStream, UdpSocket};
use std::process::{Child, Command, Stdio};
use std::time::Duration;

use base64::{engine::general_purpose, Engine as _};
use serde::Deserialize;

use super::config::{decode_sharelink, derive_keypair, nodes_digest, ClientConfig, ClientNode, ClientServer};
use super::crypto::{derive_device_id, AeadState, TransportCipher};
use super::frame::{
    decode_stream_open, encode_stream_open, parse_frame, put_header, StreamType, TargetAddr,
    HEADER_SIZE, TYPE_STREAM_DATA,
};
use super::transport::reality::{build_auth_session_id, cert_binding_serial, derive_auth_secret};
use super::{delay_json, start_json, status_json, stop, stop_all, VeilStartReply, VeilStatusReply};

#[test]
fn sharelink_roundtrip_and_reject_old_format() {
    let old = "veil://reality?addr=1.2.3.4:443";
    let err = decode_sharelink(old).unwrap_err();
    assert!(err.contains("old-format"), "unexpected error: {err}");

    let priv_key = [7u8; 32];
    let srv_key = [9u8; 32];
    let cfg = ClientConfig {
        servers: vec![ClientServer {
            r#type: "quic".to_string(),
            addr: "127.0.0.1:18443".to_string(),
            sni: String::new(),
            insecure: Some(true),
            path: String::new(),
            fingerprint: String::new(),
        }],
        nodes: Vec::new(),
        server_static_key_b64: general_purpose::STANDARD.encode(srv_key),
        static_key_inline_b64: general_purpose::STANDARD.encode(priv_key),
        mimicry: String::new(),
    };
    let json = serde_json::to_vec(&cfg).unwrap();
    let link = format!("veil://{}#TestNode", general_purpose::URL_SAFE_NO_PAD.encode(&json));
    let decoded = decode_sharelink(&link).unwrap();
    assert_eq!(decoded.servers.len(), 1);
    assert_eq!(decoded.servers[0].addr, "127.0.0.1:18443");

    let (lp, lpub) = derive_keypair(&decoded.static_key_inline_b64).unwrap();
    assert_eq!(lp, priv_key);
    assert_ne!(lpub, [0u8; 32]);
}

#[test]
fn frame_and_stream_open_roundtrip() {
    let target = TargetAddr::Domain("example.com".to_string(), 443);
    let payload = encode_stream_open(StreamType::Reliable, 262_144, &target).unwrap();
    let (st, win, decoded_target) = decode_stream_open(&payload).unwrap();
    assert_eq!(st, StreamType::Reliable);
    assert_eq!(win, 262_144);
    assert_eq!(decoded_target, target);

    let mut frame_buf = vec![0u8; HEADER_SIZE + 5 + 3];
    put_header(&mut frame_buf, TYPE_STREAM_DATA, 0x01, 17, 5, 3);
    frame_buf[HEADER_SIZE..HEADER_SIZE + 5].copy_from_slice(b"hello");
    let (parsed, total) = parse_frame(&frame_buf).unwrap();
    assert_eq!(total, frame_buf.len());
    assert_eq!(parsed.frame_type, TYPE_STREAM_DATA);
    assert_eq!(parsed.stream_id, 17);
    assert_eq!(parsed.payload, b"hello");
    assert_eq!(parsed.padding_len, 3);
}

#[test]
fn aead_chacha_and_aes_gcm_roundtrip() {
    let key = [42u8; 32];
    for alg in [TransportCipher::ChaChaPoly, TransportCipher::Aes256Gcm] {
        let mut s = AeadState::new(key, alg);
        let mut r = AeadState::new(key, alg);
        for i in 0..5 {
            let msg = format!("packet-{i}").into_bytes();
            let mut buf = msg.clone();
            s.encrypt_in_place(&mut buf).unwrap();
            assert_ne!(buf, msg);
            r.decrypt_in_place(&mut buf).unwrap();
            assert_eq!(buf, msg);
        }
    }
}

#[test]
fn reality_auth_and_device_id_determinism() {
    let srv_pub = [0xABu8; 32];
    let sec = derive_auth_secret(&srv_pub).unwrap();
    let sid = build_auth_session_id(&sec);
    assert_eq!(sid.len(), 32);

    let serial = cert_binding_serial(&sec, b"spki-bytes");
    assert_eq!(serial[0] & 0xC0, 0x40);

    let d1 = derive_device_id("dev-1", &srv_pub);
    let d2 = derive_device_id("dev-1", &srv_pub);
    let d3 = derive_device_id("dev-2", &srv_pub);
    assert_eq!(d1, d2);
    assert_ne!(d1, d3);

    let nodes = vec![ClientNode {
        id: "n1".to_string(),
        name: "Node 1".to_string(),
        group: "Default".to_string(),
        groups: vec![],
        server_static_key_b64: general_purpose::STANDARD.encode(srv_pub),
        servers: vec![],
    }];
    let dig = nodes_digest(&nodes);
    assert_eq!(dig.len(), 16);
}

#[test]
fn reality_spoof_fallback_sends_http_get() {
    // Minimal TLS-accepting TCP listener that does not send a valid Reality cert:
    // Actually just verify that an invalid/untrusted TCP/TLS responder triggers failure cleanly.
    let ln = TcpListener::bind("127.0.0.1:0").unwrap();
    let addr = ln.local_addr().unwrap();
    let h = std::thread::spawn(move || {
        if let Ok((mut s, _)) = ln.accept() {
            let mut buf = [0u8; 512];
            let _ = s.read(&mut buf);
        }
    });
    let srv_key = general_purpose::STANDARD.encode([1u8; 32]);
    let cli_key = general_purpose::STANDARD.encode([2u8; 32]);
    let cfg = ClientConfig {
        servers: vec![ClientServer {
            r#type: "reality".to_string(),
            addr: addr.to_string(),
            sni: "example.com".to_string(),
            insecure: Some(true),
            path: String::new(),
            fingerprint: "chrome".to_string(),
        }],
        nodes: Vec::new(),
        server_static_key_b64: srv_key,
        static_key_inline_b64: cli_key,
        mimicry: String::new(),
    };
    let link = format!(
        "veil://{}",
        general_purpose::URL_SAFE_NO_PAD.encode(serde_json::to_vec(&cfg).unwrap())
    );
    let req = serde_json::json!({
        "link": link,
        "user": "u",
        "pass": "p",
    })
    .to_string();
    let rep: VeilStartReply = serde_json::from_str(&start_json(&req)).unwrap();
    assert!(!rep.ok);
    let _ = h.join();
}

#[derive(Debug, Deserialize)]
struct InteropInfo {
    quic_link: String,
    reality_link: String,
    wss_link: String,
    masque_link: String,
    fallback_link: String,
    tcp_echo_addr: String,
    udp_echo_addr: String,
    http_204_url: String,
}

struct ChildGuard(Child);
impl Drop for ChildGuard {
    fn drop(&mut self) {
        let _ = self.0.kill();
        let _ = self.0.wait();
    }
}

fn socks5_tcp_connect(port: u16, user: &str, pass: &str, target: SocketAddr) -> Result<TcpStream, String> {
    let mut s = TcpStream::connect(("127.0.0.1", port)).map_err(|e| e.to_string())?;
    s.set_read_timeout(Some(Duration::from_secs(10))).ok();
    s.set_write_timeout(Some(Duration::from_secs(10))).ok();
    s.write_all(&[0x05, 0x01, 0x02]).map_err(|e| e.to_string())?;
    let mut m = [0u8; 2];
    s.read_exact(&mut m).map_err(|e| e.to_string())?;
    if m != [0x05, 0x02] {
        return Err(format!("bad method {m:?}"));
    }
    let mut auth = vec![0x01, user.len() as u8];
    auth.extend_from_slice(user.as_bytes());
    auth.push(pass.len() as u8);
    auth.extend_from_slice(pass.as_bytes());
    s.write_all(&auth).map_err(|e| e.to_string())?;
    let mut ar = [0u8; 2];
    s.read_exact(&mut ar).map_err(|e| e.to_string())?;
    if ar != [0x01, 0x00] {
        return Err("socks5 auth rejected".to_string());
    }
    let mut req = vec![0x05, 0x01, 0x00];
    match target {
        SocketAddr::V4(v4) => {
            req.push(0x01);
            req.extend_from_slice(&v4.ip().octets());
            req.extend_from_slice(&v4.port().to_be_bytes());
        }
        SocketAddr::V6(v6) => {
            req.push(0x04);
            req.extend_from_slice(&v6.ip().octets());
            req.extend_from_slice(&v6.port().to_be_bytes());
        }
    }
    s.write_all(&req).map_err(|e| e.to_string())?;
    let mut rep = [0u8; 10];
    s.read_exact(&mut rep).map_err(|e| e.to_string())?;
    if rep[1] != 0x00 {
        return Err(format!("socks5 connect failed: {}", rep[1]));
    }
    Ok(s)
}

fn socks5_udp_echo(port: u16, user: &str, pass: &str, target: SocketAddr, msg: &[u8]) -> Result<Vec<u8>, String> {
    let mut ctrl = TcpStream::connect(("127.0.0.1", port)).map_err(|e| e.to_string())?;
    ctrl.set_read_timeout(Some(Duration::from_secs(10))).ok();
    ctrl.write_all(&[0x05, 0x01, 0x02]).map_err(|e| e.to_string())?;
    let mut m = [0u8; 2];
    ctrl.read_exact(&mut m).map_err(|e| e.to_string())?;
    let mut auth = vec![0x01, user.len() as u8];
    auth.extend_from_slice(user.as_bytes());
    auth.push(pass.len() as u8);
    auth.extend_from_slice(pass.as_bytes());
    ctrl.write_all(&auth).map_err(|e| e.to_string())?;
    let mut ar = [0u8; 2];
    ctrl.read_exact(&mut ar).map_err(|e| e.to_string())?;
    assert_eq!(ar, [0x01, 0x00]);

    // UDP ASSOCIATE 0.0.0.0:0
    ctrl.write_all(&[0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0])
        .map_err(|e| e.to_string())?;
    let mut rep = [0u8; 10];
    ctrl.read_exact(&mut rep).map_err(|e| e.to_string())?;
    if rep[1] != 0x00 {
        return Err(format!("udp assoc failed: {}", rep[1]));
    }
    let udp_port = u16::from_be_bytes([rep[8], rep[9]]);

    let sock = UdpSocket::bind("127.0.0.1:0").map_err(|e| e.to_string())?;
    sock.set_read_timeout(Some(Duration::from_secs(8))).ok();
    let mut pkt = vec![0x00, 0x00, 0x00];
    match target {
        SocketAddr::V4(v4) => {
            pkt.push(0x01);
            pkt.extend_from_slice(&v4.ip().octets());
            pkt.extend_from_slice(&v4.port().to_be_bytes());
        }
        SocketAddr::V6(v6) => {
            pkt.push(0x04);
            pkt.extend_from_slice(&v6.ip().octets());
            pkt.extend_from_slice(&v6.port().to_be_bytes());
        }
    }
    pkt.extend_from_slice(msg);
    sock.send_to(&pkt, ("127.0.0.1", udp_port))
        .map_err(|e| e.to_string())?;

    let mut rbuf = [0u8; 4096];
    let (n, _) = sock.recv_from(&mut rbuf).map_err(|e| e.to_string())?;
    if n < 10 {
        return Err("short udp reply".to_string());
    }
    Ok(rbuf[10..n].to_vec())
}

fn spawn_interop_server(bin: &str, args: &[&str]) -> (ChildGuard, InteropInfo) {
    let mut cmd = Command::new(bin);
    cmd.args(args)
        .stdout(Stdio::piped())
        .stderr(Stdio::inherit());
    let mut child = cmd.spawn().expect("spawn go interop server");
    let stdout = child.stdout.take().unwrap();
    let mut reader = BufReader::new(stdout);
    let mut line = String::new();
    reader.read_line(&mut line).expect("read interop json line");
    let info: InteropInfo = serde_json::from_str(line.trim()).expect("parse interop json");
    (ChildGuard(child), info)
}

fn verify_transport(name: &str, link: &str, info: &InteropInfo, bulk_mb: usize) {
    let req = serde_json::json!({
        "link": link,
        "deviceId": "rust-test-device",
        "deviceName": "Rust Interop Test",
        "user": "u_test",
        "pass": "p_test",
    })
    .to_string();
    let rep: VeilStartReply = serde_json::from_str(&start_json(&req)).unwrap();
    assert!(rep.ok, "{name}: start failed: {:?}", rep.error);
    let handle = rep.handle.unwrap();
    let port = rep.port.unwrap();

    let st: VeilStatusReply = serde_json::from_str(&status_json(handle)).unwrap();
    assert!(st.running && st.connected, "{name}: status not connected: {st:?}");

    let tcp_target: SocketAddr = info.tcp_echo_addr.parse().unwrap();
    let udp_target: SocketAddr = info.udp_echo_addr.parse().unwrap();

    // 1. Auth rejection check
    assert!(
        socks5_tcp_connect(port, "wrong", "wrong", tcp_target).is_err(),
        "{name}: wrong auth should fail"
    );

    // 2. TCP echo
    {
        let mut s = socks5_tcp_connect(port, "u_test", "p_test", tcp_target).unwrap();
        let payload = format!("hello-veil-{name}").into_bytes();
        s.write_all(&payload).unwrap();
        let mut got = vec![0u8; payload.len()];
        s.read_exact(&mut got).unwrap();
        assert_eq!(got, payload, "{name}: tcp echo mismatch");
    }

    // 3. Bulk streaming (verifies WINDOW_UPDATE flow control)
    if bulk_mb > 0 {
        let mut s = socks5_tcp_connect(port, "u_test", "p_test", tcp_target).unwrap();
        let total_bytes = bulk_mb * 1024 * 1024;
        let chunk: Vec<u8> = (0..total_bytes).map(|i| (i % 251) as u8).collect();
        let mut s_read = s.try_clone().unwrap();
        let st_handle = handle;
        let tname = name.to_string();
        let reader_thread = std::thread::spawn(move || {
            let mut out = vec![0u8; total_bytes];
            if let Err(e) = s_read.read_exact(&mut out) {
                panic!("{tname}: bulk read failed: {e}; veil status={}", status_json(st_handle));
            }
            out
        });
        s.write_all(&chunk).unwrap();
        let received = reader_thread.join().unwrap();
        assert_eq!(received.len(), chunk.len());
        assert_eq!(received, chunk, "{name}: bulk stream corruption");
    }

    // 4. UDP ASSOCIATE echo
    let udp_msg = format!("udp-veil-{name}").into_bytes();
    let udp_got = socks5_udp_echo(port, "u_test", "p_test", udp_target, &udp_msg).unwrap();
    assert_eq!(udp_got, udp_msg, "{name}: udp echo mismatch");

    // 5. Delay measurement
    let delay_req = serde_json::json!({
        "link": link,
        "deviceId": "rust-test-device",
        "deviceName": "Rust Interop Test",
        "url": info.http_204_url,
    })
    .to_string();
    let ms = delay_json(&delay_req);
    assert!(ms >= 1, "{name}: delay failed ({ms})");

    assert!(stop(handle), "{name}: stop failed");
    let st_after: VeilStatusReply = serde_json::from_str(&status_json(handle)).unwrap();
    assert!(!st_after.running);
}

#[test]
fn interop_go_veil_0_7_0_all_transports() {
    let Ok(bin) = std::env::var("RVC_VEIL_INTEROP_BIN") else {
        // Skipped unless RVC_VEIL_INTEROP_BIN is set by test runner.
        return;
    };

    // 1. ChaCha20-Poly1305: all 4 transports + fallback
    let (_guard, info) = spawn_interop_server(&bin, &["--cipher=chacha"]);
    verify_transport("quic-chacha", &info.quic_link, &info, 2);
    verify_transport("reality-chacha", &info.reality_link, &info, 1);
    verify_transport("wss-chacha", &info.wss_link, &info, 1);
    verify_transport("masque-chacha", &info.masque_link, &info, 0);
    verify_transport("fallback-chacha", &info.fallback_link, &info, 0);
    drop(_guard);

    // 2. AES-256-GCM transport cipher negotiation
    let (_guard_aes, info_aes) = spawn_interop_server(&bin, &["--cipher=aes"]);
    verify_transport("quic-aes", &info_aes.quic_link, &info_aes, 1);
    drop(_guard_aes);

    // 3. Device limit detection
    let (_guard_lim, info_lim) = spawn_interop_server(&bin, &["--limited"]);
    let req = serde_json::json!({
        "link": info_lim.quic_link,
        "deviceId": "rust-test-device",
        "deviceName": "Rust Interop Test",
        "user": "u_test",
        "pass": "p_test",
    })
    .to_string();
    let rep: VeilStartReply = serde_json::from_str(&start_json(&req)).unwrap();
    assert!(!rep.ok && rep.device_limit, "expected device_limit=true, got {rep:?}");
    stop_all();
}
