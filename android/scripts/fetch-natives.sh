#!/usr/bin/env bash
# Проверяет геобазы и собирает Android-обёртки Xray и AmneziaWG.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
XRAY_LIB_VERSION="v26.12.31"
WORK="$(mktemp -d)"
trap 'rm -rf -- "$WORK"' EXIT

echo "Ядро Xray ($XRAY_LIB_VERSION)"
gh release download "$XRAY_LIB_VERSION" -R 2dust/AndroidLibXrayLite -p 'libv2ray.aar' -D "$WORK"
(cd "$WORK" && sha256sum -c "$ROOT/scripts/natives.sha256")
unzip -q "$WORK/libv2ray.aar" 'assets/*' -d "$WORK"
mkdir -p "$ROOT/app/libs" "$ROOT/app/src/main/assets"
python3 "$ROOT/scripts/trim-geo.py" "$WORK/assets" "$ROOT/app/src/main/assets"
python3 "$ROOT/scripts/build-xray.py" "$WORK/libv2ray.aar"

python3 "$ROOT/scripts/build-awg.py"
