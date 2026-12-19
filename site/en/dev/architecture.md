# Architecture

## Traffic path

<div class="arch">
  <div><b>Apps</b>Traffic from all apps except excluded ones</div>
  <div><b>VpnService · TUN</b>System VPN interface, random /30 subnet</div>
  <div><b>Xray-core</b>Built-in TUN inbound, profile rules, DNS over tunnel</div>
  <div><b>or amneziawg-go</b>Separate <code>:awg</code> process, all traffic routed into the tunnel</div>
  <div><b>Server</b>Over VPN per routing rules, everything else direct</div>
</div>

In VPN mode, the TUN file descriptor is passed directly into the core. A local proxy is available in the separate [proxy mode](/en/guide/proxy). For individual requests routed through the VPN, the app can start a temporary password-protected SOCKS instance.

## Processes

| Process | Contents |
| :-- | :-- |
| `com.makdren.rvc` | UI, VpnService, Xray-core (Go runtime from AndroidLibXrayLite), Rust module |
| `com.makdren.rvc:awg` | amneziawg-go only. Started when connecting to AmneziaWG or querying its version |
| `com.makdren.rvc:veil` | Isolated Veil bridge (`libveil-go.so`): accepts local Xray connections and forwards them over `VWP/1` |

AmneziaWG runs in a separate process because two Go runtimes (Xray and amneziawg-go) cannot coexist in one process: loading the second one crashes the app. The processes communicate over Binder: the VPN service sends a duplicate of the TUN descriptor and receives tunnel sockets back to protect them from routing loops.

## Components

| Component | Technology |
| :-- | :-- |
| UI | Kotlin, Jetpack Compose, RenderEffect-based "liquid glass" |
| Core | Xray-core (AndroidLibXrayLite) by default or optional `xray-rust` (0.12.0, experimental Rust core), built-in TUN inbound |
| AmneziaWG | amneziawg-go 3.1 (JNI adapter from amneziawg-android) in the `:awg` process |
| Veil | `rvcbridge` (`libveil-go.so`) in the `:veil` process, wired as a local SOCKS5 outbound for Xray |
| Networking | Rust: reqwest + rustls (subscriptions, geodatabases, updates), 2-thread tokio (TCP ping), ICMP sockets, manual DoH (RFC 8484), memmap2 (geodatabase trimming) |
| Storage | Encrypted files (AES-256-GCM, key in Android Keystore) |
| Background jobs | WorkManager syncs subscriptions, autorouting, geodatabases, and notifications roughly once an hour. Version checks via WorkManager run roughly once a day, alongside a separate check when the app is open |
| Flags | [circle-flags](https://github.com/HatScripts/circle-flags) (MIT), 265 WebP images bundled in the APK |

## Windows {#windows}

| Component | Technology |
| :-- | :-- |
| UI | Kotlin, Compose Multiplatform (Desktop), common `shared` module: parsers, config builder, routing |
| Core | `rvc-core.exe` — Xray-core as a Go library in a separate process (plus `rvc-veil.exe` for Veil). Commands and configs are JSON lines over stdin, with no temp files or control ports. Both child processes are bound to a Windows Job Object (`KILL_ON_JOB_CLOSE`), ensuring exit or crash cleans up cores and routes |
| TUN | Xray TUN inbound on wintun: adapter "RVC", `10.33.0.2/30`, DNS `10.33.0.1`. Routes (`autoSystemRoutingTable`), outbound binding to the physical adapter, and WFP filters are managed by the core itself; on wake from sleep (`WM_POWERBROADCAST`), the tunnel reconnects automatically |
| Networking | `rvcnet.dll` — the same Rust module used on Android, exposed via C ABI and JNA |
| Storage | JSON encrypted with DPAPI. Portable builds store `data/state.bin`; earlier installed builds used `%LOCALAPPDATA%\RVC\state.bin` |
| Ping | Temporary Xray instance inside `rvc-core`: even while TUN is active, its outbounds bypass the tunnel |
| Tray | Custom popup menu window over `java.awt.TrayIcon`; a second launch forwards links to the running instance via an `inbox` directory (WatchService) |

When minimized to the tray, the window is destroyed completely and traffic counters stop polling: the core uses about 30 MB while the window still restores immediately even after long idle periods.

## Power efficiency

- Most screens do not redraw while idle. Animated backgrounds and indicators update only while visible.
- Speed in the UI updates once per second only while visible. When backgrounded, the notification updates every 3 seconds; with the screen off, counters are polled every 10 seconds.
- Tunnel health checks wake the radio once per minute with the app open, every 3 minutes with the screen on, and every 5 minutes with the screen off.
- The notification is updated only when its text changes.
- The animated background is rasterized once into a texture; cards in scrollable lists render without backdrop capture, blur, or shadows. During scrolling, average frame time is about 6 ms within an 8.3 ms frame budget at 120 Hz.
- Card press compression triggers only after the tap timeout, so starting a scroll does not jitter the list.
- Third-party VPNs are detected by subscribing to network changes without polling.
- Before connecting, only the required tags are extracted from geodatabases so the core uses less memory.

When idle with the VPN connected, the app uses less than 1% of a single CPU core.
