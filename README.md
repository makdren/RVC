<p align="center">
  <img src="docs/images/logo.svg" width="88" alt="RVC">
</p>

<h1 align="center">RVC</h1>

<p align="center">
  Быстрый open-source VPN-клиент для <b>Android</b>, <b>Android TV</b>, <b>Windows</b>, <b>Linux</b> и <b>macOS</b> — одна кнопка, подписка провайдера и ничего лишнего.<br>
  Поддерживает <a href="https://docs.rw">Remnawave</a>, <b>Xray-core</b>, <b>xray-rust</b> и <b>AmneziaWG</b>. Без телеметрии и Google-сервисов.
</p>

<p align="center">
  <a href="https://rvcapp.com/"><b>Документация</b></a> ·
  <a href="https://github.com/makdren/RVC/releases/latest"><b>Релизы</b></a> ·
  <a href="https://rvcapp.com/changelog"><b>Изменения</b></a> ·
  <a href="https://t.me/rvcapp"><b>Telegram</b></a>
</p>

<p align="center">
  <a href="https://github.com/makdren/RVC/releases/latest"><img alt="Версия" src="https://img.shields.io/github/v/release/makdren/RVC?style=flat-square&label=%D0%B2%D0%B5%D1%80%D1%81%D0%B8%D1%8F&color=5B57F0"></a>
  <img alt="Android 8.0+ / TV" src="https://img.shields.io/badge/Android-8.0%2B%20%7C%20TV-0FA968?style=flat-square&logo=android&logoColor=white">
  <img alt="Windows 10/11" src="https://img.shields.io/badge/Windows-10%20%7C%2011-0078D4?style=flat-square">
  <img alt="Linux x64" src="https://img.shields.io/badge/Linux-x64-FCC624?style=flat-square&logo=linux&logoColor=black">
  <img alt="macOS Apple Silicon" src="https://img.shields.io/badge/macOS-13%2B%20%7C%20Apple%20Silicon-000000?style=flat-square&logo=apple&logoColor=white">
  <a href="#f-droid-репозиторий"><img alt="F-Droid repo" src="https://img.shields.io/badge/F--Droid-rvcapp.com-1976D2?style=flat-square&logo=f-droid&logoColor=white"></a>
  <a href="LICENSE"><img alt="GPL-3.0" src="https://img.shields.io/badge/%D0%BB%D0%B8%D1%86%D0%B5%D0%BD%D0%B7%D0%B8%D1%8F-GPL--3.0-24292f?style=flat-square"></a>
</p>

<p align="center">
  <img src="docs/images/home-dark-1.3.2.webp" width="192" alt="RVC — главный экран (тёмная тема, демо-данные)">
  <img src="docs/images/home-light-1.3.2.webp" width="192" alt="RVC — главный экран (светлая тема, демо-данные)">
  <img src="docs/images/locations-1.3.2.webp" width="192" alt="RVC — локации и пинг (демо-данные)">
  <img src="docs/images/settings-1.3.2.webp" width="192" alt="RVC — настройки и выбор ядра xray-rust">
</p>

## Главное

- **Два ядра и все протоколы:** стабильный **Xray-core** и экспериментальный **xray-rust** (выбор в настройках, автоматический откат при несовместимых опциях), плюс встроенные **AmneziaWG** (1.5 / 2.0 / 3.x) и **Veil (`veil://`, `VWP/1`)**. Поддерживаются VLESS (Reality, XTLS-Vision, XHTTP, WS, gRPC), VMess, Trojan, Shadowsocks, Hysteria2, SOCKS5, HTTP, WireGuard, Veil и полные `XRAY_JSON` с балансировщиками.
- **Подписки Remnawave:** правило `^RVC → XRAY_JSON` в Response Rules (при его отсутствии клиент автоматически пробует `Happ/1.0/RVC` для получения «Автовыбора» и описаний серверов), логотипы провайдера (включая SVG), трафик, срок и время обновления, объявления, баннеры, HWID и автообновление. Подробнее — в [документации для провайдеров](https://rvcapp.com/provider/).
- **Маршрутизация и сети:** профили Happ / INCY (`happ://routing/…`, `incy://routing/…`, autorouting), прямой доступ к российским сайтам по умолчанию, раздельное туннелирование по приложениям/процессам, индикатор белых списков (**«БС»**) и локальный режим прокси (SOCKS5 / HTTP).
- **Быстрый интерфейс:** все локации на главном экране с флагами и протоколами, свайп вправо для пинга одного сервера, настраиваемый Liquid Glass, 120 Гц, плитка в шторке, виджет и **Android TV** (передача подписки по QR с телефона).
- **Приватность и безопасность:** встроенный TUN без открытых локальных портов, защита от утечек DNS/IPv6, kill switch, шифрование данных в Android Keystore, подтверждение внешних ссылок. **Ноль телеметрии и ноль Google Play Services.**

## Установка и обновления

### Android и Android TV

Скачайте APK из [последнего релиза](https://github.com/makdren/RVC/releases/latest) или установите в один клик через **Obtainium** (автоматически подбирает APK под процессор и пропускает Windows-релизы):

<p>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.makdren.rvc%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fmakdren%2FRVC%22%2C%22author%22%3A%22makdren%22%2C%22name%22%3A%22RVC%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5ERVC-%5B0-9%5D.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D"><img src="docs/images/badge-obtainium.png" width="161" alt="Get it on Obtainium"></a>
</p>

| Файл | Для каких устройств |
| :-- | :-- |
| `RVC-x.y.z-arm64-v8a.apk` | Почти все современные смартфоны — **рекомендуется** |
| `RVC-x.y.z-armeabi-v7a.apk` | Старые 32-битные устройства |
| `RVC-android.apk` | Универсальный пакет (подходит всем, включая **Android TV / Google TV**) |
| `RVC-x.y.z-x86_64.apk`, `-x86.apk` | Эмуляторы и планшеты на Intel |

Дальше приложение обновляется само: о новой версии придёт уведомление, а перед установкой RVC сверит SHA-256 и подпись APK. Для Android TV откройте QR-код на телевизоре и отправьте подписку с телефона ([руководство](https://rvcapp.com/guide/android-tv)).

### F-Droid репозиторий

Официальный репозиторий RVC для **F-Droid**, **Droid-ify** и **Neo Store** (автоматически обновляется при каждом релизе):

- **Адрес:** `https://rvcapp.com/fdroid/repo`
- **Отпечаток (SHA-256):** `2020A9219C85B0AD0EA73B099E3A8FFC592226F4D8DD26832DD51796AACE0863`
- **Добавить с телефона:** [`fdroidrepos://rvcapp.com/fdroid/repo?fingerprint=2020A9219C85B0AD0EA73B099E3A8FFC592226F4D8DD26832DD51796AACE0863`](https://rvcapp.com/guide/updates#f-droid) *(или отсканируйте QR-код ниже в F-Droid / Droid-ify / Neo Store)*

<p align="center">
  <img src="docs/images/fdroid-qr.svg" width="160" alt="QR-код F-Droid репозитория RVC">
</p>

### Windows (Portable)

Распакуйте [`RVC-windows.zip`](https://github.com/makdren/RVC/releases/latest/download/RVC-windows.zip) и запустите `RVC.exe` (Windows 10 / 11, x64). Режим VPN на **wintun** с исключением процессов, режим прокси без прав администратора, меню в трее (ЛКМ — компактное меню, двойной ЛКМ — окно, ПКМ — все хосты с пингом), горячая клавиша `Ctrl+Alt+V` и автообновление со сверкой SHA-256. [Руководство для Windows](https://rvcapp.com/guide/windows).

<p align="center">
  <img src="docs/images/windows-home.jpg" width="540" alt="RVC для Windows — главный экран (демо-данные)">
  <img src="docs/images/windows-tray.jpg" width="190" alt="RVC для Windows — меню в трее (демо-данные)">
</p>

### Linux (x64)

Для Ubuntu, Debian и Linux Mint скачайте [`RVC-linux.deb`](https://github.com/makdren/RVC/releases/latest/download/RVC-linux.deb) (или выберите нужную версию на [странице релизов Linux](https://github.com/makdren/RVC/releases?q=linux&expanded=true)) и установите через `sudo apt install ./RVC-linux.deb` (права на VPN выдаются автоматически). Для других дистрибутивов используйте портативный архив [`RVC-linux.tar.gz`](https://github.com/makdren/RVC/releases/latest/download/RVC-linux.tar.gz) и скрипт `./install.sh --system`. [Подробная инструкция для Linux](https://rvcapp.com/guide/linux).

### macOS (Apple Silicon)

**Быстрая установка одной командой в Терминале** (скачивает последний релиз, проверяет SHA-256, ставит в `/Applications` и сразу снимает карантин Gatekeeper):

```sh
curl -fsSL https://rvcapp.com/install-macos.sh | bash
```

Либо скачайте [`RVC-macos.dmg`](https://github.com/makdren/RVC/releases/latest/download/RVC-macos.dmg) (или нужную версию со [страницы релизов macOS](https://github.com/makdren/RVC/releases?q=macos&expanded=true)) и перетащите `RVC.app` в «Программы». Режим VPN с однократным запросом Touch ID или пароля, режим прокси с автонастройкой сети без прав администратора, значок в строке меню, `⌘`-сочетания и автообновление со сверкой SHA-256. [Руководство для macOS](https://rvcapp.com/guide/macos).

<p align="center">
  <img src="docs/images/macos-home.jpg" width="540" alt="RVC для macOS — главный экран (демо-данные)">
  <img src="docs/images/macos-tray.jpg" width="190" alt="RVC для macOS — меню в строке меню (демо-данные)">
</p>

## Проверка подписи, исходный код и FOSS

- **Package ID:** `com.makdren.rvc`
- **SHA-256 сертификата подписи APK (`CN=RVC, O=makdren`):**
  ```text
  1b535fa3e4eba253cbde3bb264369da02d61961c4bb4ea46e5bbd0cb73ecce4e
  ```
- **Контрольные суммы и исходники:** исходный код Android-клиента находится в [`android/`](android/), а к каждому релизу дополнительно приложены `SHA256SUMS` и полные архивы (`RVC-x.y.z-source.zip`, `RVC-windows-x.y.z-source.zip`). Инструкция по самостоятельной сборке — на [странице сборки](https://rvcapp.com/dev/build), методика замеров производительности и безопасности — в [документации](https://rvcapp.com/dev/performance).
- **Чистый open source:** распространяется по лицензии [GPL-3.0](LICENSE) без проприетарных SDK, аналитики и Google Play Services. Используются открытые компоненты: Xray-core, AndroidLibXrayLite и xray-rust (MPL-2.0), amneziawg-go (MIT), veil (MIT), reqwest / rustls / tokio (MIT / Apache-2.0), Compose Multiplatform и JNA (Apache-2.0), Wintun (WireGuard LLC), Inter (OFL-1.1), [circle-flags](https://github.com/HatScripts/circle-flags) (MIT).
