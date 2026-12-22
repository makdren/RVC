# Deep Links

Registered schemes include `rvc://`, `happ://`, `incy://`, `v2raytun://`, `sub://`, and direct protocol links (`vless://`, `vmess://`, `trojan://`, `ss://`, `hysteria2://`, `hy2://`, `socks://`, `wireguard://`, `awg://`, `amneziawg://`, `veil://`). You can also share text directly to RVC from any app via the system Share sheet.

| Link | Action | Confirmation |
| :-- | :-- | :-- |
| `://add/{url}` | Add a subscription (or a server, if a server link is passed) | Yes |
| `://import/{data}` | Auto-detect: subscription URL, server links, base64 of links, `.conf` | Yes |
| `://routing/…`, `://autorouting/…`, `://onadd/…` | Routing | Yes |
| `://connect`, `://open` | Connect | No |
| `://disconnect`, `://close` | Disconnect | Yes, if VPN is active |
| `://toggle` | Toggle connection | Yes, when disconnecting |
| `://status` | Open the app | No |
| `incy://crypt1/{payload}` | Encrypted subscription link; the URL is hidden just like with `hide-url` | Yes |
| `sub://{base64 url}` | Add a subscription | Yes |

Confirmation is required because any webpage or app can trigger a deep link: a silently imported routing profile could, for example, hijack DNS for a banking domain.
