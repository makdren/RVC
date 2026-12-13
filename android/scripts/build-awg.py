#!/usr/bin/env python3
"""Build the upstream AWG JNI adapter against the pinned AmneziaWG Go module."""
import hashlib
import os
from pathlib import Path
import platform
import shutil
import subprocess
from tempfile import TemporaryDirectory
from urllib.request import urlretrieve
from zipfile import ZipFile

ADAPTER_REV = "5c16489e2cd9ed3a0a7a27c7445bba5238132f86"
ADAPTER_SHA256 = "da7e3f6d490d3cb7947c6aba48f67b20c4e8766c9ed6d6613b96d8805eba1af9"
GO_VERSION = "go1.27.3"
ABIS = (
    ("arm64-v8a", "arm64", "aarch64-linux-android"),
    ("armeabi-v7a", "arm", "armv7a-linux-androideabi"),
    ("x86_64", "amd64", "x86_64-linux-android"),
    ("x86", "386", "i686-linux-android"),
)
# Preserve upstream Android's clock across device suspend. These are the
# relevant nanotime instructions in the pinned Go release.
CLOCK_PATCHES = {
    "386": (("MOVL\t$1, 0(SP)\t// CLOCK_MONOTONIC", "MOVL\t$7, 0(SP)\t// CLOCK_BOOTTIME"), ("MOVL\t$1, BX\t\t// CLOCK_MONOTONIC", "MOVL\t$7, BX\t\t// CLOCK_BOOTTIME")),
    "amd64": (("MOVL\t$1, DI // CLOCK_MONOTONIC", "MOVL\t$7, DI // CLOCK_BOOTTIME"),),
    "arm": (("MOVW\t$CLOCK_MONOTONIC, R0", "MOVW\t$7, R0 // CLOCK_BOOTTIME"),),
    "arm64": (("MOVW\t$CLOCK_MONOTONIC, R0", "MOVW\t$7, R0 // CLOCK_BOOTTIME"),),
}
SCRIPTS = Path(__file__).resolve().parent


def prepare_go(goroot, work):
    patched = work / "go"
    shutil.copytree(goroot, patched, symlinks=True)
    for arch, replacements in CLOCK_PATCHES.items():
        runtime = patched / "src" / "runtime" / f"sys_linux_{arch}.s"
        code = runtime.read_text(encoding="utf-8")
        for old, new in replacements:
            if code.count(old) != 1:
                raise SystemExit(f"Unexpected Go runtime layout: {runtime.name}")
            code = code.replace(old, new)
        runtime.write_text(code, encoding="utf-8", newline="\n")
    return patched


def main():
    system = platform.system()
    host = {"Windows": "windows-x86_64", "Darwin": "darwin-x86_64", "Linux": "linux-x86_64"}[system]
    suffix = ".exe" if system == "Windows" else ""
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    ndk = os.environ.get("ANDROID_NDK_HOME") or (Path(sdk) / "ndk" / "27.2.12479018" if sdk else "")
    clang = (Path(ndk) / "toolchains" / "llvm" / "prebuilt" / host / "bin" / f"clang{suffix}").resolve()
    if not clang.is_file():
        raise SystemExit("Set ANDROID_NDK_HOME to the Android NDK (27.2.12479018).")
    env = dict(os.environ, GOTOOLCHAIN="local")
    goroot = Path(subprocess.check_output(["go", "env", "GOROOT"], env=env, text=True).strip())
    version = subprocess.check_output(["go", "env", "GOVERSION"], env=env, text=True).strip()
    if version != GO_VERSION:
        raise SystemExit(f"Go {GO_VERSION} is required to build AmneziaWG JNI, found {version}.")

    with TemporaryDirectory(prefix="rvc-awg-") as work_dir:
        work = Path(work_dir)
        archive = work / "upstream.zip"
        urlretrieve(f"https://codeload.github.com/amnezia-vpn/amneziawg-android/zip/{ADAPTER_REV}", archive)
        with archive.open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != ADAPTER_SHA256:
                raise SystemExit("AmneziaWG Android source archive failed SHA-256 verification.")
        with ZipFile(archive) as sources:
            for filename in ("api-android.go", "jni.c"):
                member = next(n for n in sources.namelist() if n.endswith(f"/libwg-go/{filename}"))
                (work / filename).write_bytes(sources.read(member))
        for filename in ("go.mod", "go.sum"):
            shutil.copyfile(SCRIPTS / "awg" / filename, work / filename)

        # Apply Android I/O and stats changes to the vendored copy only.
        vendor = work / "vendor" / "github.com" / "amnezia-vpn" / "amneziawg-go" / "v3"
        subprocess.run(["go", "mod", "vendor"], cwd=work, env=env, check=True)
        subprocess.run([
            "git", "apply", "--whitespace=error", str(SCRIPTS / "awg" / "tun-packet-io.patch"),
        ], cwd=vendor, env=env, check=True)
        shutil.copyfile(SCRIPTS / "awg" / "device" / "rvc_stats.go", vendor / "device" / "rvc_stats.go")
        for filename in ("rvc_jni.go", "rvc_jni.c"):
            shutil.copyfile(SCRIPTS / "awg" / filename, work / filename)

        patched_go = prepare_go(goroot, work)
        env.update(GOROOT=str(patched_go), GOOS="android", CGO_ENABLED="1")
        go = patched_go / "bin" / f"go{suffix}"
        for abi, arch, triple in ABIS:
            env.update(
                GOARCH=arch,
                GOARM="7",
                CC=f'"{clang.as_posix()}" --target={triple}26',
                CGO_LDFLAGS="-Wl,-soname=libwg-go.so -Wl,-z,max-page-size=16384",
            )
            library = work / abi / "libwg-go.so"
            subprocess.run([
                go, "build", "-mod=vendor", "-tags", "linux", "-trimpath", "-buildvcs=false",
                "-buildmode=c-shared", "-ldflags",
                "-buildid= -X github.com/amnezia-vpn/amneziawg-go/v3/ipc.socketDirectory=/data/data/com.makdren.rvc/cache/amneziawg",
                "-o", library, ".",
            ], cwd=work, env=env, check=True)
        for abi, _, _ in ABIS:
            destination = SCRIPTS.parent / "app" / "src" / "main" / "jniLibs" / abi
            destination.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(work / abi / "libwg-go.so", destination / "libwg-go.so")
            print(f"AmneziaWG: {abi}")


if __name__ == "__main__":
    main()
