# Server Links

| Scheme | Format |
| :-- | :-- |
| VLESS | `vless://uuid@host:port?type=tcp\|ws\|grpc\|xhttp\|httpupgrade\|kcp&security=none\|tls\|reality&sni=&fp=&pbk=&sid=&spx=&flow=&path=&host=&mode=&extra=&alpn=&pcs=&ech=&vcn=&pqv=&fm=#Name` |
| VMess | `vmess://base64(JSON v2rayN)` |
| Trojan | `trojan://password@host:port?security=tls&sni=…#Name` |
| Shadowsocks | `ss://base64(method:password)@host:port#Name` or full SIP002 in base64 |
| Hysteria2 | `hysteria2://` or `hy2://password@host:443,5000-6000?sni=&obfs=salamander&obfs-password=&mport=&mportHopInt=#Name` |
| SOCKS5 | `socks://user:pass@host:port`, `socks://base64(user:pass)@host:port`, `socks://base64(all)` |
| HTTP proxy | `http://user:pass@host:port` (`https://` for TLS). Without `@`, the string is treated as a subscription URL |
| WireGuard | `wireguard://privateKey@host:port?publickey=&address=&mtu=&reserved=1,2,3&presharedkey=#Name` |
| AmneziaWG | `amneziawg://` or `awg://<base64url .conf>#Name` |
| AmneziaVPN | `vpn://…` — link from AmneziaVPN and compatible panels (3x-ui): uses AmneziaWG, WireGuard, or Xray from the default container |
| Veil | `veil://host:port?…#Name` — Veil protocol (`VWP/1`) |

**Server description** below the name: `#Name?serverDescription=<base64>` (for VMess use the `serverDescription` field; for JSON use `meta.serverDescription`).

**Network tags in the name:** `only Wi-Fi` makes the server visible only on Wi-Fi and Ethernet; `only Mobile` makes it visible only on cellular data.

**Leading flag emoji** (`🇩🇪 Germany`) is rendered as a circular country flag to the left of the name. Without an emoji, RVC tries to infer the country from the name (`Germany`, `Netherlands`).

WireGuard and Veil run through Xray-core (Veil via the built-in Rust `rvcnet` module on Android, Windows, and Linux), so routing rules apply to them. AmneziaWG runs on a separate engine (`amneziawg-go` on Android & Android TV) and does not support site routing rules: all traffic goes through it except excluded apps.
