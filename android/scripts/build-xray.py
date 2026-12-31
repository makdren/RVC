#!/usr/bin/env python3
"""Build the pinned Android Xray wrapper with RVC's compact traffic API."""
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from urllib.request import urlretrieve
from zipfile import ZipFile

VERSION = "26.12.31"
SOURCE_SHA256 = "afee48fba6e2e33a7c65e98cfe2089159bfbd624e787bb6ca16effe3dd3a17c9"
MOBILE = "v0.0.0-20261011034528-197770444867"
SCRIPTS = Path(__file__).resolve().parent


def verify(path, expected):
    with path.open("rb") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != expected:
            raise SystemExit(f"SHA-256 verification failed: {path.name}")


def main():
    if len(sys.argv) != 2:
        raise SystemExit("Usage: build-xray.py PATH_TO_OFFICIAL_AAR")
    assets = Path(sys.argv[1]).resolve()
    expected_aar = (SCRIPTS / "natives.sha256").read_text(encoding="utf-8").split()[0]
    verify(assets, expected_aar)
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    ndk = os.environ.get("ANDROID_NDK_HOME") or (Path(sdk) / "ndk" / "27.2.12479018" if sdk else "")
    if not sdk or not ndk or not Path(ndk).is_dir():
        raise SystemExit("Set ANDROID_HOME and install NDK 27.2.12479018.")
    env = dict(os.environ, ANDROID_HOME=sdk, ANDROID_NDK_HOME=str(ndk), GOTOOLCHAIN="local")
    with TemporaryDirectory(prefix="rvc-xray-build-") as tmp:
        work = Path(tmp)
        archive = work / "source.zip"
        urlretrieve(f"https://codeload.github.com/2dust/AndroidLibXrayLite/zip/refs/tags/v{VERSION}", archive)
        verify(archive, SOURCE_SHA256)
        with ZipFile(archive) as source:
            source.extractall(work)
        package = work / f"AndroidLibXrayLite-{VERSION}"
        shutil.copyfile(SCRIPTS / "xray" / "rvc_traffic.go", package / "rvc_traffic.go")
        with ZipFile(assets) as aar:
            for name in ("geoip.dat", "geoip-only-cn-private.dat", "geosite.dat"):
                aar.extract(f"assets/{name}", package)
        bins = work / "bin"
        bins.mkdir()
        env.update(GOBIN=str(bins), PATH=str(bins) + os.pathsep + env["PATH"])
        subprocess.run([
            "go", "install", f"golang.org/x/mobile/cmd/gomobile@{MOBILE}", f"golang.org/x/mobile/cmd/gobind@{MOBILE}",
        ], cwd=package, env=env, check=True)
        gomobile = bins / ("gomobile.exe" if os.name == "nt" else "gomobile")
        target = work / "libv2ray.aar"
        subprocess.run([
            gomobile, "bind", "-target=android", "-androidapi", "26", "-trimpath",
            "-ldflags=-s -w -buildid= -checklinkname=0 -extldflags=-Wl,-z,max-page-size=16384",
            "-o", target, ".",
        ], cwd=package, env=env, check=True)
        destination = SCRIPTS.parent / "app" / "libs"
        destination.mkdir(parents=True, exist_ok=True)
        with TemporaryDirectory(prefix="rvc-xray-", dir=destination) as stage:
            staged = Path(stage) / target.name
            shutil.copyfile(target, staged)
            staged.replace(destination / target.name)


if __name__ == "__main__":
    main()
