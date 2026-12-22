# Routing & Per-App VPN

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
