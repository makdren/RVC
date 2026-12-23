package app.rvc.ui.screens

import app.rvc.ui.formatUpdatedAtDisplay
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.platform.LocalDensity
import app.rvc.ui.components.SelectionMark
import app.rvc.vpn.Traffic
import androidx.compose.runtime.State
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected as selectedSemantics
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.foundation.layout.widthIn
import app.rvc.data.PingResult
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.rvc.core.model.ProxyNode
import app.rvc.core.model.cleanName
import app.rvc.core.model.flag
import app.rvc.core.model.isAuto
import app.rvc.core.provider.Banner
import app.rvc.data.Subscription
import app.rvc.engine.WhitelistDetector
import app.rvc.engine.WhitelistState
import app.rvc.ui.MainViewModel
import app.rvc.ui.Screen
import app.rvc.ui.components.EmptyState
import app.rvc.ui.components.FlagBubble
import app.rvc.ui.components.GlassIconButton
import app.rvc.ui.components.GlassPanel
import app.rvc.ui.components.Pill
import app.rvc.ui.components.PingBadge
import app.rvc.ui.components.PowerButton
import app.rvc.ui.components.PowerState
import app.rvc.ui.components.PrimaryButton
import app.rvc.ui.components.ProviderBanner
import app.rvc.ui.components.ProviderLogo
import app.rvc.ui.components.HEADER_HEIGHT
import app.rvc.ui.components.NEW_YEAR_GARLAND_KEY
import app.rvc.ui.components.NewYearGarland
import app.rvc.ui.components.HeaderBackdrop
import app.rvc.ui.components.Wordmark
import app.rvc.ui.components.pressable
import app.rvc.ui.components.reducedMotion
import app.rvc.ui.formatAgo
import app.rvc.ui.formatBytes
import app.rvc.ui.formatDuration
import app.rvc.ui.formatExpire
import app.rvc.ui.formatSpeed
import app.rvc.core.isVisiblyBlank
import app.rvc.core.releaseNotes
import app.rvc.core.releaseNoteSpans
import app.rvc.core.ReleaseNoteStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import app.rvc.ui.glass.GlassStyles
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcMotion
import app.rvc.ui.theme.RvcType
import app.rvc.vpn.VpnBus
import app.rvc.vpn.VpnState
import kotlinx.coroutines.delay
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: MainViewModel) {
    var deleteNode by remember { mutableStateOf<ProxyNode?>(null) }
    deleteNode?.let { node ->
        app.rvc.ui.components.RvcDialog(
            "Удалить сервер?",
            onDismiss = { deleteNode = null },
            text = node.name,
            confirm = app.rvc.ui.components.DialogAction("Удалить", danger = true) {
                app.rvc.App.subscriptions.removeManual(node.id)
                deleteNode = null
            },
            dismiss = app.rvc.ui.components.DialogAction("Отмена") { deleteNode = null },
        )
    }
    val store = vm.store
    val state by VpnBus.state.collectAsStateWithLifecycle()
    val subs by store.subscriptions.collectAsStateWithLifecycle()
    val nodes by store.nodes.collectAsStateWithLifecycle()
    val selected by store.selected.collectAsStateWithLifecycle()
    val pings by store.pings.collectAsStateWithLifecycle()
    val settings by store.settings.collectAsStateWithLifecycle()
    val notices by store.notices.collectAsStateWithLifecycle()
    val updateInfo by app.rvc.App.updates.available.collectAsStateWithLifecycle()
    val downloadStatus by app.rvc.App.updates.downloadStatus.collectAsStateWithLifecycle()
    val updateContext = androidx.compose.ui.platform.LocalContext.current
    var updateDetails by rememberSaveable { mutableStateOf(false) }
    if (updateDetails) updateInfo?.let { u ->
        val notes = remember(u.notes) { releaseNotes(u.notes) }
        val size = u.assetForDevice()?.let { " · ${formatBytes(it.size)}" }.orEmpty()
        app.rvc.ui.components.RvcDialog(
            "Обновление RVC",
            onDismiss = { updateDetails = false },
            text = "${app.rvc.BuildConfig.VERSION_NAME} → ${u.versionName}$size",
            confirm = app.rvc.ui.components.DialogAction(vm.updateBusy ?: "Обновить", enabled = vm.updateBusy == null) { vm.installUpdate(updateContext) },
            dismiss = app.rvc.ui.components.DialogAction("Закрыть") { updateDetails = false },
        ) {
            val colors = Rvc.colors
            if (downloadStatus.isNotBlank()) {
                Text(downloadStatus, style = RvcType.bodyMedium, color = colors.text)
            }
            if (notes.isNotEmpty()) {
                Text("Что нового", style = RvcType.headline, color = colors.text,
                    modifier = Modifier.padding(top = if (downloadStatus.isBlank()) 0.dp else 10.dp))
                Column(
                    Modifier.padding(top = 8.dp).heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    notes.forEach { note ->
                        val formatted = remember(note.text, colors.text, colors.accent, colors.dark) {
                            buildAnnotatedString {
                                releaseNoteSpans(note.text).forEach { span ->
                                    val style = when (span.style) {
                                        ReleaseNoteStyle.STRONG -> SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.text)
                                        ReleaseNoteStyle.EMPHASIS -> SpanStyle(fontStyle = FontStyle.Italic)
                                        ReleaseNoteStyle.CODE -> SpanStyle(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = RvcType.body.fontSize * 0.90f,
                                            color = colors.text,
                                            background = colors.accent.copy(alpha = if (colors.dark) 0.18f else 0.12f),
                                        )
                                        ReleaseNoteStyle.PLAIN -> SpanStyle()
                                    }
                                    withStyle(style) { append(span.text) }
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            note.marker?.let { Text(it, style = RvcType.body, color = colors.accent) }
                            Text(formatted, Modifier.weight(1f), style = if (note.heading) RvcType.bodyMedium else RvcType.body,
                                color = if (note.heading) colors.text else colors.textSecondary)
                        }
                    }
                }
            }
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = LocalClipboardManager.current
    val c = Rvc.colors
    val still = reducedMotion()

    val current = (state as? VpnState.Connected)?.node ?: (state as? VpnState.Connecting)?.node ?: selected
    val sub = subs.firstOrNull { it.id == current?.sourceId } ?: subs.firstOrNull()
    // Список групп пересчитывается только при смене серверов, подписок или сортировки (а не на каждом тике пинга/настроек).
    val pingSorted = remember(subs, settings.sortOrder) {
        settings.sortOrder == app.rvc.data.SortOrder.PING || subs.any { it.meta.sortOrder.equals("ping", true) }
    }
    val groups = remember(nodes, subs, settings.sortOrder, if (pingSorted) pings else null) { vm.groups(nodes, subs, settings, pings) }
    val open: (String) -> Unit = { if (!app.rvc.ui.Links.open(context, it)) vm.toast("Ссылка не поддерживается") }
    val listState = rememberLazyListState()
    LaunchedEffect(updateInfo?.versionCode) {
        // При добавлении первого элемента LazyColumn сохраняет прежний видимый ключ.
        // В начале списка показываем новую плашку, не меняя позицию чтения локаций.
        if (updateInfo != null && !listState.isScrollInProgress &&
            listState.firstVisibleItemIndex <= 1 && listState.firstVisibleItemScrollOffset == 0) {
            listState.requestScrollToItem(0)
        }
    }
    val scope = rememberCoroutineScope()
    // Где в списке лежит каждая группа локаций: заполняется при построении списка, нужно для прокрутки к выбранной.
    val groupIndex = remember { HashMap<String, Int>() }
    // Несколько подписок листаются свайпом по карточке провайдера; список локаций — той, что на экране.
    val pager = rememberPagerState(initialPage = subs.indexOfFirst { it.id == current?.sourceId }.coerceAtLeast(0)) { subs.size }
    val pageSub by remember(subs, pager) { derivedStateOf { subs.getOrNull(pager.currentPage) } }
    val visibleGroups = remember(groups, pageSub?.id, subs.size) {
        if (subs.size > 1) groups.filter { it.id == pageSub?.id || it.id == ProxyNode.MANUAL_SOURCE } else groups
    }
    // Подключились к серверу другой подписки — карточка перелистывается к ней.
    val selectedSubscriptionPage = remember(subs, current?.sourceId) { subs.indexOfFirst { it.id == current?.sourceId } }
    LaunchedEffect(current?.sourceId, selectedSubscriptionPage) {
        if (selectedSubscriptionPage >= 0 && selectedSubscriptionPage != pager.settledPage) {
            if (still) pager.scrollToPage(selectedSubscriptionPage)
            else pager.animateScrollToPage(selectedSubscriptionPage, animationSpec = RvcMotion.medium())
        }
    }
    val scrollToCurrent: () -> Unit = {
        val node = current
        scope.launch {
            val page = subs.indexOfFirst { it.id == node?.sourceId }
            if (page >= 0 && page != pager.settledPage) {
                if (still) pager.scrollToPage(page) else pager.animateScrollToPage(page, animationSpec = RvcMotion.medium())
                withFrameNanos { } // обновляется индекс локаций новой подписки
            }
            val group = groups.firstOrNull { g -> g.nodes.any { it.id == node?.id && it.sourceId == node.sourceId } }
            val index = group?.let { groupIndex[it.id] }
            if (node != null && group != null && index != null) {
                val row = group.nodes.indexOfFirst { it.id == node.id }
                if (row >= 0) {
                    val target = index + row
                    if (still) listState.scrollToItem(target) else smoothScrollToItem(listState, target)
                }
            }
        }
    }
    ConnectionHaptics(state)

    // Потянуть вниз — обновить подписки.
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val refresh = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = vm.updating,
        // Один жест обновляет всё: подписки и пинг.
        onRefresh = { vm.updateAll(ping = true) },
        modifier = Modifier.fillMaxSize(),
        state = refresh,
        // Индикатор появляется под неподвижной шапкой, а не за ней.
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = refresh,
                isRefreshing = vm.updating,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = top + HEADER_HEIGHT),
            )
        },
    ) {
        LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + HEADER_HEIGHT + 12.dp),
    ) {
        var count = 0
        fun entry(key: String, content: @Composable () -> Unit) {
            item(key) { Box(Modifier.fillMaxWidth().padding(bottom = 12.dp)) { content() } }
            count++
        }
        if (settings.newYearTheme) entry(NEW_YEAR_GARLAND_KEY) {
            NewYearGarland(listState)
        }
        updateInfo?.let { u ->
            entry("update") {
                GlassPanel(
                    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = { updateDetails = true }),
                    style = GlassStyles.Toast, padding = 14.dp,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.SystemUpdate, null, tint = c.accent, modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Доступно обновление RVC ${u.versionName}", style = RvcType.headline, color = c.text)
                            Text(downloadStatus.ifBlank { "Подробнее" }, style = RvcType.caption, color = c.textSecondary,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textSecondary)
                    }
                }
            }
        }

        for (block in app.rvc.core.HomeLayout.normalize(settings.homeBlocks)) {
        if (block == "power") entry("power") { PowerHero(vm, state, settings, current, current?.let { pings[it.id] }, hideCheck = sub?.meta?.hideCheck == true, onLocation = scrollToCurrent) }

        if (block == "provider" && subs.isNotEmpty()) {
            entry("provider") {
                val openSubs = { vm.navigate(Screen.Subscriptions) }
                if (subs.size == 1) {
                    ProviderBlock(subs[0], vm, open, openSubs)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        HorizontalPager(
                            pager, pageSpacing = 12.dp, verticalAlignment = Alignment.Top, key = { subs[it].id },
                            modifier = if (still) Modifier else Modifier.animateContentSize(RvcMotion.fast()),
                        ) { page ->
                            val pageMotion = if (still) Modifier else Modifier.graphicsLayer {
                                val distance = abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                                alpha = 1f - 0.18f * distance
                                scaleX = 1f - 0.04f * distance
                                scaleY = scaleX
                            }
                            Box(pageMotion) { ProviderBlock(subs[page], vm, open, openSubs) }
                        }
                        PagerDots(subs.size, pager.currentPage, Modifier.padding(top = 10.dp))
                    }
                }
            }
        }

        if (block == "provider" && subs.isEmpty() && nodes.values.all { it.isEmpty() }) {
            entry("empty") {
                EmptyState(
                    title = "Добавьте подписку",
                    text = "Вставьте ссылку на подписку или сервер — например, из личного кабинета провайдера.",
                ) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryButton("Из буфера", Modifier.weight(1f).fillMaxHeight()) {
                            clipboard.getText()?.text?.let(vm::importText) ?: vm.toast("Буфер обмена пуст")
                        }
                        PrimaryButton("Ввести ссылку", Modifier.weight(1f).fillMaxHeight()) { vm.showAdd = true }
                    }
                }
            }
        }

        // Все локации всех подписок прямо на главном экране, как в INCY; выбранная отмечена галочкой.
        if (block == "locations" && visibleGroups.any { it.nodes.isNotEmpty() }) {
            entry("loc-header") {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Локации", style = RvcType.title, color = c.text, modifier = Modifier.weight(1f))
                    Pill("", Icons.Rounded.Search, description = "Поиск локации", onClick = { vm.navigate(Screen.Locations) })
                    Spacer(Modifier.width(8.dp))
                    Pill(
                        if (vm.pinging) "Пинг…" else "Пинг", Icons.Rounded.Speed, accent = true, busy = vm.pinging,
                        onClick = if (vm.pinging) null else { { vm.pingAll(visibleGroups.flatMap { it.nodes }) } },
                    )
                }
            }
            visibleGroups.filter { it.nodes.isNotEmpty() }.forEach { group ->
                if (visibleGroups.size > 1) {
                    val headerKey = if (group.id == ProxyNode.MANUAL_SOURCE) "group-manual" else "group-active"
                    entry(headerKey) {
                        AnimatedContent(
                            targetState = group.title,
                            transitionSpec = {
                                if (still) EnterTransition.None togetherWith ExitTransition.None
                                else fadeIn(RvcMotion.fast()) togetherWith fadeOut(snap())
                            },
                            label = "group title",
                        ) { title ->
                            Text(
                                title,
                                style = RvcType.micro,
                                color = c.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 4.dp),
                            )
                        }
                    }
                }
                groupIndex[group.id] = count
                locationRows(
                    group, pings, current, vm.pingingLocation, onDelete = { deleteNode = it },
                    onPing = vm::pingLocation,
                    pageOffset = { if (subs.size > 1 && group.id == pageSub?.id) pager.currentPageOffsetFraction else 0f },
                    onSelect = vm::select,
                )
                count += group.nodes.size
            }
        }
        }
        entry("bottom") { Spacer(Modifier.height(24.dp).windowInsetsBottomHeight(WindowInsets.navigationBars)) }
    }
        // Шапка неподвижна: логотип, БС и кнопки всегда под рукой, контент уходит под неё.
        HeaderBackdrop(
            top + HEADER_HEIGHT,
            fade = 12.dp,
            scrollOffset = { if (listState.firstVisibleItemIndex > 0) Int.MAX_VALUE else listState.firstVisibleItemScrollOffset },
        )
        val compactHeader = LocalConfiguration.current.screenWidthDp < 360
        val gap = if (compactHeader) 6.dp else 10.dp
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(HEADER_HEIGHT).padding(horizontal = if (compactHeader) 12.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Wordmark()
                Spacer(Modifier.width(gap))
                WhitelistBadge(vm, Modifier.weight(1f, fill = false))
            }
            Spacer(Modifier.width(gap))
            Box {
                GlassIconButton(Icons.Rounded.Notifications, "Сообщения") { vm.navigate(Screen.Messages) }
                if (notices.any { !it.read }) {
                    Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(8.dp).clip(CircleShape).background(c.danger))
                }
            }
            Spacer(Modifier.width(gap))
            GlassIconButton(Icons.Rounded.Add, "Добавить") { vm.showAdd = true }
            Spacer(Modifier.width(gap))
            GlassIconButton(Icons.Rounded.Settings, "Настройки") { vm.navigate(Screen.Settings) }
        }
    }
}


/**
 * Статус проверки БС. Нажатие показывает пояснение и повторяет проверку.
 */
@Composable
private fun WhitelistBadge(vm: MainViewModel, modifier: Modifier = Modifier) {
    val c = Rvc.colors
    val state by WhitelistDetector.state.collectAsStateWithLifecycle()
    // Проверяем при смене сети и периодически, пока главный экран открыт.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                delay(WhitelistDetector.REFRESH_INTERVAL_MS)
                vm.checkWhitelist(force = true)
            }
        }
    }
    val (text, color) = when (state) {
        WhitelistState.WHITELIST -> "БС" to c.warning
        WhitelistState.OPEN -> "без БС" to c.connected
        WhitelistState.OFFLINE -> "нет сети" to c.textTertiary
        WhitelistState.UNAVAILABLE -> "БС ?" to c.textSecondary
        WhitelistState.CHECKING, WhitelistState.UNKNOWN -> "БС…" to c.textTertiary
    }
    val tint by androidx.compose.animation.animateColorAsState(color, RvcMotion.medium(), label = "bs")
    Row(
        modifier
            .clip(CircleShape)
            .semantics { contentDescription = if (state == WhitelistState.WHITELIST) "Белые списки" else text }
            .background(tint.copy(alpha = 0.16f))
            .pressable(scale = 0.94f, onClick = {
                vm.toast(
                    when (state) {
                        WhitelistState.WHITELIST -> "БС. Российский сайт загрузился быстро. Зарубежные ответили медленно или зависли."
                        WhitelistState.OPEN -> "Зарубежные проверочные файлы быстро загрузились напрямую."
                        WhitelistState.OFFLINE -> "Нет доступной сети."
                        WhitelistState.UNAVAILABLE -> "Не удалось определить статус БС. Повторяю проверку…"
                        else -> "Сравниваю скорость загрузки российских и зарубежных сайтов…"
                    },
                )
                vm.checkWhitelist(force = true)
            })
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(tint))
        Spacer(Modifier.width(5.dp))
        Text(text, style = RvcType.micro, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Всё о подписке на главном экране: карточка провайдера, баннер и ошибка обновления. */
@Composable
private fun ProviderBlock(sub: Subscription, vm: MainViewModel, open: (String) -> Unit, onClick: () -> Unit) {
    val c = Rvc.colors
    // Баннер из одной кнопки («Перейти в ЛК») живёт внутри карточки провайдера, а не отдельным блоком.
    val banner = bannerFor(sub)
    val buttonOnly = banner != null && banner.text.isVisiblyBlank() && banner.buttonUrl != null
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ProviderCard(
            sub, announce = announceFor(sub), onOpen = open, action = banner.takeIf { buttonOnly },
            updating = vm.updating, onRefresh = { vm.update(sub.id) }, onClick = onClick,
        )
        if (banner != null && !buttonOnly) ProviderBanner(banner, onOpen = open)
        sub.error?.let { error ->
            GlassPanel(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), style = GlassStyles.Toast, tint = c.warning.copy(alpha = 0.18f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WarningAmber, null, tint = c.warning, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(app.rvc.core.UserMessage.readable(error), style = RvcType.body, color = c.text, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Точки под карточкой: сколько подписок и какая на экране. */
@Composable
private fun PagerDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    val c = Rvc.colors
    val still = reducedMotion()
    Row(modifier.semantics { contentDescription = "Подписка ${current + 1} из $count" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { i ->
            val active = i == current
            val width by animateDpAsState(if (active) 18.dp else 6.dp, if (still) snap() else RvcMotion.ui(), label = "dot")
            Box(Modifier.height(6.dp).width(width).clip(CircleShape).background(if (active) c.accent else c.textTertiary.copy(alpha = 0.5f)))
        }
    }
}

/** Объявление провайдера (`announce`) живёт на главном экране, а не в уведомлениях; дубль текста баннера не показываем. */
private fun announceFor(sub: Subscription): String? {
    val text = sub.meta.announce?.trim()?.takeUnless { it.isVisiblyBlank() } ?: return null
    val banner = bannerFor(sub)?.text?.trim()
    return text.takeIf { it != banner }
}

/** Что показать в блоке баннера: баннер окончания → баннер провайдера → инфо-блок Happ. */
private fun bannerFor(sub: Subscription): Banner? {
    val meta = sub.meta
    val expire = meta.usage?.expire ?: 0
    val now = System.currentTimeMillis() / 1000
    val expiring = expire > 0 && expire - now < 3 * 86_400
    if (expiring && (meta.expiryBanner != null || meta.subExpire)) {
        return meta.expiryBanner ?: Banner(
            text = if (expire > now) "Подписка скоро закончится — продлите её, чтобы не потерять доступ." else "Подписка закончилась. Продлите её, чтобы снова подключиться.",
            buttonText = "Продлить",
            buttonUrl = meta.premiumUrl ?: meta.webPageUrl ?: meta.supportUrl,
            bgColor = "red",
        )
    }
    meta.banner?.let { return it }
    return meta.infoBanner
}

/**
 * Всё о провайдере в одной карточке: логотип, имя, трафик и срок одной строкой, кнопки связи,
 * объявление и кнопка-баннер («Перейти в ЛК»). Раньше это были три блока, которые вместе
 * отодвигали список локаций за край экрана.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderCard(
    sub: Subscription, announce: String?, onOpen: (String) -> Unit, action: Banner?,
    updating: Boolean, onRefresh: () -> Unit, onClick: () -> Unit,
) {
    val c = Rvc.colors
    val meta = sub.meta
    val actions = buildList {
        meta.premiumUrl?.let { add(Triple(Icons.Rounded.Star, "Премиум", it)) }
        meta.webPageUrl?.let { add(Triple(Icons.Rounded.Language, "Сайт", it)) }
        meta.supportUrl?.let { add(Triple(if ("t.me" in it || it.startsWith("tg:")) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.SupportAgent, "Поддержка", it)) }
        meta.supportEmail?.let { add(Triple(Icons.Rounded.MailOutline, "Email", "mailto:$it")) }
    }
    val usage = meta.usage?.takeIf { !meta.hideUsage }
    val expiring = usage != null && usage.expire > 0 && usage.expire * 1000 - System.currentTimeMillis() < 3 * 86_400_000L
    GlassPanel(Modifier.fillMaxWidth().pressable(scale = 0.985f, onClick = onClick), shape = RoundedCornerShape(24.dp), padding = 14.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val effectiveWidth = maxWidth.value / fontScale
            val moveActionsBelow = actions.size > 2 || (actions.isNotEmpty() && (fontScale > 1.15f || effectiveWidth < 290f))
            val compactDate = fontScale >= 1.35f || effectiveWidth < 240f
            val updatedLine = when {
                updating -> "Обновление…"
                sub.updatedAt > 0 -> "Обновлено: ${formatUpdatedAtDisplay(sub.updatedAt, compact = compactDate)}"
                else -> "Не обновлялась"
            }
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProviderLogo(meta.logoUrl, sub.title, size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            sub.title,
                            style = RvcType.headline,
                            color = c.text,
                            maxLines = if (fontScale > 1.25f) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val description = meta.description
                        val summary = when {
                            usage != null -> buildString {
                                append(formatBytes(usage.used))
                                append(if (usage.unlimited) " из ∞" else " из ${formatBytes(usage.total)}")
                            }
                            description != null -> description
                            else -> updatedLine
                        }
                        val summaryIsUpdated = usage == null && description == null
                        Text(
                            summary,
                            style = RvcType.caption,
                            color = if (expiring) c.warning else c.textSecondary,
                            maxLines = if (summaryIsUpdated || fontScale > 1.25f) 2 else 1,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // Срок выводим отдельной строкой: на узком экране он не конкурирует с трафиком,
                        // названием и кнопками карточки и всегда остаётся читаемым.
                        if (usage != null && usage.expire > 0) {
                            Text(
                                formatExpire(usage.expire),
                                style = RvcType.caption,
                                color = if (expiring) c.warning else c.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (usage != null && description != null) {
                            Text(
                                description,
                                style = RvcType.caption,
                                color = c.textTertiary,
                                maxLines = if (fontScale > 1.25f) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // До двух кнопок при обычном масштабе — справа от имени; иначе — отдельной строкой ниже.
                    if (!moveActionsBelow) actions.forEach { (icon, label, url) -> SmallAction(icon, label) { onOpen(url) } }
                    if (announce == null) {
                        Spacer(Modifier.width(6.dp))
                        SubscriptionRefresh(updating, onRefresh)
                    }
                }
                if (usage != null || meta.description != null) {
                    Text(
                        updatedLine,
                        style = RvcType.caption,
                        color = c.textTertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
                if (moveActionsBelow) {
                    FlowRow(
                        Modifier.padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        actions.forEach { (icon, label, url) -> SmallAction(icon, label) { onOpen(url) } }
                    }
                }
            }
        }
        if (announce != null) {
            Row(
                Modifier.padding(top = 12.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnnounceLine(announce, meta.announceUrl, onOpen, Modifier.weight(1f))
                SubscriptionRefresh(updating, onRefresh)
            }
        }
        action?.buttonUrl?.let { url ->
            Box(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.accent)
                    .pressable(onClick = { onOpen(url) })
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(action.buttonText ?: "Подробнее", style = RvcType.bodyMedium, color = c.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Объявление внутри карточки провайдера: две строки, нажатие раскрывает полностью. */
@Composable
private fun AnnounceLine(text: String, url: String?, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = Rvc.colors
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    var overflows by remember(text) { mutableStateOf(false) }
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(c.fill)
            .pressable(scale = 0.99f, onClick = { if (overflows || expanded) expanded = !expanded else url?.let(onOpen) })
            .animateContentSize(RvcMotion.ui())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Rounded.Campaign, null, tint = c.accent, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text,
                style = RvcType.body,
                color = c.text,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
            )
            if (url != null && (expanded || !overflows)) {
                Text("Подробнее", style = RvcType.caption, color = c.accent, modifier = Modifier.padding(top = 6.dp).pressable(onClick = { onOpen(url) }))
            }
        }
        if (overflows || expanded) {
            Icon(
                if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                if (expanded) "Свернуть" else "Показать полностью",
                tint = c.textTertiary,
                modifier = Modifier.padding(start = 6.dp).size(20.dp),
            )
        }
    }
}

@Composable
private fun SubscriptionRefresh(updating: Boolean, onRefresh: () -> Unit) {
    val c = Rvc.colors
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .background(c.accent.copy(alpha = 0.14f))
            .semantics { contentDescription = if (updating) "Обновление подписки" else "Обновить подписку" }
            .clickable(enabled = !updating, role = Role.Button, onClick = onRefresh),
        contentAlignment = Alignment.Center,
    ) {
        if (updating && !reducedMotion()) {
            CircularProgressIndicator(Modifier.size(22.dp), color = c.accent, strokeWidth = 2.dp)
        } else {
            Icon(Icons.Rounded.Refresh, null, tint = c.accent, modifier = Modifier.size(24.dp))
        }
    }
}

/** Скорость обновляется раз в секунду — собирается только здесь, чтобы не перекомпоновывать весь экран. */
@Composable
private fun SpeedPills(trafficState: State<Traffic>) {
    val traffic by trafficState
    Pill(formatSpeed(traffic.downBps), Icons.Rounded.ArrowDownward)
    Pill(formatSpeed(traffic.upBps), Icons.Rounded.ArrowUpward)
}

/**
 * Главное действие экрана: большая кнопка, под ней статус и сервер, к которому подключится кнопка.
 * Сервер виден сразу — не нужно искать галочку в списке; касание прокручивает список к нему.
 */
@Composable
private fun PowerHero(vm: MainViewModel, state: VpnState, settings: app.rvc.data.AppSettings, current: ProxyNode?, ping: PingResult?, hideCheck: Boolean, onLocation: () -> Unit) {
    val c = Rvc.colors
    val power = when (state) {
        is VpnState.Connected -> PowerState.ON
        is VpnState.Connecting -> PowerState.CONNECTING
        is VpnState.Failed -> PowerState.ERROR
        VpnState.Idle -> PowerState.OFF
    }
    // Один сборщик на таймер и скорость: с двумя их обновления иногда попадали в соседние кадры.
    // State передаётся целиком, чтобы читали его только StatusLine и SpeedPills, а не весь PowerHero.
    val traffic = VpnBus.traffic.collectAsStateWithLifecycle()
    val still = reducedMotion()
    val sizeMotion = if (still) Modifier else Modifier.animateContentSize(RvcMotion.medium(), alignment = Alignment.TopCenter)
    Column(Modifier.fillMaxWidth().then(sizeMotion), horizontalAlignment = Alignment.CenterHorizontally) {
        PowerButton(power, onClick = vm::toggle, diameter = 168.dp, halo = 36.dp)
        StatusLine(state, traffic, Modifier.padding(horizontal = 24.dp))
        // Режим прокси: адрес, который нужно указать в приложении или на другом устройстве.
        if (state is VpnState.Connected && settings.connectionMode == app.rvc.data.ConnectionMode.PROXY) {
            val address = remember(settings.proxyLan) { app.rvc.vpn.RvcVpnService.proxyAddresses().last() }
            Text(
                "SOCKS5 · $address:${settings.proxyPort}\nHTTP · $address:${settings.proxyHttpPort}",
                style = RvcType.caption,
                color = c.textSecondary,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        AnimatedContent(
            targetState = current to ping,
            contentKey = { (node, _) -> node?.let { it.sourceId to it.id } },
            contentAlignment = Alignment.Center,
            transitionSpec = {
                val enter = if (still) EnterTransition.None else fadeIn(RvcMotion.fast()) +
                    slideInVertically(RvcMotion.fast()) { it / 5 } +
                    scaleIn(RvcMotion.fast(), initialScale = 0.94f)
                val exit = if (still) ExitTransition.None else fadeOut(RvcMotion.statusOut()) +
                    slideOutVertically(RvcMotion.statusOut()) { -it / 5 } +
                    scaleOut(RvcMotion.statusOut(), targetScale = 0.96f)
                enter togetherWith exit using null
            },
            label = "active location",
        ) { (node, result) ->
            if (node != null) LocationChip(node, result, onLocation, Modifier.padding(top = 8.dp))
        }
        AnimatedVisibility(
            state is VpnState.Connected,
            enter = if (still) androidx.compose.animation.EnterTransition.None else fadeIn(RvcMotion.medium()),
            exit = androidx.compose.animation.ExitTransition.None,
        ) {
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SpeedPills(traffic)
                if (!hideCheck) {
                    val result = vm.checkResult
                    Pill(
                        when {
                            vm.checking -> "Проверка…"
                            result == null -> "Проверить"
                            result > 0 -> "$result мс"
                            else -> "Нет связи"
                        },
                        if (result != null && result > 0) Icons.Rounded.Check else Icons.Rounded.Speed,
                        tint = if (result != null && result <= 0) c.danger else c.text,
                        onClick = vm::check,
                    )
                }
            }
        }
        ForeignVpnHint(state)
    }
}

/** Сервер под кнопкой: флаг, имя и пинг; касание — к нему в списке. */
@Composable
private fun LocationChip(node: ProxyNode, ping: PingResult?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Rvc.colors
    Row(
        modifier
            .clip(CircleShape)
            .background(c.fill)
            .pressable(scale = 0.96f, onClick = onClick)
            .padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlagBubble(node.flag, node.cleanName, size = 24.dp, auto = node.isAuto)
        Spacer(Modifier.width(8.dp))
        Text(node.cleanName, style = RvcType.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
        if (ping != null) {
            Spacer(Modifier.width(10.dp))
            PingBadge(ping.ms, stale = ping.isStale)
        }
    }
}

/**
 * Если сейчас работает VPN другого приложения, подключение RVC его отключит (в Android активен
 * только один VPN). Подсказка снимает удивление от «пропавшего» чужого VPN.
 */
@Composable
private fun ForeignVpnHint(state: VpnState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var foreign by remember { mutableStateOf(false) }
    // Подписка на изменения сетей вместо опроса: ни одного пробуждения, пока ничего не меняется.
    DisposableEffect(state) {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        val update = { foreign = state == VpnState.Idle && app.rvc.engine.NodeTester.foreignVpnActive(context) }
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) = update()
            override fun onLost(network: android.net.Network) = update()
        }
        update()
        val request = android.net.NetworkRequest.Builder()
            .addTransportType(android.net.NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { cm.registerNetworkCallback(request, callback) }
        onDispose { runCatching { cm.unregisterNetworkCallback(callback) } }
    }
    AnimatedVisibility(foreign, enter = fadeIn(RvcMotion.medium()), exit = fadeOut(RvcMotion.fast())) {
        Text(
            "Сейчас включён VPN другого приложения — при подключении RVC он отключится",
            style = RvcType.caption,
            color = Rvc.colors.textTertiary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun SmallAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val c = Rvc.colors
    Box(
        Modifier.padding(start = 6.dp).size(36.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.14f)).pressable(scale = 0.9f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = c.accent, modifier = Modifier.size(18.dp)) }
}

/** Тактильный отклик на результат подключения: подтверждение при успехе, «отказ» при ошибке. */
@Composable
private fun ConnectionHaptics(state: VpnState) {
    val view = androidx.compose.ui.platform.LocalView.current
    var previous by remember { mutableStateOf<VpnState?>(null) }
    LaunchedEffect(state) {
        val before = previous
        previous = state
        if (before == null || before::class == state::class) return@LaunchedEffect
        val modern = android.os.Build.VERSION.SDK_INT >= 30
        when (state) {
            is VpnState.Connected -> view.performHapticFeedback(if (modern) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            is VpnState.Failed -> view.performHapticFeedback(if (modern) android.view.HapticFeedbackConstants.REJECT else android.view.HapticFeedbackConstants.LONG_PRESS)
            else -> Unit
        }
    }
}

@Composable
private fun StatusLine(state: VpnState, trafficState: State<Traffic>, modifier: Modifier = Modifier) {
    val c = Rvc.colors
    val still = reducedMotion()
    // Свой секундный цикл не нужен: такт даёт сервис вместе со скоростью, и таймер со скоростью
    // перерисовываются одним кадром, а не двумя в разные моменты.
    val tick by trafficState
    val now = remember(tick.at, state) { System.currentTimeMillis() }
    val label = when (state) {
        is VpnState.Connected -> StatusLabel("Подключено", c.connected, since = state.since)
        is VpnState.Connecting -> StatusLabel("Подключение…", c.textSecondary)
        is VpnState.Failed -> StatusLabel(app.rvc.core.UserMessage.readable(state.message), c.danger)
        VpnState.Idle -> StatusLabel("Не подключено", c.textSecondary)
    }
    AnimatedContent(
        targetState = label,
        // Без анимации размера: таймер меняет ширину строки каждую секунду, и SizeTransform добавлял
        // к каждому такту лишний кадр.
        transitionSpec = {
            val enter = if (still) EnterTransition.None else fadeIn(RvcMotion.statusIn())
            val exit = if (still) ExitTransition.None else fadeOut(RvcMotion.statusOut())
            enter togetherWith exit using null
        },
        label = "status",
    ) { visible ->
        Text(
            visible.since?.let { "${visible.text} · ${formatDuration(now - it)}" } ?: visible.text,
            // Цифры одной ширины: строка с таймером не «дышит» каждую секунду.
            style = RvcType.headline.copy(fontFeatureSettings = "tnum"),
            color = visible.color,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = modifier,
        )
    }
}

private data class StatusLabel(val text: String, val color: Color, val since: Long? = null)

@Composable
fun NodeRow(node: ProxyNode, ping: Long?, selected: Boolean, stale: Boolean = false, pinging: Boolean = false,
            onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = Rvc.colors
    val still = reducedMotion()
    val selection = animateFloatAsState(
        if (selected) 1f else 0f,
        if (still) snap() else RvcMotion.fast(),
        label = "location selection",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(scale = 0.985f, onLongClick = onLongClick, onClick = onClick)
            .semantics { selectedSemantics = selected }
            .drawBehind {
                val strength = selection.value
                if (strength > 0f) {
                    drawRect(c.accent, alpha = strength * if (c.dark) 0.17f else 0.10f)
                    val width = 2.dp.toPx()
                    val height = 22.dp.toPx() * strength
                    drawRoundRect(
                        color = c.accent,
                        topLeft = Offset(5.dp.toPx(), (size.height - height) / 2f),
                        size = Size(width, height),
                        cornerRadius = CornerRadius(width / 2f),
                        alpha = strength,
                    )
                }
            }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlagBubble(node.flag, node.cleanName, auto = node.isAuto)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(node.cleanName, style = RvcType.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val hint = node.subtitle
            if (hint.isNotBlank()) Text(hint, style = RvcType.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (pinging) {
            Box(Modifier.width(38.dp), contentAlignment = Alignment.CenterEnd) {
                if (still) Icon(Icons.Rounded.Speed, "Проверка задержки", tint = c.accent, modifier = Modifier.size(16.dp))
                else CircularProgressIndicator(Modifier.size(16.dp).semantics { contentDescription = "Проверка задержки" },
                    strokeWidth = 2.dp, color = c.accent)
            }
        } else {
            PingBadge(ping, stale = stale)
        }
        Box(Modifier.padding(start = 10.dp).size(22.dp), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(
                selected,
                enter = if (still) EnterTransition.None else fadeIn(RvcMotion.fast()) + scaleIn(RvcMotion.fast(), initialScale = 0.8f),
                exit = if (still) ExitTransition.None else fadeOut(RvcMotion.fast()),
            ) {
                SelectionMark(true)
            }
        }
    }
}

/**
 * Плавная прокрутка к выбранной локации: единая кривая ease-out вместо рывка `animateScrollToItem`
 * в Compose. Размещает строку примерно в верхней трети экрана, не прижимая её вплотную к шапке.
 */
private suspend fun smoothScrollToItem(state: LazyListState, targetIndex: Int) {
    val info = state.layoutInfo
    val viewportHeight = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
    val anchor = (viewportHeight * 0.22f).toInt()
    val visible = info.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (visible != null) {
        val delta = (visible.offset - anchor).toFloat()
        if (abs(delta) > 4f) {
            state.animateScrollBy(delta, tween(420, easing = RvcMotion.Drawer))
        }
        return
    }
    val items = info.visibleItemsInfo
    if (items.isEmpty()) {
        state.animateScrollToItem(targetIndex)
        return
    }
    val last = items.last()
    val first = items.first()
    val estimatedRow = items.drop(1).lastOrNull()?.size?.takeIf { it in 80..360 } ?: 180
    val estimatedDelta = if (targetIndex > last.index) {
        (last.offset + last.size) + (targetIndex - last.index - 1) * estimatedRow - anchor
    } else {
        first.offset - (first.index - targetIndex) * estimatedRow - anchor
    }
    val duration = (360 + (abs(estimatedDelta) / 10)).coerceIn(380, 620)
    state.animateScrollBy(estimatedDelta.toFloat(), tween(duration, easing = RvcMotion.Drawer))
    val settled = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (settled != null) {
        val remain = (settled.offset - anchor).toFloat()
        if (abs(remain) > 12f) {
            state.animateScrollBy(remain, tween(200, easing = RvcMotion.EaseOut))
        }
    } else {
        state.animateScrollToItem(targetIndex, -anchor)
    }
}
