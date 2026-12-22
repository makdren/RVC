# Response Headers

All header names are case-insensitive. Text values can be passed as `base64:…` (required for non-ASCII characters in HTTP headers), as well as `base64:gzip:…` or `gzip:base64:…`. Boolean flags treat `1`, `true`, and `yes` as enabled, and any other non-empty value as disabled.

[Build headers in the configurator](/en/provider/configurator)

## Provider card

| Header | Value |
| :-- | :-- |
| `profile-title` | Subscription name. In `base64:`, the first line is the title and remaining lines are the description. Fallbacks: `subscription-name`, filename from `content-disposition` |
| `profile-description` | Description shown under the title |
| `profile-logo-url` (`profile-logo`, `logo-url`) | Provider logo, `https://` only. PNG/JPEG/WebP up to 1 MB and 8192×8192 (SVG also supported on Windows and Linux); without a logo, the first letter of the title is shown |
| `subscription-userinfo` | `upload=…; download=…; total=…; expire=…`. `total=0` means unlimited. `expire` is in seconds (values above 32,000,000,000 are treated as milliseconds). Setting `0` hides the traffic block |
| `support-url` | Support button; shows a Telegram icon for `t.me` links |
| `support-email` | "Email" button |
| `profile-web-page-url` (`homepage`) | Website button |
| `premium-url` | "Premium" button |

## Announcements and banners

An `announce` message is always displayed on the home screen as a separate card below the provider card. The first four lines are shown, "Show more" expands the rest, and `announce-url` adds a "Details" link. Announcements are not sent as system notifications.

Below the announcement, **one** banner is displayed according to priority:

1. subscription expiry banner — shown within 3 days before `expire` and after expiration if `expiry-banner-text` or `sub-expire: 1` is set;
2. provider banner `banner-*`;
3. info block `sub-info-*`.

If the banner text matches the announcement text, it is only shown once. Invisible characters (`⠀`, zero-width spaces) that panels sometimes use as placeholders are treated as empty: only the button is rendered for such a banner.

| Header | Value |
| :-- | :-- |
| `announce` | Announcement text |
| `announce-url` | "Details" link |
| `banner-text`, `banner-button-text` | Banner text and button label |
| `banner-button-url` (`banner-url`) | Button URL; `premium-url` takes precedence |
| `banner-bg-color`, `banner-button-color` | Colors as `#RRGGBB` (or `#RRGGBBAA`) |
| `expiry-banner-text`, `expiry-banner-button-text`, `expiry-banner-button-url` (`expiry-banner-url`) | Subscription expiry banner |
| `expiry-banner-bg-color`, `expiry-banner-button-color`, `expiry-banner-text-color`, `expiry-banner-button-text-color` | Expiry banner colors |
| `sub-info-text`, `sub-info-button-text`, `sub-info-button-link`, `sub-info-color` (`red`/`green`/`blue`) | Info block. Value `0` disables it |
| `sub-expire`, `notification-subs-expire` | Enable the expiry banner and expiration notifications |

Button links only open `https`, `http`, `tg`, and `mailto` schemes; all other schemes (such as `intent://`) are ignored for security.

## App behavior

| Header | Value |
| :-- | :-- |
| `profile-update-interval` | Subscription auto-update interval, in hours |
| `subscription-auto-update-enable` | Globally enable or disable auto-update |
| `subscription-auto-update-open-enable` | Refresh subscriptions every time the app opens |
| `subscription-ping-onopen-enabled` | Ping servers on app open |
| `subscription-autoconnect` | Connect automatically when the app opens |
| `subscription-autoconnect-type` | `lastused` (default), `lowestdelay`, `random` |
| `sort-order` / `subscriptions-sort-type` | `none`/`without`, `ping`, `name`/`alphabet` |
| `ping-type` | `proxy`, `proxy-head`, `tcp`, `icmp`. Many Wi-Fi routers and carriers drop ICMP completely; if no server responds, RVC suggests switching to TCP or proxy ping |
| `check-url-via-proxy` | URL used for proxy ping and the "Check" button (default `https://www.gstatic.com/generate_204`) |
| `hide-check` | Hide the "Check" button |
| `hide-url` | Hide the subscription URL and prevent copying it |
| `dont-use-filter` | Do not filter servers by `only Wi-Fi` / `only Mobile` tags in their names |
| `subscription-request-timeout` | Subscription request timeout in seconds (5–30, default 12) |
| `new-url` | Permanently migrate the subscription to a new URL (`https` only) |
| `new-domain` | Replace the domain only. Path, port, and query parameters are preserved from the original URL |
| `fallback-url` | Full backup HTTPS subscription URL, including any required token |
| `notifications-url` (`push-url`) | Endpoint for push messages, see [Push notifications](#notifications) |

## Network and tunnel

| Header | Value |
| :-- | :-- |
| `routing`, `autorouting`, `routing-enable`, `routing-geo-update-interval` | See [Routing](/en/provider/routing) |
| `per-app-proxy-enable` | `1`/`0` — enable or disable split tunneling |
| `per-app-proxy-mode` | `bypass` — selected apps bypass VPN; `proxy`/`on` — only selected apps use VPN; `off` |
| `per-app-proxy-list` | Comma-separated package names, `base64:…`, or an `https://` URL to a plaintext list — appended to the current list |
| `per-app-proxy-list-set` | Replace the entire app list |
| `per-app-proxy-list-invert` | "All except listed" |
| `fragmentation-enable`, `fragmentation-packets`, `fragmentation-length`, `fragmentation-interval`, `fragmentation-maxsplit` | TLS ClientHello fragmentation (for VLESS/VMess/Trojan with TLS or Reality) |
| `noises-enable`, `noises-type` (`noises-packet-type`), `noises-packet` (`noises-rand`), `noises-delay` | UDP noise packets (Hysteria2, WireGuard) |
| `mux-enable`, `mux-tcp-connections`, `mux-xudp-connections`, `mux-quic` | Multiplexing (excluding Vision and xhttp) |
| `sniffing-enable` | Detect domains from traffic for routing rules |
| `server-address-resolve-enable`, `server-address-resolve-dns-domain`, `server-address-resolve-dns-ip` | Resolve server hostnames via DoH before connecting (protects against DNS spoofing) |
| `exclude-routes`, `exclude-routes-set` | Subnets that bypass the tunnel (Android 13+) |
| `xray-tun-mtu` | Tunnel MTU (576–65535) |
| `hide-vpn-icon` | Attempt to hide the system VPN icon (Android 13+, does not work on all devices) |
| `providerid` (`provider-id`) | Stored locally; nothing is sent to third-party servers |

## Remnawave device limit responses

| Header | What the user sees |
| :-- | :-- |
| `x-hwid-active: true` | "Device limit" badge on the subscription card |
| `x-hwid-max-devices-reached: true` | Error "Device limit reached for this subscription" + `announce` text if sent by the panel |
| `x-hwid-not-supported: true` | "Provider requires HWID" |

## Push Notifications {#notifications}

RVC does not use Firebase or third-party push services. Announcements (`announce`) are shown on the home screen, not as system notifications. Notifications appear in two cases:

1. **Subscription expiration.** Less than 3 days remain before `expire` (shown once per day), if the provider sent `notification-subs-expire` or `sub-expire`, or if expiration reminders are enabled in settings.
2. **Push messages.** The `notifications-url: https://…` header specifies an endpoint polled hourly by the background worker, sending the same device headers as a subscription request. The response is a JSON array:

   ```json
   [
     {"id": "2026-10-25-maintenance", "title": "Scheduled maintenance", "body": "Today from 03:00 to 05:00 MSK", "url": "https://t.me/my_channel"}
   ]
   ```

   Each message is displayed once (deduplicated by `id`), with at most five messages per poll. All messages are stored in the "Messages" section (bell icon on the home screen).
