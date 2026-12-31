package app.rvc.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.rvc.App
import app.rvc.core.DeepLink
import app.rvc.core.DeepLinks
import app.rvc.core.model.NetworkOnly
import app.rvc.core.model.ProxyNode
import app.rvc.core.routing.RoutingCommand
import app.rvc.core.routing.RoutingLinks
import app.rvc.data.AppSettings
import app.rvc.data.PingResult
import app.rvc.data.RoutingRepository
import app.rvc.data.SortOrder
import app.rvc.data.Subscription
import app.rvc.engine.NodeTester
import app.rvc.engine.WhitelistDetector
import app.rvc.vpn.RvcVpnService
import app.rvc.vpn.VpnBus
import app.rvc.vpn.VpnState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data object Locations : Screen
    data object Subscriptions : Screen
    data object Routing : Screen
    data class RoutingDetail(val id: String) : Screen
    data object Apps : Screen
    data object Settings : Screen
    data object Messages : Screen
    data object About : Screen
}

/** Группа серверов для списка локаций. */
data class NodeGroup(val id: String, val title: String, val nodes: List<ProxyNode>)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val store = App.store

    val stack = mutableStateListOf<Screen>(Screen.Home)
    val screen: Screen get() = stack.last()

    var pinging by mutableStateOf(false)
        private set
    var pingingLocation by mutableStateOf<String?>(null)
        private set
    var updating by mutableStateOf(false)
        private set
    var checkResult by mutableStateOf<Long?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var showAdd by mutableStateOf(false)
    var showReceiveTransfer by mutableStateOf(false)
    var sendTransferPreselect by mutableStateOf<Set<String>?>(null)
    var pendingTvPair by mutableStateOf<app.rvc.net.TvPairOffer?>(null)

    /** Состояние обновления приложения: null — нет действий, иначе текст для кнопки. */
    var updateBusy by mutableStateOf<String?>(null)
        private set

    /**
     * Действие из внешней ссылки, ждущее подтверждения. Ссылку может открыть любая страница или
     * приложение, поэтому импорт подписок, серверов, маршрутизации и отключение VPN не выполняются молча.
     */
    var pendingLink by mutableStateOf<DeepLink?>(null)
        private set

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    /** Тактильный отклик на результат действия: true — подтверждение, false — ошибка. Его выполняет RvcRoot. */
    private val _haptics = MutableSharedFlow<Boolean>(extraBufferCapacity = 4)
    val haptics = _haptics.asSharedFlow()

    /** Запрос разрешения VPN: Activity запускает системный диалог и вызывает [onPermissionResult]. */
    private val _permission = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val permissionRequests = _permission.asSharedFlow()
    private var pendingConnect: ProxyNode? = null

    private var pingJob: Job? = null
    private var lastOpenUpdate = 0L
    private var whitelistJob: Job? = null
    private var whitelistNetworkJob: Job? = null
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)

    @OptIn(FlowPreview::class)
    fun setForeground(visible: Boolean) {
        whitelistNetworkJob?.cancel()
        if (!visible) {
            whitelistJob?.cancel()
            return
        }
        checkWhitelist()
        val manager = connectivity ?: return
        whitelistNetworkJob = viewModelScope.launch {
            whitelistNetworkChanges(manager).debounce(1_000L).collect {
                WhitelistDetector.check(manager)
            }
        }
    }

    private fun whitelistNetworkChanges(manager: ConnectivityManager) = callbackFlow {
        fun callback() = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(Unit) }
            override fun onLost(network: Network) { trySend(Unit) }
        }

        val default = callback()
        val direct = callback()
        val directRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        val observingDefault = runCatching { manager.registerDefaultNetworkCallback(default) }.isSuccess
        val observingDirect = runCatching { manager.registerNetworkCallback(directRequest, direct) }.isSuccess
        awaitClose {
            if (observingDefault) manager.unregisterNetworkCallback(default)
            if (observingDirect) manager.unregisterNetworkCallback(direct)
        }
    }

    init {
        // Результат «Проверить» относится к конкретному подключению и сбрасывается при его смене.
        viewModelScope.launch {
            var last: Any? = null
            VpnBus.state.collect { s ->
                val key = (s as? VpnState.Connected)?.let { it.node.id to it.since }
                if (key != last) checkResult = null
                last = key
            }
        }
    }

    fun checkWhitelist(force: Boolean = false) {
        if (whitelistJob?.isActive == true && !force) return
        whitelistJob?.cancel()
        whitelistJob = viewModelScope.launch {
            connectivity?.let { WhitelistDetector.check(it, force) }
        }
    }

    /** Направление последнего перехода: вперёд экран въезжает справа, назад уходит вправо. */
    var navForward by mutableStateOf(true)
        private set

    fun navigate(to: Screen) {
        if (stack.last() == to) return
        navForward = true
        stack.add(to)
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        navForward = false
        stack.removeAt(stack.lastIndex)
        return true
    }

    fun toast(text: String) {
        _messages.tryEmit(app.rvc.core.UserMessage.readable(text))
    }

    // region VPN

    fun toggle() {
        when (VpnBus.state.value) {
            is VpnState.Connected, is VpnState.Connecting -> disconnect()
            is VpnState.Failed -> if (store.settings.value.killSwitch) disconnect() else connect()
            else -> connect()
        }
    }

    fun connect(node: ProxyNode? = null) {
        val target = node ?: store.selected.value ?: store.bestNode() ?: run {
            toast("Добавьте подписку или сервер")
            showAdd = true
            return
        }
        store.select(target)
        pendingConnect = target
        _permission.tryEmit(Unit)
    }

    fun onPermissionResult(granted: Boolean) {
        val node = pendingConnect ?: return
        pendingConnect = null
        if (granted) RvcVpnService.start(getApplication(), node) else toast("Без разрешения VPN подключиться нельзя")
    }

    fun disconnect() = RvcVpnService.stop(getApplication())

    fun select(node: ProxyNode) {
        val wasOn = VpnBus.state.value.let { it is VpnState.Connected || it is VpnState.Connecting }
        store.select(node)
        if (wasOn && (VpnBus.state.value as? VpnState.Connected)?.node?.id != node.id) connect(node)
    }

    /** Проверка соединения через работающий туннель (кнопка «Проверить»). */
    fun check() {
        if (checking) return
        checking = true
        checkResult = null
        viewModelScope.launch(Dispatchers.IO) {
            val ms = NodeTester.checkTunnel(store.settings.value.testUrl)
            withContext(Dispatchers.Main) {
                checkResult = ms
                checking = false
            }
        }
    }

    // endregion

    // region Серверы

    fun groups(nodes: Map<String, List<ProxyNode>>, subs: List<Subscription>, settings: AppSettings, pings: Map<String, PingResult>): List<NodeGroup> {
        val network = currentNetwork()
        fun visible(sub: Subscription?, list: List<ProxyNode>): List<ProxyNode> {
            val filtered = if (sub?.meta?.dontUseFilter == true || network == null) list else list.filter { n ->
                when (n.networkOnly) {
                    NetworkOnly.WIFI -> network == NetworkOnly.WIFI
                    NetworkOnly.MOBILE -> network == NetworkOnly.MOBILE
                    null -> true
                }
            }
            val order = sub?.meta?.sortOrder?.let { o -> SortOrder.entries.firstOrNull { it.name.equals(o, true) } } ?: settings.sortOrder
            return when (order) {
                SortOrder.NONE -> filtered
                SortOrder.NAME -> filtered.sortedBy { it.name.lowercase() }
                SortOrder.PING -> filtered.sortedBy { pings[it.id]?.ms?.takeIf { ms -> ms > 0 } ?: Long.MAX_VALUE }
            }
        }
        val groups = subs.map { sub -> NodeGroup(sub.id, sub.title, visible(sub, nodes[sub.id].orEmpty())) }
        val manual = nodes[ProxyNode.MANUAL_SOURCE].orEmpty()
        return (groups + listOfNotNull(manual.takeIf { it.isNotEmpty() }?.let { NodeGroup(ProxyNode.MANUAL_SOURCE, "Мои серверы", visible(null, it)) }))
            .filter { it.nodes.isNotEmpty() }
    }

    private fun currentNetwork(): NetworkOnly? {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java) ?: return null
        val caps = cm.allNetworks.mapNotNull { cm.getNetworkCapabilities(it) }.firstOrNull { !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) }
            ?: return null
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkOnly.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkOnly.MOBILE
            else -> null
        }
    }

    fun pingLocation(node: ProxyNode): Boolean {
        if (pinging) {
            if (pingingLocation != node.id) toast("Проверка задержки уже идёт")
            return false
        }
        pingingLocation = node.id
        pingAll(listOf(node))
        return true
    }

    fun pingAll(nodes: List<ProxyNode> = store.allNodes(), background: Boolean = false) {
        if (pinging || nodes.isEmpty()) return
        pinging = true
        pingJob = viewModelScope.launch {
            try {
                val settings = store.settings.value
                val foreignVpn = withContext(Dispatchers.Default) { NodeTester.foreignVpnActive(getApplication()) }
                if (foreignVpn && settings.pingType in setOf(app.rvc.data.PingType.TCP, app.rvc.data.PingType.ICMP)) {
                    toast("Включён VPN другого приложения — TCP и ICMP через него недостоверны, проверяю через ядро")
                }
                val answered = withContext(Dispatchers.Default) {
                    val batch = HashMap<String, PingResult>()
                    var last = System.currentTimeMillis()
                    var count = 0
                    NodeTester.testAll(nodes, settings.pingType, settings.testUrl, foreignVpn, background = background).collect { (id, ms) ->
                        batch[id] = PingResult(ms)
                        if (ms >= 0) count++
                        // Публикуем промежуточные пачки только в память, на диск сбрасываем один раз в конце.
                        if (System.currentTimeMillis() - last > 400) {
                            store.putPings(HashMap(batch), flush = false)
                            batch.clear()
                            last = System.currentTimeMillis()
                        }
                    }
                    store.putPings(batch, flush = true)
                    count
                }
                if (settings.pingType == app.rvc.data.PingType.ICMP && !foreignVpn && answered == 0 && nodes.size > 1) {
                    toast("Ни один сервер не ответил на ICMP — похоже, сеть его блокирует. Выберите пинг TCP или «Через прокси»")
                }
            } finally {
                pingingLocation = null
                pinging = false
            }
        }
    }

    // endregion

    // region Подписки и импорт

    /** [ping] — после обновления сразу перепинговать: жест «потянуть вниз» обновляет всё разом. */
    fun updateAll(ping: Boolean = false) {
        if (updating) return
        updating = true
        viewModelScope.launch {
            val ok = try {
                App.subscriptions.updateAll(force = true, reprobeCompat = true).also { App.routing.refreshAuto() }
            } finally {
                updating = false
            }
            val total = store.subscriptions.value.size
            if (total > 0) {
                toast(if (ok == total) "Подписки обновлены" else "Обновлено $ok из $total")
                _haptics.tryEmit(ok == total)
            }
            if (ping) pingAll()
        }
    }

    fun update(id: String) {
        if (updating) return
        updating = true
        viewModelScope.launch {
            try {
                App.subscriptions.update(id, reprobeCompat = true)
                    .onSuccess { toast("Подписка обновлена"); _haptics.tryEmit(true) }
                    .onFailure { toast(app.rvc.core.UserMessage.readable(it.message)); _haptics.tryEmit(false) }
            } finally {
                updating = false
            }
        }
    }

    fun removeSubscription(id: String) = App.subscriptions.remove(id)

    fun rename(id: String, name: String) = store.updateSubscription(id) { it.copy(name = name.trim().ifBlank { null }) }

    /** Ввод пользователя или содержимое буфера: подписка, ссылки серверов, .conf, deep link, профиль маршрутизации. */
    fun importText(text: String) {
        val link = app.rvc.core.ImportData.parse(text)
        if (link == null) toast("Не удалось распознать подписку или сервер") else handle(link)
    }

    /** Returns true if opening the app for this link should skip automatic connection. */
    fun handleDeepLink(uri: String): Boolean {
        if (uri.startsWith("rvc://tvpair/")) {
            pendingTvPair = app.rvc.net.TvPairing.offer(uri)
            if (pendingTvPair == null) toast("Не удалось прочитать код устройства. Откройте новый QR-код")
            return false
        }
        val link = DeepLinks.parse(uri)
        if (link == null) {
            toast("Ссылка не поддерживается")
            return false
        }
        val vpnCommand = link == DeepLink.Connect || link == DeepLink.Toggle || link == DeepLink.Disconnect
        val running = VpnBus.state.value.let { it is VpnState.Connected || it is VpnState.Connecting }
        when (link) {
            DeepLink.Status -> Unit
            DeepLink.Connect -> connect()
            DeepLink.Toggle -> if (running) pendingLink = DeepLink.Disconnect else connect()
            DeepLink.Disconnect -> if (running) pendingLink = link
            else -> pendingLink = link
        }
        return vpnCommand || link == DeepLink.Status
    }

    fun checkUpdates(manual: Boolean) {
        if (updateBusy != null) return
        updateBusy = "Проверка…"
        viewModelScope.launch {
            val result = try { App.updates.check() } finally { updateBusy = null }
            if (manual) toast(
                result.fold(
                    onSuccess = { it?.let { u -> "Доступна версия ${u.versionName}" } ?: "У вас последняя версия" },
                    onFailure = { "Не удалось проверить: ${it.message}" },
                ),
            )
        }
    }

    fun installUpdate(context: Context) {
        val info = App.updates.available.value ?: return
        if (!App.updates.canInstall()) {
            toast("Разрешите установку из RVC и нажмите ещё раз")
            runCatching { context.startActivity(App.updates.installPermissionIntent()) }
            return
        }
        if (updateBusy != null) return
        updateBusy = "Загрузка…"
        viewModelScope.launch {
            try {
                App.updates.download(info)
                    .onSuccess { apk -> runCatching { context.startActivity(App.updates.installIntent(apk)) }.onFailure { toast("Не удалось открыть установщик") } }
                    .onFailure { toast("Обновление не установлено. ${app.rvc.core.UserMessage.readable(it.message)}") }
            } finally {
                updateBusy = null
            }
        }
    }

    fun confirmLink(accept: Boolean) {
        val link = pendingLink ?: return
        pendingLink = null
        if (accept) handle(link)
    }

    private fun handle(link: DeepLink) {
        when (link) {
            is DeepLink.AddSubscription -> addSubscription(link.url, link.name, if (link.hidden) "crypt1" else null)
            is DeepLink.ImportNodes -> importNodes(link.text)
            is DeepLink.Routing -> applyRouting(link.command)
            DeepLink.Connect -> connect()
            DeepLink.Disconnect -> disconnect()
            DeepLink.Toggle -> toggle()
            DeepLink.Status -> Unit
        }
    }

    fun importTransferBundle(bundle: app.rvc.core.TransferBundle) {
        if (bundle.items.isEmpty()) return
        updating = true
        viewModelScope.launch {
            var ok = 0
            var lastTitle: String? = null
            var firstError: String? = null
            val addedNodes = mutableListOf<ProxyNode>()
            try {
                for (item in bundle.items) {
                    when (val link = app.rvc.core.ImportData.parse(item.text)) {
                        is DeepLink.AddSubscription -> {
                            val via = if (item.hidden || link.hidden) "crypt1" else null
                            App.subscriptions.add(link.url, item.name ?: link.name, via)
                                .onSuccess { sub ->
                                    ok++
                                    lastTitle = sub.title
                                    addedNodes += store.nodes.value[sub.id].orEmpty()
                                }
                                .onFailure { e ->
                                    if (firstError == null) firstError = e.message
                                }
                        }
                        is DeepLink.ImportNodes -> {
                            val count = withContext(Dispatchers.IO) { App.subscriptions.importNodes(link.text) }
                            if (count > 0) {
                                ok++
                                lastTitle = "серверов: $count"
                                addedNodes += store.nodes.value[ProxyNode.MANUAL_SOURCE].orEmpty()
                            }
                        }
                        is DeepLink.Routing -> {
                            when (val outcome = App.routing.apply(link.command)) {
                                is RoutingRepository.Outcome.Imported -> {
                                    ok++
                                    lastTitle = "профиль маршрутизации"
                                }
                                is RoutingRepository.Outcome.Failed -> {
                                    if (firstError == null) firstError = outcome.message
                                }
                                RoutingRepository.Outcome.Disabled -> Unit
                            }
                        }
                        else -> Unit
                    }
                }
            } finally {
                updating = false
            }
            val total = bundle.items.size
            when {
                ok == 0 -> toast(firstError ?: "Не удалось добавить полученные данные")
                total == 1 -> toast("Добавлено: ${lastTitle ?: "подписка"}")
                ok == total -> toast("Добавлено подписок: $ok")
                else -> toast("Добавлено $ok из $total")
            }
            if (store.selected.value == null) addedNodes.firstOrNull()?.let(store::select)
            if (addedNodes.isNotEmpty()) pingAll(addedNodes.distinctBy { it.sourceId to it.id }, background = true)
        }
    }

    fun addSubscription(url: String, name: String? = null, via: String? = null) {
        updating = true
        viewModelScope.launch {
            App.subscriptions.add(url, name, via)
                .onSuccess { sub ->
                    toast("Добавлено: ${sub.title}")
                    if (store.selected.value == null) store.nodes.value[sub.id]?.firstOrNull()?.let(store::select)
                    pingAll(store.nodes.value[sub.id].orEmpty(), background = true)
                }
                .onFailure { toast(it.message ?: "Не удалось добавить подписку") }
            updating = false
        }
    }

    private fun importNodes(text: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val count = App.subscriptions.importNodes(text)
            withContext(Dispatchers.Main) {
                if (count > 0) {
                    toast("Добавлено серверов: $count")
                    if (store.selected.value == null) store.nodes.value[ProxyNode.MANUAL_SOURCE]?.lastOrNull()?.let(store::select)
                } else {
                    toast("Новых серверов не найдено")
                }
            }
        }
    }

    fun applyRouting(command: RoutingCommand) {
        viewModelScope.launch {
            when (val r = App.routing.apply(command)) {
                is RoutingRepository.Outcome.Imported -> toast(if (r.activated) "Маршрутизация «${r.profile.name}» включена" else "Профиль «${r.profile.name}» добавлен")
                RoutingRepository.Outcome.Disabled -> toast("Маршрутизация выключена")
                is RoutingRepository.Outcome.Failed -> toast(r.message)
            }
            reconnectIfRunning()
        }
    }

    fun importRoutingText(text: String) {
        val t = text.trim()
        val command = if (RoutingLinks.isRoutingLink(t)) RoutingLinks.parse(t) else RoutingCommand.Import(t, activate = true, autoUpdate = false)
        command?.let(::applyRouting) ?: toast("Профиль не распознан")
    }

    fun saveRoutingProfile(profile: app.rvc.core.routing.RoutingProfile) {
        val saved = App.routing.saveEdited(profile)
        val settings = store.settings.value
        if (settings.routingEnabled && settings.activeRoutingId == saved.id) {
            reconnectIfRunning()
        }
    }

    fun createRoutingProfile(name: String) {
        val created = App.routing.createCustom(name)
        navigate(Screen.RoutingDetail(created.id))
    }

    fun resetRoutingProfile(profile: app.rvc.core.routing.RoutingProfile) {
        val isActive = store.settings.value.routingEnabled && store.settings.value.activeRoutingId == profile.id
        if (profile.builtIn) {
            App.routing.resetBuiltIn(profile.id)
            toast("Сброшено к настройкам по умолчанию")
            if (isActive) reconnectIfRunning()
        } else if (profile.subscriptionId != null || profile.sourceUrl != null) {
            App.routing.clearUserEdited(profile.id)
            viewModelScope.launch {
                val subId = profile.subscriptionId
                if (subId != null) {
                    App.subscriptions.update(subId)
                } else {
                    App.routing.refreshAuto(force = true)
                }
                toast("Правила обновлены от провайдера")
                if (isActive) reconnectIfRunning()
            }
        }
    }

    /** Изменения, влияющие на конфигурацию ядра, применяются переподключением, как у Happ. */
    fun reconnectIfRunning() {
        val state = VpnBus.state.value
        if (state is VpnState.Connected) RvcVpnService.start(getApplication(), state.node)
    }

    fun updateSettings(reconnect: Boolean = false, block: (AppSettings) -> AppSettings) {
        store.updateSettings(block)
        if (reconnect) reconnectIfRunning()
    }

    // endregion

    /** Поведение при открытии приложения (настраивается провайдером: Happ subscription-*-onopen, autoconnect). */
    fun onAppOpen(context: Context, allowAutoConnect: Boolean = true) {
        val settings = store.settings.value
        val now = System.currentTimeMillis()
        // «Обновлять при открытии» (Happ subscription-auto-update-open-enable) — все подписки, не чаще раза в 5 минут.
        if (settings.updateOnOpen && now - lastOpenUpdate > 5 * 60_000 && store.subscriptions.value.isNotEmpty()) {
            lastOpenUpdate = now
            viewModelScope.launch { App.subscriptions.updateAll(force = true) }
        }
        if (settings.pingOnOpen) viewModelScope.launch { delay(600); pingAll(background = true) }
        val autoconnect = store.subscriptions.value.firstNotNullOfOrNull { it.meta.autoconnect } ?: settings.autoConnect
        if (allowAutoConnect && autoconnect && VpnBus.state.value == VpnState.Idle && app.rvc.vpn.RvcVpnService.prepare(context) == null) {
            val type = store.subscriptions.value.firstNotNullOfOrNull { it.meta.autoconnectType } ?: "lastused"
            val node = when (type) {
                "lowestdelay" -> store.bestNode()
                "random" -> store.allNodes().randomOrNull()
                else -> store.selected.value ?: store.bestNode()
            }
            node?.let { RvcVpnService.start(context, it) }
        }
    }
}
