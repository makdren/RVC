# Subscription Request & HWID

## Request headers

On every subscription request, RVC sends device headers that Remnawave uses to count devices. **HWID is always sent**: without it, a panel with device limits enabled will not return a subscription.

| Header | Example | Description |
| :-- | :-- | :-- |
| `User-Agent` | `RVC/1.3.4` | `RVC/<version>` by default (when balancer or server descriptions are missing, RVC can automatically probe `Happ/1.0/RVC`) |
| `x-hwid` | `0CC407AE-A887-812A-E308-DC1876745368` | Device identifier |
| `X-Device-ID` | same value | Duplicate of `x-hwid` for servers expecting this header |
| `x-device-os` | `Android` | `Android`, `Windows`, or `Linux` |
| `x-ver-os` | `15` | OS version |
| `x-device-model` | `Google Pixel 7` | Manufacturer and model |
| `x-app-version` | `1.3.4` | RVC version |
| `Accept-Language` | `en-US` | Device language |

### How HWID is calculated

On Android: `SHA-256("rvc_hwid_" + SHA-256(ANDROID_ID|manufacturer|model|brand|device|product|board|hardware))`, formatted as an uppercase UUID (stable across reinstalls, scoped per app on Android 8+). On Windows and Linux: double `SHA-256` of the OS machine ID (`MachineGuid` / `/etc/machine-id`) and hardware model with an app salt.

HWID and other device headers are sent **only to the original subscription host**: if redirected to a different domain, they are stripped. Redirects from `https` to `http` are blocked.

### If the URL is unreachable

Send `fallback-url` in the subscription response while the primary server is still reachable. Specify the full HTTPS URL of the backup server, including the user's token. RVC falls back to it if the primary URL fails. On Android, when the VPN is already active, the client can also retry the primary URL through the tunnel. HTTP 404 and 410 responses from the primary URL stop the update immediately.

To migrate users, send `new-url` with the full HTTPS URL or `new-domain` with the new hostname. `new-url` takes precedence. You can generate these headers in the [configurator](/en/provider/configurator).

## Body formats

| Format | Example |
| :-- | :-- |
| Base64-encoded server links (standard or URL-safe) | `dmxlc3M6Ly8...` |
| Plaintext links, one per line | `vless://…`, `hy2://…`, `veil://…`, `awg://…` |
| JSON array of full Xray configs (Remnawave `XRAY_JSON`) | `[{"remarks":"🇩🇪 DE","outbounds":[…]}]` |
| Single Xray config | `{"inbounds":[…],"outbounds":[…]}` |
| sing-box JSON with compatible outbound servers (Android 1.2.4+, Windows 1.1.7+) | `{"outbounds":[{"type":"vless","tag":"DE","server":"vpn.example.com",…}]}` |
| Complete WireGuard / AmneziaWG `.conf` | `[Interface]` + `[Peer]` (raw or base64) |
| AmneziaWG JSON container | `{"type":"amneziawg","servers":[{"name":"DE","config":"<base64url .conf>"}]}` |

In plaintext bodies, RVC also recognizes:

- metadata comments `#key: value` (any [response header](/en/provider/headers)) and the `#providerid ID` form. **HTTP response headers take precedence over lines in the body**;
- routing lines `rvc://routing/onadd/…`, `://autorouting/onadd/https://…` (see [Routing Profiles](/en/provider/routing));
- dummy "servers" pointing to `0.0.0.0` or `127.0.0.1`—commonly used by panels for status notices ("Subscription expired", "Device limit reached"). They are excluded from the server list and shown as subscription messages instead.

`ssr://`, `tuic://`, and `hysteria://` (v1) schemes are skipped.

From sing-box JSON, RVC imports compatible VLESS, VMess, Trojan, Shadowsocks, and Hysteria2 servers to connect via Xray. For custom routing, DNS, and balancers, use an [XRAY_JSON template](/en/provider/#xray-json-template).

## Subscription URL parameters

You can append a display name and request parameters after `#` in the subscription URL:

```
https://sub.example.com/abc#My VPN
https://203.0.113.10/abc#My VPN?resolve-address=203.0.113.10&host=sub.example.com
```

- `resolve-address` — IP address to connect to instead of resolving the domain;
- `host` — value for the `Host` header (CDN fronting).

## Auto-update

| Trigger | What gets updated |
| :-- | :-- |
| Hourly in the background (WorkManager, when online) | Subscriptions whose interval has elapsed: user-configured → `profile-update-interval` → 12 hours |
| On app open (enabled by default) | All subscriptions, at most once every 5 minutes |
| "Refresh" button or pull-to-refresh gesture | All subscriptions immediately |

If an update fails, existing servers are kept and the error reason is shown on the subscription card. The background worker also refreshes autorouting profiles, checks geo databases, polls push notification URLs, and sends subscription expiration reminders.
