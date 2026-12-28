#!/usr/bin/env bash
set -euo pipefail

# Быстрая установка RVC на macOS (Apple Silicon) одной командой:
#   curl -fsSL https://rvcapp.com/install-macos.sh | bash
#
# Параметры (через `bash -s -- ...`):
#   --dest <dir>      Папка установки (по умолчанию /Applications)
#   --version <x.y.z> Установить конкретную версию (по умолчанию последняя)
#   --cli             Создать симлинк /usr/local/bin/rvc
#   --update, --force, -y
#                     Обновить/переустановить без интерактивного меню
#   --uninstall       Удалить RVC.app, симлинк и автозапуск
#   --purge           Вместе с --uninstall удалить профиль и подписки
#   -h, --help        Показать справку

REPO="makdren/RVC"
DEST="/Applications"
REQ_VERSION=""
LINK_CLI=false
UNINSTALL=false
PURGE=false
FORCE=false

LSREGISTER="/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister"

while [ $# -gt 0 ]; do
    case "$1" in
        --dest) DEST="${2:?Укажите путь после --dest}"; shift 2 ;;
        --version) REQ_VERSION="${2:?Укажите версию после --version}"; shift 2 ;;
        --cli) LINK_CLI=true; shift ;;
        --update|--force|-y) FORCE=true; shift ;;
        --uninstall) UNINSTALL=true; shift ;;
        --purge) PURGE=true; shift ;;
        -h|--help)
            sed -n '4,16p' "$0" | sed 's/^# \{0,1\}//'
            exit 0
            ;;
        *)
            echo "Неизвестный параметр: $1" >&2
            exit 1
            ;;
    esac
done

run_priv() {
    local check_path="$1"
    shift
    if [ -w "$check_path" ] || { [ ! -e "$check_path" ] && [ -w "$(dirname "$check_path")" ]; }; then
        "$@"
    elif [ -r /dev/tty ]; then
        sudo "$@" </dev/tty
    else
        sudo "$@"
    fi
}

prompt_tty() {
    local prompt="$1"
    local var_name="$2"
    local reply=""
    if { exec 3<>/dev/tty; } 2>/dev/null; then
        printf '%s' "$prompt" >&3
        IFS= read -r reply <&3 || reply=""
        exec 3<&- 3>&-
    elif [ -t 0 ]; then
        printf '%s' "$prompt"
        IFS= read -r reply || reply=""
    else
        return 1
    fi
    printf -v "$var_name" '%s' "$reply"
}

is_yes() {
    case "${1:-}" in
        y|Y|yes|YES|д|Д|да|Да|ДА) return 0 ;;
        *) return 1 ;;
    esac
}

do_uninstall() {
    local target="$DEST/RVC.app"
    pkill -f "^$target/Contents/MacOS/RVC" 2>/dev/null || true
    if [ -d "$target" ]; then
        if [ -d "$target/Contents/PlugIns/RVCWidget.appex" ] && [ -x /usr/bin/pluginkit ]; then
            /usr/bin/pluginkit -r "$target/Contents/PlugIns/RVCWidget.appex" >/dev/null 2>&1 || true
        fi
        if [ -x "$LSREGISTER" ]; then
            "$LSREGISTER" -u "$target" >/dev/null 2>&1 || true
        fi
        run_priv "$target" rm -rf "$target"
        echo "Удалено: $target"
    fi
    if [ -L /usr/local/bin/rvc ]; then
        run_priv /usr/local/bin/rvc rm -f /usr/local/bin/rvc
        echo "Удалено: /usr/local/bin/rvc"
    fi
    rm -f "$HOME/Library/LaunchAgents/com.makdren.rvc.plist"
    if [ -f /Library/LaunchDaemons/com.makdren.rvc.helper.plist ] || [ -f /Library/PrivilegedHelperTools/com.makdren.rvc.core ]; then
        run_priv /Library/LaunchDaemons launchctl bootout system/com.makdren.rvc.helper 2>/dev/null || true
        run_priv /Library/LaunchDaemons rm -f /Library/LaunchDaemons/com.makdren.rvc.helper.plist /Library/PrivilegedHelperTools/com.makdren.rvc.core /var/run/com.makdren.rvc.helper.sock
    fi
    if $PURGE; then
        rm -rf "$HOME/Library/Application Support/RVC"
        echo "Данные профиля удалены."
    fi
    echo "RVC удалён."
}

if $UNINSTALL; then
    do_uninstall
    exit 0
fi

if [ "$(uname -s)" != "Darwin" ]; then
    echo "Этот скрипт предназначен только для macOS." >&2
    exit 1
fi

ARCH="$(uname -m)"
if [ "$ARCH" != "arm64" ]; then
    echo "Сейчас поддерживаются только Mac с Apple Silicon (arm64), обнаружена архитектура: $ARCH." >&2
    exit 1
fi

EXISTING_APP="$DEST/RVC.app"
if [ -d "$EXISTING_APP" ] && ! $FORCE; then
    INSTALLED_VER="$(/usr/libexec/PlistBuddy -c "Print :CFBundleShortVersionString" "$EXISTING_APP/Contents/Info.plist" 2>/dev/null || echo "неизвестна")"
    echo "RVC уже установлен в $EXISTING_APP (версия $INSTALLED_VER)."
    echo ""
    echo "Выберите действие:"
    echo "  1) Обновить / переустановить RVC"
    echo "  2) Удалить RVC"
    echo "  0) Отменить"
    CHOICE=""
    if ! prompt_tty "Ваш выбор [0/1/2]: " CHOICE; then
        echo "Неинтерактивный запуск: используйте --update для обновления или --uninstall для удаления."
        exit 0
    fi
    case "$CHOICE" in
        1)
            ;;
        2)
            CONFIRM_DEL=""
            prompt_tty "Вы действительно хотите удалить RVC из $EXISTING_APP? [y/N]: " CONFIRM_DEL || CONFIRM_DEL=""
            if ! is_yes "$CONFIRM_DEL"; then
                echo "Удаление отменено."
                exit 0
            fi
            CONFIRM_PURGE=""
            prompt_tty "Удалить также настройки и подписки (~/Library/Application Support/RVC)? [y/N]: " CONFIRM_PURGE || CONFIRM_PURGE=""
            if is_yes "$CONFIRM_PURGE"; then
                PURGE=true
            fi
            do_uninstall
            exit 0
            ;;
        *)
            echo "Операция отменена."
            exit 0
            ;;
    esac
fi

parse_macos_feed_json() {
    /usr/bin/osascript -l JavaScript -e '
        ObjC.import("Foundation");
        const data = $.NSFileHandle.fileHandleWithStandardInput.readDataToEndOfFile;
        const text = $.NSString.alloc.initWithDataEncoding(data, $.NSUTF8StringEncoding).js;
        const j = JSON.parse(text);
        if (!j || !j.version || !j.dmg || !j.dmg.url || !j.dmg.sha256) {
            throw new Error("Invalid update-macos.json");
        }
        [j.version, j.dmg.url, j.dmg.sha256, String(j.dmg.size || 0)].join("\t");
    '
}

parse_releases_json() {
    /usr/bin/osascript -l JavaScript -e '
        ObjC.import("Foundation");
        const data = $.NSFileHandle.fileHandleWithStandardInput.readDataToEndOfFile;
        const text = $.NSString.alloc.initWithDataEncoding(data, $.NSUTF8StringEncoding).js;
        const list = JSON.parse(text);
        if (!Array.isArray(list)) throw new Error("Unexpected GitHub API response");
        const rel = list.find((r) =>
            r && typeof r.tag_name === "string" &&
            /^macos-v\d+\.\d+\.\d+$/.test(r.tag_name) &&
            !r.draft && !r.prerelease && Array.isArray(r.assets)
        );
        if (!rel) throw new Error("No macOS release found");
        const feed = rel.assets.find((a) => a.name === "update-macos.json");
        const dmg = rel.assets.find((a) => typeof a.name === "string" && a.name.endsWith(".dmg"));
        const ver = rel.tag_name.replace(/^macos-v/, "");
        const feedUrl = feed ? feed.browser_download_url : "";
        const dmgUrl = dmg ? dmg.browser_download_url : "";
        const sha = dmg && typeof dmg.digest === "string" ? dmg.digest.replace(/^sha256:/, "") : "";
        const size = dmg ? String(dmg.size || 0) : "0";
        [ver, feedUrl, dmgUrl, sha, size].join("\t");
    '
}

echo "== Поиск последнего выпуска RVC для macOS..."
VERSION=""
DMG_URL=""
EXPECTED_SHA=""
EXPECTED_SIZE="0"

if [ -n "$REQ_VERSION" ]; then
    REQ_VERSION="${REQ_VERSION#v}"
    REQ_VERSION="${REQ_VERSION#macos-v}"
    FEED_URL="https://github.com/$REPO/releases/download/macos-v${REQ_VERSION}/update-macos.json"
    FEED_JSON="$(/usr/bin/curl -fsSL -H "User-Agent: RVC-Installer" "$FEED_URL")"
    IFS=$'\t' read -r VERSION DMG_URL EXPECTED_SHA EXPECTED_SIZE < <(printf '%s' "$FEED_JSON" | parse_macos_feed_json)
else
    RELEASES_JSON="$(/usr/bin/curl -fsSL -H "User-Agent: RVC-Installer" -H "Accept: application/vnd.github+json" "https://api.github.com/repos/$REPO/releases?per_page=30")"
    IFS=$'\t' read -r VERSION FEED_URL DMG_URL EXPECTED_SHA EXPECTED_SIZE < <(printf '%s' "$RELEASES_JSON" | parse_releases_json)
    if [ -n "$FEED_URL" ]; then
        FEED_JSON="$(/usr/bin/curl -fsSL -H "User-Agent: RVC-Installer" "$FEED_URL")"
        IFS=$'\t' read -r VERSION DMG_URL EXPECTED_SHA EXPECTED_SIZE < <(printf '%s' "$FEED_JSON" | parse_macos_feed_json)
    fi
fi

case "$DMG_URL" in
    "https://github.com/$REPO/releases/download/macos-v"*.dmg) ;;
    *)
        echo "Некорректный адрес загрузки: $DMG_URL" >&2
        exit 1
        ;;
esac

if [ -z "$EXPECTED_SHA" ]; then
    echo "Не найдена контрольная сумма SHA-256 для $VERSION." >&2
    exit 1
fi

WORK_DIR="$(mktemp -d /tmp/rvc-install.XXXXXX)"
DMG_FILE="$WORK_DIR/RVC-macos-${VERSION}.dmg"
MOUNT_POINT=""

cleanup() {
    if [ -n "$MOUNT_POINT" ] && [ -d "$MOUNT_POINT" ]; then
        /usr/bin/hdiutil detach "$MOUNT_POINT" -quiet 2>/dev/null || /usr/bin/hdiutil detach "$MOUNT_POINT" -force -quiet 2>/dev/null || true
    fi
    rm -rf "$WORK_DIR"
}
trap cleanup EXIT

echo "== Скачивание RVC $VERSION для macOS..."
/usr/bin/curl -fL --progress-bar -H "User-Agent: RVC-Installer" "$DMG_URL" -o "$DMG_FILE"

echo "== Проверка контрольной суммы SHA-256..."
ACTUAL_SHA="$(/usr/bin/shasum -a 256 "$DMG_FILE" | awk '{print $1}')"
if [ "$ACTUAL_SHA" != "$EXPECTED_SHA" ]; then
    echo "Ошибка: контрольная сумма SHA-256 не совпала!" >&2
    echo "  Ожидалось: $EXPECTED_SHA" >&2
    echo "  Получено:  $ACTUAL_SHA" >&2
    exit 1
fi

echo "== Установка в $DEST/RVC.app..."
MOUNT_POINT="$(/usr/bin/hdiutil attach "$DMG_FILE" -nobrowse -readonly -noverify | awk -F'\t' '/\/Volumes\// {print $NF; exit}')"
SRC_APP="$MOUNT_POINT/RVC.app"
if [ -z "$MOUNT_POINT" ] || [ ! -d "$SRC_APP" ]; then
    echo "Не удалось открыть образ DMG." >&2
    exit 1
fi

TARGET="$DEST/RVC.app"
pkill -f "^$TARGET/Contents/MacOS/RVC" 2>/dev/null || true
if [ ! -d "$DEST" ]; then
    run_priv "$(dirname "$DEST")" mkdir -p "$DEST"
fi

run_priv "$DEST" rm -rf "$TARGET"
run_priv "$DEST" /usr/bin/ditto "$SRC_APP" "$TARGET"
run_priv "$TARGET" chmod +x "$TARGET/Contents/MacOS/RVC" "$TARGET/Contents/app/resources/rvc-core"
run_priv "$TARGET" /usr/bin/xattr -dr com.apple.quarantine "$TARGET" 2>/dev/null || true
run_priv "$TARGET" touch "$TARGET"

if [ -x "$LSREGISTER" ]; then
    "$LSREGISTER" -f "$TARGET" >/dev/null 2>&1 || true
fi
if [ -d "$TARGET/Contents/PlugIns/RVCWidget.appex" ] && [ -x /usr/bin/pluginkit ]; then
    /usr/bin/pluginkit -a "$TARGET/Contents/PlugIns/RVCWidget.appex" >/dev/null 2>&1 || true
fi
/usr/bin/mdimport "$TARGET" >/dev/null 2>&1 || true

if [ -f /Library/LaunchDaemons/com.makdren.rvc.helper.plist ] && [ -f "$TARGET/Contents/app/resources/rvc-core" ]; then
    echo "== Обновление системной службы RVC..."
    run_priv /Library/PrivilegedHelperTools cp "$TARGET/Contents/app/resources/rvc-core" /Library/PrivilegedHelperTools/com.makdren.rvc.core
    run_priv /Library/PrivilegedHelperTools chown root:wheel /Library/PrivilegedHelperTools/com.makdren.rvc.core
    run_priv /Library/PrivilegedHelperTools chmod 755 /Library/PrivilegedHelperTools/com.makdren.rvc.core
    run_priv /Library/LaunchDaemons launchctl kickstart -k system/com.makdren.rvc.helper 2>/dev/null || true
fi

if $LINK_CLI; then
    if [ ! -d /usr/local/bin ]; then
        run_priv /usr/local mkdir -p /usr/local/bin
    fi
    run_priv /usr/local/bin ln -sf "$TARGET/Contents/MacOS/RVC" /usr/local/bin/rvc
    echo "== Ссылка CLI создана: /usr/local/bin/rvc"
fi

echo ""
echo "RVC $VERSION установлен в $TARGET."
echo "Запуск: open -a \"$TARGET\""
