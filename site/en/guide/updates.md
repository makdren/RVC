# App Updates

RVC checks for a new version in the background each time you open the app. When an update is available, a compact banner appears on the home screen. Tap **Details** to view the changelog and download progress. To check manually, go to **Settings → About → Check for updates**.

The details dialog shows the current and new versions, APK size, and scrollable release notes. Tap **Update** to download the APK matching your CPU architecture and open the system installer. During download, transferred size, percentage, and speed are displayed. RVC then verifies the file and its signature. On the first update, Android will ask you to allow RVC to install apps.

<figure class="update-shot"><img src="/images/android-update-details-1.1.2.png" alt="RVC update dialog showing versions, APK size, and scrollable release notes" width="280" loading="lazy"><figcaption>Example update dialog in a test build</figcaption></figure>

## Verification Before Installation

A downloaded APK is installed only if:

1. its file size and SHA-256 match those published in the release;
2. the package name is `com.makdren.rvc`;
3. the version matches the announced release;
4. **the signing certificate matches the installed app**.

A tampered or third-party APK cannot be installed. Subscriptions and settings are preserved across updates.

## F-Droid Repository {#f-droid}

If you prefer installing and updating apps via **F-Droid**, **Droid-ify**, or **Neo Store**, add the official RVC repository — it updates automatically with every release:

- **Repository URL:** `https://rvcapp.com/fdroid/repo`
- **Repository signing key fingerprint (SHA-256):**
  ```text
  20:20:A9:21:9C:85:B0:AD:0E:A7:3B:09:9E:3A:8F:FC:59:22:26:F4:D8:DD:26:83:2D:D5:17:96:AA:CE:08:63
  ```
- **One-tap add on your phone:** <a href="fdroidrepos://rvcapp.com/fdroid/repo?fingerprint=2020A9219C85B0AD0EA73B099E3A8FFC592226F4D8DD26832DD51796AACE0863">Open in F-Droid / Droid-ify / Neo Store</a>

<p>
  <img src="/images/fdroid-qr.svg" width="180" alt="RVC F-Droid repository QR code" style="border-radius: 12px; background: #fff; padding: 6px;">
</p>

Scan the QR code in F-Droid, Droid-ify, or Neo Store — the URL and fingerprint will be filled in automatically.

## Obtainium {#obtainium}

If you use **[Obtainium](https://obtainium.imranr.dev/)**, you can add RVC in one tap — the preconfigured import automatically ignores Windows releases and picks the right APK for your CPU architecture (`arm64-v8a`, `armeabi-v7a`, `x86_64`, or `x86`) directly from GitHub Releases:

<p>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.makdren.rvc%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fmakdren%2FRVC%22%2C%22author%22%3A%22makdren%22%2C%22name%22%3A%22RVC%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5ERVC-%5B0-9%5D.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D"><img src="/images/badge-obtainium.png" width="161" alt="Get it on Obtainium"></a>
</p>

- Direct deep link (if Obtainium is already installed): <a href="obtainium://app/%7B%22id%22%3A%22com.makdren.rvc%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fmakdren%2FRVC%22%2C%22author%22%3A%22makdren%22%2C%22name%22%3A%22RVC%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5ERVC-%5B0-9%5D.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D">open directly in Obtainium</a>.
- Standalone JSON config: <a href="/obtainium.json" target="_blank">/obtainium.json</a>.

## Windows {#windows}

RVC for Windows checks for updates on launch, when restored from the tray, and once every 12 hours in `windows-vX.Y.Z` releases. The new build downloads when you click **Download** and installs when you click **Install and restart** — only if the archive size and SHA-256 match the published release. See [RVC for Windows](/en/guide/windows#updates) for details.

## Linux {#linux}

Linux releases are published under `linux-vX.Y.Z` tags. If you installed via `.deb`, download the newer package and run `sudo apt install ./rvc_<version>_amd64.deb`; for portable installs, extract the new `.tar.gz` and re-run `./install.sh --system`. See [RVC for Linux](/en/guide/linux).

## macOS {#macos}

RVC for macOS checks `macos-vX.Y.Z` releases (`update-macos.json`). Once size and SHA-256 are verified, click **Open DMG image** and drag `RVC.app` into Applications. See [RVC for macOS](/en/guide/macos#updates).

## Direct links {#direct-links}

- **Android & Android TV (universal APK):** `https://github.com/makdren/RVC/releases/latest/download/RVC-android.apk`
- **Windows (portable ZIP):** `https://github.com/makdren/RVC/releases/latest/download/RVC-windows.zip`
- **Linux (`.deb` for Ubuntu/Debian):** `https://github.com/makdren/RVC/releases/latest/download/RVC-linux.deb`
- **Linux (portable `.tar.gz`):** `https://github.com/makdren/RVC/releases/latest/download/RVC-linux.tar.gz`
- **macOS (`.dmg` Apple Silicon):** `https://github.com/makdren/RVC/releases/latest/download/RVC-macos.dmg`

See what changed in each release on the [Changelog](/en/changelog) page. All releases and source code are available on [GitHub Releases](https://github.com/makdren/RVC/releases).
