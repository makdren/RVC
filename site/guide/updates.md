# Обновление приложения

RVC проверяет новую версию в фоне при каждом открытии приложения. Если обновление доступно, на главном экране появляется компактная плашка. Нажмите «Подробнее», чтобы увидеть изменения и состояние загрузки. Проверить вручную: «Настройки» → «О приложении» → «Проверить обновления».

В окне подробностей видны текущая и новая версии, размер APK и список изменений. Прокручивайте заметки внутри окна. Нажмите **«Обновить»**, чтобы скачать APK под ваш процессор и открыть системный установщик. Во время загрузки показаны объём, процент и скорость. Затем RVC проверит файл и подпись. При первом обновлении Android попросит разрешить RVC устанавливать приложения.

<figure class="update-shot"><img src="/images/android-update-details-1.1.2.png" alt="Окно обновления RVC с версиями, размером APK и прокручиваемыми заметками" width="280" loading="lazy"><figcaption>Пример окна обновления в тестовой сборке</figcaption></figure>

## Проверки перед установкой

Скачанный файл устанавливается, только если:

1. его размер и SHA-256 совпадают с опубликованными в релизе;
2. имя пакета — `com.makdren.rvc`;
3. номер версии совпадает с объявленным;
4. **сертификат подписи совпадает с установленным приложением**.

Подменённый или чужой APK установить не получится. Подписки и настройки при обновлении сохраняются.

## F-Droid репозиторий {#f-droid}

Если вы предпочитаете ставить и обновлять приложения через **F-Droid**, **Droid-ify** или **Neo Store**, подключите официальный репозиторий RVC — он обновляется автоматически при каждом релизе:

- **Адрес репозитория:** `https://rvcapp.com/fdroid/repo`
- **Отпечаток ключа репозитория (SHA-256):**
  ```text
  20:20:A9:21:9C:85:B0:AD:0E:A7:3B:09:9E:3A:8F:FC:59:22:26:F4:D8:DD:26:83:2D:D5:17:96:AA:CE:08:63
  ```
- **Добавить в один клик с телефона:** <a href="fdroidrepos://rvcapp.com/fdroid/repo?fingerprint=2020A9219C85B0AD0EA73B099E3A8FFC592226F4D8DD26832DD51796AACE0863">Открыть в F-Droid / Droid-ify / Neo Store</a>

<p>
  <img src="/images/fdroid-qr.svg" width="180" alt="QR-код F-Droid репозитория RVC" style="border-radius: 12px; background: #fff; padding: 6px;">
</p>

Отсканируйте QR-код в F-Droid, Droid-ify или Neo Store — адрес и отпечаток подставятся автоматически.

## Obtainium {#obtainium}

Если вы используете **[Obtainium](https://obtainium.imranr.dev/)**, RVC можно добавить в один клик — конфиг автоматически отфильтровывает Windows-релизы и подбирает нужный APK (`arm64-v8a`, `armeabi-v7a`, `x86_64` или `x86`) напрямую с GitHub Releases:

<p>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.makdren.rvc%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fmakdren%2FRVC%22%2C%22author%22%3A%22makdren%22%2C%22name%22%3A%22RVC%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5ERVC-%5B0-9%5D.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D"><img src="/images/badge-obtainium.png" width="161" alt="Установить через Obtainium"></a>
</p>

- Прямая схема (если Obtainium уже установлен): <a href="obtainium://app/%7B%22id%22%3A%22com.makdren.rvc%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fmakdren%2FRVC%22%2C%22author%22%3A%22makdren%22%2C%22name%22%3A%22RVC%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Afalse%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%2C%5C%22apkFilterRegEx%5C%22%3A%5C%22%5ERVC-%5B0-9%5D.%2A%5C%5C%5C%5C.apk%24%5C%22%2C%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D">открыть сразу в Obtainium</a>.
- Готовый JSON-конфиг: <a href="/obtainium.json" target="_blank">/obtainium.json</a>.

## Windows {#windows}

RVC для Windows проверяет обновления при запуске, возвращении из трея и раз в 12 часов в релизах `windows-vX.Y.Z`. Новая версия скачивается по кнопке «Скачать» и ставится кнопкой «Установить и перезапустить» — только если размер и SHA-256 архива совпали с опубликованными. Подробнее — в разделе [RVC для Windows](/guide/windows#updates).

## Linux {#linux}

Обновления для Linux публикуются в релизах `linux-vX.Y.Z`. При установке из `.deb` достаточно скачать новый пакет и выполнить `sudo apt install ./rvc_<версия>_amd64.deb`; при портативной установке — распаковать новый `.tar.gz` и повторить `./install.sh --system`. Подробнее — в [RVC для Linux](/guide/linux).

## macOS {#macos}

RVC для macOS проверяет обновления в релизах `macos-vX.Y.Z` (`update-macos.json`). Новая версия скачивается после проверки размера и SHA-256, затем кнопка **«Открыть образ DMG»** монтирует образ, чтобы перетащить `RVC.app` в «Программы». Подробнее — в [RVC для macOS](/guide/macos#updates).

## Прямые ссылки {#direct-links}

- **Android и Android TV (универсальный APK):** `https://github.com/makdren/RVC/releases/latest/download/RVC-android.apk`
- **Windows (портативный ZIP):** `https://github.com/makdren/RVC/releases/latest/download/RVC-windows.zip`
- **Linux (`.deb` для Ubuntu/Debian):** `https://github.com/makdren/RVC/releases/latest/download/RVC-linux.deb`
- **Linux (портативный `.tar.gz`):** `https://github.com/makdren/RVC/releases/latest/download/RVC-linux.tar.gz`
- **macOS (`.dmg` Apple Silicon):** `https://github.com/makdren/RVC/releases/latest/download/RVC-macos.dmg`

Что изменилось в каждой версии — на странице [История изменений](/changelog). Все версии и исходный код — в [релизах на GitHub](https://github.com/makdren/RVC/releases).
