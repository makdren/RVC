package app.rvc.ui.screens

import app.rvc.core.xray.ProxyListen
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Flare
import app.rvc.data.ConnectionMode
import app.rvc.data.CoreEngine
import app.rvc.data.DEFAULT_MTU
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rvc.BuildConfig
import app.rvc.core.provider.Fragmentation
import app.rvc.data.Hwid
import app.rvc.data.PingType
import app.rvc.data.SortOrder
import app.rvc.data.ThemeMode
import app.rvc.engine.AwgEngine
import app.rvc.engine.XrayEngine
import app.rvc.engine.XrayRustEngine
import app.rvc.net.RustNet
import app.rvc.ui.MainViewModel
import app.rvc.ui.Screen
import androidx.compose.ui.text.input.KeyboardType
import app.rvc.ui.components.Choice
import app.rvc.ui.components.ChoiceDialog
import app.rvc.ui.components.DialogAction
import app.rvc.ui.components.Divider
import app.rvc.ui.components.RvcDialog
import app.rvc.ui.components.RvcTextField
import app.rvc.ui.components.EmptyState
import app.rvc.ui.components.GlassPanel
import app.rvc.ui.components.GroupCard
import app.rvc.ui.components.ListRow
import app.rvc.ui.components.ScreenScaffold
import app.rvc.ui.components.SectionTitle
import app.rvc.ui.components.ToggleRow
import app.rvc.ui.components.Wordmark
import app.rvc.ui.components.pressable
import app.rvc.ui.formatAgo
import app.rvc.ui.glass.GlassStyles
import app.rvc.ui.glass.LocalGlassTilt
import app.rvc.ui.glass.RimGlint
import app.rvc.ui.glass.glassTint
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcType


private val settingsTopShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
private val settingsBottomShape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
private val settingsSingleShape = RoundedCornerShape(22.dp)

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s by vm.store.settings.collectAsStateWithLifecycle()
    // Фрагментацию может задать провайдер выбранного сервера: подписываемся только на её изменение,
    // чтобы обновления подписок и пингов не перестраивали весь экран настроек.
    val providerFragment by remember(vm) {
        combine(vm.store.subscriptions, vm.store.selected) { subs, selected ->
            subs.firstOrNull { it.id == selected?.sourceId }?.meta?.fragmentation
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(null)
    val context = LocalContext.current
    val hwid by produceState<String?>(null, context) {
        value = withContext(Dispatchers.IO) { Hwid.get(context) }
    }
    val proxy = s.connectionMode == ConnectionMode.PROXY
    val proxyAddresses by produceState(listOf("127.0.0.1"), proxy, s.proxyLan) {
        value = if (!proxy) listOf("127.0.0.1") else withContext(Dispatchers.IO) { app.rvc.vpn.RvcVpnService.proxyAddresses() }
    }
    var mtuDialog by remember { mutableStateOf(false) }
    var modeDialog by remember { mutableStateOf(false) }
    var coreDialog by remember { mutableStateOf(false) }
    var portDialog by remember { mutableStateOf(false) }
    var pingDialog by remember { mutableStateOf(false) }
    var sortDialog by remember { mutableStateOf(false) }
    var themeDialog by remember { mutableStateOf(false) }
    var layoutDialog by remember { mutableStateOf(false) }
    var accentDialog by remember { mutableStateOf(false) }
    var backgroundDialog by remember { mutableStateOf(false) }

    ScreenScaffold("Настройки", onBack = { vm.back() }, itemSpacing = 0.dp) {
        settingsSection(
            "mode",
            "Режим работы",
            buildList {
                add("mode" to {
                    ListRow(
                        "Режим",
                        if (proxy) "SOCKS5 и HTTP на отдельных портах для приложений и устройств в локальной сети" else "Весь трафик телефона через туннель, без открытых портов",
                        Icons.Rounded.SwapHoriz,
                        value = s.connectionMode.title,
                        chevron = true,
                        onClick = { modeDialog = true },
                    )
                })
                add("core" to {
                    ListRow(
                        "Ядро VPN",
                        s.coreEngine.hint,
                        Icons.Rounded.Memory,
                        value = s.coreEngine.title,
                        chevron = true,
                        onClick = { coreDialog = true },
                    )
                })
                if (proxy) {
                    add("proxy-ports" to {
                        ListRow("Порты прокси", "SOCKS5: ${s.proxyPort} · HTTP: ${s.proxyHttpPort}", Icons.Rounded.Dns,
                            chevron = true, onClick = { portDialog = true })
                    })
                    add("proxy-lan" to {
                        ToggleRow("Доступ из локальной сети", "Для устройств в той же Wi-Fi или на точке доступа этого телефона", Icons.Rounded.Lan, s.proxyLan) { v ->
                            // В сети без пароля прокси был бы открыт всем в той же Wi-Fi: пароль включается вместе с доступом.
                            vm.updateSettings(true) {
                                if (v && it.proxyUser.isEmpty()) it.copy(proxyLan = true, proxyUser = "rvc", proxyPass = randomSecret()) else it.copy(proxyLan = v)
                            }
                        }
                    })
                    add("proxy-pass" to {
                        ToggleRow(
                            "Пароль",
                            if (s.proxyLan) "Обязателен при доступе из локальной сети" else "Без пароля прокси может использовать любое приложение на телефоне",
                            Icons.Rounded.Lock,
                            s.proxyUser.isNotEmpty(),
                            enabled = !s.proxyLan,
                        ) { v ->
                            vm.updateSettings(true) { if (v) it.copy(proxyUser = "rvc", proxyPass = randomSecret()) else it.copy(proxyUser = "", proxyPass = "") }
                        }
                    })
                    add("proxy-socks" to {
                        ListRow("SOCKS5", proxyAddresses.joinToString("\n") { "$it:${s.proxyPort}" }, Icons.Rounded.ContentCopy, onClick = {
                            app.rvc.ui.copySensitive(context, "SOCKS5", "${proxyAddresses.last()}:${s.proxyPort}")
                            vm.toast("Скопировано")
                        })
                    })
                    add("proxy-http" to {
                        ListRow("HTTP", proxyAddresses.joinToString("\n") { "$it:${s.proxyHttpPort}" }, Icons.Rounded.ContentCopy, onClick = {
                            app.rvc.ui.copySensitive(context, "HTTP", "${proxyAddresses.last()}:${s.proxyHttpPort}")
                            vm.toast("Скопировано")
                        })
                    })
                    if (s.proxyUser.isNotEmpty()) {
                        add("proxy-creds" to {
                            ListRow("Логин и пароль", "${s.proxyUser} / ${s.proxyPass}", Icons.Rounded.ContentCopy, onClick = {
                                app.rvc.ui.copySensitive(context, "Прокси", "${s.proxyUser}:${s.proxyPass}")
                                vm.toast("Скопировано")
                            })
                        })
                    }
                }
            },
        )
        settingsSection(
            "connection",
            "Подключение",
            listOf(
                "routing" to {
                    ListRow("Маршрутизация", if (s.routingEnabled) "Включена" else "Выключена", Icons.Rounded.CallSplit, chevron = true, onClick = { vm.navigate(Screen.Routing) })
                },
                "apps" to {
                    ListRow("Приложения", "Раздельное туннелирование", Icons.Rounded.Apps, chevron = true, onClick = { vm.navigate(Screen.Apps) })
                },
                "kill-switch" to {
                    ToggleRow("Блокировать трафик при сбое", "Kill switch: при ошибке туннель не снимается, и трафик не уходит мимо VPN", Icons.Rounded.Lock, s.killSwitch) { v ->
                        vm.updateSettings { it.copy(killSwitch = v) }
                    }
                },
                "always-on" to {
                    ListRow("Постоянный VPN", "Системные «Постоянная VPN» и «Блокировать соединения без VPN»", Icons.Rounded.VpnKey, chevron = true, onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    })
                },
                "auto-connect" to {
                    ToggleRow("Автоподключение", "При открытии приложения", Icons.Rounded.PowerSettingsNew, s.autoConnect) { v -> vm.updateSettings { it.copy(autoConnect = v) } }
                },
                "vpn-links" to {
                    ToggleRow("Команды VPN без подтверждения", "Другие приложения смогут включать и отключать VPN ссылками rvc://", Icons.Rounded.Link, s.vpnLinksWithoutConfirmation) { v ->
                        vm.updateSettings { it.copy(vpnLinksWithoutConfirmation = v) }
                    }
                },
                "boot" to {
                    ToggleRow("После перезагрузки", "Включать VPN, если он был включён", Icons.Rounded.AutoMode, s.autoStartOnBoot) { v -> vm.updateSettings { it.copy(autoStartOnBoot = v) } }
                },
            ),
        )
        settingsSection(
            "network",
            "Сеть",
            buildList {
                add("bypass-lan" to {
                    ToggleRow("Локальная сеть напрямую", "Принтеры, роутер и Chromecast без VPN", Icons.Rounded.Lan, s.bypassLan) { v -> vm.updateSettings(true) { it.copy(bypassLan = v) } }
                })
                add("ipv6" to {
                    ToggleRow("IPv6", "Разрешать IPv6-адреса в DNS", Icons.Rounded.Wifi, s.ipv6) { v -> vm.updateSettings(true) { it.copy(ipv6 = v) } }
                })
                add("sniffing" to {
                    ToggleRow("Анализ трафика (sniffing)", "Определение доменов для правил маршрутизации", Icons.Rounded.Tune, s.sniffing) { v -> vm.updateSettings(true) { it.copy(sniffing = v) } }
                })
                add("fragment" to {
                    val pf = providerFragment
                    if (pf != null) {
                        ToggleRow("Фрагментация TLS", "Задано провайдером", Icons.Rounded.Straighten, pf.enabled, enabled = false) {}
                    } else {
                        ToggleRow("Фрагментация TLS", "Обход DPI для TLS/Reality", Icons.Rounded.Straighten, s.fragmentation?.enabled == true) { v ->
                            vm.updateSettings(true) { it.copy(fragmentation = if (v) Fragmentation(true) else null) }
                        }
                    }
                })
                add("mtu" to {
                    ListRow("MTU", "Размер пакета в туннеле", value = s.mtu.toString(), icon = Icons.Rounded.DataUsage, chevron = true, onClick = { mtuDialog = true })
                })
                if (Build.VERSION.SDK_INT >= 33) {
                    add("hide-vpn-icon" to {
                        ToggleRow("Скрыть значок VPN", "Работает не на всех прошивках", Icons.Rounded.VisibilityOff, s.hideVpnIcon) { v -> vm.updateSettings(true) { it.copy(hideVpnIcon = v) } }
                    })
                }
            },
        )
        settingsSection(
            "subs",
            "Подписки и пинг",
            listOf(
                "auto-update" to {
                    ToggleRow("Автообновление", "По интервалу провайдера (profile-update-interval)", Icons.Rounded.Refresh, s.autoUpdateSubs) { v -> vm.updateSettings { it.copy(autoUpdateSubs = v) } }
                },
                "update-on-open" to {
                    ToggleRow("Обновлять при открытии", "Подписки обновляются при запуске приложения", Icons.Rounded.Sync, s.updateOnOpen) { v -> vm.updateSettings { it.copy(updateOnOpen = v) } }
                },
                "ping-on-open" to {
                    ToggleRow("Пинг при открытии", "Задержка всех локаций при запуске приложения", Icons.Rounded.Timer, s.pingOnOpen) { v -> vm.updateSettings { it.copy(pingOnOpen = v) } }
                },
                "ping-type" to {
                    ListRow("Тип пинга", value = s.pingType.title, icon = Icons.Rounded.Speed, chevron = true, onClick = { pingDialog = true })
                },
                "sort-order" to {
                    ListRow("Сортировка локаций", value = s.sortOrder.title, icon = Icons.Rounded.Sort, chevron = true, onClick = { sortDialog = true })
                },
            ),
        )
        settingsSection(
            "notifications",
            "Уведомления",
            listOf(
                "notify-provider" to {
                    ToggleRow("Сообщения провайдера", "Push-сообщения из подписки", Icons.Rounded.Notifications, s.notifyProvider) { v -> vm.updateSettings { it.copy(notifyProvider = v) } }
                },
                "notify-expire" to {
                    ToggleRow("Окончание подписки", "Напоминание за 3 дня", Icons.Rounded.Event, s.notifyExpire) { v -> vm.updateSettings { it.copy(notifyExpire = v) } }
                },
            ),
        )
        settingsSection(
            "appearance",
            "Оформление и устройство",
            listOf(
                "theme" to {
                    ListRow("Тема", value = themeTitle(s.themeMode), icon = Icons.Rounded.DarkMode, chevron = true, onClick = { themeDialog = true })
                },
                "interactive-glass" to {
                    ToggleRow(
                        "Интерактивный Liquid Glass",
                        "Живые блики стекла реагируют на наклон телефона",
                        Icons.Rounded.Flare,
                        s.interactiveGlass,
                    ) { enabled ->
                        vm.updateSettings { it.copy(interactiveGlass = enabled) }
                    }
                },
                "new-year" to {
                    ToggleRow("Новогодняя тема", "Гирлянда мерцает, снег реагирует на наклон телефона", Icons.Rounded.AutoAwesome, s.newYearTheme) { enabled ->
                        vm.updateSettings { it.copy(newYearTheme = enabled) }
                    }
                },
                "layout" to {
                    ListRow("Блоки главного экрана", icon = Icons.Rounded.DashboardCustomize, chevron = true, onClick = { layoutDialog = true })
                },
                "accent" to {
                    ListRow("Акцентный цвет", value = app.rvc.core.AccentPalette.names[app.rvc.core.AccentPalette.index(s.accentColor)], icon = Icons.Rounded.Palette, chevron = true, onClick = { accentDialog = true })
                },
                "background" to {
                    ListRow("Цвет фона", value = s.backgroundStyle.title, icon = Icons.Rounded.Wallpaper,
                        chevron = true, onClick = { backgroundDialog = true })
                },
                "hwid" to {
                    val value = hwid
                    ListRow(
                        if (value != null) "HWID · ${value.take(8)}…" else "HWID · …",
                        "Идентификатор устройства для лимита устройств провайдера. Нажмите, чтобы скопировать",
                        Icons.Rounded.Fingerprint,
                        onClick = if (value != null) ({
                            app.rvc.ui.copySensitive(context, "HWID", value)
                            vm.toast("HWID скопирован")
                        }) else null,
                    )
                },
                "about" to {
                    ListRow("О приложении", icon = Icons.Rounded.Info, chevron = true, onClick = { vm.navigate(Screen.About) })
                },
            ),
        )
    }

    if (layoutDialog) HomeLayoutDialog(vm) { layoutDialog = false }

    if (accentDialog) ChoiceDialog(
        "Акцентный цвет",
        app.rvc.core.AccentPalette.names.mapIndexed { i, name -> Choice(i, name) },
        selected = s.accentColor,
        onDismiss = { accentDialog = false },
    ) { color ->
        vm.updateSettings { it.copy(accentColor = color) }
        accentDialog = false
    }

    if (backgroundDialog) ChoiceDialog(
        "Цвет фона",
        app.rvc.data.BackgroundStyle.entries.map { Choice(it, it.title) },
        selected = s.backgroundStyle,
        onDismiss = { backgroundDialog = false },
    ) { style ->
        vm.updateSettings { it.copy(backgroundStyle = style) }
        backgroundDialog = false
    }

    if (modeDialog) {
        ChoiceDialog(
            "Режим работы",
            listOf(
                Choice(ConnectionMode.VPN, "VPN", "Весь трафик телефона идёт через туннель. Локальных портов нет, другие приложения не найдут прокси."),
                Choice(
                    ConnectionMode.PROXY,
                    "Прокси",
                    "VPN не включается; RVC слушает SOCKS5 и HTTP на порту — для Telegram, браузера или другого устройства через точку доступа. " +
                        "Порт видят приложения на телефоне, поэтому пароль включён. AmneziaWG в этом режиме не работает.",
                ),
            ),
            selected = s.connectionMode,
            onDismiss = { modeDialog = false },
        ) { mode ->
            vm.updateSettings(true) {
                if (mode == ConnectionMode.PROXY) {
                    it.copy(connectionMode = mode, proxyUser = it.proxyUser.ifEmpty { "rvc" }, proxyPass = it.proxyPass.ifEmpty { randomSecret() })
                } else {
                    it.copy(connectionMode = mode)
                }
            }
            modeDialog = false
        }
    }

    if (coreDialog) {
        ChoiceDialog(
            "Ядро VPN",
            CoreEngine.entries.map { Choice(it, it.title, it.hint) },
            selected = s.coreEngine,
            onDismiss = { coreDialog = false },
        ) { engine ->
            vm.updateSettings(true) { it.copy(coreEngine = engine) }
            coreDialog = false
        }
    }

    if (pingDialog) {
        ChoiceDialog(
            "Тип пинга",
            PingType.entries.map { Choice(it, it.title, pingHint(it)) },
            selected = s.pingType,
            onDismiss = { pingDialog = false },
        ) { type ->
            vm.updateSettings { it.copy(pingType = type) }
            pingDialog = false
        }
    }

    if (sortDialog) {
        ChoiceDialog(
            "Сортировка локаций",
            SortOrder.entries.map { Choice(it, it.title) },
            selected = s.sortOrder,
            onDismiss = { sortDialog = false },
        ) { order ->
            vm.updateSettings { it.copy(sortOrder = order) }
            sortDialog = false
        }
    }

    if (themeDialog) {
        ChoiceDialog(
            "Тема",
            ThemeMode.entries.map { Choice(it, themeTitle(it)) },
            selected = s.themeMode,
            onDismiss = { themeDialog = false },
        ) { mode ->
            vm.updateSettings { it.copy(themeMode = mode) }
            themeDialog = false
        }
    }

    if (portDialog) ProxyPortsDialog(s.proxyPort, s.proxyHttpPort, onDismiss = { portDialog = false }) { socks, http ->
        vm.updateSettings(true) { it.copy(proxyPort = socks, proxyHttpPort = http) }
    }

    if (mtuDialog) {
        var text by remember { mutableStateOf(s.mtu.toString()) }
        val mtu = text.toIntOrNull()?.takeIf { it in 1280..9000 }
        RvcDialog(
            "MTU туннеля",
            onDismiss = { mtuDialog = false },
            text = "8500 — меньше системных вызовов на трафике, вдвое экономнее для батареи; как у Happ и v2rayNG. 1500 — как у обычной сети. От 1280 до 9000.",
            confirm = DialogAction("Сохранить", enabled = mtu != null) {
                mtu?.let { m -> vm.updateSettings(true) { it.copy(mtu = m) } }
                mtuDialog = false
            },
            dismiss = DialogAction("По умолчанию") {
                vm.updateSettings(true) { it.copy(mtu = DEFAULT_MTU) }
                mtuDialog = false
            },
        ) {
            RvcTextField(text, { text = it.filter(Char::isDigit).take(5) }, keyboardType = KeyboardType.Number)
        }
    }
}

@Composable
fun MessagesScreen(vm: MainViewModel) {
    val notices by vm.store.notices.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val c = Rvc.colors
    LaunchedEffect(Unit) { vm.store.markNoticesRead() }
    ScreenScaffold("Сообщения", onBack = { vm.back() }) {
        if (notices.isEmpty()) item { EmptyState("Пока пусто", "Здесь появятся объявления и сообщения от провайдера.") }
        items(notices, key = { it.id }) { n ->
            GlassPanel(Modifier.fillMaxWidth().then(if (n.url != null) Modifier.pressable(scale = 0.985f, onClick = { app.rvc.ui.Links.open(context, n.url) }) else Modifier), shape = RoundedCornerShape(22.dp), style = GlassStyles.Toast) {
                Row {
                    Text(n.title, style = RvcType.headline, color = c.text, modifier = Modifier.weight(1f))
                    Text(formatAgo(n.at), style = RvcType.caption, color = c.textTertiary)
                }
                Text(n.body, style = RvcType.body, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@Composable
fun AboutScreen(vm: MainViewModel) {
    val c = Rvc.colors
    val uri = LocalUriHandler.current
    ScreenScaffold("О приложении", onBack = { vm.back() }) {
        item {
            GlassPanel(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp)) {
                Wordmark(Modifier.height(30.dp))
                Text("Версия ${BuildConfig.VERSION_NAME}", style = RvcType.body, color = c.textSecondary, modifier = Modifier.padding(top = 10.dp))
                Text("Клиент для VLESS, VMess, Trojan, Shadowsocks, Hysteria2, SOCKS5, HTTP, WireGuard, AmneziaWG и Veil. " +
                    "Совместим с Remnawave, подписками Happ и INCY.", style = RvcType.body, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            GroupCard {
                ListRow("Ядро Xray-core", value = XrayEngine.version ?: "нет", icon = Icons.Rounded.Info)
                Divider()
                val rustVersion by produceState<String?>("…") { value = withContext(Dispatchers.IO) { XrayRustEngine.version } ?: "нет" }
                ListRow("Ядро xray-rust", value = rustVersion ?: "нет", icon = Icons.Rounded.Memory)
                Divider()
                val context = LocalContext.current
                // Версию отдают процессы :awg и :veil; запросы через Binder — не в главном потоке.
                val awgVersion by produceState<String?>("…") { value = withContext(Dispatchers.IO) { AwgEngine.version(context) } ?: "нет" }
                ListRow("AmneziaWG", value = awgVersion ?: "нет", icon = Icons.Rounded.Info)
                Divider()
                val veilVersion by produceState<String?>("…") { value = withContext(Dispatchers.IO) { app.rvc.engine.VeilEngine.version(context) } ?: "нет" }
                ListRow("Veil", value = veilVersion ?: "нет", icon = Icons.Rounded.Info)
                Divider()
                ListRow("Сетевой модуль", value = RustNet.version ?: "нет", icon = Icons.Rounded.Info)
                Divider()
                val update by app.rvc.App.updates.available.collectAsStateWithLifecycle()
                ListRow(
                    if (update != null) "Обновить до ${update!!.versionName}" else "Проверить обновления",
                    vm.updateBusy,
                    Icons.Rounded.Refresh,
                    onClick = { if (update != null) vm.installUpdate(context) else vm.checkUpdates(manual = true) },
                )
                Divider()
                ListRow("Чат в Telegram", "Новости, вопросы и обратная связь — t.me/rvcapp", Icons.AutoMirrored.Rounded.Send, chevron = true, onClick = {
                    runCatching { uri.openUri("https://t.me/rvcapp") }
                })
                Divider()
                ListRow("Исходный код (GPL-3.0)", "github.com/${BuildConfig.UPDATE_REPO}", Icons.Rounded.Info, chevron = true, onClick = {
                    runCatching { uri.openUri("https://github.com/${BuildConfig.UPDATE_REPO}") }
                })
            }
        }
        item {
            Text(
                "Сторонние компоненты: Xray-core и AndroidLibXrayLite (MPL-2.0), xray-rust (MPL-2.0), amneziawg-go и amneziawg-android (MIT/Apache-2.0), Veil (Apache-2.0), " +
                    "Rust: reqwest, rustls, tokio, memmap2 (MIT/Apache-2.0), шрифт Inter (OFL), флаги circle-flags (MIT), ключ ссылок crypt1 — @incy/link-encoder (MIT).",
                style = RvcType.caption, color = c.textTertiary, modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
fun ConfirmLinkDialog(link: app.rvc.core.DeepLink, onResult: (Boolean) -> Unit) {
    val c = Rvc.colors
    val (title, text) = when (link) {
        is app.rvc.core.DeepLink.AddSubscription -> "Добавить подписку?" to (link.name
            ?: if (link.hidden) "Адрес скрыт провайдером" else link.url.substringAfter("://").substringBefore('/'))
        is app.rvc.core.DeepLink.ImportNodes -> "Добавить серверы?" to link.text.lineSequence().filter { "://" in it || it.startsWith("[") }
            .take(3).joinToString("\n") { it.substringBefore('?').take(60) }.ifBlank { "Конфигурация из ссылки" }
        is app.rvc.core.DeepLink.Routing -> when (val cmd = link.command) {
            app.rvc.core.routing.RoutingCommand.Off -> "Выключить маршрутизацию?" to "Весь трафик пойдёт по правилам без профиля."
            is app.rvc.core.routing.RoutingCommand.Import -> "Применить маршрутизацию?" to
                "Профиль решает, какие сайты идут через VPN, напрямую или блокируются, и может переопределять DNS. " +
                "Принимайте профили только от своего провайдера." + if (cmd.isUrl) "\n\nИсточник: ${cmd.payload.substringAfter("://").substringBefore('/')}" else ""
        }
        app.rvc.core.DeepLink.Disconnect, app.rvc.core.DeepLink.Toggle -> "Отключить VPN?" to "Ссылка из другого приложения просит отключить VPN."
        else -> "Выполнить действие?" to ""
    }
    val (action, danger) = when (link) {
        is app.rvc.core.DeepLink.AddSubscription, is app.rvc.core.DeepLink.ImportNodes -> "Добавить" to false
        is app.rvc.core.DeepLink.Routing -> (if (link.command == app.rvc.core.routing.RoutingCommand.Off) "Выключить" else "Применить") to false
        app.rvc.core.DeepLink.Disconnect, app.rvc.core.DeepLink.Toggle -> "Отключить" to true
        else -> "Да" to false
    }
    RvcDialog(
        title,
        onDismiss = { onResult(false) },
        text = text.ifEmpty { null },
        confirm = DialogAction(action, danger = danger) { onResult(true) },
        dismiss = DialogAction("Отмена") { onResult(false) },
    )
}

@Composable
fun AddDialog(vm: MainViewModel) {
    SubscriptionImportDialog(vm)
}

private fun themeTitle(mode: ThemeMode) = when (mode) {
    ThemeMode.SYSTEM -> "Как в системе"
    ThemeMode.LIGHT -> "Светлая"
    ThemeMode.DARK -> "Тёмная"
}

private fun pingHint(type: PingType): String = when (type.name) {
    "TCP" -> "Время TCP-соединения с сервером — быстро, без запуска ядра"
    "ICMP" -> "Обычный ping; некоторые серверы его не пропускают"
    "PROXY" -> "Настоящий GET-запрос через сервер — точнее всего, но дольше"
    "PROXY_HEAD" -> "Короткий HEAD-запрос через сервер — почти так же точно и быстрее"
    else -> type.title
}

private fun randomSecret(): String = app.rvc.data.newProxySecret()

/**
 * Секция настроек, разбитая на отдельные ленивые элементы `LazyColumn`:
 * при прокрутке Compose создаёт по одной строке за кадр вместо целой карточки на 8 строк и 5 Switch сразу.
 */
private fun LazyListScope.settingsSection(
    key: String,
    title: String,
    rows: List<Pair<String, @Composable () -> Unit>>,
) {
    item(key = "section-$key", contentType = "section") {
        SectionTitle(title, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
    }
    rows.forEachIndexed { index, (rowKey, content) ->
        val first = index == 0
        val last = index == rows.lastIndex
        item(key = "row-$key-$rowKey", contentType = "settings-row") {
            val dark = Rvc.colors.dark
            val shape = when {
                first && last -> settingsSingleShape
                first -> settingsTopShape
                last -> settingsBottomShape
                else -> RectangleShape
            }
            Column(
                Modifier
                    .padding(bottom = if (last) 12.dp else 0.dp)
                    .fillMaxWidth()
                    .settingsGroupRim(first = first, last = last, dark = dark)
                    .clip(shape)
                    .background(glassTint(dark))
                    .then(
                        if (first) {
                            val sheen = if (dark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.24f)
                            Modifier.drawWithCache {
                                val brush = Brush.verticalGradient(listOf(sheen, Color.Transparent), endY = size.height)
                                onDrawBehind { drawRect(brush) }
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                content()
                if (!last) Divider()
            }
        }
    }
}

/** Единый стеклянный контур вокруг группы строк без горизонтальных швов между элементами. */
private fun Modifier.settingsGroupRim(first: Boolean, last: Boolean, dark: Boolean): Modifier = composed {
    val tilt = if (first || last) LocalGlassTilt.current else null
    val border = if (dark) Color.White.copy(alpha = 0.24f) else Color(0xFF444D70).copy(alpha = 0.22f)
    drawWithCache {
        val stroke = Stroke(1.dp.toPx())
        val left = stroke.width / 2f
        val right = size.width - left
        val radius = 22.dp.toPx().coerceAtMost(size.minDimension / 2f)
        val top = left
        val bottom = size.height - left
        val sides = Path().apply {
            val start = if (first) radius else 0f
            val end = if (last) size.height - radius else size.height
            moveTo(left, start)
            lineTo(left, end)
            moveTo(right, start)
            lineTo(right, end)
        }
        val topRim = if (!first) null else Path().apply {
            moveTo(left, radius)
            quadraticTo(left, top, radius, top)
            lineTo(size.width - radius, top)
            quadraticTo(right, top, right, radius)
        }
        val bottomRim = if (!last) null else Path().apply {
            moveTo(left, size.height - radius)
            quadraticTo(left, bottom, radius, bottom)
            lineTo(size.width - radius, bottom)
            quadraticTo(right, bottom, right, size.height - radius)
        }
        val upperGlint = if (first && tilt != null) RimGlint(size, dark, edge = -1) else null
        val lowerGlint = if (last && tilt != null) RimGlint(size, dark, edge = 1) else null
        onDrawWithContent {
            drawContent()
            drawPath(sides, border, style = stroke)
            topRim?.let { path ->
                drawPath(path, border, style = stroke)
                if (tilt != null) upperGlint?.at(tilt.value)?.let { drawPath(path, it, style = stroke) }
            }
            bottomRim?.let { path ->
                drawPath(path, border, style = stroke)
                if (tilt != null) lowerGlint?.at(tilt.value)?.let { drawPath(path, it, style = stroke) }
            }
        }
    }
}


@Composable
internal fun ProxyPortsDialog(socksPort: Int, httpPort: Int, onDismiss: () -> Unit, onSave: (Int, Int) -> Unit) {
    var socksText by remember { mutableStateOf(socksPort.toString()) }
    var httpText by remember { mutableStateOf(httpPort.toString()) }
    val socks = socksText.toIntOrNull()?.takeIf { it in 1024..65535 }
    val http = httpText.toIntOrNull()?.takeIf { it in 1024..65535 }
    RvcDialog(
        "Порты прокси",
        onDismiss = onDismiss,
        text = if (socks != null && socks == http) "Для SOCKS5 и HTTP нужны разные порты." else "Укажите два порта от 1024 до 65535.",
        confirm = DialogAction("Сохранить", enabled = socks != null && http != null && socks != http) {
            if (socks != null && http != null && socks != http) onSave(socks, http)
            onDismiss()
        },
        dismiss = DialogAction("Отмена", onClick = onDismiss),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("SOCKS5", style = RvcType.caption, color = Rvc.colors.textSecondary)
            RvcTextField(socksText, { socksText = it.filter(Char::isDigit).take(5) },
                placeholder = ProxyListen.DEFAULT_SOCKS_PORT.toString(), keyboardType = KeyboardType.Number)
            Text("HTTP", style = RvcType.caption, color = Rvc.colors.textSecondary)
            RvcTextField(httpText, { httpText = it.filter(Char::isDigit).take(5) },
                placeholder = ProxyListen.DEFAULT_HTTP_PORT.toString(), keyboardType = KeyboardType.Number)
        }
    }
}
