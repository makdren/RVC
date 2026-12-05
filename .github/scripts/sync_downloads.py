"""Publish verified copies of the latest stable APK and portable ZIP under fixed URLs."""

import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory


REPO = os.environ.get("GITHUB_REPOSITORY", "makdren/RVC")


def gh(*args):
    return subprocess.check_output(["gh", *args], encoding="utf-8").strip()


def sync(releases, tag_prefix, asset_suffix, alias_tag, alias_name, title):
    version_pattern = re.compile(rf"{tag_prefix}(\d+)\.(\d+)\.(\d+)")
    stable = []
    for release in releases.values():
        version = version_pattern.fullmatch(release["tag_name"])
        if version and not release["draft"] and not release["prerelease"]:
            stable.append((tuple(map(int, version.groups())), release))
    version, source = max(stable, key=lambda item: item[0])
    source_tag = source["tag_name"]
    expected_name = f"RVC-{tag_prefix.removesuffix('v')}{'.'.join(map(str, version))}-{asset_suffix}"
    asset = next((item for item in source["assets"] if item["name"] == expected_name), None)
    if not asset or asset["state"] != "uploaded" or not asset.get("digest"):
        raise RuntimeError(f"{source_tag}: missing uploaded asset or checksum for {expected_name}")

    mirror = releases.get(alias_tag)
    current = next((item for item in mirror["assets"] if item["name"] == alias_name), None) if mirror else None
    notes = f"Постоянная ссылка на файл из [выпуска {source_tag}]({source['html_url']})."
    if current and current["state"] == "uploaded" and current["digest"] == asset["digest"]:
        print(f"{alias_name}: already matches {source_tag}", flush=True)
        return

    with TemporaryDirectory(prefix="rvc-downloads-") as directory:
        target = Path(directory) / alias_name
        gh("release", "download", source_tag, "--repo", REPO, "--pattern", asset["name"], "--output", str(target))
        with target.open("rb") as stream:
            digest = "sha256:" + hashlib.file_digest(stream, "sha256").hexdigest()
        if digest != asset["digest"] or target.stat().st_size != asset["size"]:
            raise RuntimeError(f"{source_tag}: download failed integrity verification")
        if mirror:
            gh("release", "upload", alias_tag, str(target), "--repo", REPO, "--clobber")
            gh("release", "edit", alias_tag, "--repo", REPO, "--notes", notes)
        else:
            commit = gh("api", f"repos/{REPO}/commits/{source_tag}", "--jq", ".sha")
            gh("release", "create", alias_tag, str(target), "--repo", REPO, "--target", commit,
               "--title", title, "--notes", notes, "--prerelease", "--latest=false")

    uploaded = json.loads(gh("api", f"repos/{REPO}/releases/tags/{alias_tag}"))
    if not any(item["name"] == alias_name and item["state"] == "uploaded" and item["digest"] == asset["digest"]
               for item in uploaded["assets"]):
        raise RuntimeError(f"{alias_tag}: published checksum does not match {source_tag}")
    print(f"{alias_name}: synchronized with {source_tag}", flush=True)


def main():
    pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100"))
    releases = {release["tag_name"]: release for page in pages for release in page}
    sync(releases, "v", "universal.apk", "latest-android", "RVC-android.apk", "RVC для Android и Android TV · постоянная ссылка")
    sync(releases, "windows-v", "portable.zip", "latest-windows", "RVC-windows.zip", "RVC для Windows · постоянная ссылка")


if __name__ == "__main__":
    main()
