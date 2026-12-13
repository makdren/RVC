# Performance and Benchmarks

## Android 1.2.2 on a phone

November 21, 2026, vivo PD2536 (V2536A), Android 16, Wi-Fi. Tested with the arm64 release build and an active Xray connection. Cloudflare reported the exit country as the Netherlands (`loc=NL`).

| Metric | RVC 1.2.2 | How it was measured |
| :-- | --: | :-- |
| Installed APK size (arm64) | 17.9 MB | Size of `base.apk` |
| Cold start | 139 ms | Average of 3 launches, 137–143 ms |
| Memory with active VPN (PSS) | 113.4 MiB | Median of 3 readings on the home screen |
| Processes / threads with active VPN | 1 / 66 | 3 readings on the home screen |
| Frames on home screen over 10 s with active VPN | 18 | Median of 3 intervals, 16–18 frames |
| Background CPU with active VPN | 0.50% of one core | Median of 3 60 s intervals |
| CPU per 100 MB downloaded in Chrome | 5.10 s | Median of 5 downloads of 50 MB, scaled to 100 MB |
| Download speed over VPN in Chrome | 63.9 Mbps | Median of the same downloads, 43.7–75.2 Mbps |

Startup was measured with `am start -W` after force-stopping the process, discarding the first warm-up run. Memory and frame counts were measured with `dumpsys meminfo` and `dumpsys gfxinfo`. CPU time was computed from `utime + stime` across all RVC processes.

The test URL was `speed.cloudflare.com/__down?bytes=50000000`. Chrome downloads ran over HTTP/1.1. For every download, both the response payload size and the TUN counter delta were verified. In a separate run, system `curl` measured 5.56 s of CPU per 100 MB and 74.5 Mbps. Pinpointing the difference from the October benchmark requires testing both versions on the same route in a single test session.

The arm64 APK grew from 17.4 MB in 1.0.8 to 17.9 MB in 1.2.2, an increase of 3.1%, driven mainly by app code and native libraries.

## Traffic counters in Android 1.2.2 and Windows 1.1.5

Xray aggregates uplink and downlink traffic directly inside the core. On Android, AmneziaWG also returns pre-summed totals. The app reads these values when refreshing traffic counters.

In a Go microbenchmark on Windows with 12 Xray outbounds, reading counters took about 1.0 µs instead of 6.0 µs, and per-read allocations dropped from 2,504 to 32 bytes. The benchmark covers reading and summing the core counters.

## Android 1.1.0 and Windows 1.1.2

- Android: the site-reachability check timer runs only while the app screen is open.
  Background network changes do not trigger this check; returning to the app refreshes the result using the cache.
  VPN operation is unaffected.
- Windows 1.1.2: core startup was deferred until the first connection or server ping.
  In 1.1.3, the pre-1.1.2 pre-launch behavior was restored while investigating a Defender false-positive regression.
- HTTP: the initial response buffer is capped at 64 KiB and grows as data is read within the size limit.
  A remote server can no longer trigger a large upfront allocation via `Content-Length` alone.

## Comparison with INCY and Happ (October 27, 2026)

Measured on the same phone: vivo PD2536, Android 16, Wi-Fi, one Remnawave subscription, "Netherlands" location in all three apps (exit verified via `cdn-cgi/trace`: `loc=NL`), October 27, 2026.

| | RVC 1.0.8 | INCY 3.8.2 | Happ 4.9.0 |
| :-- | --: | --: | --: |
| Installed APK size | **17.4 MB (16.5 MiB)** | 53.8 MB | 63.8 MB |
| Cold start (average of 3) | **156 ms** | 742 ms | 303 ms |
| Memory with VPN connected (PSS) | **88 MB** | 135 MB | 211 MB |
| Processes / threads | **1 / 65** | 2 / 105 | 3 / 180 |
| Frames over 10 s on home screen while connected | 29 | **13** | 917 |
| CPU per 100 MB downloaded (Chrome, median) | **2.0 s** | 2.2 s | 2.4 s |
| Background idle CPU (median of 3 × 60 s) | 0.5% core | **0.3% core** | 0.6% core |

Tunnel throughput was identical across all three — 50 MB downloaded in 6–7 seconds (~60–70 Mbps), bottlenecked by the server rather than the client.

Changes since the previous test (RVC 1.0.6, INCY 3.7.9, Happ 4.8.0, "Auto-select"): RVC launches faster (203 → 156 ms) thanks to a Baseline Profile and a single Keystore call at startup; INCY stopped redrawing the home screen on every frame and now has the lowest idle usage. Happ still renders at roughly 90 fps while the home screen is open.

## What changed in 1.0.8

Startup was sped up in two ways:

- **Baseline Profile.** A list of methods used during startup, home-screen scrolling, and settings is bundled in the APK. Android ahead-of-time compiles them at install instead of interpreting them on early launches. The profile is generated on an emulator by the `:baselineprofile` module.
- **One Keystore operation instead of five or more.** Previously, every encrypted file (settings, subscriptions, servers, profiles) was decrypted directly with an Android Keystore key — a system service IPC per file. Now files are encrypted with a data key, and only that key is protected by Keystore.

Emulator benchmark (Android 15, software rendering, so absolute times are higher than on a phone), cold start after profile compilation:

| | 1.0.7 | 1.0.8 |
| :-- | --: | --: |
| Cold start | 2.3–2.9 s | **0.9–1.4 s** |
| Reading stored data | 120–375 ms | **55–125 ms** |

## Why not hev-socks5-tunnel

INCY and Happ forward packets through `hev-socks5-tunnel` and a local SOCKS port. RVC avoids this design: `127.0.0.1` must not expose ports that other apps could discover and use to learn the server IP (see [Security](/en/dev/security)). Connecting `hev` to the core over a Unix socket is not possible without breaking UDP, because SOCKS requires a localhost UDP port for UDP relay. Profiling also showed that CPU time is dominated by syscalls that `hev` still makes on every packet.

## UI in the RVC 1.0.8 test

The home screen renders frames only when something changes — the timer and speed indicators update once per second. Happ renders around 90 fps while its home screen is open; INCY since 3.8 also redraws only on change. The live background is rasterized once into a texture; during scrolling, average frame time is around 6 ms within an 8.3 ms budget at 120 Hz.

## October comparison methodology

- CPU — sum of `utime+stime` across all app processes from `/proc/<pid>/stat`;
- memory — `dumpsys meminfo`, frames — `dumpsys gfxinfo`, startup — `am start -W`;
- profiling — `simpleperf record --app` on a profileable build.

- downloads — Chrome fetches `speed.cloudflare.com/__down?bytes=50000000`, measuring CPU of the VPN app's processes, median of 4–6 runs, scaled to 100 MB;
- startup — `am start -W` after stopping the app, excluding the first run (cache warm-up).

Background idle measurements include noise from other apps' traffic. On this phone, Happ had bypass enabled for some apps ("Proxy for selected apps" → "Bypass"), so less idle traffic passed through its tunnel; Chrome was routed through the VPN, verified before the download test.
