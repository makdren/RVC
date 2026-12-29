# Architecture & Limitations

## Traffic path

<div class="arch">
  <div><b>Apps</b>Traffic from all apps except excluded ones</div>
  <div><b>VpnService · TUN</b>System VPN interface, random /30 subnet</div>
  <div><b>Xray-core</b>Built-in TUN inbound, profile rules, DNS over tunnel</div>
  <div><b>or amneziawg-go</b>Separate <code>:awg</code> process, all traffic routed into the tunnel</div>
  <div><b>Server</b>Over VPN per routing rules, everything else direct</div>
</div>

In VPN mode, the TUN file descriptor is passed directly into the core. A local proxy is available in the separate [proxy mode](/en/guide/routing#proxy). For individual requests routed through the VPN, the app can start a temporary password-protected SOCKS instance.

## Processes

| Process | Contents |
| :-- | :-- |
| `com.makdren.rvc` | UI, VpnService, Xray-core (Go runtime from AndroidLibXrayLite) or `xray-rust`, built-in `rvcnet` module (networking & Veil `VWP/1`) |
| `com.makdren.rvc:awg` | amneziawg-go only. Started when connecting to AmneziaWG or querying its version |

AmneziaWG runs in a separate process because two Go runtimes (Xray and amneziawg-go) cannot coexist in one process: loading the second one crashes the app. The processes communicate over Binder: the VPN service sends a duplicate of the TUN descriptor and receives tunnel sockets back to protect them from routing loops.

## Components

| Component | Technology |
| :-- | :-- |
| UI | Kotlin, Jetpack Compose, RenderEffect-based "liquid glass" |
| Core | Xray-core (AndroidLibXrayLite) by default or optional `xray-rust` (0.12.0, experimental Rust core), built-in TUN inbound |
| AmneziaWG | amneziawg-go 3.1 (JNI adapter from amneziawg-android) in the `:awg` process |
| Veil | Built into Rust `librvcnet.so` (`VWP/1`), running in-process as a local SOCKS5 outbound for Xray |
| Networking | Rust: reqwest + rustls (subscriptions, geodatabases, updates), 2-thread tokio (TCP ping), ICMP sockets, manual DoH (RFC 8484), memmap2 (geodatabase trimming) |
| Storage | Encrypted files (AES-256-GCM, key in Android Keystore) |
| Background jobs | WorkManager syncs subscriptions, autorouting, geodatabases, and notifications roughly once an hour. Version checks via WorkManager run roughly once a day, alongside a separate check when the app is open |
| Flags | [circle-flags](https://github.com/HatScripts/circle-flags) (MIT), 265 WebP images bundled in the APK |

## Windows {#windows}

| Component | Technology |
| :-- | :-- |
| UI | Kotlin, Compose Multiplatform (Desktop), common `shared` module: parsers, config builder, routing |
| Core | `rvc-core.exe` (Xray-core + embedded `amneziawg-go 3.1` netstack for AmneziaWG) or optional `rvc-xray-rust.exe` (`xray-rust 0.12.0`). Commands and configs are JSON lines over stdin, with no temp files or control ports. The child process is bound to a Windows Job Object (`KILL_ON_JOB_CLOSE`), ensuring exit or crash cleans up cores and routes |
| TUN | Xray TUN inbound on wintun: adapter "RVC", `10.33.0.2/30`, DNS `10.33.0.1`. Routes (`autoSystemRoutingTable`), outbound binding to the physical adapter, and WFP filters are managed by the core itself; on wake from sleep (`WM_POWERBROADCAST`), the tunnel reconnects automatically |
| Networking & Veil | `rvcnet.dll` — the same Rust module used on Android (networking & built-in Veil `VWP/1`), exposed via C ABI and JNA |
| Storage | JSON encrypted with DPAPI. Portable builds store `data/state.bin`; earlier installed builds used `%LOCALAPPDATA%\RVC\state.bin` |
| Ping | Temporary Xray instance inside `rvc-core`: even while TUN is active, its outbounds bypass the tunnel |
| Tray | Custom popup menu window over `java.awt.TrayIcon`; a second launch forwards links to the running instance via an `inbox` directory (WatchService) |

When minimized to the tray, the window is destroyed completely and traffic counters stop polling: the core uses about 30 MB while the window still restores immediately even after long idle periods.

## Linux {#linux}

| Component | Technology |
| :-- | :-- |
| UI | Kotlin, Compose Multiplatform (Desktop), common `shared` module |
| Core | `rvc-core` (Xray-core + embedded `amneziawg-go 3.1` netstack in a child process; JSON over stdin) |
| TUN & privileges | Xray TUN inbound (`rvc0`). `.deb` and `install.sh --system` grant `cap_net_admin,cap_net_raw+ep` on `rvc-core` for rootless VPN; falls back to `pkexec` (Polkit) if unset |
| Networking & Veil | `librvcnet.so` — shared Rust module (networking & built-in Veil `VWP/1`) via JNA |
| Storage | JSON encrypted with AES-256-GCM. Profile lives in `~/.local/share/rvc` (or `data/` in portable mode) |
| System proxy | GNOME `gsettings` (previous proxy settings are restored on disconnect) |

## macOS {#macos}

| Component | Technology |
| :-- | :-- |
| UI | Kotlin, Compose Multiplatform (Desktop) with Metal rendering, common `shared` module, and AppCDS (`rvc.jsa`) for faster cold startup |
| Core | `rvc-core` (Xray-core + embedded `amneziawg-go 3.1` netstack). In VPN mode it launches once with administrator privileges (`osascript`) over a private `0600` Unix domain socket and monitors parent exit with `kqueue` (`EVFILT_PROC` + `NOTE_EXIT`) so it never lingers if the GUI exits |
| TUN & DNS | System `utun` (`tun_darwin.go`, gateway `10.33.0.1/30`, local IP `10.33.0.2`), `scutil` DNS (`State:/Network/Service/com.makdren.rvc/DNS`), wake-from-sleep reconnect via `java.awt.desktop.SystemSleepListener`, and `reduceMotion` / Low Power Mode checks |
| Networking & Veil | `librvcnet.dylib` — shared Rust module (networking, `IP_BOUND_IF`/`IPV6_BOUND_IF` physical interface binding, and built-in Veil `VWP/1`) via JNA |
| Storage | JSON encrypted with AES-256-GCM bound to `IOPlatformUUID` (`~/Library/Application Support/RVC`) |
| System proxy | `scutil` + `networksetup` on the active physical network service (HTTP/HTTPS proxy and bypass domains restored on disconnect) |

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

## Limitations {#limitations}

- Encrypted `happ://crypt4/…` and `crypt5/…` links are not supported because the encryption key is not published. `incy://crypt1` is supported.
- Clash/Mihomo YAML format is not supported. Compatible servers from sing-box JSON are imported, while full routing, DNS, and balancers require `XRAY_JSON`.
- The `hide-settings`, `subscription-pin`, and `subscriptions-collapse` headers, custom themes, and `providerid` analytics are not implemented.
- AmneziaWG is supported on Android, Android TV, Windows, Linux, and macOS (on Android/TV via a separate `:awg` process without domain routing; on desktop via embedded `amneziawg-go 3.1` netstack inside `rvc-core`, with full domain routing, proxy mode, and per-app rules).
- RVC has no paid APIs or backend servers: every provider feature is immediately available to any subscription via standard headers.
