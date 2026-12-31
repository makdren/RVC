---
outline: [2, 3]
---

# RVC for macOS

Native RVC desktop client for **macOS 13+** (**Apple Silicon**: M1–M5) featuring Metal rendering, a menu bar status item, built-in Veil (`VWP/1`), **AmneziaWG** (`amneziawg-go 3.1`), [local network subscription transfer](/en/guide/transfer), and SHA-256 verified updates.

<p><img src="/images/macos-home.jpg" alt="RVC for macOS main window (demo data)" style="border-radius:12px"></p>

<MacosDownload />

## Quick One-Line Install

Open **Terminal** and run this command — it fetches the latest release, verifies SHA-256, installs `RVC.app` into Applications, and clears the Gatekeeper quarantine flag automatically:

```sh
curl -fsSL https://rvcapp.com/install-macos.sh | bash
```

If RVC is already installed, re-running the command opens a menu to update, uninstall (with confirmation), or cancel (pass `--update` or `--uninstall` for non-interactive runs).

To also add the `rvc` terminal command (`/usr/local/bin/rvc`):

```sh
curl -fsSL https://rvcapp.com/install-macos.sh | bash -s -- --cli
```

Uninstall:

```sh
curl -fsSL https://rvcapp.com/install-macos.sh | bash -s -- --uninstall
```

## Installing from DMG (Manual)

1. Download `RVC-macos-x.y.z-arm64.dmg` above (or use the permanent direct link [`RVC-macos.dmg`](https://github.com/makdren/RVC/releases/latest/download/RVC-macos.dmg)) and open it.
2. Drag **RVC.app** into **Applications**.
3. On first launch (ad-hoc signed without Apple notarization), macOS Gatekeeper may show a warning — open *System Settings → Privacy & Security* and click **Open Anyway**, or clear quarantine in Terminal:

```sh
xattr -dr com.apple.quarantine /Applications/RVC.app
```

### Scripted install (optional)

The repository includes `desktop/macos/install.sh`, which installs `RVC.app` from a DMG, clears Gatekeeper quarantine, and optionally links `/usr/local/bin/rvc`:

```sh
./desktop/macos/install.sh --dmg ~/Downloads/RVC-macos-1.2.6-arm64.dmg --cli
```

To uninstall: `./desktop/macos/install.sh --uninstall` (add `--purge` to also remove your profile data).

## VPN Mode & Proxy Mode

- **VPN (TUN)** — routes all Mac traffic through a system `utun` interface with DNS isolation via `scutil` (`State:/Network/Service/com.makdren.rvc/DNS`) and per-app process routing. On connect, macOS prompts once for your password or Touch ID; to skip password prompts even after restarting RVC or rebooting your Mac, enable **Connect without password prompt** in Settings.
- **Proxy** — starts local SOCKS5 (`10808`) and HTTP (`10809`) listeners without admin privileges. When **System Proxy** is enabled, RVC configures HTTP/HTTPS proxy settings on your active macOS network service and restores previous settings on disconnect.

<p><img src="/images/macos-locations.jpg" alt="Locations and ping in RVC for macOS (demo data)" style="border-radius:12px"></p>

## Menu Bar, Shortcuts & Autostart

<p><img src="/images/macos-tray.jpg" alt="RVC menu bar popover on macOS (demo data)" width="300" style="border-radius:12px"></p>

- Closing the window (or pressing `⌘W` / `Esc`) hides RVC to the macOS menu bar without dropping the VPN. Quit cleanly via the menu bar popover or `⌘Q` to tear down `utun` and DNS immediately.
- Shortcuts: `⌘Enter` toggle connection, `⌘1…4` and `⌘,` switch tabs/settings, `⌘F` search locations, `⌘R` update subscriptions, `⌘P` ping all locations, `⌘V` import link from clipboard.
- Login autostart is configured under *Settings → Startup & Tray* and writes `~/Library/LaunchAgents/com.makdren.rvc.plist`.
- When your Mac wakes from sleep (`SystemSleepListener`), an active VPN tunnel reconnects automatically.
- Includes Desktop and Notification Center widgets (Small, Medium, and Large) with live VPN status, connect toggle, and quick location switching.

<p><img src="/images/macos-settings.jpg" alt="RVC for macOS settings (demo data)" style="border-radius:12px"></p>

## Data Storage & Updates {#updates}

Subscriptions and settings are encrypted with **AES-256-GCM** bound to your Mac hardware UUID (`IOPlatformUUID`) and stored in `~/Library/Application Support/RVC`.

RVC checks `macos-vX.Y.Z` releases (`update-macos.json`) for updates. Downloaded DMG files are verified by size and SHA-256 before opening; click **Open DMG image** and drag the updated app into Applications.
