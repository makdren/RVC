---
outline: [2, 2]
---

# Changelog

All versions and release files are available on [GitHub Releases](https://github.com/makdren/RVC/releases). New updates are announced via a banner on the app's home screen.

## 1.3.2 <Badge type="tip" text="latest" /> {#v1-3-2}

<small>December 13, 2026 · [Android & Android TV release](https://github.com/makdren/RVC/releases/tag/v1.3.2)</small>

- **`xray-rust` compatibility.** Fixed launching `XRAY_JSON` locations (including LTE/XHTTP templates) where service outbounds (`dns`, `blackhole`, `loopback`) were accidentally chained via `proxySettings` / `dialerProxy`. Added automatic transparent fallback to `Xray-core` when a location uses an unsupported feature, and preserved exact engine startup error messages instead of replacing them with a generic subscription error.
- **Accurate `xray-rust` latency.** Location ping now uses 2-pass HTTP `keep-alive` through a temporary local SOCKS5 probe (matching `Xray-core`), reporting true 1-RTT latency (~75–130 ms) instead of cold handshake + system CA reload (~320–500 ms).
- **Performance & power efficiency.** Cached `rustls::ClientConfig` in `rvcnet` (avoiding reparsing ~140 Mozilla root CAs per request) and added fail-fast after the first timeout on unreachable nodes; increased `xray-rust` ping concurrency to 5 workers. Optimized `SwipePingRow` (zero idle animations per row and zero recompositions during drag) and interactive Liquid Glass (`TYPE_GRAVITY` hardware sensor, background `HandlerThread`, event-driven `DisplayListener` with zero 50 Hz main-thread Binder IPC).

## Windows 1.2.1 <Badge type="info" text="Windows" /> {#windows-v1-2-1}

<small>December 13, 2026 · [Windows release](https://github.com/makdren/RVC/releases/tag/windows-v1.2.1)</small>

- **Home layout & scrolling.** Removed outer page scrolling in wide two-column layout: left and right columns fill the exact window height while **Quick Select** fills the remaining space and scrolls strictly inside itself. In single-column layout, scrolling the mouse wheel over Quick Select no longer pulls the whole page.
- **Full responsive support.** Lowered minimum window size from `860×560` to **`420×500`** and centered content neatly on 2K/4K displays. Added 3-tier navigation (full sidebar, compact icon rail, and bottom bar below `620 dp`), and adapted the power button, metrics grid, settings rows, locations sort controls, subscription/routing forms, banners, and all dialogs.

## 1.3.1 {#v1-3-1}

<small>December 13, 2026 · [Android & Android TV release](https://github.com/makdren/RVC/releases/tag/v1.3.1)</small>

- **`xray-rust` compatibility.** Fixed `missing reality short id` startup errors on `XRAY_JSON` subscriptions (including balancers / Auto-select) where providers omit an empty `realitySettings.shortId` — now automatically normalized to `""`, including nested `xhttp`/`splithttp` `downloadSettings`. Added normalization for `publicKey`/`mldsa65Verify` (unpadded base64url), leading `/` on `spiderX`, stripping `outbounds[].sendThrough`, `reverse: null`, `tlsSettings.allowInsecure`, unpinned `disableSystemRoot`, incompatible `fakedns` + domain DNS combinations, and empty routing rules.
- **Diagnostics.** Duplicate `xray-rust` startup errors collapse into `×N`, and startup errors are logged to `logcat` without exposing configs or keys.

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
