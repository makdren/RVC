---
outline: [2, 2]
---

# Changelog

All versions and release files are available on [GitHub Releases](https://github.com/makdren/RVC/releases). New updates are announced via a banner on the app's home screen.

## 1.3.8 <Badge type="tip" text="latest" /> {#v1-3-8}

*December 31, 2026 · Android & Android TV*

- **Editable routing profiles:** Edit, add, and remove routing rules for both custom profiles and provider routing profiles.
- **Updated cores and geo assets:** `Xray-core v26.12.31` (`AndroidLibXrayLite`), `xray-rust v0.13.0`, `AmneziaWG v3.1.20261221`, and refreshed `geoip.dat` / `geosite.dat`.
- **Subscription sharing & QR:** Improved QR decoding reliability and LAN peer transfer stability.
- **Dependency updates:** Gradle 9.9.4, Kotlin 2.5.0, Compose, and `rvcnet` libraries.

## macOS 1.2.7 <Badge type="info" text="macOS" /> {#macos-1-2-7}

*December 31, 2026 · macOS (Apple Silicon)*

- **Editable routing profiles:** Edit, add, and remove routing rules for custom and provider routing profiles.
- **Updated cores and dependencies:** `Xray-core v26.12.31`, `AmneziaWG v3.1.20261221`, refreshed `geoip.dat` / `geosite.dat`, `rvcnet`, and Kotlin/Compose.

## Windows 1.2.6 <Badge type="info" text="Windows" /> {#windows-1-2-6}

*December 31, 2026 · Windows (Portable)*

- **Editable routing profiles:** Edit, add, and remove routing rules for custom and provider routing profiles.
- **Updated cores and dependencies:** `Xray-core v26.12.31`, `xray-rust v0.13.0`, `AmneziaWG v3.1.20261221`, refreshed geo assets, `rvcnet`, and Kotlin/Compose.

## Linux 1.2.6 <Badge type="info" text="Linux" /> {#linux-1-2-6}

*December 31, 2026 · Linux (.deb and portable tar.gz)*

- Synced routing profile editing and core updates (`Xray-core v26.12.31`, `AmneziaWG v3.1.20261221`, `rvcnet`, Kotlin/Compose) with Desktop 1.2.6.

## macOS 1.2.6 <Badge type="info" text="macOS" /> {#macos-1-2-6}

*December 29, 2026 · macOS (Apple Silicon)*

- **Desktop & Notification Center widgets:** Three sizes matching the app style with live VPN status, connect toggle, and quick location switching.
- **Connect without re-entering your password:** Added a background helper option in Settings — enter your password once to enable it, and VPN connects right away even after restarting RVC or rebooting your Mac.
- **macOS look & feel:** Transparent top bar behind the window controls and a monochrome menu bar icon that adapts to light and dark themes.
- **Sharing subscriptions from your phone:** Improved QR code scanning, stopped the Mac from disappearing in nearby device discovery, and fixed window redrawing when pressing "New code".
- **Stability:** Fixed an unexpected crash while VPN is active.

## 1.3.7 {#v1-3-7}

*December 28, 2026 · Android & Android TV*

- **Dialog buttons:** Fixed an issue where dialog buttons (Cancel, Add, Send, etc.) appeared disabled on Android and Android TV; preserved focus and accent highlights on Android TV.
- **Subscription sharing:** Added a Mac icon when sharing subscriptions between devices.

## macOS 1.2.5 <Badge type="info" text="macOS" /> {#macos-1-2-5}

*December 28, 2026 · macOS (Apple Silicon)*

- **First macOS release:** Native RVC client for Apple Silicon Macs (M1–M5) with the familiar interface, smooth rendering, and fast startup.
- **VPN & Proxy modes:** Route all Mac traffic through a system VPN with one-time Touch ID or password approval and automatic reconnect after sleep, or use Proxy mode without a password and with automatic network proxy setup.
- **Easy install & background controls:** One-line Terminal install or DMG image, menu bar icon, `⌘` shortcuts, login autostart, built-in Veil, and verified in-app updates.

## 1.3.6 {#v1-3-6}

*December 23, 2026 · Android & Android TV*

- **Subscriptions:** Fixed button spacing in the top bar of the subscriptions screen.
- **Subscription sharing:** Pressing "New code" now refreshes only the QR code without redrawing or collapsing the dialog; improved vertical alignment of step text next to numbered circles.
- **Accent buttons:** Highlighted key actions with the accent color — "Paste" and "Scan QR" when adding a subscription, as well as primary action buttons across subscriptions, routing, and ping.

## Windows 1.2.5 {#windows-1-2-5}

*December 23, 2026 · Windows (portable)*

- **Subscription sharing:** Pressing "New code" now refreshes only the QR code and pairing code without redrawing the dialog; improved vertical alignment of step text next to numbered circles.
- **Accent buttons:** Highlighted primary actions with the accent color across import, subscription sharing, routing, subscriptions, and ping.

## Linux 1.2.5 {#linux-1-2-5}

*December 23, 2026 · Linux (.deb and portable tar.gz)*

- Synced UI and subscription-sharing dialog improvements from desktop 1.2.5.

## 1.3.5 {#v1-3-5}

<small>December 22, 2026 · [Android & Android TV release](https://github.com/makdren/RVC/releases/tag/v1.3.5)</small>

- **Cross-client subscription transfer.** You can now send and receive subscriptions directly between all RVC clients (Android, Android TV, Windows, and Linux) over your local network with no relay servers — via QR code, automatic device discovery with a 6-digit code, or a copyable transfer code.
- **Batch transfer & hidden links.** Send one or multiple subscriptions at once, read transfer QR codes from images, and keep provider `hide-url` links hidden on both devices.
- **Reliability with active VPN.** Local LAN discovery and sockets bind directly to Wi-Fi/Ethernet so an active VPN tunnel does not block transfers.

## Windows 1.2.4 <Badge type="info" text="Windows" /> {#windows-v1-2-4}

<small>December 22, 2026 · [Windows release](https://github.com/makdren/RVC/releases/tag/windows-v1-2-4)</small>

- **Cross-client subscription transfer.** Added **Receive** and **Send** dialogs with QR code generation, automatic LAN device discovery, 6-digit verification code, code paste, and QR-from-image import.
- **Multiple subscriptions & privacy.** Supports batch sending and preserves hidden subscription links (`hide-url`).
- **Polished UX.** Transfer dialogs adapt cleanly to narrow windows, and import errors show clear details when a subscription fails to load.

## Linux 1.2.4 <Badge type="info" text="Linux" /> {#linux-v1-2-4}

<small>December 22, 2026 · [Linux release](https://github.com/makdren/RVC/releases/tag/linux-v1-2-4)</small>

- **Cross-client subscription transfer.** Added direct encrypted subscription sharing with Android, Android TV, Windows, and other Linux PCs via QR code, 6-digit PIN discovery, or copyable code.
- **Batch transfer & hidden links.** Transfer multiple subscriptions at once, read transfer QR codes from image files, and keep hidden URLs private.

## 1.3.4 {#v1-3-4}

<small>December 21, 2026 · [Android & Android TV release](https://github.com/makdren/RVC/releases/tag/v1.3.4)</small>

- **Faster and lighter Veil.** Veil is now built directly into the app instead of running as a separate background process, reducing app size, memory usage, and battery drain.
- **Adaptive subscription update date.** The last-updated timestamp on phones and Android TV adapts cleanly to large system fonts and narrow screens without clipping or breaking cards.
- **Network stability.** Improved reliability of network requests and reconnects in Veil.

## Windows 1.2.3 <Badge type="info" text="Windows" /> {#windows-v1-2-3}

<small>December 21, 2026 · [Windows release](https://github.com/makdren/RVC/releases/tag/windows-v1-2-3)</small>

- **Faster and lighter Veil.** Veil is now built directly into the client without a separate background process, making connections and ping checks faster while using less memory.
- **VPN core selector.** Added a setting to switch between standard `Xray-core` and lightweight `xray-rust`. If a server uses unsupported options or per-app exclusions are enabled, RVC automatically uses `Xray-core`.
- **Adaptive date & UI.** The subscription last-updated date adapts cleanly to Windows display scaling and font sizes. Keeps the familiar interface, smooth animations, and instant tray wake-up.

## Linux 1.2.3 <Badge type="info" text="Linux" /> {#linux-v1-2-3}

<small>December 21, 2026 · [Linux release](https://github.com/makdren/RVC/releases/tag/linux-v1-2-3)</small>

- **First Linux release (x64).** Desktop RVC client with the same interface, system tray, keyboard shortcuts, subscriptions, and built-in Veil protocol.
- **Easy installation.** Available as a `.deb` package for Ubuntu, Debian, and Linux Mint (VPN permissions are configured automatically on install) and a portable `.tar.gz` archive with `install.sh` for any distribution. See the [Linux guide](/en/guide/linux).

## 1.3.3 {#v1-3-3}

<small>December 19, 2026 · [Android & Android TV release](https://github.com/makdren/RVC/releases/tag/v1.3.3)</small>

- **Veil protocol (`veil://`).** Added `veil://` link import, connection through Veil with full routing support, and location ping checks, along with lower memory usage.
- **`xray-rust` core update.** Updated the experimental Rust core to **`0.12.0`**.
- **Subscriptions & UI.** When a provider hasn't configured a dedicated RVC rule, the app automatically checks for Auto-select and server descriptions without losing nodes. Added the last-updated timestamp to the provider card and Subscriptions screen, and removed the "Switch on failure" setting.

## Windows 1.2.2 <Badge type="info" text="Windows" /> {#windows-v1-2-2}

<small>December 19, 2026 · [Windows release](https://github.com/makdren/RVC/releases/tag/windows-v1-2-2)</small>

- **Veil protocol (`veil://`).** Added Veil support in VPN and proxy modes, plus location ping checks.
- **Idle, sleep & reconnect stability.** Fixed delayed tray opening after long idle periods and fixed stale connections when switching locations or waking from sleep — the VPN now reconnects automatically.
- **Subscriptions & UI.** Added automatic fallback to get Auto-select and server descriptions without a separate panel rule, added the last-updated timestamp, and removed the "Switch on failure" setting.

## 1.3.2 {#v1-3-2}

<small>December 13, 2026 · [Android & Android TV release](https://github.com/makdren/RVC/releases/tag/v1.3.2)</small>

- **`xray-rust` compatibility.** Fixed launching complex configurations (including LTE/XHTTP and Auto-select). If a location uses a feature not yet supported by `xray-rust`, RVC automatically falls back to `Xray-core` and shows a clear error message.
- **Accurate `xray-rust` ping.** Latency checks now measure real server response times (~75–130 ms) instead of inflated cold-start values.
- **Performance & battery.** Faster subscription refreshes and location pings, plus smoother swipe and Liquid Glass animations with lower CPU usage.

## Windows 1.2.1 <Badge type="info" text="Windows" /> {#windows-v1-2-1}

<small>December 13, 2026 · [Windows release](https://github.com/makdren/RVC/releases/tag/windows-v1-2-1)</small>

- **Home layout & scrolling.** Removed outer page scrolling in wide two-column layout: **Quick Select** scrolls inside its own card without pulling the whole screen.
- **Full responsive support.** Lowered minimum window size to **`420×500`**, centered content neatly on 2K/4K displays, and adapted navigation for narrow windows.

## 1.3.1 {#v1-3-1}

<small>December 13, 2026 · [Android & Android TV release](https://github.com/makdren/RVC/releases/tag/v1.3.1)</small>

- **`xray-rust` compatibility.** Fixed startup errors across many provider subscriptions (including Auto-select balancers and Reality/XHTTP configs).
- **Diagnostics.** Duplicate startup errors are grouped cleanly and logged without exposing keys.

## Windows 1.2.0 <Badge type="info" text="Windows" /> {#windows-v1-2-0}

<small>December 13, 2026 · [Windows release](https://github.com/makdren/RVC/releases/tag/windows-v1.2.0)</small>

- **Update dialog.** Redesigned update banner and dialog with version chips (`old → new`), smooth download progress bar, SHA-256 verification status, and grouped changelog notes.
- **Home screen & scrolling.** Mouse-wheel scrolling inside Quick Select no longer scrolls the outer home view. Removed blank banner cards caused by invisible characters in provider metadata.
- **Performance & cleanup.** Unified 1 Hz status timer, batched ping UI updates, and removed unused code.

## 1.3.0 {#v1-3-0}

<small>December 13, 2026 · [Android & Android TV release](https://github.com/makdren/RVC/releases/tag/v1.3.0)</small>

- **VPN Core selector (`xray-rust`).** Added a **VPN Core** option in phone and Android TV settings: `Xray-core` remains default, with an option to switch to the experimental Rust core (`xray-rust 0.11.0`, ABI `1.18`, lower memory footprint) supporting TUN VPN, proxy mode, and latency probing. Both core versions are shown in "About".
- **Performance & energy efficiency.** Eliminated initial Settings scroll jank after adding a subscription: background auto-ping runs at background priority, capped at 2 workers, saving results to disk once on completion. Split Settings sections into lazy `LazyColumn` items and reduced home recompositions.
- **Liquid Glass & animations.** Added an **Interactive Liquid Glass** toggle in Appearance & Device (disables moving highlights and releases the tilt sensor). Reworked rim highlight physics for smooth 360° perimeter response on dialogs without corner jumps, and made scrolling to the selected location smooth and continuous.
- **UI fixes.** Fixed overlap of subscription title and "Locations" header during subscription switching, announcement expansion, and VPN connection; fixed header blur bleeding into top cards; fixed markdown formatting in the update dialog.

## Windows 1.1.9 <Badge type="info" text="Windows" /> {#windows-v1-1-9}

<small>December 12, 2026 · [Windows release](https://github.com/makdren/RVC/releases/tag/windows-v1.1.9)</small>

- **Locations & Quick Select.** Shows protocol and transport (`VLESS · Reality · Vision`, `VLESS · Reality · XHTTP`, etc.) as fallback when no server description is provided, including `XRAY_JSON` nodes. Quick Select matches subscription order with scrolling and zero UI lag when switching locations.
- **Single-location ping.** Ping an individual server by clicking its latency badge/icon or via the context menu without changing the active server.
- **System tray.** Single left-click opens the compact menu with double-click debounce; double left-click opens only the main window; right-click opens all available hosts grouped by subscription with scrolling.
- **Subscriptions & logos.** Added SVG support for `profile-logo-url` headers and fixed premature title ellipsis truncation.

## 1.2.7 {#v1-2-7}

<small>December 12, 2026 · [Android & Android TV release](https://github.com/makdren/RVC/releases/tag/v1.2.7)</small>

- **Locations & protocols.** Displays protocol and transport when no server description is set (including `XRAY_JSON` and Android TV cards); search matches protocol and description too.
- **Ping & animations.** Polished swipe-right single-location ping with haptic feedback and smooth spring return; swipe-left no longer triggers row selection; added smooth transitions when switching subscriptions and locations.
- **Dialogs & stability.** Fixed button label wrapping in confirmation dialogs and fixed startup on Android TV and devices without tilt sensors.

## Earlier releases

For the full history of releases (`1.0.0` – `1.2.6` and `Windows 1.0.0` – `1.1.8`), see [GitHub Releases](https://github.com/makdren/RVC/releases) or the [Russian changelog](/changelog).
