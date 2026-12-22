package app.rvc.ui

import app.rvc.ui.formatUpdatedAtDisplay
import app.rvc.ui.screens.ProxyPortsDialog
import app.rvc.data.ConnectionMode
import app.rvc.data.CoreEngine
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rvc.core.HomeLayout
import app.rvc.core.ReleaseNoteStyle
import app.rvc.core.UserMessage
import app.rvc.core.releaseNoteSpans
import app.rvc.core.releaseNotes
import app.rvc.core.model.cleanName
import app.rvc.core.model.flag
import app.rvc.core.model.isAuto
import app.rvc.ui.components.*
import app.rvc.ui.screens.HomeLayoutDialog
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcMotion
import app.rvc.ui.theme.RvcType
import app.rvc.vpn.VpnBus
import app.rvc.vpn.VpnState

fun isTelevision(context: Context): Boolean =
    context.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        (app.rvc.BuildConfig.DEBUG && context is android.app.Activity && context.intent.getBooleanExtra("rvc.debug.tv", false))

/** RVC surfaces with remote-first navigation and distinct focus/selection. */
@Composable
fun TvRoot(vm: MainViewModel) {
    val state by VpnBus.state.collectAsStateWithLifecycle()
    val subscriptions by vm.store.subscriptions.collectAsStateWithLifecycle()
    val nodes by vm.store.nodes.collectAsStateWithLifecycle()
    val selected by vm.store.selected.collectAsStateWithLifecycle()
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val pings by vm.store.pings.collectAsStateWithLifecycle()
    val update by app.rvc.App.updates.available.collectAsStateWithLifecycle()
    val download by app.rvc.App.updates.downloadStatus.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
    val firstFocus = remember { FocusRequester() }
    val compact = LocalConfiguration.current.screenWidthDp < 850
    val firstActionIsPairing = remember { subscriptions.isEmpty() }
    var layout by remember { mutableStateOf(false) }
    var proxyPorts by remember { mutableStateOf(false) }
    val proxy = settings.connectionMode == ConnectionMode.PROXY
    if (proxyPorts) ProxyPortsDialog(settings.proxyPort, settings.proxyHttpPort, onDismiss = { proxyPorts = false }) { socks, http ->
        vm.updateSettings(true) { it.copy(proxyPort = socks, proxyHttpPort = http) }
    }
    var appearance by remember { mutableStateOf(false) }
    val contentScroll = remember(appearance) { androidx.compose.foundation.lazy.LazyListState() }
    var pairing by remember { mutableStateOf(false) }
    var removeSubscription by remember { mutableStateOf<String?>(null) }
    val c = Rvc.colors
    val panelSizeMotion = if (reducedMotion()) Modifier else Modifier.animateContentSize(RvcMotion.medium(), alignment = Alignment.TopCenter)
    BackHandler(enabled = appearance) { appearance = false }
    if (layout) HomeLayoutDialog(vm) { layout = false }
    if (pairing) app.rvc.ui.screens.TvReceiveDialog(vm) { pairing = false }
    removeSubscription?.let { id ->
        RvcDialog("Удалить подписку?", onDismiss = { removeSubscription = null },
            text = subscriptions.firstOrNull { it.id == id }?.title,
            confirm = DialogAction("Удалить", danger = true) { vm.removeSubscription(id); removeSubscription = null },
            dismiss = DialogAction("Отмена") { removeSubscription = null })
    }
    Row(Modifier.fillMaxSize().padding(horizontal = if (compact) 24.dp else 40.dp, vertical = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 28.dp)) {
        Column(Modifier.width(if (compact) 176.dp else 208.dp).fillMaxHeight()
            .verticalScroll(rememberScrollState()).focusGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.padding(bottom = 22.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Wordmark(Modifier.width(70.dp).height(32.dp))
                Text("ANDROID TV", style = RvcType.micro, color = c.textSecondary)
            }
            TvAction("Главная", Icons.Rounded.Home, Modifier.fillMaxWidth().then(if (!firstActionIsPairing) Modifier.focusRequester(firstFocus) else Modifier), selected = !appearance) { appearance = false }
            TvAction("Настройки", Icons.Rounded.Settings, Modifier.fillMaxWidth(), selected = appearance) { appearance = true }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = c.separator)
            Spacer(Modifier.height(8.dp))
            TvAction("С телефона или ПК", Icons.Rounded.QrCodeScanner,
                Modifier.fillMaxWidth().then(if (firstActionIsPairing) Modifier.focusRequester(firstFocus) else Modifier),
                primary = subscriptions.isEmpty()) { pairing = true }
            TvAction("Добавить подписку", Icons.Rounded.Add, Modifier.fillMaxWidth()) { vm.showAdd = true }
            TvAction("Порядок блоков", Icons.Rounded.DashboardCustomize, Modifier.fillMaxWidth()) { layout = true }
            Spacer(Modifier.height(12.dp))
            Text("Стрелки — перемещение\nOK — выбор", style = RvcType.body, color = c.textSecondary)
            LaunchedEffect(Unit) {
                inputMode.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)
                firstFocus.requestFocus()
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), state = contentScroll, verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
            item("heading") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (appearance) "Настройки" else "Ваше подключение", style = RvcType.display, color = c.text)
                    Text(if (appearance) "Оформление и подключение RVC на телевизоре" else if (proxy) "Выберите локацию и запустите прокси" else "Выберите локацию и подключитесь к VPN", style = RvcType.body, color = c.textSecondary)
                }
            }
            if (settings.newYearTheme && !appearance) item(NEW_YEAR_GARLAND_KEY) {
                NewYearGarland(contentScroll, television = true)
            }
            update?.let { release -> item("update") {
                val notes = remember(release.notes) { releaseNotes(release.notes) }
                GlassPanel(Modifier.fillMaxWidth(), padding = 20.dp) {
                    Text("Доступна версия ${release.versionName}", style = RvcType.headline, color = c.text)
                    if (download.isNotBlank()) Text(download, style = RvcType.body, color = c.textSecondary)
                    if (notes.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            notes.forEach { note ->
                                val formatted = remember(note.text, c.text, c.accent, c.dark) {
                                    buildAnnotatedString {
                                        releaseNoteSpans(note.text).forEach { span ->
                                            val style = when (span.style) {
                                                ReleaseNoteStyle.STRONG -> SpanStyle(fontWeight = FontWeight.SemiBold, color = c.text)
                                                ReleaseNoteStyle.EMPHASIS -> SpanStyle(fontStyle = FontStyle.Italic)
                                                ReleaseNoteStyle.CODE -> SpanStyle(
                                                    fontFamily = FontFamily.Monospace,
                                                    color = c.text,
                                                    background = c.accent.copy(alpha = if (c.dark) 0.18f else 0.12f),
                                                )
                                                ReleaseNoteStyle.PLAIN -> SpanStyle()
                                            }
                                            withStyle(style) { append(span.text) }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    note.marker?.let { Text(it, style = RvcType.body, color = c.accent) }
                                    Text(formatted, Modifier.weight(1f), style = if (note.heading) RvcType.bodyMedium else RvcType.body,
                                        color = if (note.heading) c.text else c.textSecondary)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    TvAction(vm.updateBusy ?: "Скачать и установить", Icons.Rounded.SystemUpdate, enabled = vm.updateBusy == null, primary = true) { vm.installUpdate(context) }
                }
            } }
            if (appearance) {
                item("appearance") {
                    GlassPanel(Modifier.fillMaxWidth(), padding = 20.dp) {
                        Text("Оформление", style = RvcType.title, color = c.text)
                        Spacer(Modifier.height(16.dp))
                        TvAction(
                            if (settings.newYearTheme) "Новогодняя тема · Вкл." else "Новогодняя тема · Выкл.",
                            Icons.Rounded.AutoAwesome,
                            Modifier.fillMaxWidth(),
                            selected = settings.newYearTheme,
                        ) { vm.updateSettings { it.copy(newYearTheme = !it.newYearTheme) } }
                        Spacer(Modifier.height(20.dp))
                        HorizontalDivider(color = c.separator)
                        Spacer(Modifier.height(20.dp))
                        Text("Тема", style = RvcType.body, color = c.textSecondary)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            app.rvc.data.ThemeMode.entries.forEach { mode ->
                                TvAction(when (mode) {
                                    app.rvc.data.ThemeMode.SYSTEM -> "Авто"
                                    app.rvc.data.ThemeMode.DARK -> "Тёмная"
                                    app.rvc.data.ThemeMode.LIGHT -> "Светлая"
                                }, Icons.Rounded.Contrast, Modifier.weight(1f), selected = settings.themeMode == mode) { vm.updateSettings { it.copy(themeMode = mode) } }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        HorizontalDivider(color = c.separator)
                        Spacer(Modifier.height(20.dp))
                        Text("Акцентный цвет", style = RvcType.body, color = c.textSecondary)
                        Spacer(Modifier.height(8.dp))
                        val columns = if (compact) 2 else 3
                        app.rvc.core.AccentPalette.names.chunked(columns).forEachIndexed { row, names ->
                            Row(Modifier.focusGroup().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                names.forEachIndexed { column, name ->
                                    val index = row * columns + column
                                    TvAction(name, Icons.Rounded.Palette, Modifier.weight(1f), selected = settings.accentColor == index) { vm.updateSettings { it.copy(accentColor = index) } }
                                }
                            }
                        }
                    }
                }
                item("background") {
                    GlassPanel(Modifier.fillMaxWidth(), padding = 20.dp) {
                        Text("Цвет фона", style = RvcType.title, color = c.text)
                        Spacer(Modifier.height(12.dp))
                        app.rvc.data.BackgroundStyle.entries.chunked(2).forEach { styles ->
                            Row(Modifier.fillMaxWidth().focusGroup().padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                styles.forEach { style ->
                                    TvAction(style.title, Icons.Rounded.Wallpaper, Modifier.weight(1f),
                                        selected = settings.backgroundStyle == style) {
                                        vm.updateSettings { it.copy(backgroundStyle = style) }
                                    }
                                }
                                if (styles.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                item("connection-mode") {
                    GlassPanel(Modifier.fillMaxWidth(), padding = 20.dp) {
                        Text("Режим работы", style = RvcType.title, color = c.text)
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth().focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ConnectionMode.entries.forEach { mode ->
                                TvAction(mode.title, Icons.Rounded.SwapHoriz, Modifier.weight(1f), selected = settings.connectionMode == mode) {
                                    vm.updateSettings(true) { it.copy(connectionMode = mode) }
                                }
                            }
                        }
                        if (proxy) {
                            Spacer(Modifier.height(10.dp))
                            TvAction("SOCKS5 · ${settings.proxyPort}    HTTP · ${settings.proxyHttpPort}", Icons.Rounded.Dns,
                                Modifier.fillMaxWidth()) { proxyPorts = true }
                        }
                        Spacer(Modifier.height(16.dp))
                        HorizontalDivider(color = c.separator)
                        Spacer(Modifier.height(16.dp))
                        Text("Ядро VPN", style = RvcType.body, color = c.textSecondary)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth().focusGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CoreEngine.entries.forEach { engine ->
                                TvAction(engine.title, Icons.Rounded.Memory, Modifier.weight(1f), selected = settings.coreEngine == engine) {
                                    vm.updateSettings(true) { it.copy(coreEngine = engine) }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(settings.coreEngine.hint, style = RvcType.caption, color = c.textSecondary)
                    }
                }
                item("behavior") {
                    GlassPanel(Modifier.fillMaxWidth(), padding = 20.dp) {
                        Text("Подключение и обновления", style = RvcType.title, color = c.text)
                        Spacer(Modifier.height(14.dp))
                        TvAction("Автоподключение: " + if (settings.autoConnect) "включено" else "выключено", Icons.Rounded.PowerSettingsNew, Modifier.fillMaxWidth(), selected = settings.autoConnect) { vm.updateSettings { it.copy(autoConnect = !it.autoConnect) } }
                        Spacer(Modifier.height(10.dp))
                        TvAction(
                            "Команды VPN без подтверждения · " + if (settings.vpnLinksWithoutConfirmation) "Вкл." else "Выкл.",
                            Icons.Rounded.Link, Modifier.fillMaxWidth(), selected = settings.vpnLinksWithoutConfirmation,
                        ) { vm.updateSettings { it.copy(vpnLinksWithoutConfirmation = !it.vpnLinksWithoutConfirmation) } }
                        Text("Другие приложения смогут включать и отключать VPN ссылками rvc://",
                            style = RvcType.caption, color = c.textSecondary, modifier = Modifier.padding(vertical = 8.dp))
                        TvAction("Обновлять подписки при открытии: " + if (settings.updateOnOpen) "да" else "нет", Icons.Rounded.Refresh, Modifier.fillMaxWidth(), selected = settings.updateOnOpen) { vm.updateSettings { it.copy(updateOnOpen = !it.updateOnOpen) } }
                        Spacer(Modifier.height(10.dp))
                        TvAction("Проверить обновление RVC", Icons.Rounded.SystemUpdate, Modifier.fillMaxWidth(), enabled = vm.updateBusy == null) { vm.checkUpdates(manual = true) }
                    }
                }
            } else HomeLayout.normalize(settings.homeBlocks).forEach { block -> when (block) {
                "power" -> item("power") {
                    val connected = state is VpnState.Connected
                    val connecting = state is VpnState.Connecting
                    val powerAction: @Composable (Modifier) -> Unit = { buttonModifier ->
                        TvAction(if (connected || connecting) "Отключить" else "Подключить", Icons.Rounded.PowerSettingsNew,
                            buttonModifier, primary = true, enabled = selected != null || connected || connecting) { vm.toggle() }
                    }
                    GlassPanel(Modifier.fillMaxWidth().then(panelSizeMotion), padding = if (compact) 16.dp else 22.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            Box(Modifier.size(if (compact) 48.dp else 64.dp).background((if (connected) c.connected else c.accent).copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.PowerSettingsNew, null, Modifier.size(32.dp), tint = if (connected) c.connected else c.accent)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(when (state) {
                                    is VpnState.Connected -> "Подключено"
                                    is VpnState.Connecting -> "Подключение…"
                                    is VpnState.Failed -> "Не удалось подключиться"
                                    else -> "Не подключено"
                                }, style = RvcType.title, color = if (connected) c.connected else c.text)
                                Text((state as? VpnState.Failed)?.let { UserMessage.readable(it.message) } ?: selected?.name ?: "Добавьте подписку и выберите локацию",
                                    style = RvcType.body, color = c.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                if (connected && proxy) {
                                    val address = remember(settings.proxyLan) { app.rvc.vpn.RvcVpnService.proxyAddresses().last() }
                                    Text("SOCKS5 · $address:${settings.proxyPort}\nHTTP · $address:${settings.proxyHttpPort}",
                                        style = RvcType.body, color = c.textSecondary)
                                }
                            }
                            if (!compact) powerAction(Modifier.widthIn(min = 160.dp, max = 190.dp))
                        }
                        if (compact) {
                            Spacer(Modifier.height(12.dp))
                            powerAction(Modifier.fillMaxWidth())
                        }
                    }
                }
                "provider" -> {
                    if (subscriptions.isEmpty()) item("empty-provider") {
                        GlassPanel(Modifier.fillMaxWidth(), padding = 22.dp) {
                            Text("Добавьте первую подписку", style = RvcType.title, color = c.text)
                            Spacer(Modifier.height(6.dp))
                            Text("Удобнее с телефона или ПК: откройте QR-код на TV и отправьте подписку из RVC.", style = RvcType.body, color = c.textSecondary)
                            Spacer(Modifier.height(16.dp))
                            TvAction("Принять с телефона или ПК", Icons.Rounded.QrCodeScanner, primary = true) { pairing = true }
                        }
                    }
                    items(subscriptions, key = { "subscription-${it.id}" }) { sub ->
                        val actions: @Composable RowScope.() -> Unit = {
                            val button = if (compact) Modifier.weight(1f) else Modifier
                            TvAction(if (vm.updating) "Обновление…" else "Обновить", Icons.Rounded.Refresh, button, enabled = !vm.updating) { vm.update(sub.id) }
                            TvAction("Удалить", Icons.Rounded.DeleteOutline, button) { removeSubscription = sub.id }
                        }
                        GlassPanel(Modifier.fillMaxWidth(), padding = 20.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                ProviderLogo(sub.meta.logoUrl, sub.title, size = 44.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(sub.title, style = RvcType.title, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("Подписка · локаций: ${sub.nodeCount}", style = RvcType.body, color = c.textSecondary)
                                    Text(
                                        if (sub.updatedAt > 0) "Обновлено: ${formatUpdatedAtDisplay(sub.updatedAt)}" else "Не обновлялась",
                                        style = RvcType.caption,
                                        color = c.textTertiary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!compact) actions()
                            }
                            if (compact) {
                                Spacer(Modifier.height(12.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = actions)
                            }
                            sub.error?.let { Spacer(Modifier.height(10.dp)); Text(UserMessage.readable(it), style = RvcType.body, color = c.danger) }
                        }
                    }
                }
                "locations" -> {
                    item("locations-title") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("Локации", style = RvcType.title, color = c.text)
                                Text("OK — выбрать сервер", style = RvcType.caption, color = c.textSecondary)
                            }
                            TvAction(if (vm.pinging) "Проверка…" else "Проверить пинг", Icons.Rounded.Speed, enabled = !vm.pinging && nodes.values.any { it.isNotEmpty() }) { vm.pingAll() }
                        }
                    }
                    val columns = if (compact) 1 else 2
                    nodes.forEach { (source, values) ->
                        items((values.size + columns - 1) / columns,
                            key = { row -> "nodes-$source-$row-${values[row * columns].id}" },
                            contentType = { "tv-locations" }) { row ->
                            val first = row * columns
                            val end = minOf(first + columns, values.size)
                            Row(Modifier.fillMaxWidth().focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                for (index in first until end) {
                                    val node = values[index]
                                    val current = node.id == selected?.id && node.sourceId == selected?.sourceId
                                    TvControl(Modifier.weight(1f), selected = current, onClick = { vm.select(node) }) {
                                        FlagBubble(node.flag, node.cleanName, size = 38.dp, auto = node.isAuto)
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(node.cleanName, style = RvcType.headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (node.subtitle.isNotBlank()) {
                                                Text(node.subtitle, style = RvcType.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            val ping = pings[node.id]
                                            Text(ping?.ms?.takeIf { it > 0 }?.let { "$it мс" } ?: "Пинг не измерен", style = RvcType.caption,
                                                color = if (ping?.alive == true && !ping.isStale) c.connected else c.textSecondary)
                                        }
                                        if (current) Icon(Icons.Rounded.CheckCircle, "Выбрано", Modifier.size(24.dp), tint = c.accent)
                                    }
                                }
                                if (!compact && end - first == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            } }
        }
    }
}

@Composable
private fun TvAction(text: String, icon: ImageVector, modifier: Modifier = Modifier, primary: Boolean = false,
                     selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    TvControl(modifier, primary, selected, enabled, onClick) {
        Icon(icon, null, Modifier.size(22.dp))
        Text(text, Modifier.weight(1f), style = RvcType.headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Fixed insets, bounded width and wrapping keep labels inside the focus outline. */
@Composable
private fun TvControl(modifier: Modifier = Modifier, primary: Boolean = false, selected: Boolean = false,
                      enabled: Boolean = true, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val c = Rvc.colors
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val fill by animateColorAsState(
        when {
            primary -> c.accent
            focused -> c.accent.copy(alpha = 0.26f)
            selected -> c.accent.copy(alpha = 0.15f)
            else -> c.fill
        },
        if (reducedMotion()) snap() else RvcMotion.fast(),
        label = "TV focus fill",
    )
    Button(onClick, modifier.width(IntrinsicSize.Max).heightIn(min = 54.dp).onFocusChanged { focused = it.isFocused }
        .tvFocusRing(focused && enabled, shape).semantics { this.selected = selected },
        enabled = enabled, shape = shape,
        border = if (focused) null else BorderStroke(1.dp, if (selected) c.accent.copy(alpha = 0.6f) else c.separator),
        colors = ButtonDefaults.buttonColors(
            containerColor = fill,
            contentColor = if (primary) c.onAccent else c.text,
            disabledContainerColor = c.fill, disabledContentColor = c.textTertiary),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content) }
}
