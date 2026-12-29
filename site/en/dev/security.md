# Security

## Measures implemented

### Network client

The network client used for subscriptions and downloads strips `Authorization`, `Cookie`, and private headers when following cross-origin redirects. A single timeout bounds the entire redirect chain and response read. Partial downloads are deleted on error or cancellation.

The built-in DNS-over-HTTPS resolver used for server address resolution accepts HTTPS only, does not follow redirects, and caps responses at 65,535 bytes per [RFC 8484](https://www.rfc-editor.org/rfc/rfc8484#section-6). Domain name lengths and core DNS packet fields are validated; malformed and truncated responses are rejected. Automatic use of the system proxy is disabled, while an explicitly configured app proxy is preserved.

This review covers the custom HTTP/DoH client and related background tasks. It does not replace an independent audit of Xray, AmneziaWG, and all third-party dependencies.

| Threat | Mitigation |
| :-- | :-- |
| Apps probe `127.0.0.1` for a local SOCKS/HTTP proxy to discover the server IP | Traffic passes through Xray's built-in TUN inbound (the file descriptor is handed directly to the core). No listening ports are opened — verified via `/proc/net/tcp` |
| Xray API and metrics (`api`, `metrics`) exposed on a local port | Those sections are stripped even from provider JSON configs; rules for internal inbounds are removed, and provider SOCKS/HTTP inbounds are replaced with TUN |
| Subscription URL is blocked and must be fetched over the tunnel | A separate core instance starts SOCKS **only for the duration of the request**, on a random port, with a random username and password |
| DNS leaks | Tunnel DNS is intercepted by the core: foreign domains resolve via DoH over the tunnel, and Russian domains resolve directly via the profile's Domestic DNS |
| IPv6 leaks | IPv6 is always routed into the tunnel (by default, DNS queries request IPv4 addresses only) |
| Traffic leaks outside the VPN on failure | Kill switch: on error, the VPN interface remains up so traffic is blocked. Also supports Android's built-in "Always-on VPN" and "Block connections without VPN" |
| VPN client fingerprinting | The tunnel address uses a random /30 subnet in `10.0.0.0/8` rather than signature addresses like `26.26.26.1` or `172.19.0.1`. Default MTU is 8500 — matching the most widespread clients so RVC does not stand out; 1500 can be selected in settings (higher battery cost, see [Performance](/en/dev/performance)) |
| Banking apps check whether their traffic goes through a VPN | Split tunneling: excluded apps use the regular network, and their active network is not a VPN |
| Reading data from the device or backups | Subscriptions, server keys, profiles, and the active server are encrypted with AES-256-GCM. The data key is wrapped by a key in Android Keystore (hardware-backed when available); app backup is disabled |
| Leaking addresses and domains to system logs | In release builds, Xray writes no logs and `Log` calls are stripped by R8 |
| ISP DNS spoofing | `server-address-resolve-*`: the server hostname is resolved via DoH before connecting |
| Malicious deep links | User confirmation is required for import and disconnect; the helper Activity for widgets and shortcuts is not exported |
| Tapjacking | Touches passing through third-party overlays are rejected |
| Unsafe links inside subscriptions | Only `https`, `http`, `tg`, and `mailto` schemes are opened |
| Image decompression bomb in a provider logo | File size and image dimension limits are enforced with downsampled decoding |
| Leaking the server list via remote images | Country flags are bundled inside the APK; the provider logo is the only remotely fetched image, and only over `https` |
| Intercepting subscription traffic | TLS via rustls with Mozilla root certificates; HWID is not sent to another domain on redirect |
| Tampering with subscriptions over plain `http` | Subscriptions, routing profiles, and geodata files are fetched from the internet over `https` only. Plain `http` would allow MITM substitution of servers and expose HWID in plaintext. Plain `http` is allowed only for loopback and LAN addresses (`127.0.0.1`, `10.*`, `192.168.*`, `*.local`) |

::: warning Proxy mode
In [proxy mode](/en/guide/routing#proxy), RVC intentionally opens a port: by default bound to `127.0.0.1` only and protected by a password (username `rvc`, random password from `SecureRandom`). Everything above about having no listening ports applies to VPN mode.

- When LAN access is enabled, a password is required — otherwise anyone on the same Wi-Fi could use it as an open proxy.
- The phone itself is blocked through the proxy: `127.0.0.0/8`, `::1`, `localhost`, and any domains resolving to them. LAN clients cannot reach local ports of other apps on the device.
:::

## Local network subscription transfer

Opening **Receive** (or **From phone or PC** on Android TV) binds an ephemeral local HTTP server on a random port and site-local IPv4 address (separate from SOCKS/HTTP proxy ports, with no cloud relay). The session closes automatically after 5 minutes, on receipt, or when the dialog is dismissed.

- **QR codes** carry a one-time `token`, local IP/port, and **ECDH P-256** public key (never the subscription URL).
- **6-digit PIN** pairing via LAN discovery (`UDP :47621`) never sends the PIN in plaintext: both sides derive a key with **PBKDF2-HMAC-SHA256** (32,768 iterations), verify mutual `HMAC-SHA256` proofs, and unwrap the `token` with **AES-256-GCM**; 5 failed attempts lock out the session (`HTTP 429`).
- **Payloads** are encrypted with **ECDH P-256 + HKDF-SHA256 + AES-256-GCM** (`AAD = token`), accepted from local IPv4 addresses only up to 64 KiB, and require explicit user confirmation. See [Local Network Transfer](/en/guide/transfer).

## Windows {#windows}

| Threat | Mitigation |
| :-- | :-- |
| Local proxy exposes the server IP | In VPN mode there are no listening ports: Xray TUN inbound runs on wintun, and core control goes over the child process's stdin |
| DNS and IPv6 leaks | Windows Filtering Platform rules force DNS through the tunnel and block any IP family without a tunnel route ("Leak protection" setting) |
| Routing loop: core traffic enters its own tunnel | Core outbound connections are bound to the physical network adapter |
| Tunnel outlives the app | The core stops as soon as its stdin closes and cleans up the adapter, routes, and filters |
| Another user account or disk reader accesses stored data | State is encrypted with DPAPI using the current Windows user's key |
| Tampering with core binaries running with admin privileges | The portable build launches the core from its own directory. Write access is governed by Windows permissions on that folder |
| Malicious update substitution | Updates are downloaded only from `windows-v…` releases of this repository, and both file size and SHA-256 are verified |
| Device ID reveals the computer | HWID is a double SHA-256 of MachineGuid and BIOS model with an app salt; the computer name is never sent |

## Linux {#linux}

| Threat | Mitigation |
| :-- | :-- |
| Running the full GUI as root | `.deb` and `install.sh --system` grant `cap_net_admin,cap_net_raw+ep` only to `rvc-core` so the UI and `librvcnet.so` run unprivileged; falls back to `pkexec` (Polkit) if unset |
| Tunnel outlives the app | `rvc-core` exits and cleans up the interface as soon as its `stdin` closes |
| Reading stored subscriptions and keys | `state.bin` is encrypted with AES-256-GCM using a key bound to the current machine and user |
| Device ID reveals the computer | HWID is a double SHA-256 of `/etc/machine-id` and PC model with an app salt |

## What cannot be hidden client-side

- Apps routed **through** the VPN see a network with `TRANSPORT_VPN` — this is how Android works.
- Android exposes the list of network interfaces (including `tun0`) to all apps, even those excluded from the tunnel. Exclusion removes the VPN from an app's active network but does not hide the fact that a VPN is active.
- AmneziaWG's engine log (`amneziawg-go`) may contain server addresses; it is readable only by system processes and `adb`.

The security review followed OWASP MASVS (storage, cryptography, network, platform & IPC, resilience).
