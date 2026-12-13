#!/usr/bin/env python3
"""Собирает статический F-Droid репозиторий (fdroid/repo) из последнего Android-релиза на GitHub."""

from __future__ import annotations

import base64
import json
import os
import shutil
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

REPO_SLUG = os.environ.get("GITHUB_REPOSITORY", "makdren/RVC")
REPO_URL = "https://rvc.rowny.shop/fdroid/repo"
PACKAGE_ID = "com.makdren.rvc"


def github_get_json(url: str) -> object:
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "rvc-fdroid-builder",
    }
    token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN")
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def download_file(url: str, dst: Path) -> None:
    headers = {"User-Agent": "rvc-fdroid-builder"}
    token = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN")
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=180) as resp, dst.open("wb") as out:
        shutil.copyfileobj(resp, out, length=1024 * 1024)


def find_latest_android_release() -> tuple[str, str]:
    releases = github_get_json(f"https://api.github.com/repos/{REPO_SLUG}/releases?per_page=20")
    assert isinstance(releases, list)
    for rel in releases:
        if rel.get("draft") or rel.get("prerelease"):
            continue
        tag = str(rel.get("tag_name") or "")
        if not tag.startswith("v"):
            continue
        for asset in rel.get("assets", []):
            if asset.get("name") == "RVC-android.apk":
                return tag, str(asset["browser_download_url"])
    raise RuntimeError("Не найден стабильный Android-релиз (v*) с файлом RVC-android.apk")


def detect_android_sdk() -> str | None:
    for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        val = os.environ.get(key)
        if val and Path(val).is_dir():
            return val
    default_sdk = Path("/usr/local/lib/android/sdk")
    if default_sdk.is_dir():
        return str(default_sdk)
    return None


def main() -> int:
    if len(sys.argv) != 2:
        print(f"Использование: {sys.argv[0]} <output_dist_dir>", file=sys.stderr)
        return 2

    ks_b64 = os.environ.get("FDROID_KEYSTORE_BASE64", "").strip()
    ks_pass = os.environ.get("FDROID_KEYSTORE_PASS", "").strip()
    key_alias = os.environ.get("FDROID_KEY_ALIAS", "").strip()
    key_pass = os.environ.get("FDROID_KEY_PASS", "").strip()

    if not (ks_b64 and ks_pass and key_alias and key_pass):
        print("FDROID_KEYSTORE_* не заданы — пропускаем сборку F-Droid репозитория.")
        return 0

    dist_dir = Path(sys.argv[1]).resolve()
    root_dir = Path(__file__).resolve().parents[2]
    tag, apk_url = find_latest_android_release()
    version = tag.lstrip("v")
    print(f"Собираем F-Droid репозиторий для {REPO_SLUG} {tag}...")

    with tempfile.TemporaryDirectory(prefix="rvc-fdroid-") as tmp_str:
        tmp = Path(tmp_str)
        work = tmp / "fdroid"
        repo_dir = work / "repo"
        meta_dir = work / "metadata"
        repo_dir.mkdir(parents=True)
        meta_dir.mkdir(parents=True)

        ks_path = tmp / "fdroid-repo.p12"
        ks_path.write_bytes(base64.b64decode(ks_b64))
        os.chmod(ks_path, 0o600)

        # Метаданные приложения и Fastlane (ru-RU, en-US, иконки, скриншоты, чейнджлоги)
        shutil.copy2(root_dir / "fdroid" / "metadata" / f"{PACKAGE_ID}.yml", meta_dir / f"{PACKAGE_ID}.yml")
        fastlane_src = root_dir / "fastlane" / "metadata" / "android"
        if fastlane_src.is_dir():
            shutil.copytree(fastlane_src, meta_dir / PACKAGE_ID)

        # Иконка самого репозитория
        icon_src = fastlane_src / "ru-RU" / "images" / "icon.png"
        if icon_src.is_file():
            shutil.copy2(icon_src, work / "repo_icon.png")
            shutil.copy2(icon_src, repo_dir / "repo_icon.png")

        # Скачиваем универсальный APK (arm64-v8a + armeabi-v7a + x86 + x86_64 + Android TV)
        apk_dst = repo_dir / f"RVC-{version}-universal.apk"
        print(f"Скачиваем {apk_url} -> {apk_dst.name}...")
        download_file(apk_url, apk_dst)
        print(f"APK загружен: {apk_dst.stat().st_size} байт")

        sdk_path = detect_android_sdk()
        cfg_lines = [
            f'repo_url: "{REPO_URL}"',
            'repo_name: "RVC — F-Droid"',
            'repo_icon: "repo_icon.png"',
            'repo_description: "Официальный F-Droid репозиторий RVC: VPN-клиент для Android и Android TV (Xray-core, xray-rust, AmneziaWG)."',
            "archive_older: 0",
            f'keystore: "{ks_path}"',
            f'keystorepass: "{ks_pass}"',
            f'repo_keyalias: "{key_alias}"',
            f'keypass: "{key_pass}"',
        ]
        if sdk_path:
            cfg_lines.append(f'sdk_path: "{sdk_path}"')

        cfg_path = work / "config.yml"
        cfg_path.write_text("\n".join(cfg_lines) + "\n", encoding="utf-8")
        os.chmod(cfg_path, 0o600)

        print("Запускаем fdroid update...")
        subprocess.run(
            ["fdroid", "update", "--pretty", "--verbose"],
            cwd=work,
            check=True,
        )

        # Проверяем, что индексы v1 и v2 созданы и содержат com.makdren.rvc
        for required in ("index-v2.json", "entry.jar", "entry.json", "index-v1.jar"):
            p = repo_dir / required
            if not p.is_file() or p.stat().st_size == 0:
                raise RuntimeError(f"Отсутствует или пуст обязательный файл репозитория: {required}")

        index_v2 = json.loads((repo_dir / "index-v2.json").read_text(encoding="utf-8"))
        if PACKAGE_ID not in index_v2.get("packages", {}):
            raise RuntimeError(f"Пакет {PACKAGE_ID} не найден в index-v2.json")

        # Копируем ТОЛЬКО публичный каталог repo/ в dist/fdroid/repo/
        out_fdroid = dist_dir / "fdroid"
        out_repo = out_fdroid / "repo"
        if out_repo.exists():
            shutil.rmtree(out_repo)
        out_fdroid.mkdir(parents=True, exist_ok=True)
        shutil.copytree(repo_dir, out_repo)

        # Удобный редирект с /fdroid на страницу инструкции с QR-кодом
        (out_fdroid / "index.html").write_text(
            '<!doctype html><meta charset="utf-8">'
            '<meta http-equiv="refresh" content="0;url=/guide/updates#f-droid">'
            '<title>RVC — F-Droid</title>'
            '<p>Переход к инструкции: <a href="/guide/updates#f-droid">RVC F-Droid</a></p>\n',
            encoding="utf-8",
        )

        print(f"F-Droid репозиторий успешно собран в {out_repo}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
