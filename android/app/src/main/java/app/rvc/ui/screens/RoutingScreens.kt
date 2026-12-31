package app.rvc.ui.screens

import app.rvc.ui.components.SelectionMark
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rvc.App
import app.rvc.core.routing.RoutingProfile
import app.rvc.data.PerAppMode
import app.rvc.ui.MainViewModel
import app.rvc.ui.Screen
import app.rvc.ui.components.Choice
import app.rvc.ui.components.ChoiceDialog
import app.rvc.ui.components.DialogAction
import app.rvc.ui.components.Divider
import app.rvc.ui.components.GlassPanel
import app.rvc.ui.components.GroupCard
import app.rvc.ui.components.ListRow
import app.rvc.ui.components.Pill
import app.rvc.ui.components.RvcDialog
import app.rvc.ui.components.RvcTextField
import app.rvc.ui.components.ScreenScaffold
import app.rvc.ui.components.SectionTitle
import app.rvc.ui.components.ToggleRow
import app.rvc.ui.components.pressable
import app.rvc.ui.formatAgo
import app.rvc.ui.glass.GlassStyles
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RoutingScreen(vm: MainViewModel) {
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val custom by vm.store.routing.collectAsStateWithLifecycle()
    val subs by vm.store.subscriptions.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val c = Rvc.colors
    var createDialog by remember { mutableStateOf(false) }
    val profiles = remember(custom) {
        val byId = custom.associateBy { it.id }
        val builtIns = RoutingProfile.BUILT_IN.map { byId[it.id] ?: it }
        val builtInIds = RoutingProfile.BUILT_IN.mapTo(HashSet()) { it.id }
        builtIns + custom.filterNot { it.id in builtInIds }
    }

    ScreenScaffold("Маршрутизация", onBack = { vm.back() }) {
        item {
            GroupCard {
                ToggleRow(
                    "Маршрутизация",
                    "Правила для прямых, проксируемых и блокируемых сайтов. Изменения применяются при переподключении.",
                    Icons.Rounded.CallSplit,
                    checked = settings.routingEnabled,
                ) { on -> vm.updateSettings(reconnect = true) { it.copy(routingEnabled = on) } }
            }
        }
        item { SectionTitle("Профили") }
        item {
            GroupCard {
                profiles.forEachIndexed { i, p ->
                    val active = settings.routingEnabled && settings.activeRoutingId == p.id
                    val owner = p.subscriptionId?.let { id -> subs.firstOrNull { it.id == id }?.title }
                    ListRow(
                        title = if (owner != null) "${p.name} [$owner]" else p.name,
                        subtitle = listOfNotNull(
                            if (p.builtIn) "Встроенный" else null,
                            if (p.userEdited && (p.builtIn || p.subscriptionId != null || p.sourceUrl != null)) "изменён вручную" else null,
                            p.sourceUrl?.let { "автообновление · ${formatAgo(p.sourceUpdatedAt)}" },
                            p.geoError?.let { "геофайлы: $it" },
                        ).joinToString(" · ").ifEmpty { null },
                        icon = when {
                            p.geoError != null -> Icons.Rounded.ErrorOutline
                            p.sourceUrl != null -> Icons.Rounded.Cloud
                            else -> Icons.Rounded.Public
                        },
                        iconTint = if (p.geoError != null) c.danger else c.accent,
                        chevron = true,
                        onClick = { vm.navigate(Screen.RoutingDetail(p.id)) },
                    ) {
                        Box(
                            Modifier
                                .clickable {
                                    App.routing.activate(p.id)
                                    vm.reconnectIfRunning()
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                        ) {
                            SelectionMark(active)
                        }
                    }
                    if (i < profiles.lastIndex) Divider()
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Создать профиль", Icons.Rounded.Add, accent = true, onClick = { createDialog = true })
                Pill("Вставить", Icons.Rounded.ContentPaste, onClick = {
                    clipboard.getText()?.text?.let(vm::importRoutingText) ?: vm.toast("Буфер обмена пуст")
                })
                Pill("Обновить", Icons.Rounded.Refresh, onClick = { vm.updateAll() })
            }
        }
        item {
            Text(
                "Нажмите на профиль, чтобы редактировать правила, или на кружок справа, чтобы выбрать его. " +
                    "Поддерживаются профили Happ и INCY (routing.happ.su).",
                style = RvcType.caption, color = c.textTertiary, modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }

    if (createDialog) {
        var name by remember { mutableStateOf("") }
        RvcDialog(
            "Новый профиль",
            onDismiss = { createDialog = false },
            text = "Укажите название профиля маршрутизации.",
            confirm = DialogAction("Создать", enabled = name.isNotBlank()) {
                val n = name.trim()
                createDialog = false
                vm.createRoutingProfile(n)
            },
            dismiss = DialogAction("Отмена") { createDialog = false },
        ) {
            RvcTextField(name, { name = it }, placeholder = "Мой профиль")
        }
    }
}

private enum class RuleCategory(
    val title: String,
    val isIp: Boolean,
    val get: (RoutingProfile) -> List<String>,
    val set: (RoutingProfile, List<String>) -> RoutingProfile,
) {
    DIRECT_SITES("Напрямую — сайты", false, { it.directSites }, { p, v -> p.copy(directSites = v) }),
    DIRECT_IP("Напрямую — IP", true, { it.directIp }, { p, v -> p.copy(directIp = v) }),
    PROXY_SITES("Через VPN — сайты", false, { it.proxySites }, { p, v -> p.copy(proxySites = v) }),
    PROXY_IP("Через VPN — IP", true, { it.proxyIp }, { p, v -> p.copy(proxyIp = v) }),
    BLOCK_SITES("Блокировать — сайты", false, { it.blockSites }, { p, v -> p.copy(blockSites = v) }),
    BLOCK_IP("Блокировать — IP", true, { it.blockIp }, { p, v -> p.copy(blockIp = v) }),
}

private val ROUTE_ORDERS = listOf(
    listOf("block", "proxy", "direct"),
    listOf("block", "direct", "proxy"),
    listOf("proxy", "direct", "block"),
    listOf("direct", "proxy", "block"),
    listOf("proxy", "block", "direct"),
    listOf("direct", "block", "proxy"),
)

@Composable
fun RoutingDetailScreen(vm: MainViewModel, id: String) {
    val custom by vm.store.routing.collectAsStateWithLifecycle()
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val p = remember(custom, id) {
        val byId = custom.associateBy { it.id }
        val builtIns = RoutingProfile.BUILT_IN.map { byId[it.id] ?: it }
        val builtInIds = RoutingProfile.BUILT_IN.mapTo(HashSet()) { it.id }
        (builtIns + custom.filterNot { it.id in builtInIds }).firstOrNull { it.id == id }
    } ?: run { LaunchedEffect(Unit) { vm.back() }; return }

    val scope = rememberCoroutineScope()
    val c = Rvc.colors

    var renameDialog by remember { mutableStateOf(false) }
    var defaultActionDialog by remember { mutableStateOf(false) }
    var strategyDialog by remember { mutableStateOf(false) }
    var orderDialog by remember { mutableStateOf(false) }
    var dnsDialogForRemote by remember { mutableStateOf<Boolean?>(null) }
    var geoDialogIsSite by remember { mutableStateOf<Boolean?>(null) }
    var addRuleCategory by remember { mutableStateOf<RuleCategory?>(null) }
    var bulkCategory by remember { mutableStateOf<RuleCategory?>(null) }
    var editRuleTarget by remember { mutableStateOf<Pair<RuleCategory, Int>?>(null) }

    ScreenScaffold(p.name, onBack = { vm.back() }) {
        item {
            GroupCard {
                ToggleRow("Активный профиль", checked = settings.routingEnabled && settings.activeRoutingId == p.id) { on ->
                    if (on) App.routing.activate(p.id) else vm.updateSettings { it.copy(activeRoutingId = RoutingProfile.RUSSIA.id) }
                    vm.reconnectIfRunning()
                }
                if (!p.builtIn) {
                    Divider()
                    ListRow("Название", value = p.name, icon = Icons.Rounded.Edit, chevron = true, onClick = { renameDialog = true })
                }
                Divider()
                ListRow(
                    "По умолчанию",
                    value = if (p.globalProxy) "Через VPN" else "Напрямую",
                    icon = Icons.Rounded.Shield,
                    chevron = true,
                    onClick = { defaultActionDialog = true },
                )
                Divider()
                ListRow(
                    "Стратегия доменов",
                    value = p.domainStrategy,
                    icon = Icons.Rounded.CallSplit,
                    chevron = true,
                    onClick = { strategyDialog = true },
                )
                Divider()
                ListRow(
                    "Порядок правил",
                    value = p.routeOrder.joinToString(" → "),
                    icon = Icons.Rounded.Tune,
                    chevron = true,
                    onClick = { orderDialog = true },
                )
                Divider()
                ToggleRow("FakeDNS", checked = p.fakeDns, icon = Icons.Rounded.Dns) { on ->
                    vm.saveRoutingProfile(p.copy(fakeDns = on))
                }
                Divider()
                ListRow(
                    "DNS через VPN",
                    value = "${p.remoteDnsType} ${p.remoteDnsDomain.ifBlank { p.remoteDnsIp }}",
                    icon = Icons.Rounded.Dns,
                    chevron = true,
                    onClick = { dnsDialogForRemote = true },
                )
                Divider()
                ListRow(
                    "DNS напрямую",
                    value = "${p.domesticDnsType} ${p.domesticDnsDomain.ifBlank { p.domesticDnsIp }}",
                    icon = Icons.Rounded.Dns,
                    chevron = true,
                    onClick = { dnsDialogForRemote = false },
                )
            }
        }

        RuleCategory.entries.forEach { cat ->
            val rules = cat.get(p)
            item(key = "sec-${cat.name}") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${cat.title.uppercase()} · ${rules.size}",
                        style = RvcType.micro,
                        color = c.textTertiary,
                        modifier = Modifier.weight(1f),
                    )
                    Pill("Добавить", Icons.Rounded.Add, accent = true, onClick = { addRuleCategory = cat })
                    Spacer(Modifier.width(6.dp))
                    Pill("Списком", Icons.Rounded.ListAlt, onClick = { bulkCategory = cat })
                }
            }
            item(key = "card-${cat.name}") {
                GroupCard {
                    if (rules.isEmpty()) {
                        Text(
                            "Правил нет",
                            style = RvcType.caption,
                            color = c.textTertiary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    } else {
                        rules.forEachIndexed { idx, rule ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { editRuleTarget = cat to idx }
                                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    rule,
                                    style = RvcType.caption,
                                    color = c.text,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        val updated = rules.toMutableList().apply { removeAt(idx) }
                                        vm.saveRoutingProfile(cat.set(p, updated))
                                    },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, "Удалить правило", tint = c.textTertiary, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (idx < rules.lastIndex) Divider()
                        }
                    }
                }
            }
        }

        item { SectionTitle("Источники и геобазы") }
        item {
            GroupCard {
                p.sourceUrl?.let {
                    ListRow("Профиль (URL)", it, Icons.Rounded.Cloud)
                    Divider()
                }
                ListRow(
                    "GeoIP URL",
                    p.geoipUrl.ifBlank { "Встроенная база" },
                    Icons.Rounded.Public,
                    chevron = true,
                    onClick = { geoDialogIsSite = false },
                )
                Divider()
                ListRow(
                    "GeoSite URL",
                    p.geositeUrl.ifBlank { "Встроенная база" },
                    Icons.Rounded.Public,
                    chevron = true,
                    onClick = { geoDialogIsSite = true },
                )
                if (p.usesCustomGeo || p.sourceUrl != null) {
                    Divider()
                    ListRow("Обновить сейчас", icon = Icons.Rounded.Refresh, onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                if (p.sourceUrl != null) App.routing.refreshAuto(force = true)
                                App.routing.downloadGeo(p)
                            }.onSuccess { vm.toast("Геофайлы обновлены") }.onFailure { vm.toast("Ошибка: ${it.message}") }
                        }
                    })
                }
            }
        }

        val canResetBuiltIn = p.builtIn && p.userEdited
        val canResetProvider = !p.builtIn && p.userEdited && (p.subscriptionId != null || p.sourceUrl != null)
        if (canResetBuiltIn || canResetProvider || !p.builtIn) {
            item {
                GroupCard {
                    if (canResetBuiltIn || canResetProvider) {
                        ListRow(
                            if (canResetBuiltIn) "Сбросить по умолчанию" else "Сбросить к правилам провайдера",
                            icon = Icons.Rounded.Restore,
                            onClick = { vm.resetRoutingProfile(p) },
                        )
                        if (!p.builtIn) Divider()
                    }
                    if (!p.builtIn) {
                        ListRow("Удалить профиль", icon = Icons.Rounded.Delete, iconTint = c.danger, danger = true, onClick = {
                            App.routing.remove(p.id)
                            vm.back()
                        })
                    }
                }
            }
        }
    }

    if (renameDialog) {
        var name by remember { mutableStateOf(p.name) }
        RvcDialog(
            "Название профиля",
            onDismiss = { renameDialog = false },
            confirm = DialogAction("Сохранить", enabled = name.isNotBlank()) {
                vm.saveRoutingProfile(p.copy(name = name.trim()))
                renameDialog = false
            },
            dismiss = DialogAction("Отмена") { renameDialog = false },
        ) {
            RvcTextField(name, { name = it })
        }
    }

    if (defaultActionDialog) {
        ChoiceDialog(
            "Действие по умолчанию",
            listOf(
                Choice(true, "Через VPN", "Весь остальной трафик идёт через VPN"),
                Choice(false, "Напрямую", "Весь остальной трафик идёт напрямую"),
            ),
            selected = p.globalProxy,
            onDismiss = { defaultActionDialog = false },
        ) { global ->
            vm.saveRoutingProfile(p.copy(globalProxy = global))
            defaultActionDialog = false
        }
    }

    if (strategyDialog) {
        ChoiceDialog(
            "Стратегия доменов",
            listOf("IPIfNonMatch", "AsIs", "IPOnDemand").map { Choice(it, it) },
            selected = p.domainStrategy,
            onDismiss = { strategyDialog = false },
        ) { s ->
            vm.saveRoutingProfile(p.copy(domainStrategy = s))
            strategyDialog = false
        }
    }

    if (orderDialog) {
        ChoiceDialog(
            "Порядок правил",
            ROUTE_ORDERS.map { Choice(it, it.joinToString(" → ")) },
            selected = p.routeOrder,
            onDismiss = { orderDialog = false },
        ) { ord ->
            vm.saveRoutingProfile(p.copy(routeOrder = ord))
            orderDialog = false
        }
    }

    dnsDialogForRemote?.let { isRemote ->
        var type by remember { mutableStateOf(if (isRemote) p.remoteDnsType else p.domesticDnsType) }
        var domain by remember { mutableStateOf(if (isRemote) p.remoteDnsDomain else p.domesticDnsDomain) }
        var ip by remember { mutableStateOf(if (isRemote) p.remoteDnsIp else p.domesticDnsIp) }
        RvcDialog(
            if (isRemote) "DNS через VPN" else "DNS напрямую",
            onDismiss = { dnsDialogForRemote = null },
            text = "Тип (DoH, DoU, UDP, DoT), адрес DoH/DoT и резервный IP.",
            confirm = DialogAction("Сохранить") {
                val updated = if (isRemote) {
                    p.copy(remoteDnsType = type.trim().ifEmpty { "DoH" }, remoteDnsDomain = domain.trim(), remoteDnsIp = ip.trim())
                } else {
                    p.copy(domesticDnsType = type.trim().ifEmpty { "DoU" }, domesticDnsDomain = domain.trim(), domesticDnsIp = ip.trim())
                }
                vm.saveRoutingProfile(updated)
                dnsDialogForRemote = null
            },
            dismiss = DialogAction("Отмена") { dnsDialogForRemote = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RvcTextField(type, { type = it }, placeholder = "DoH / DoU / UDP")
                RvcTextField(domain, { domain = it }, placeholder = "https://1.1.1.1/dns-query")
                RvcTextField(ip, { ip = it }, placeholder = "1.1.1.1")
            }
        }
    }

    geoDialogIsSite?.let { isSite ->
        var url by remember { mutableStateOf(if (isSite) p.geositeUrl else p.geoipUrl) }
        RvcDialog(
            if (isSite) "GeoSite URL" else "GeoIP URL",
            onDismiss = { geoDialogIsSite = null },
            text = "Оставьте пустым, чтобы использовать встроенную базу.",
            confirm = DialogAction("Сохранить") {
                val clean = RoutingProfile.githubRaw(url.trim())
                vm.saveRoutingProfile(if (isSite) p.copy(geositeUrl = clean) else p.copy(geoipUrl = clean))
                geoDialogIsSite = null
            },
            dismiss = DialogAction("Отмена") { geoDialogIsSite = null },
        ) {
            RvcTextField(url, { url = it }, placeholder = "https://…/geosite.dat")
        }
    }

    addRuleCategory?.let { cat ->
        var input by remember { mutableStateOf("") }
        val hint = if (cat.isIp) "1.1.1.1/32, 192.168.0.0/16, geoip:ru" else "domain:example.com, full:a.b, geosite:youtube"
        RvcDialog(
            "Добавить: ${cat.title}",
            onDismiss = { addRuleCategory = null },
            text = "Можно указать несколько правил через запятую или с новой строки.\nПримеры: $hint",
            confirm = DialogAction("Добавить", enabled = input.isNotBlank()) {
                val added = RoutingProfile.parseRules(input)
                val merged = (cat.get(p) + added).distinct()
                vm.saveRoutingProfile(cat.set(p, merged))
                addRuleCategory = null
            },
            dismiss = DialogAction("Отмена") { addRuleCategory = null },
        ) {
            RvcTextField(input, { input = it }, placeholder = hint, singleLine = false)
        }
    }

    bulkCategory?.let { cat ->
        var text by remember { mutableStateOf(cat.get(p).joinToString("\n")) }
        RvcDialog(
            cat.title,
            onDismiss = { bulkCategory = null },
            text = "По одному правилу на строке (или через запятую).",
            confirm = DialogAction("Сохранить") {
                val parsed = RoutingProfile.parseRules(text)
                vm.saveRoutingProfile(cat.set(p, parsed))
                bulkCategory = null
            },
            dismiss = DialogAction("Отмена") { bulkCategory = null },
        ) {
            RvcTextField(text, { text = it }, placeholder = "Правила", singleLine = false)
        }
    }

    editRuleTarget?.let { (cat, idx) ->
        val currentList = cat.get(p)
        val initial = currentList.getOrNull(idx) ?: run { editRuleTarget = null; return@let }
        var value by remember { mutableStateOf(initial) }
        var targetCat by remember { mutableStateOf(cat) }
        val sameTypeCategories = remember(cat) { RuleCategory.entries.filter { it.isIp == cat.isIp } }
        RvcDialog(
            "Изменить правило",
            onDismiss = { editRuleTarget = null },
            confirm = DialogAction("Сохранить", enabled = value.isNotBlank()) {
                val clean = value.trim()
                val removedOld = cat.set(p, currentList.toMutableList().apply { removeAt(idx) })
                val finalProfile = if (targetCat == cat) {
                    val inserted = currentList.toMutableList().apply { set(idx, clean) }.distinct()
                    cat.set(p, inserted)
                } else {
                    val dest = (targetCat.get(removedOld) + clean).distinct()
                    targetCat.set(removedOld, dest)
                }
                vm.saveRoutingProfile(finalProfile)
                editRuleTarget = null
            },
            dismiss = DialogAction("Удалить", danger = true) {
                val updated = currentList.toMutableList().apply { removeAt(idx) }
                vm.saveRoutingProfile(cat.set(p, updated))
                editRuleTarget = null
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RvcTextField(value, { value = it })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sameTypeCategories.forEach { option ->
                        val label = when (option) {
                            RuleCategory.DIRECT_SITES, RuleCategory.DIRECT_IP -> "Напрямую"
                            RuleCategory.PROXY_SITES, RuleCategory.PROXY_IP -> "Через VPN"
                            RuleCategory.BLOCK_SITES, RuleCategory.BLOCK_IP -> "Блок"
                        }
                        Pill(label, accent = targetCat == option, onClick = { targetCat = option })
                    }
                }
            }
        }
    }
}

private data class AppInfo(val pkg: String, val label: String, val icon: ImageBitmap?)

@Composable
fun AppsScreen(vm: MainViewModel) {
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val c = Rvc.colors
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, PackageManager.MATCH_ALL)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != context.packageName }
                .map { info ->
                    AppInfo(
                        info.packageName,
                        info.loadLabel(pm).toString(),
                        runCatching { info.loadIcon(pm).toBitmap(72, 72).asImageBitmap() }.getOrNull(),
                    )
                }
                .sortedBy { it.label.lowercase() }
        }
    }
    val selected = settings.perAppList
    val visible = apps.orEmpty().filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
        .sortedByDescending { it.pkg in selected }

    ScreenScaffold("Приложения", onBack = { vm.back() }) {
        item {
            GroupCard {
                PerAppMode.entries.forEachIndexed { i, mode ->
                    ListRow(
                        when (mode) {
                            PerAppMode.OFF -> "Все приложения через VPN"
                            PerAppMode.BYPASS -> "Выбранные — мимо VPN"
                            PerAppMode.PROXY -> "Только выбранные — через VPN"
                        },
                        when (mode) {
                            PerAppMode.OFF -> null
                            PerAppMode.BYPASS -> "Банки, госуслуги и т.п. работают напрямую, через обычную сеть"
                            PerAppMode.PROXY -> "Остальные приложения работают без VPN"
                        },
                        onClick = { vm.updateSettings(reconnect = true) { it.copy(perAppMode = mode) } },
                    ) {
                        SelectionMark(settings.perAppMode == mode)
                    }
                    if (i < PerAppMode.entries.lastIndex) Divider()
                }
            }
        }
        if (settings.perAppMode != PerAppMode.OFF) {
            item {
                GlassPanel(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), style = GlassStyles.Toast, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, tint = c.textTertiary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        BasicTextField(
                            query, { query = it }, singleLine = true,
                            textStyle = RvcType.body.copy(color = c.text), cursorBrush = SolidColor(c.accent),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (query.isEmpty()) Text("Поиск приложения", style = RvcType.body, color = c.textTertiary)
                                inner()
                            },
                        )
                    }
                }
            }
            if (apps == null) item { Text("Загружаю список…", style = RvcType.caption, color = c.textSecondary) }
            items(visible, key = { it.pkg }) { app ->
                val checked = app.pkg in selected
                GlassPanel(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), style = GlassStyles.Toast, padding = 0.dp) {
                    AppRow(app, checked) {
                        vm.updateSettings { s -> s.copy(perAppList = if (checked) s.perAppList - app.pkg else s.perAppList + app.pkg) }
                    }
                }
            }
            item {
                Text("Изменения применятся при следующем подключении.", style = RvcType.caption, color = c.textTertiary, modifier = Modifier.padding(6.dp))
            }
        }
    }
}

@Composable
private fun AppRow(app: AppInfo, checked: Boolean, onToggle: () -> Unit) {
    val c = Rvc.colors
    Row(
        Modifier.fillMaxWidth().pressable(scale = 0.985f, onClick = onToggle).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (app.icon != null) Image(app.icon, null, Modifier.size(36.dp)) else Spacer(Modifier.size(36.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, style = RvcType.bodyMedium, color = c.text, maxLines = 1)
            Text(app.pkg, style = RvcType.caption, color = c.textTertiary, maxLines = 1)
        }
        SelectionMark(checked, Modifier.padding(start = 8.dp))
    }
}
