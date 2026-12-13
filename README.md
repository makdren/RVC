<p align="center">
  <img src="docs/images/logo.svg" width="96" alt="RVC">
</p>

<h1 align="center">RVC</h1>

<p align="center">
  VPN-клиент для Android, Android TV и Windows: одна кнопка, подписка провайдера и ничего лишнего.<br>
  Работает с панелью <a href="https://docs.rw">Remnawave</a>, Xray-core, xray-rust и AmneziaWG.
</p>

<p align="center">
  <a href="https://rvc.rowny.shop/"><b>Документация</b></a> · <a href="https://github.com/makdren/RVC/releases/latest"><b>Скачать</b></a> · <a href="https://t.me/rvcapp"><b>Telegram</b></a>
</p>

<p align="center">
  <a href="https://github.com/makdren/RVC/releases/latest"><img alt="Последняя версия" src="https://img.shields.io/github/v/release/makdren/RVC?style=flat-square&label=%D0%B2%D0%B5%D1%80%D1%81%D0%B8%D1%8F&color=5B57F0"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-0FA968?style=flat-square&logo=android&logoColor=white">
  <img alt="Windows 10/11" src="https://img.shields.io/badge/Windows-10%20%7C%2011-0078D4?style=flat-square">
  <img alt="Xray-core 26.11.9" src="https://img.shields.io/badge/Xray--core-26.11.9-24292f?style=flat-square">
  <img alt="GPL-3.0" src="https://img.shields.io/badge/%D0%BB%D0%B8%D1%86%D0%B5%D0%BD%D0%B7%D0%B8%D1%8F-GPL--3.0-24292f?style=flat-square">
</p>

<p align="center">
  <img src="site/public/images/android-home-light-1.2.4.webp" width="216" alt="RVC 1.2.4, светлая тема">
  <img src="site/public/images/android-home-dark-1.2.4.webp" width="216" alt="RVC 1.2.4, тёмная тема">
  <img src="docs/images/locations.jpg" width="216" alt="Локации и пинг">
</p>

## Скачать

Откройте [последний релиз](https://github.com/makdren/RVC/releases/latest) и выберите файл ([что нового](https://rvc.rowny.shop/changelog)):

| Файл | Для каких телефонов |
| :-- | :-- |
| `RVC-x.y.z-arm64-v8a.apk` | Почти все современные телефоны — **берите этот** |
| `RVC-x.y.z-armeabi-v7a.apk` | Старые 32-битные телефоны |
| `RVC-android.apk` | Подходит всем, но весит больше |
| `RVC-x.y.z-x86_64.apk`, `-x86.apk` | Эмуляторы и редкие планшеты на Intel |

Дальше приложение обновляется само: о новой версии придёт уведомление, а перед установкой RVC сверит контрольную сумму и подпись APK.

### Windows

Распакуйте `RVC-windows.zip` и запустите `RVC.exe` на 64-битной Windows 10 или 11. [Скачать портативный ZIP](https://github.com/makdren/RVC/releases/latest/download/RVC-windows.zip) · [Руководство для Windows](https://rvc.rowny.shop/guide/windows).

<p align="center">
  <img src="docs/images/windows-home.jpg" width="560" alt="RVC для Windows">
  <img src="docs/images/windows-tray.jpg" width="200" alt="Меню в трее">
</p>

- **Режим VPN** на адаптере wintun с защитой от утечек DNS и IPv6. В настройках можно исключить приложения по имени процесса или пути к EXE. **Режим прокси** работает без прав администратора.
- **Меню в трее:** по ЛКМ — компактное меню, по двойному ЛКМ — главное окно, по ПКМ — все доступные хосты по подпискам с пингом.
- **Горячие клавиши:** Ctrl+Alt+V подключает и отключает VPN из любой программы.
- **Автозапуск** вместе с Windows и запуск без окна UAC.
- **Обновление из приложения** со сверкой SHA-256.

## Как пользоваться

**Android TV и Google TV:** начиная с 1.1.1 универсальный APK содержит интерфейс для пульта.
Откройте QR-код на телевизоре, отсканируйте его в RVC 1.1.1 или новее на телефоне и отправьте подписку.
Передача идёт напрямую с шифрованием; добавление подтверждается на TV.
[Установка и управление](https://rvc.rowny.shop/guide/android-tv).

1. Скопируйте ссылку на подписку из личного кабинета или бота провайдера.
2. Откройте RVC и нажмите **«Из буфера»** — или нажмите кнопку добавления на странице подписки: RVC откроется сам.
3. Нажмите большую кнопку. При первом подключении Android попросит разрешение на VPN. Под кнопкой видно, к какому серверу идёт подключение.

Все локации видны прямо на главном экране с круглыми флагами и пингом: нажмите на нужную, чтобы переключиться. Лупа открывает поиск, жест «потянуть вниз» обновляет подписки и пинг.

## Возможности

- **Протоколы:** VLESS (Reality, XTLS-Vision, xhttp, ws, gRPC), VMess, Trojan, Shadowsocks, Hysteria2, SOCKS5, HTTP-прокси, WireGuard и AmneziaWG (1.5, 2.0, 3.x). Полные JSON-конфигурации Xray с балансировщиками.
- **Подписки Remnawave:** User-Agent `RVC/<версия>` (в Remnawave добавьте [Response Rule](https://rvc.rowny.shop/provider/#response-rules) `^RVC → XRAY_JSON` с `additionalExtendedClientsRegex`, чтобы приходили описания серверов), HWID для лимита устройств, имя и описание провайдера, трафик и срок, объявления и баннеры, ссылки на поддержку и сайт, автообновление по интервалу провайдера.
- **Маршрутизация:** по умолчанию российские сайты идут напрямую, реклама блокируется. Поддерживаются профили маршрутизации Happ и INCY (`happ://routing/…`, `incy://routing/…`, autorouting): профиль провайдера приходит вместе с подпиской, применяется и обновляется сам.
- **Раздельное туннелирование:** банки и госуслуги можно вывести из VPN — они будут работать через обычную сеть.
- **Индикатор белых списков:** бейдж «БС» показывает, ограничил ли оператор интернет белыми списками. Проверяется полной загрузкой зарубежной страницы — при белых списках короткие ответы проходят, а данные нет.
- **Режим прокси:** SOCKS5 на порту `10808` и HTTP на порту `10809` — для отдельных приложений и раздачи через точку доступа, с паролем.
- **Быстрый доступ:** плитка в шторке (долгое нажатие открывает приложение), виджет на рабочий стол, ярлыки «Подключить» и «Отключить» на иконке.
- **Уведомления провайдера** и напоминание об окончании подписки — без Google-сервисов.
- **Оформление:** интерактивный Liquid Glass (отключается в настройках), круглые флаги стран, неподвижная шапка, светлая и тёмная темы, плавная прокрутка на 120 Гц и анимации, которые не тратят батарею в покое.
- **Без телеметрии:** приложение ничего не отправляет разработчику; [статистика](https://rvc.rowny.shop/dev/stats) строится по открытым счётчикам GitHub Releases.

<p align="center">
  <img src="docs/images/routing.jpg" width="216" alt="Маршрутизация">
  <img src="docs/images/settings.jpg" width="216" alt="Настройки">
  <img src="docs/images/confirm-link.jpg" width="216" alt="Подтверждение ссылки">
</p>

## Лёгкий и экономный

Замеры RVC 1.2.2 от 21 ноября 2026 года на vivo PD2536 (Android 16, Wi-Fi). VPN через Xray, выход в Нидерландах.

| | |
| :-- | --: |
| Размер APK (arm64) | 17,9 МБ |
| Холодный запуск | 139 мс |
| Память с активным VPN (PSS) | 113,4 МиБ |
| Процессы / потоки | 1 / 66 |
| CPU на 100 МБ скачивания в Chrome | 5,10 с |
| CPU в фоне с активным VPN | 0,50 % одного ядра |
| Кадры за 10 с на главном экране с активным VPN | 18 |
| Скорость скачивания через VPN в Chrome | 63,9 Мбит/с |

Методика замеров и октябрьское сравнение с INCY и Happ приведены на [странице производительности](https://rvc.rowny.shop/dev/performance).

## Безопасность

- **Никаких открытых портов.** RVC не поднимает локальные SOCKS/HTTP-прокси на 127.0.0.1: трафик идёт через встроенный TUN ядра. Другие приложения не могут найти прокси сканированием портов и узнать через него IP сервера.
- **Без утечек.** DNS разрешается внутри туннеля, IPv6 не уходит мимо VPN, при сбое туннель не снимается (kill switch).
- **Данные зашифрованы** ключом из Android Keystore: подписки, ключи серверов и настройки не лежат в открытом виде. Резервное копирование данных приложения отключено, журналы ядра в релизе выключены.
- **Ссылки не выполняются молча.** Добавление подписки, импорт маршрутизации и отключение VPN по внешней ссылке требуют подтверждения.

Подробности — в [документации](https://rvc.rowny.shop/dev/security).

## Для провайдеров

Для Remnawave достаточно одного правила в Response Rules. Имя и логотип провайдера, трафик и срок, объявления, баннеры, профиль маршрутизации и настройки приложения задаются заголовками подписки. Полный список заголовков, формат маршрутизации, deep links и push-уведомлений — в [**документации для провайдеров**](https://rvc.rowny.shop/provider/).

## Сообщество

Новости, вопросы и обратная связь — в чате [**@rvcapp**](https://t.me/rvcapp) в Telegram.

## Исходный код и сборка

Исходники каждой версии приложены к релизу (`RVC-x.y.z-source.zip`, для Windows — `RVC-windows-x.y.z-source.zip`). Как собрать — в [документации](https://rvc.rowny.shop/dev/build).

RVC распространяется под лицензией GPL-3.0. Используются Xray-core, AndroidLibXrayLite и xray-rust (MPL-2.0), amneziawg-go (MIT), reqwest, rustls, tokio (MIT / Apache-2.0), Compose Multiplatform (Apache-2.0), JNA (Apache-2.0), Wintun (лицензия WireGuard LLC на распространение без изменений), шрифт Inter (OFL-1.1), флаги [circle-flags](https://github.com/HatScripts/circle-flags) (MIT).
