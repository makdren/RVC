"""Publish verified copies of the latest stable Android, Windows, Linux, and macOS binaries under fixed URLs."""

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


def latest_release(releases, tag_prefix):
    version_pattern = re.compile(rf"{tag_prefix}(\d+)\.(\d+)\.(\d+)")
    stable = []
    for release in releases.values():
        version = version_pattern.fullmatch(release["tag_name"])
        if version and not release["draft"] and not release["prerelease"]:
            stable.append((tuple(map(int, version.groups())), release))
    return max(stable, key=lambda item: item[0])


def sync(releases, tag_prefix, asset_suffix, destination_tag, filename, *, match_suffix=None, describe=False):
    version, source = latest_release(releases, tag_prefix)
    source_tag = source["tag_name"]
    legacy_name = f"RVC-{tag_prefix.removesuffix('v')}{'.'.join(map(str, version))}-{asset_suffix}"
    assets = {item["name"]: item for item in source["assets"]}
    asset = assets.get(filename) or assets.get(legacy_name)
    if not asset and match_suffix:
        asset = next((item for item in source["assets"] if item["name"].endswith(match_suffix)), None)
    if not asset or asset["state"] != "uploaded" or not asset.get("digest"):
        raise RuntimeError(f"{source_tag}: missing uploaded asset or checksum for {filename}")

    destination = releases[destination_tag]
    current = next((item for item in destination["assets"] if item["name"] == filename), None)
    if current and current["state"] == "uploaded" and current["digest"] == asset["digest"]:
        print(f"{destination_tag}/{filename}: already matches {source_tag}", flush=True)
        return

    with TemporaryDirectory(prefix="rvc-downloads-") as directory:
        target = Path(directory) / filename
        gh("release", "download", source_tag, "--repo", REPO, "--pattern", asset["name"], "--output", str(target))
        with target.open("rb") as stream:
            digest = "sha256:" + hashlib.file_digest(stream, "sha256").hexdigest()
        if digest != asset["digest"] or target.stat().st_size != asset["size"]:
            raise RuntimeError(f"{source_tag}: download failed integrity verification")
        gh("release", "upload", destination_tag, str(target), "--repo", REPO, "--clobber")
        if describe:
            notes = f"Постоянная ссылка на файл из [выпуска {source_tag}]({source['html_url']})."
            gh("release", "edit", destination_tag, "--repo", REPO, "--notes", notes)

    uploaded = json.loads(gh("api", f"repos/{REPO}/releases/tags/{destination_tag}"))
    if not any(item["name"] == filename and item["state"] == "uploaded" and item["digest"] == asset["digest"]
               for item in uploaded["assets"]):
        raise RuntimeError(f"{destination_tag}: published checksum does not match {source_tag}")
    print(f"{destination_tag}/{filename}: synchronized with {source_tag}", flush=True)


def main():
    pages = json.loads(gh("api", "--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100"))
    releases = {release["tag_name"]: release for page in pages for release in page}
    _, android = latest_release(releases, "v")
    if any(asset["name"] == "RVC-android.apk" for asset in android["assets"]):
        sync(releases, "windows-v", "portable.zip", android["tag_name"], "RVC-windows.zip")
        sync(releases, "macos-v", "arm64.dmg", android["tag_name"], "RVC-macos.dmg", match_suffix=".dmg")
        sync(releases, "linux-v", "amd64.deb", android["tag_name"], "RVC-linux.deb", match_suffix=".deb")
        sync(releases, "linux-v", "amd64-portable.tar.gz", android["tag_name"], "RVC-linux.tar.gz", match_suffix="-portable.tar.gz")
    # Keep already published URLs working without creating new alias releases.
    if "latest-android" in releases:
        sync(releases, "v", "universal.apk", "latest-android", "RVC-android.apk", describe=True)
    if "latest-windows" in releases:
        sync(releases, "windows-v", "portable.zip", "latest-windows", "RVC-windows.zip", describe=True)


if __name__ == "__main__":
    main()
