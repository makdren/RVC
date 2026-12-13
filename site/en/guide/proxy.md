# Proxy Mode

Normally, RVC runs as a VPN: all phone traffic goes through the tunnel with no local ports open. In **Proxy mode**, VPN is not started — instead, RVC opens local SOCKS5 and HTTP proxies on separate ports. Configure the matching port in whichever app you want to proxy.

## When to Use It

- **One app through the server, everything else direct.** For example, Telegram or a browser with proxy settings.
- **Sharing with other devices.** A laptop or TV connects to your phone's hotspot and points to your phone's proxy.
- Another VPN is already running on the phone and a second VPN cannot be started.

## How to Enable

Go to **Settings → Operation mode → Proxy**, then tap the large button on the home screen — no VPN permission is required.

| Setting | What it does |
| :-- | :-- |
| Proxy ports | Defaults to `10808` for SOCKS5 and `10809` for HTTP. You can set custom ports in settings |
| Local network access | Listens not only on `127.0.0.1`, but also on Wi-Fi and hotspot addresses for other devices |
| Password | Username `rvc` and a random password. Without a password, any app on the phone can use the proxy. A password is required when local network access is enabled |
| Connection addresses | Host and port for each protocol. On a phone, tap a row to copy the address |

Both addresses appear on the home screen below the status. For an HTTP proxy on the same device, use `127.0.0.1:10809`.

## Example: Telegram

**Settings → Data and Storage → Proxy Settings → Add Proxy → SOCKS5**: server `127.0.0.1`, port `10808`, plus the username and password from RVC settings.

## Limitations

- Your routing profile works the same as in VPN mode: direct sites bypass the server, and everything else goes through it.
- AmneziaWG is unavailable in this mode because it requires its own tunnel.
- This is the only mode where RVC opens local ports. Keep the password enabled, and only turn on local network access on your own hotspot.
