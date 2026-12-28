# Build and Release

Download the source archive for the target version from the [GitHub releases page](https://github.com/makdren/RVC/releases). For Android, the archive is named `RVC-x.y.z-source.zip`; for Windows, `RVC-windows-x.y.z-source.zip`. The requirements and commands below apply to the sources in the selected archive.

## Prerequisites

- JDK 21 for building. Sources using Gradle 8.14.3 also work with JDK 17.
- Android 1.2.2 requires Android SDK Platform 37.2, Build Tools 37.0.0, NDK 27.2.12479018, and Go 1.27.
- Rust (stable) with the `aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`, and `i686-linux-android` targets, plus [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk).
- Python 3.11 or newer, GitHub CLI, `unzip`, and `sha256sum` for preparing native components.

## Building

```sh
./scripts/fetch-natives.sh   # builds Xray and AmneziaWG from pinned sources, verifies and trims geodatabases
./scripts/build-rust.sh      # librvcnet.so (networking & Veil) for four ABIs
./gradlew :app:testDebugUnitTest :app:assembleRelease -PrvcVersion=1.3.7
```

APKs are output to `app/build/outputs/apk/release/`, producing per-architecture builds and a universal APK. On Windows, use `.\gradlew.bat` instead of `./gradlew`. In PowerShell, quote version arguments in full, e.g. `"-PrvcVersion=1.3.4"`.

## Signing

Configure `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or set the environment variables `RVC_KEYSTORE`, `RVC_KEYSTORE_PASSWORD`, `RVC_KEY_ALIAS`, and `RVC_KEY_PASSWORD`.

::: danger One key for all versions
In-app updates verify the signing certificate against the installed app. An APK signed with a different key cannot be installed over it.
:::

## Releasing a version

The example below uses version 1.2.1. Substitute the new version number in every command when preparing a release.

```sh
# Rename APKs to RVC-<version>-<abi>.apk and place them in dist/
python scripts/make-update-json.py 1.2.1 dist makdren/RVC notes.txt   # update.json
sha256sum dist/RVC-1.2.1-*.apk > dist/SHA256SUMS
gh release create v1.2.1 -R makdren/RVC dist/RVC-1.2.1-*.apk dist/RVC-1.2.1-source.zip dist/update.json dist/SHA256SUMS
```

In `notes.txt`, lines starting with `- ` appear in the update details dialog. Group entries by topic within a release. A single bullet may cover multiple changes if they belong to the same feature or scenario. Use identical items across the GitHub release, the website, and the update dialog. On Windows, run the script with `PYTHONIOENCODING=utf-8`.

`versionCode` = `MAJOR × 10000 + MINOR × 100 + PATCH`.

## update.json format

RVC reads `update.json` from the latest Android release on app launch and manual check. A background job also checks for updates roughly once a day. If GitHub is unreachable, the client falls back to a copy of the manifest on the `updates` branch via jsDelivr.

```json
{
  "versionCode": 10201,
  "versionName": "1.2.1",
  "notes": ["What changed"],
  "assets": {
    "arm64-v8a": {"url": "https://github.com/makdren/RVC/releases/download/v1.2.1/RVC-1.2.1-arm64-v8a.apk", "sha256": "…", "size": 17535484},
    "universal": {"url": "https://github.com/makdren/RVC/releases/download/v1.2.1/RVC-1.2.1-universal.apk", "sha256": "…", "size": 64374274}
  }
}
```

## Windows {#windows}

In Git Bash, install JDK 21, Go 1.27, and Rust with the `x86_64-pc-windows-gnu` (MinGW-w64) target. The `desktop/` module is Compose Multiplatform built on top of the common `shared` module.

```sh
desktop/scripts/build-natives.sh         # rvc-core.exe (Go + Xray-core), rvcnet.dll (networking & Veil), wintun.dll, and geodatabases
python desktop/scripts/build-xray-rust.py # optional: rvc-xray-rust.exe
./gradlew :desktop:test :desktop:createReleaseDistributable "-PrvcDesktopVersion=1.2.3"
```

For distribution, `desktop/build/compose/binaries/main-release/app/RVC` is packaged into `RVC-windows.zip` with `portable.txt` and verified by checksum.

Publish as a separate `windows-vX.Y.Z` release marked **not** as latest, so `releases/latest` continues pointing to Android and its `update.json`:

```sh
python scripts/make-windows-update.py 1.2.3 dist makdren/RVC notes-windows.txt   # update-windows.json
gh release create windows-v1.2.3 -R makdren/RVC --latest=false dist/RVC-windows.zip dist/RVC-windows-1.2.3-source.zip dist/update-windows.json
```

RVC for Windows finds the newest `windows-v…` release via the GitHub API and reads `update-windows.json` from it:

```json
{
  "version": "1.2.3",
  "notes": ["What changed"],
  "portable": {"url": "https://github.com/makdren/RVC/releases/download/windows-v1.2.3/RVC-windows.zip", "sha256": "…", "size": 89761181}
}
```

Archives are accepted only from `github.com/makdren/RVC/releases/download/windows-v…` and only when both size and SHA-256 match. RVC extracts the archive, replaces files in its directory (preserving `data` and `portable.txt`), and restarts; the version number must strictly increase.

## Linux {#linux}

On Ubuntu / Debian (with `build-essential`, `pkg-config`, `libgtk-3-dev`, `libayatana-appindicator3-dev`, `python3`, JDK 21, Go 1.24+, and Rust), build from the root of the extracted source archive:

```sh
chmod +x desktop/linux/build-linux.sh
RVC_VERSION=1.2.3 ./desktop/linux/build-linux.sh amd64
```

This outputs `rvc_1.2.3_amd64.deb` and `RVC-linux-1.2.3-amd64-portable.tar.gz` into `dist/`. Automated CI builds and `linux-vX.Y.Z` releases are handled by `.github/workflows/build-linux.yml`.

## macOS {#macos}

On macOS (Apple Silicon) with Xcode Command Line Tools, JDK 21, Go 1.27, Rust (`aarch64-apple-darwin`), and Python 3.11+, run:

```sh
chmod +x desktop/macos/build-macos.sh
RVC_VERSION=1.2.5 ./desktop/macos/build-macos.sh arm64
python3 scripts/make-macos-update.py 1.2.5 dist makdren/RVC notes-macos.txt
```

This builds `rvc-core`, `librvcnet.dylib`, `RVC.app` with an AppCDS archive (`rvc.jsa`), and `dist/RVC-macos-1.2.5-arm64.dmg`. Automated CI builds and `macos-vX.Y.Z` releases are handled by `.github/workflows/build-macos.yml`.

## This site

Documentation lives in the `site/` directory of the repository and is built with [VitePress](https://vitepress.dev). GitHub Actions deploys the site to GitHub Pages on changes to `site/` or `.github/workflows/docs.yml` on `main`, as well as after publishing a release.

```sh
cd site
npm ci
npm run docs:dev     # the URL is printed in the terminal, usually http://localhost:5173/
```
