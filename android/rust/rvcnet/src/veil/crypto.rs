//! VWP/1 Noise_XK_25519_ChaChaPoly_BLAKE2s handshake, device IDs, and transport AEAD.

use aes_gcm::{aead::AeadInPlace as AesAeadInPlace, Aes256Gcm, KeyInit as AesKeyInit, Nonce as AesNonce};
use blake2::{Blake2s256, Digest as Blake2Digest};
use chacha20poly1305::{ChaCha20Poly1305, Nonce as ChaChaNonce};
use hkdf::Hkdf;
use hmac::{Mac, SimpleHmac};
use rand::RngCore;
use sha2::Sha256;
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt};
use x25519_dalek::{PublicKey, StaticSecret};

const PROTOCOL_NAME: &[u8] = b"Noise_XK_25519_ChaChaPoly_BLAKE2s";
const PROLOGUE: &[u8] = b"VWP/1\x01";
const MAX_HANDSHAKE_MESSAGE: usize = 4096;

const CAPS_VERSION: u8 = 0x01;
const CAP_AESGCM: u8 = 1 << 0;
const CAP_DENY_POLICY: u8 = 1 << 1;
const CAP_DEVICE: u8 = 1 << 2;

const PAD_MSG1_MIN: usize = 180;
const PAD_MSG1_MAX: usize = 560;
const PAD_MSG3_MIN: usize = 40;
const PAD_MSG3_MAX: usize = 380;

const AES_KEY_INFO: &[u8] = b"VWP/1 transport aes-256-gcm";
const MAX_DEVICE_NAME: usize = 64;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum TransportCipher {
    ChaChaPoly,
    Aes256Gcm,
}

impl TransportCipher {
    pub fn as_str(self) -> &'static str {
        match self {
            TransportCipher::ChaChaPoly => "chacha20-poly1305",
            TransportCipher::Aes256Gcm => "aes-256-gcm",
        }
    }
}

#[derive(Debug, Clone)]
pub struct Device {
    pub id: [u8; 16],
    pub name: String,
}

impl Device {
    pub fn from_platform(platform_id: &str, name: &str, user_pub: &[u8; 32]) -> Option<Self> {
        if platform_id.is_empty() {
            return None;
        }
        Some(Self {
            id: derive_device_id(platform_id, user_pub),
            name: name.to_string(),
        })
    }
}

pub fn derive_device_id(platform_id: &str, user_pub: &[u8; 32]) -> [u8; 16] {
    let mut h = <Sha256 as sha2::Digest>::new();
    h.update(b"veil-device-v1");
    h.update(platform_id.as_bytes());
    h.update(user_pub);
    let sum = h.finalize();
    let mut out = [0u8; 16];
    out.copy_from_slice(&sum[..16]);
    out
}

pub fn has_aes_gcm_hardware() -> bool {
    if let Ok(v) = std::env::var("VEIL_CIPHER") {
        let lower = v.trim().to_ascii_lowercase();
        if matches!(lower.as_str(), "chacha" | "chacha20" | "chacha20-poly1305") {
            return false;
        }
        if matches!(lower.as_str(), "aes" | "aesgcm" | "aes-256-gcm") {
            return true;
        }
    }
    #[cfg(any(target_arch = "x86", target_arch = "x86_64"))]
    {
        return std::is_x86_feature_detected!("aes") && std::is_x86_feature_detected!("pclmulqdq");
    }
    #[cfg(target_arch = "aarch64")]
    {
        return std::arch::is_aarch64_feature_detected!("aes")
            && std::arch::is_aarch64_feature_detected!("pmull");
    }
    #[cfg(not(any(target_arch = "x86", target_arch = "x86_64", target_arch = "aarch64")))]
    {
        false
    }
}

pub struct Established {
    pub send_key: [u8; 32],
    pub recv_key: [u8; 32],
    pub cipher: TransportCipher,
}

pub async fn handshake_initiator<S: AsyncRead + AsyncWrite + Unpin>(
    stream: &mut S,
    local_priv: [u8; 32],
    remote_static: [u8; 32],
    device: Option<&Device>,
) -> Result<Established, String> {
    let mut ss = SymmetricState::new();
    ss.mix_hash(PROLOGUE);
    // XK pre-message: <- s
    ss.mix_hash(&remote_static);

    // Msg 1: -> e
    let mut e_bytes = [0u8; 32];
    rand::thread_rng().fill_bytes(&mut e_bytes);
    let e_priv = StaticSecret::from(e_bytes);
    let e_pub = PublicKey::from(&e_priv).to_bytes();

    let mut msg1 = Vec::with_capacity(32 + PAD_MSG1_MAX + 16);
    msg1.extend_from_slice(&e_pub);
    ss.mix_hash(&e_pub);
    let es = e_priv.diffie_hellman(&PublicKey::from(remote_static));
    ss.mix_key(es.as_bytes());
    let pad1_len = rand_range(PAD_MSG1_MIN, PAD_MSG1_MAX);
    let pad1 = vec![0u8; pad1_len];
    ss.encrypt_and_hash(&pad1, &mut msg1)?;
    write_framed(stream, &msg1).await?;

    // Msg 2: <- e, ee
    let msg2 = read_framed(stream).await?;
    if msg2.len() < 32 {
        return Err("xk msg2 too short".to_string());
    }
    let mut re_bytes = [0u8; 32];
    re_bytes.copy_from_slice(&msg2[..32]);
    ss.mix_hash(&re_bytes);
    let re_pub = PublicKey::from(re_bytes);
    let ee = e_priv.diffie_hellman(&re_pub);
    ss.mix_key(ee.as_bytes());
    let offer = ss.decrypt_and_hash(&msg2[32..])?;

    let offer_flags = parse_caps(&offer);
    let mut cipher = TransportCipher::ChaChaPoly;
    let mut selected_flags = 0u8;
    if (offer_flags & CAP_AESGCM) != 0 && has_aes_gcm_hardware() {
        cipher = TransportCipher::Aes256Gcm;
        selected_flags |= CAP_AESGCM;
    }

    let selection = encode_selection(selected_flags, device);
    let pad3_len = rand_range(PAD_MSG3_MIN, PAD_MSG3_MAX);
    let mut msg3_payload = Vec::with_capacity(selection.len() + pad3_len);
    msg3_payload.extend_from_slice(&selection);
    msg3_payload.resize(selection.len() + pad3_len, 0);

    // Msg 3: -> s, se
    let local_secret = StaticSecret::from(local_priv);
    let local_pub = PublicKey::from(&local_secret).to_bytes();
    let mut msg3 = Vec::with_capacity(48 + msg3_payload.len() + 16);
    ss.encrypt_and_hash(&local_pub, &mut msg3)?;
    let se = local_secret.diffie_hellman(&re_pub);
    ss.mix_key(se.as_bytes());
    ss.encrypt_and_hash(&msg3_payload, &mut msg3)?;
    write_framed(stream, &msg3).await?;

    let (send_key, recv_key) = ss.split();
    Ok(Established {
        send_key,
        recv_key,
        cipher,
    })
}

fn parse_caps(b: &[u8]) -> u8 {
    if b.len() < 2 || b[0] != CAPS_VERSION {
        return 0;
    }
    let _ = CAP_DENY_POLICY;
    b[1]
}

fn encode_selection(mut flags: u8, device: Option<&Device>) -> Vec<u8> {
    let mut out = Vec::with_capacity(96);
    if let Some(d) = device {
        flags |= CAP_DEVICE;
        out.push(CAPS_VERSION);
        out.push(flags);
        out.extend_from_slice(&d.id);
        let name = truncate_utf8(&d.name, MAX_DEVICE_NAME);
        out.push(name.len() as u8);
        out.extend_from_slice(name);
    } else {
        out.push(CAPS_VERSION);
        out.push(flags);
    }
    out
}

fn truncate_utf8(s: &str, max_bytes: usize) -> &[u8] {
    let b = s.as_bytes();
    if b.len() <= max_bytes {
        return b;
    }
    let mut cut = max_bytes;
    while cut > 0 && !s.is_char_boundary(cut) {
        cut -= 1;
    }
    &b[..cut]
}

fn rand_range(lo: usize, hi: usize) -> usize {
    if hi <= lo {
        return lo;
    }
    lo + (rand::random::<u32>() as usize % (hi - lo + 1))
}

async fn write_framed<W: AsyncWrite + Unpin>(w: &mut W, msg: &[u8]) -> Result<(), String> {
    if msg.len() > MAX_HANDSHAKE_MESSAGE {
        return Err(format!("handshake message too large: {}", msg.len()));
    }
    let mut out = Vec::with_capacity(2 + msg.len());
    out.extend_from_slice(&(msg.len() as u16).to_be_bytes());
    out.extend_from_slice(msg);
    w.write_all(&out).await.map_err(|e| format!("write handshake: {e}"))?;
    w.flush().await.map_err(|e| format!("flush handshake: {e}"))
}

async fn read_framed<R: AsyncRead + Unpin>(r: &mut R) -> Result<Vec<u8>, String> {
    let mut hdr = [0u8; 2];
    r.read_exact(&mut hdr)
        .await
        .map_err(|e| format!("read handshake header: {e}"))?;
    let n = u16::from_be_bytes(hdr) as usize;
    if n > MAX_HANDSHAKE_MESSAGE {
        return Err(format!("handshake message too large: {n}"));
    }
    let mut buf = vec![0u8; n];
    r.read_exact(&mut buf)
        .await
        .map_err(|e| format!("read handshake body: {e}"))?;
    Ok(buf)
}

type HmacBlake2s = SimpleHmac<Blake2s256>;

struct SymmetricState {
    ck: [u8; 32],
    h: [u8; 32],
    k: Option<[u8; 32]>,
    n: u64,
}

impl SymmetricState {
    fn new() -> Self {
        // PROTOCOL_NAME is 33 bytes (> 32), so Noise hashes it into h.
        let mut hasher = Blake2s256::new();
        hasher.update(PROTOCOL_NAME);
        let h: [u8; 32] = hasher.finalize().into();
        Self { ck: h, h, k: None, n: 0 }
    }

    fn mix_hash(&mut self, data: &[u8]) {
        let mut hasher = Blake2s256::new();
        hasher.update(self.h);
        hasher.update(data);
        self.h = hasher.finalize().into();
    }

    fn mix_key(&mut self, ikm: &[u8]) {
        let (ck, temp_k) = hkdf2(&self.ck, ikm);
        self.ck = ck;
        self.k = Some(temp_k);
        self.n = 0;
    }

    fn encrypt_and_hash(&mut self, plaintext: &[u8], out: &mut Vec<u8>) -> Result<(), String> {
        let start = out.len();
        out.extend_from_slice(plaintext);
        if let Some(key) = self.k {
            let cipher = ChaCha20Poly1305::new((&key).into());
            let nonce = noise_le_nonce(self.n);
            self.n = self.n.checked_add(1).ok_or("noise nonce overflow")?;
            let mut slice = out.split_off(start);
            cipher
                .encrypt_in_place((&nonce).into(), &self.h, &mut slice)
                .map_err(|_| "noise encrypt failed".to_string())?;
            out.extend_from_slice(&slice);
        }
        self.mix_hash(&out[start..]);
        Ok(())
    }

    fn decrypt_and_hash(&mut self, ciphertext: &[u8]) -> Result<Vec<u8>, String> {
        let mut buf = ciphertext.to_vec();
        if let Some(key) = self.k {
            let cipher = ChaCha20Poly1305::new((&key).into());
            let nonce = noise_le_nonce(self.n);
            self.n = self.n.checked_add(1).ok_or("noise nonce overflow")?;
            cipher
                .decrypt_in_place((&nonce).into(), &self.h, &mut buf)
                .map_err(|_| "noise decrypt failed".to_string())?;
        }
        self.mix_hash(ciphertext);
        Ok(buf)
    }

    fn split(&self) -> ([u8; 32], [u8; 32]) {
        hkdf2(&self.ck, &[])
    }
}

fn hkdf2(ck: &[u8; 32], ikm: &[u8]) -> ([u8; 32], [u8; 32]) {
    let mut mac = <HmacBlake2s as Mac>::new_from_slice(ck).expect("hmac key");
    mac.update(ikm);
    let temp: [u8; 32] = mac.finalize().into_bytes().into();

    let mut mac1 = <HmacBlake2s as Mac>::new_from_slice(&temp).expect("hmac temp");
    mac1.update(&[0x01]);
    let o1: [u8; 32] = mac1.finalize().into_bytes().into();

    let mut mac2 = <HmacBlake2s as Mac>::new_from_slice(&temp).expect("hmac temp");
    mac2.update(&o1);
    mac2.update(&[0x02]);
    let o2: [u8; 32] = mac2.finalize().into_bytes().into();
    (o1, o2)
}

#[inline]
fn noise_le_nonce(n: u64) -> [u8; 12] {
    let mut nonce = [0u8; 12];
    nonce[4..].copy_from_slice(&n.to_le_bytes());
    nonce
}

#[inline]
fn noise_be_nonce(n: u64) -> [u8; 12] {
    let mut nonce = [0u8; 12];
    nonce[4..].copy_from_slice(&n.to_be_bytes());
    nonce
}

pub enum AeadState {
    ChaCha { cipher: ChaCha20Poly1305, n: u64 },
    AesGcm { cipher: Aes256Gcm, n: u64 },
}

impl AeadState {
    pub fn new(key: [u8; 32], alg: TransportCipher) -> Self {
        match alg {
            TransportCipher::ChaChaPoly => Self::ChaCha {
                cipher: ChaCha20Poly1305::new((&key).into()),
                n: 0,
            },
            TransportCipher::Aes256Gcm => {
                let hk = Hkdf::<Sha256>::new(None, &key);
                let mut okm = [0u8; 32];
                hk.expand(AES_KEY_INFO, &mut okm).expect("hkdf expand 32 bytes");
                Self::AesGcm {
                    cipher: Aes256Gcm::new((&okm).into()),
                    n: 0,
                }
            }
        }
    }

    pub fn encrypt_in_place(&mut self, buf: &mut Vec<u8>) -> Result<(), String> {
        match self {
            AeadState::ChaCha { cipher, n } => {
                if *n == u64::MAX {
                    return Err("secure: nonce space exhausted".to_string());
                }
                let nonce = ChaChaNonce::from(noise_le_nonce(*n));
                *n += 1;
                cipher
                    .encrypt_in_place(&nonce, &[], buf)
                    .map_err(|_| "secure: chacha encrypt failed".to_string())
            }
            AeadState::AesGcm { cipher, n } => {
                if *n == u64::MAX {
                    return Err("secure: nonce space exhausted".to_string());
                }
                let nonce = AesNonce::from(noise_be_nonce(*n));
                *n += 1;
                cipher
                    .encrypt_in_place(&nonce, &[], buf)
                    .map_err(|_| "secure: aes-gcm encrypt failed".to_string())
            }
        }
    }

    pub fn decrypt_in_place(&mut self, buf: &mut Vec<u8>) -> Result<(), String> {
        match self {
            AeadState::ChaCha { cipher, n } => {
                if *n == u64::MAX {
                    return Err("secure: nonce space exhausted".to_string());
                }
                let nonce = ChaChaNonce::from(noise_le_nonce(*n));
                *n += 1;
                cipher
                    .decrypt_in_place(&nonce, &[], buf)
                    .map_err(|_| "secure: chacha decrypt failed".to_string())
            }
            AeadState::AesGcm { cipher, n } => {
                if *n == u64::MAX {
                    return Err("secure: nonce space exhausted".to_string());
                }
                let nonce = AesNonce::from(noise_be_nonce(*n));
                *n += 1;
                cipher
                    .decrypt_in_place(&nonce, &[], buf)
                    .map_err(|_| "secure: aes-gcm decrypt failed".to_string())
            }
        }
    }
}
