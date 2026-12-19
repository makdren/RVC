#!/usr/bin/env python3
"""Build libveil-go.so (4 Android ABIs) from pinned redstone-md/veil commit + rvcbridge JNI."""
import argparse
import os
from pathlib import Path
import platform
import shutil
import subprocess
from tempfile import TemporaryDirectory
from urllib.request import urlretrieve
from zipfile import ZipFile

VEIL_REV = "4a17388c78f10ac442e54182f2ebb5941c196d17"
VEIL_VERSION = "0.7.0"
ABIS = (
    ("arm64-v8a", "arm64", "aarch64-linux-android"),
    ("armeabi-v7a", "arm", "armv7a-linux-androideabi"),
    ("x86_64", "amd64", "x86_64-linux-android"),
    ("x86", "386", "i686-linux-android"),
)
SCRIPTS = Path(__file__).resolve().parent


def stage_veil_source(veil_dir: str | None, work: Path) -> Path:
    if veil_dir:
        src = Path(veil_dir) / "core"
        if not src.is_dir():
            raise SystemExit(f"Invalid veil dir: {src}")
        dst = work / "core"
        shutil.copytree(src, dst)
        return dst
    archive = work / "veil.zip"
    urlretrieve(f"https://codeload.github.com/redstone-md/veil/zip/{VEIL_REV}", archive)
    with ZipFile(archive) as zf:
        zf.extractall(work)
    return work / f"veil-{VEIL_REV}" / "core"


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--veil-dir", default=os.environ.get("RVC_VEIL_SRC", ""))
    args = parser.parse_args()

    system = platform.system()
    host = {"Windows": "windows-x86_64", "Darwin": "darwin-x86_64", "Linux": "linux-x86_64"}[system]
    suffix = ".exe" if system == "Windows" else ""
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    ndk = os.environ.get("ANDROID_NDK_HOME") or (Path(sdk) / "ndk" / "27.2.12479018" if sdk else "")
    clang = (Path(ndk) / "toolchains" / "llvm" / "prebuilt" / host / "bin" / f"clang{suffix}").resolve()
    if not clang.is_file():
        raise SystemExit("Set ANDROID_NDK_HOME (or ANDROID_HOME) with NDK 27.2.12479018.")

    base_env = dict(os.environ, GOTOOLCHAIN="local", GOOS="android", CGO_ENABLED="1")
    if "GOPROXY" not in base_env:
        base_env["GOPROXY"] = "https://goproxy.cn,https://proxy.golang.org,direct"

    with TemporaryDirectory(prefix="rvc-veil-android-") as tmp:
        work = Path(tmp)
        core = stage_veil_source(args.veil_dir or None, work)
        shutil.copytree(SCRIPTS / "veil" / "rvcbridge", core / "internal" / "rvcbridge")
        shutil.copytree(SCRIPTS / "veil" / "cmd" / "rvc-veil-android", core / "cmd" / "rvc-veil-android")

        ldflags = (
            f"-s -w -buildid= "
            f"-X github.com/redstone-md/veil/core/internal/buildinfo.Version={VEIL_VERSION} "
            f"-X github.com/redstone-md/veil/core/internal/buildinfo.Commit={VEIL_REV[:12]}"
        )
        for abi, arch, triple in ABIS:
            env = dict(
                base_env,
                GOARCH=arch,
                GOARM="7" if arch == "arm" else "",
                CC=f'"{clang.as_posix()}" --target={triple}26',
                CGO_LDFLAGS="-Wl,-soname=libveil-go.so -Wl,-z,max-page-size=16384",
            )
            out_dir = SCRIPTS.parent / "app" / "src" / "main" / "jniLibs" / abi
            out_dir.mkdir(parents=True, exist_ok=True)
            out_so = out_dir / "libveil-go.so"
            subprocess.run(
                [
                    "go", "build", "-trimpath", "-buildvcs=false", "-buildmode=c-shared",
                    "-ldflags", ldflags, "-o", str(out_so), "./cmd/rvc-veil-android",
                ],
                cwd=core,
                env=env,
                check=True,
            )
            header = out_dir / "libveil-go.h"
            if header.exists():
                header.unlink()
            print(f"Veil Android ({abi}): {out_so.stat().st_size} bytes")


if __name__ == "__main__":
    main()
