"""Суточный снимок счётчиков GitHub Releases для страницы «Статистика».

Приложение ничего не отправляет разработчику. Источник — открытые счётчики скачиваний GitHub:
APK по версиям и архитектурам и update.json. Прирост скачиваний update.json
показывает количество проверок через GitHub, включая повторные с одного устройства.
"""
import datetime
import json
import os
import re
import sys
import urllib.request

REPO = os.environ.get("GITHUB_REPOSITORY", "makdren/RVC")
OUT = sys.argv[1] if len(sys.argv) > 1 else "stats.json"
ANDROID_TAG = re.compile(r"v\d+\.\d+\.\d+")
VERSIONED_APK = re.compile(r"RVC-[^-]+-(arm64-v8a|armeabi-v7a|universal|x86_64|x86)\.apk")


def releases():
    req = urllib.request.Request(
        f"https://api.github.com/repos/{REPO}/releases?per_page=100",
        headers={"Accept": "application/vnd.github+json", "Authorization": f"Bearer {os.environ['GITHUB_TOKEN']}"},
    )
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def main():
    snap = {"date": datetime.date.today().isoformat(), "releases": {}}
    for rel in releases():
        if rel.get("draft"):
            continue
        tag = rel["tag_name"]
        assets = {}
        for a in rel.get("assets", []):
            name = a["name"]
            if name == "update.json":
                assets[name] = a["download_count"]
            elif name == "RVC-android.apk" and ANDROID_TAG.fullmatch(tag):
                # The fixed-name APK in a versioned release has a stable counter.
                assets["universal"] = a["download_count"]
            elif match := VERSIONED_APK.fullmatch(name):
                assets.setdefault(match[1], a["download_count"])
        if assets:
            snap["releases"][tag] = assets
    history = []
    if os.path.exists(OUT):
        with open(OUT, encoding="utf8") as f:
            history = json.load(f)
    history = [h for h in history if h["date"] != snap["date"]] + [snap]
    with open(OUT, "w", encoding="utf8") as f:
        json.dump(history, f, ensure_ascii=False, indent=1)
    print(f"{snap['date']}: {len(snap['releases'])} releases, {len(history)} snapshots")


if __name__ == "__main__":
    main()
