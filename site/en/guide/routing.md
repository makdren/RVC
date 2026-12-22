# Routing, Apps & Proxy Mode

<div class="shots">
  <figure><img src="/images/routing.jpg" alt="Routing"><figcaption>Routing profiles</figcaption></figure>
</div>

## Routing

Routing decides which sites go through the VPN and which connect directly. RVC supports Happ and INCY routing profiles, so your provider's profile arrives with the subscription and works without manual setup.

**Built-in profiles:**

- **Russia direct** (default) — Russian websites, government portals, banks, and private networks connect directly, ads are blocked, and everything else goes through VPN.
- **All traffic via VPN** — only the local network goes direct.

**Provider profile** arrives with your subscription and is named "Name [Provider]". It updates automatically and is removed when you delete the subscription.

**Custom profile** can be added in **Routing → Paste profile or link**: JSON, base64, and `happ://routing/…`, `incy://routing/…`, and `rvc://routing/…` links are supported. See the format in the [provider guide](/en/provider/routing).

Changes take effect immediately — RVC reconnects automatically.

::: info AmneziaWG
AmneziaWG (Android & Android TV) tunnels all traffic except excluded apps: domain-based site routing does not apply to this protocol.
:::

## Split Tunneling

On Android (**Settings → Apps**) and Windows (**Settings → Connection → Apps in tunnel**):

- **All apps** — default mode.
- **Selected — bypass VPN** — checked apps/programs use your regular network (useful for banking and government apps).
- **Only selected — via VPN** — only checked apps/programs go through the tunnel.

RVC itself always bypasses its own VPN so subscription updates and ping tests do not depend on the active server.

## Local Network

With **Local network direct** enabled, printers, your router, and Chromecast remain accessible as usual.

## Proxy Mode {#proxy}

Normally, RVC runs as a VPN: device traffic goes through the tunnel with no local ports open. In **Proxy mode**, VPN is not started — instead, RVC opens local SOCKS5 and HTTP proxies (`127.0.0.1:10808` and `10809`). Use it when you only want one app (like Telegram or a browser) through the server, when sharing access over LAN/hotspot, when another VPN is already running, or on Windows/Linux without administrator rights.

### How to Enable & Configure

On Android: **Settings → Operation mode → Proxy**. On Windows and Linux: **Settings → Connection → Proxy** (you can also toggle the Windows or GNOME system proxy; RVC restores previous settings on disconnect). Then press the connect button.

| Setting | What it does |
| :-- | :-- |
| Proxy ports | Defaults to `10808` for SOCKS5 and `10809` for HTTP (customizable in settings) |
| Local network access | Listens on Wi-Fi and hotspot addresses in addition to `127.0.0.1` for other devices |
| Password | Username `rvc` and a random password (required when LAN access is enabled) |
| Connection addresses | Shown on the home screen below the status (tap to copy on phones) |

- **Example (Telegram):** **Settings → Data and Storage → Proxy Settings → SOCKS5**: server `127.0.0.1`, port `10808`, plus the username and password from RVC settings.
- **Limitations:** your routing profile works the same as in VPN mode, while AmneziaWG is unavailable here (it requires its own tunnel). Because this is the only mode opening local ports, keep the password enabled.
