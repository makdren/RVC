# RVC for Linux

Desktop version of RVC with the same interface, subscriptions, and routing as Windows: sidebar navigation, system tray quick menu, keyboard shortcuts, and launch on login. Works on 64-bit Linux distributions (Ubuntu, Debian, Linux Mint, Fedora, Arch, openSUSE, and others).

## Installation {#install}

### Option 1 — Ubuntu, Debian & Linux Mint (easiest)

1. Download `rvc_<version>_amd64.deb` from the [home page](/en/#linux), via the permanent link [`RVC-linux.deb`](https://github.com/makdren/RVC/releases/latest/download/RVC-linux.deb), or from [Linux releases](https://github.com/makdren/RVC/releases?q=linux&expanded=true).
2. Install it from the terminal (or double-click in your Software app):

```bash
sudo apt install ./rvc_1.2.5_amd64.deb
```

RVC will appear in your application menu, and VPN permissions (`cap_net_admin`) are configured automatically so you won't have to type your password on every connect.

### Option 2 — Portable archive for any distro (TAR.GZ)

1. Download `RVC-linux-<version>-amd64-portable.tar.gz` from the [home page](/en/#linux), via the permanent link [`RVC-linux.tar.gz`](https://github.com/makdren/RVC/releases/latest/download/RVC-linux.tar.gz), or from [Linux releases](https://github.com/makdren/RVC/releases?q=linux&expanded=true).
2. Extract and enter the folder:

```bash
tar -xzf RVC-linux-1.2.5-amd64-portable.tar.gz
cd RVC-linux-1.2.5-amd64
```

Pick one of the three ways to run it:

- **Run directly without installing:** run `./bin/RVC`. Settings and subscriptions are saved in `data/` next to the program.
- **System-wide install (recommended):**
  ```bash
  ./install.sh --system
  ```
  Installs RVC to `/opt/rvc`, adds a desktop launcher and `rvc` command, and grants VPN permissions automatically.
- **Current-user install:**
  ```bash
  ./install.sh
  ```
  To allow VPN mode without a password prompt, run once:
  ```bash
  sudo setcap cap_net_admin,cap_net_raw+ep "$HOME/.local/share/rvc-app/lib/app/resources/rvc-core"
  ```

## Subscriptions & Connecting {#connect}

Copy your subscription link and press **Ctrl+V** inside RVC — or paste it on the **Subscriptions** page. `rvc://`, `happ://`, `incy://`, `awg://` / `amneziawg://`, and `veil://` links opened from a browser also launch RVC, and you can transfer subscriptions directly over Wi-Fi/LAN via [Local Network Transfer](/en/guide/transfer).

If you received a QR code image, click **QR code from image** on the **Subscriptions** page.

Click the big power button or press **Ctrl+Enter** to connect. Single-click selects a server; double-click connects immediately. Clicking the ping badge on the right side of a row tests that single server.

## Modes: VPN vs Proxy {#modes}

| | VPN (TUN) | Proxy |
|---|---|---|
| What goes through the server | PC traffic according to routing rules | Apps configured to use the proxy |
| Admin rights | Only once (`setcap` or `pkexec`) | Not required |
| Local ports | None | `127.0.0.1:10808` (SOCKS5), `127.0.0.1:10809` (HTTP) |
| System proxy | — | Optional GNOME system proxy toggle; restored on disconnect |

If `cap_net_admin` is not set, connecting in VPN mode offers to elevate via `pkexec` or switch to Proxy mode.

## System Tray & Shortcuts {#tray}

Closing the window hides RVC to the tray without disconnecting VPN. Tray dot colors: green — connected, purple — connecting, red — error.

- **Left-click** — compact menu with connection timer, Connect/Disconnect button, and quick locations.
- **Double-click** — opens the main window directly.
- **Right-click** — full list of hosts grouped by subscription with ping.

Shortcuts: **Ctrl+Enter** (connect/disconnect), **Ctrl+F** (search locations), **Ctrl+P** (ping all), **F5** (refresh subscriptions), **Ctrl+V** (paste subscription), **Esc** (hide to tray), **Ctrl+Q** (quit).

## Data Location & Uninstalling {#data}

- Installed builds (`.deb` or `install.sh`) store data in `~/.local/share/rvc` (or `$XDG_DATA_HOME/rvc`).
- Portable runs store data in `data/` next to the extracted folder.
- Subscriptions and keys in `state.bin` are encrypted with a key bound to your machine and user account.

**Uninstall:**
- `.deb` install: `sudo apt remove rvc`
- `install.sh --system`: remove `/opt/rvc`, `/usr/local/bin/rvc`, `/usr/share/applications/rvc.desktop`, and `/usr/share/polkit-1/actions/com.makdren.rvc.policy`.

## Building from Source {#build}

You can build `.deb` and portable `.tar.gz` yourself from the release source archive (`RVC-windows-<version>-source.zip`):

1. Install dependencies (Ubuntu / Debian):
   ```bash
   sudo apt-get update
   sudo apt-get install -y build-essential pkg-config libgtk-3-dev libayatana-appindicator3-dev python3
   ```
   You also need **JDK 21**, **Go 1.24+**, and **Rust**.
2. Run the build script:
   ```bash
   chmod +x desktop/linux/build-linux.sh
   RVC_VERSION=1.2.5 ./desktop/linux/build-linux.sh amd64
   ```
   Output packages will appear in `dist/`.
