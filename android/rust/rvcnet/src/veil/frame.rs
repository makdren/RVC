//! Binary VWP/1 frame codec, STREAM_OPEN, and WINDOW_UPDATE payloads.

use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};

pub const HEADER_SIZE: usize = 12;
pub const MAX_PAYLOAD: usize = (1 << 14) - 1;
pub const MAX_PADDING: usize = (1 << 14) - 1;

pub const TYPE_STREAM_DATA: u8 = 0x01;
pub const TYPE_STREAM_OPEN: u8 = 0x02;
pub const TYPE_STREAM_CLOSE: u8 = 0x03;
pub const TYPE_PING: u8 = 0x04;
pub const TYPE_PONG: u8 = 0x05;
pub const TYPE_WINDOW_UPDATE: u8 = 0x06;
pub const TYPE_CONTROL: u8 = 0x07;
pub const TYPE_PADDING_ONLY: u8 = 0xFF;

pub const FLAG_END_STREAM: u8 = 1 << 0;
pub const FLAG_STOP_SENDING: u8 = 1 << 2;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(u8)]
pub enum StreamType {
    Reliable = 0x01,
    Datagram = 0x02,
    Tunnel = 0x03,
    Control = 0x04,
}

impl StreamType {
    pub fn from_u8(v: u8) -> Option<Self> {
        match v {
            0x01 => Some(Self::Reliable),
            0x02 => Some(Self::Datagram),
            0x03 => Some(Self::Tunnel),
            0x04 => Some(Self::Control),
            _ => None,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum TargetAddr {
    Ip(IpAddr, u16),
    Domain(String, u16),
}

impl TargetAddr {
    pub fn control_target() -> Self {
        Self::Domain("control.veil.invalid".to_string(), 1)
    }

    pub fn encode(&self) -> Result<Vec<u8>, String> {
        match self {
            TargetAddr::Ip(IpAddr::V4(ip), port) => {
                let mut out = Vec::with_capacity(7);
                out.push(0x01);
                out.extend_from_slice(&ip.octets());
                out.extend_from_slice(&port.to_be_bytes());
                Ok(out)
            }
            TargetAddr::Ip(IpAddr::V6(ip), port) => {
                if let Some(v4) = ip.to_ipv4_mapped() {
                    let mut out = Vec::with_capacity(7);
                    out.push(0x01);
                    out.extend_from_slice(&v4.octets());
                    out.extend_from_slice(&port.to_be_bytes());
                    return Ok(out);
                }
                let mut out = Vec::with_capacity(19);
                out.push(0x02);
                out.extend_from_slice(&ip.octets());
                out.extend_from_slice(&port.to_be_bytes());
                Ok(out)
            }
            TargetAddr::Domain(host, port) => {
                let hb = host.as_bytes();
                if hb.is_empty() || hb.len() > 255 {
                    return Err("stream open: invalid hostname length".to_string());
                }
                let mut out = Vec::with_capacity(4 + hb.len());
                out.push(0x03);
                out.push(hb.len() as u8);
                out.extend_from_slice(hb);
                out.extend_from_slice(&port.to_be_bytes());
                Ok(out)
            }
        }
    }

    pub fn decode(b: &[u8]) -> Result<Self, String> {
        if b.is_empty() {
            return Err("stream open: empty address".to_string());
        }
        match b[0] {
            0x01 => {
                if b.len() != 7 {
                    return Err(format!("stream open: ipv4 wrong size {}", b.len()));
                }
                let ip = Ipv4Addr::new(b[1], b[2], b[3], b[4]);
                let port = u16::from_be_bytes([b[5], b[6]]);
                Ok(TargetAddr::Ip(IpAddr::V4(ip), port))
            }
            0x02 => {
                if b.len() != 19 {
                    return Err(format!("stream open: ipv6 wrong size {}", b.len()));
                }
                let mut octets = [0u8; 16];
                octets.copy_from_slice(&b[1..17]);
                let port = u16::from_be_bytes([b[17], b[18]]);
                Ok(TargetAddr::Ip(IpAddr::V6(Ipv6Addr::from(octets)), port))
            }
            0x03 => {
                if b.len() < 4 {
                    return Err("stream open: domain too short".to_string());
                }
                let hlen = b[1] as usize;
                if b.len() != 4 + hlen {
                    return Err("stream open: domain wrong size".to_string());
                }
                let host = String::from_utf8_lossy(&b[2..2 + hlen]).into_owned();
                let port = u16::from_be_bytes([b[2 + hlen], b[3 + hlen]]);
                Ok(TargetAddr::Domain(host, port))
            }
            other => Err(format!("stream open: unknown atyp {other:#04x}")),
        }
    }
}

pub fn encode_stream_open(
    stream_type: StreamType,
    initial_window: u32,
    target: &TargetAddr,
) -> Result<Vec<u8>, String> {
    let addr_blob = target.encode()?;
    if addr_blob.len() > MAX_PAYLOAD - 7 {
        return Err("stream open: address too long".to_string());
    }
    let mut out = Vec::with_capacity(7 + addr_blob.len());
    out.push(stream_type as u8);
    out.extend_from_slice(&initial_window.to_be_bytes());
    out.extend_from_slice(&(addr_blob.len() as u16).to_be_bytes());
    out.extend_from_slice(&addr_blob);
    Ok(out)
}

pub fn decode_stream_open(b: &[u8]) -> Result<(StreamType, u32, TargetAddr), String> {
    if b.len() < 7 {
        return Err("stream open: short payload".to_string());
    }
    let st = StreamType::from_u8(b[0]).unwrap_or(StreamType::Reliable);
    let win = u32::from_be_bytes([b[1], b[2], b[3], b[4]]);
    let mlen = u16::from_be_bytes([b[5], b[6]]) as usize;
    if b.len() < 7 + mlen {
        return Err("stream open: metadata truncated".to_string());
    }
    let addr = TargetAddr::decode(&b[7..7 + mlen])?;
    Ok((st, win, addr))
}

#[inline]
pub fn put_header(
    dst: &mut [u8],
    frame_type: u8,
    flags: u8,
    stream_id: u32,
    payload_len: usize,
    padding_len: usize,
) {
    dst[0] = frame_type;
    dst[1] = flags;
    dst[2] = 0;
    dst[3] = 0;
    dst[4..8].copy_from_slice(&stream_id.to_be_bytes());
    dst[8..10].copy_from_slice(&(payload_len as u16).to_be_bytes());
    dst[10..12].copy_from_slice(&(padding_len as u16).to_be_bytes());
}

pub struct ParsedFrame<'a> {
    pub frame_type: u8,
    pub flags: u8,
    pub stream_id: u32,
    pub payload: &'a [u8],
    pub padding_len: u16,
}

pub fn parse_frame(b: &[u8]) -> Result<(ParsedFrame<'_>, usize), String> {
    if b.len() < HEADER_SIZE {
        return Err("frame: short read".to_string());
    }
    let plen = u16::from_be_bytes([b[8], b[9]]) as usize;
    let padlen = u16::from_be_bytes([b[10], b[11]]) as usize;
    if plen > MAX_PAYLOAD {
        return Err(format!("frame: payload too large {plen}"));
    }
    if padlen > MAX_PADDING {
        return Err(format!("frame: padding too large {padlen}"));
    }
    let total = HEADER_SIZE + plen + padlen;
    if b.len() < total {
        return Err("frame: truncated".to_string());
    }
    Ok((
        ParsedFrame {
            frame_type: b[0],
            flags: b[1],
            stream_id: u32::from_be_bytes([b[4], b[5], b[6], b[7]]),
            payload: &b[HEADER_SIZE..HEADER_SIZE + plen],
            padding_len: padlen as u16,
        },
        total,
    ))
}
