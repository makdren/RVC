---
description: "Полная настройка Remnawave для RVC: правило выдачи XRAY_JSON, карточка RVC на странице подписки (Android, Android TV, Windows), лимит устройств и заголовки."
---

# Настройка Remnawave

Чтобы RVC получал от Remnawave полную конфигурацию, а пользователи могли установить приложение и добавить подписку в один клик, настройте правило выдачи и карточку RVC на странице подписки. Имя провайдера, объявления, маршрутизация и настройки приложения задаются заголовками подписки.

[Открыть конфигуратор подписки](/provider/configurator) · [Справочник заголовков](/provider/headers)

## 1. Правило выдачи (Response Rules) {#response-rules}

RVC всегда представляется как `RVC/<версия>` (например, `RVC/1.3.6`). Добавьте в **Subscription → Response Rules** правило выше стандартного `Fallback Base64` (правила проверяются сверху вниз до первого совпадения):

```json
{
  "name": "RVC",
  "description": "Xray JSON для клиента RVC",
  "enabled": true,
  "operator": "AND",
  "conditions": [
    { "headerName": "user-agent", "operator": "REGEX", "value": "^RVC", "caseSensitive": false }
  ],
  "responseType": "XRAY_JSON",
  "responseModifications": {
    "additionalExtendedClientsRegex": ["^RVC/"]
  }
}
```

Для обычного списка серверов можно выбрать `"responseType": "XRAY_BASE64"` (с `ignoreServeJsonAtBaseSubscription: true`), а если вы передаёте шаблон с маршрутизацией, DNS и балансировщиками («Автовыбор») — используйте **`XRAY_JSON`** как в примере выше.

::: tip Описание серверов
Remnawave отдаёт «Описание сервера» хостов (`serverDescription`) только «расширенным клиентам»: встроенный список панели RVC не содержит, поэтому его нужно добавить через `additionalExtendedClientsRegex`. Без этого под именем локации будет только протокол (`VLESS`).
:::

::: warning Если правило не добавлено
При первом получении ответа без балансировщика или описаний серверов RVC автоматически проверяет выдачу с `User-Agent: Happ/1.0/RVC` и переходит на неё, только если она даёт «Автовыбор» или описания без потери узлов. Отдельное правило для `^RVC` рекомендуется: оно гарантирует ответ одним запросом без лишнего обращения к панели.
:::

### Шаблон XRAY_JSON {#шаблон-xray-json}

Шаблон используется почти без изменений: `routing`, `dns`, балансировщики (например, `leastLoad` с `burstObservatory`, см. [Xray JSON Advanced](https://docs.rw/learn/xray-json-advanced)) и `observatory` работают как есть. RVC меняет только то, что нужно для безопасности:

- SOCKS/HTTP-входы шаблона (`10808`, `10809`) заменяются встроенным TUN — локальных портов нет;
- секции `api`, `metrics` и правила для служебных входов удаляются;
- геотеги, которых нет во встроенных базах, докачиваются из Loyalsoldier, а неизвестные — отбрасываются, чтобы ядро всё равно запустилось.

Имя локации берётся из `remarks`, описание — из `meta.serverDescription`, флаг — из эмодзи в начале `remarks`.

## 2. Карточка RVC на странице подписки {#subpage}

На странице подписки Remnawave можно показать пользователю три понятных шага: установка, добавление подписки и подключение. Названия полей сверены с [Remnawave 3.4.11](https://github.com/remnawave/panel/releases/tag/3.4.11) (требуется [страница подписки Remnawave](https://docs.rw/install/subscription-page/bundled/#customization)).

1. В панели откройте **Subpage Builder** и выберите нужную конфигурацию (или отдельную для внешнего сквада).
2. Откройте **Платформы** → выберите **Windows**, **Android** или **Android TV** (при необходимости добавьте платформу).
3. Нажмите **Добавить приложение**, в поле **Название приложения** укажите `RVC`, включите **Рекомендуемое** по желанию и выберите [SVG-иконку RVC](#svg-icon).
4. Через **Добавить блок** создайте три блока по таблице ниже, добавляя кнопки для нужных платформ. Для английского языка ниже приведены готовые подписи.

### SVG-иконка RVC {#svg-icon}

<span role="img" aria-label="Логотип RVC" style="display:inline-block;width:40px;height:40px;background:currentColor;mask:url('/images/rvc-remnawave.svg') center/contain no-repeat"></span>

Откройте **SVG-библиотека** в Subpage Builder, добавьте иконку `RVC` с кодом ниже и выберите её в карточке приложения:

<<< @/public/images/rvc-remnawave.svg{xml}

<a href="/images/rvc-remnawave.svg" download>Скачать SVG-файл</a>

### Windows {#windows}

| Блок | Описание | Иконка и цвет | Кнопка (`тип` · `ссылка`) |
| :-- | :-- | :-- | :-- |
| Установка приложения | Скачайте ZIP для Windows 10 или 11 x64, распакуйте папку RVC и запустите RVC.exe. | `DownloadIcon`, `cyan` | **Скачать ZIP** (`external`, `ExternalLink`) → `https://github.com/makdren/RVC/releases/latest/download/RVC-windows.zip` |
| Добавление подписки | Нажмите «Добавить подписку», разрешите браузеру открыть RVC и подтвердите добавление. | `CloudDownload`, `cyan` | **Добавить подписку** (`subscriptionLink`, `Plus`) → `rvc://add/{{SUBSCRIPTION_LINK}}` |
| Подключение | Выберите локацию и нажмите кнопку подключения. При запросе прав для VPN подтвердите их. | `Check`, `teal` | — |

*(Для пользователей **Linux** и **macOS** доступны постоянные прямые ссылки: `https://github.com/makdren/RVC/releases/latest/download/RVC-linux.deb`, `https://github.com/makdren/RVC/releases/latest/download/RVC-linux.tar.gz` и `https://github.com/makdren/RVC/releases/latest/download/RVC-macos.dmg`.)*

### Android {#android}

| Блок | Описание | Иконка и цвет | Кнопка (`тип` · `ссылка`) |
| :-- | :-- | :-- | :-- |
| Установка приложения | Скачайте APK и откройте его. Разрешите установку из браузера, если попросит система. | `DownloadIcon`, `cyan` | **Скачать APK** (`external`, `ExternalLink`) → `https://github.com/makdren/RVC/releases/latest/download/RVC-android.apk` |
| Добавление подписки | Нажмите «Добавить подписку». В открывшемся RVC проверьте адрес и подтвердите добавление. | `CloudDownload`, `cyan` | **Добавить подписку** (`subscriptionLink`, `Plus`) → `rvc://add/{{SUBSCRIPTION_LINK}}` |
| Подключение | Выберите локацию, нажмите кнопку подключения и подтвердите системный запрос VPN. | `Check`, `teal` | — |

### Android TV {#android-tv}

| Блок | Описание | Иконка и цвет | Кнопка (`тип` · `ссылка`) |
| :-- | :-- | :-- | :-- |
| Установка приложения | Скачайте APK, перенесите его на телевизор и откройте в файловом менеджере. | `DownloadIcon`, `cyan` | **Скачать APK** (`external`, `ExternalLink`) → `https://github.com/makdren/RVC/releases/latest/download/RVC-android.apk` |
| Добавление подписки | Подключите телефон и TV к одной сети. На TV откройте «С телефона по QR», на телефоне отсканируйте код в RVC и отправьте подписку. | `CloudDownload`, `cyan` | **Как передать подписку** (`external`, `ExternalLink`) → `https://rvcapp.com/guide/android-tv#добавить-подписку-с-телефона` |
| Подключение | Выберите локацию пультом, нажмите кнопку подключения и подтвердите запрос VPN. | `Check`, `teal` | — |

::: tip Подписи для английской версии и шаблон `{{SUBSCRIPTION_LINK}}`
- **Install RVC** — Download the app for this device and open RVC. On Windows, extract the ZIP first.
- **Add the subscription** — Open the link in RVC and confirm the import. On Android TV, use the QR code in RVC to transfer the subscription from your phone.
- **Connect** — Select a location, press Connect and approve the VPN prompt on first connection.

`{{SUBSCRIPTION_LINK}}` оставляйте в редакторе как есть — Remnawave подставит персональную ссылку пользователя при открытии страницы.
:::

## 3. Лимит устройств, заголовки и проверка {#headers}

- **Лимит устройств:** включите **Subscription → Settings → HWID Device Limit** — RVC всегда отправляет `x-hwid` (см. [Запрос подписки и HWID](/provider/subscription#как-считается-hwid)). Без `x-hwid` панель с включённым лимитом отвечает `404`.
- **Дополнительные заголовки:** добавьте нужные поля в **Subscription → Settings → Response headers** (полный список — в [Справочнике заголовков](/provider/headers)):

```text
profile-title: base64:<base64 от "Мой VPN\nБыстрые серверы в Европе">
support-url: https://t.me/my_support_bot
profile-web-page-url: https://my-vpn.example
profile-logo-url: https://my-vpn.example/logo.png
announce: rwEncodeBase64:Текст объявления
routing: rvc://routing/onadd/<base64 JSON профиля>
```

::: tip Кириллица в HTTP-заголовках
HTTP-заголовки не поддерживают кириллицу напрямую. Префикс `rwEncodeBase64:` просит Remnawave закодировать текст автоматически (`base64:…`). Можно также передать готовое значение `base64:…`.
:::

**Проверка:** сохраните изменения в Subpage Builder и Response Rules, откройте тестовую подписку в браузере, проверьте скачивание и кнопку «Добавить подписку». Если импорт завершается ошибкой, проверьте **Tools → SRH Inspector** в панели — найдите запрос с `User-Agent: RVC/<версия>` и посмотрите, какое правило сработало.
