//! Veil `veil://` sharelink decoder, config validation, and node digest.

use base64::{engine::general_purpose, Engine as _};
use serde::{Deserialize, Deserializer, Serialize};

fn null_default<'de, D, T>(deserializer: D) -> Result<T, D::Error>
where
    T: Default + Deserialize<'de>,
    D: Deserializer<'de>,
{
    Ok(Option::<T>::deserialize(deserializer)?.unwrap_or_default())
}
use sha2::{Digest, Sha256};
use x25519_dalek::{PublicKey, StaticSecret};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ClientServer {
    #[serde(rename = "Type", alias = "type", default, deserialize_with = "null_default")]
    pub r#type: String,
    #[serde(rename = "Addr", alias = "addr", default, deserialize_with = "null_default")]
    pub addr: String,
    #[serde(rename = "SNI", alias = "sni", default, deserialize_with = "null_default")]
    pub sni: String,
    #[serde(rename = "Insecure", alias = "insecure", default)]
    pub insecure: Option<bool>,
    #[serde(rename = "Path", alias = "path", default, deserialize_with = "null_default")]
    pub path: String,
    #[serde(rename = "Fingerprint", alias = "fingerprint", default, deserialize_with = "null_default")]
    pub fingerprint: String,
}

impl ClientServer {
    pub fn insecure_skip_verify(&self) -> bool {
        self.insecure.unwrap_or(true)
    }

    pub fn transport_type(&self) -> String {
        self.r#type.trim().to_ascii_lowercase()
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct ClientNode {
    #[serde(rename = "ID", alias = "id", default, deserialize_with = "null_default")]
    pub id: String,
    #[serde(rename = "Name", alias = "name", default, deserialize_with = "null_default")]
    pub name: String,
    #[serde(rename = "Group", alias = "group", default, deserialize_with = "null_default")]
    pub group: String,
    #[serde(
        rename = "Groups",
        alias = "groups",
        default,
        deserialize_with = "null_default",
        skip_serializing_if = "Vec::is_empty"
    )]
    pub groups: Vec<String>,
    #[serde(rename = "ServerStaticKeyB64", alias = "server_static_key_b64", default, deserialize_with = "null_default")]
    pub server_static_key_b64: String,
    #[serde(rename = "Servers", alias = "servers", default, deserialize_with = "null_default")]
    pub servers: Vec<ClientServer>,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
pub struct ClientConfig {
    #[serde(rename = "Servers", alias = "servers", default, deserialize_with = "null_default")]
    pub servers: Vec<ClientServer>,
    #[serde(rename = "Nodes", alias = "nodes", default, deserialize_with = "null_default")]
    pub nodes: Vec<ClientNode>,
    #[serde(rename = "ServerStaticKeyB64", alias = "server_static_key_b64", default, deserialize_with = "null_default")]
    pub server_static_key_b64: String,
    #[serde(rename = "StaticKeyInlineB64", alias = "static_key_inline_b64", default, deserialize_with = "null_default")]
    pub static_key_inline_b64: String,
    #[serde(rename = "Mimicry", alias = "mimicry", default, deserialize_with = "null_default")]
    pub mimicry: String,
}

impl ClientConfig {
    pub fn node_list(&self) -> Vec<ClientNode> {
        if !self.nodes.is_empty() {
            let mut out = self.nodes.clone();
            for (i, n) in out.iter_mut().enumerate() {
                if n.id.is_empty() {
                    n.id = format!("#{}", i + 1);
                }
            }
            return out;
        }
        vec![ClientNode {
            id: "#1".to_string(),
            name: String::new(),
            group: String::new(),
            groups: Vec::new(),
            server_static_key_b64: self.server_static_key_b64.clone(),
            servers: self.servers.clone(),
        }]
    }

    pub fn validate(&self) -> Result<(), String> {
        if !self.nodes.is_empty() && (!self.servers.is_empty() || !self.server_static_key_b64.is_empty()) {
            return Err("client: use nodes or servers, not both".to_string());
        }
        let nodes = self.node_list();
        for (i, n) in nodes.iter().enumerate() {
            let path = if self.nodes.is_empty() {
                "client".to_string()
            } else {
                format!("client.nodes[{i}]")
            };
            if n.servers.is_empty() {
                return Err(format!("{path}.servers must not be empty"));
            }
            for (j, s) in n.servers.iter().enumerate() {
                if s.r#type.trim().is_empty() {
                    return Err(format!("{path}.servers[{j}].type is required"));
                }
                if s.addr.trim().is_empty() {
                    return Err(format!("{path}.servers[{j}].addr is required"));
                }
            }
            if n.server_static_key_b64.trim().is_empty() {
                return Err(format!("{path}.server_static_key_b64 is required"));
            }
        }
        if self.static_key_inline_b64.trim().is_empty() {
            return Err("client.static_key_inline_b64 is required".to_string());
        }
        Ok(())
    }
}

pub fn decode_sharelink(link: &str) -> Result<ClientConfig, String> {
    let trimmed = link.trim();
    if !trimmed.starts_with("veil://") {
        return Err("sharelink: missing \"veil://\" prefix".to_string());
    }
    let before_fragment = trimmed.split('#').next().unwrap_or(trimmed).trim().trim_end_matches('/');
    let body = before_fragment.strip_prefix("veil://").unwrap_or("");
    if body.contains('?') {
        return Err("this is an old-format link; ask for a new one".to_string());
    }
    let raw = decode_b64_flexible(body).map_err(|e| format!("sharelink: base64: {e}"))?;
    let cfg: ClientConfig = serde_json::from_slice(&raw).map_err(|e| format!("sharelink: json: {e}"))?;
    let shared = ClientConfig {
        servers: cfg.servers,
        nodes: cfg.nodes,
        server_static_key_b64: cfg.server_static_key_b64,
        static_key_inline_b64: cfg.static_key_inline_b64,
        mimicry: String::new(),
    };
    shared.validate()?;
    Ok(shared)
}

pub fn decode_b64_flexible(s: &str) -> Result<Vec<u8>, String> {
    let s = s.trim();
    general_purpose::URL_SAFE_NO_PAD
        .decode(s)
        .or_else(|_| general_purpose::URL_SAFE.decode(s))
        .or_else(|_| general_purpose::STANDARD_NO_PAD.decode(s))
        .or_else(|_| general_purpose::STANDARD.decode(s))
        .map_err(|e| e.to_string())
}

pub fn decode_key_32(b64: &str) -> Result<[u8; 32], String> {
    let raw = decode_b64_flexible(b64)?;
    if raw.len() != 32 {
        return Err(format!("expected 32-byte key, got {}", raw.len()));
    }
    let mut out = [0u8; 32];
    out.copy_from_slice(&raw);
    Ok(out)
}

pub fn derive_keypair(priv_b64: &str) -> Result<([u8; 32], [u8; 32]), String> {
    let priv_bytes = decode_key_32(priv_b64)?;
    let secret = StaticSecret::from(priv_bytes);
    let pub_key = PublicKey::from(&secret);
    Ok((priv_bytes, pub_key.to_bytes()))
}

pub fn nodes_digest(nodes: &[ClientNode]) -> String {
    let json_bytes = serde_json::to_vec(nodes).unwrap_or_default();
    let hash = Sha256::digest(&json_bytes);
    let mut hex = String::with_capacity(16);
    for b in &hash[..8] {
        use std::fmt::Write as _;
        let _ = write!(hex, "{b:02x}");
    }
    hex
}
