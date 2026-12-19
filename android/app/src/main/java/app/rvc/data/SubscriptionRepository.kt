package app.rvc.data

import android.content.Context
import app.rvc.core.model.ProxyNode
import app.rvc.core.parser.LinkParser
import app.rvc.core.parser.SubscriptionParser
import app.rvc.core.provider.PerAppDirective
import app.rvc.core.provider.ProviderMeta
import app.rvc.core.provider.SubscriptionDelivery
import app.rvc.core.routing.RoutingCommand
import app.rvc.core.routing.RoutingLinks
import app.rvc.net.FetchRequest
import app.rvc.net.RustNet
import app.rvc.vpn.VpnBus
import app.rvc.vpn.VpnState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/** Параметры после `#` в адресе подписки (Happ): имя, фронтинг и фрагментация запроса. */
data class SubscriptionUrl(val fetchUrl: String, val name: String?, val resolveAddress: String?, val host: String?) {
    companion object {
        fun parse(url: String): SubscriptionUrl {
            val base = url.substringBefore('#')
            val fragment = url.substringAfter('#', "")
            val name = fragment.substringBefore('?').let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }.trim()
            val q = fragment.substringAfter('?', "").split('&').filter { '=' in it }
                .associate { it.substringBefore('=').lowercase() to it.substringAfter('=') }
            return SubscriptionUrl(base, name.ifBlank { null }, q["resolve-address"], q["host"])
        }
    }
}

class SubscriptionRepository(private val context: Context, private val store: Store, private val routing: RoutingRepository) {

    private fun headers(userAgent: String = Hwid.USER_AGENT): Map<String, String> {
        return mapOf("User-Agent" to userAgent, "Accept" to "*/*")
    }

    /** HWID уходит всегда: без него Remnawave с включённым лимитом устройств не отдаёт подписку. */
    private fun privateHeaders(): Map<String, String> = Hwid.headers(context, sendHwid = true)

    suspend fun add(url: String, name: String? = null, via: String? = null): Result<Subscription> = withContext(Dispatchers.IO) {
        val clean = url.trim()
        store.subscriptions.value.firstOrNull { it.url == clean }?.let { existing ->
            return@withContext update(existing.id).map { store.subscriptions.value.first { it.id == existing.id } }
        }
        val parsedUrl = SubscriptionUrl.parse(clean)
        val sub = Subscription(id = UUID.randomUUID().toString().take(12), url = clean, name = name ?: parsedUrl.name, importedVia = via)
        store.updateSubscriptions { it + sub }
        update(sub.id).fold(
            onSuccess = { Result.success(store.subscriptions.value.first { it.id == sub.id }) },
            onFailure = { e ->
                if (store.nodes.value[sub.id].isNullOrEmpty()) {
                    store.updateSubscriptions { list -> list.filterNot { it.id == sub.id } }
                    store.removeNodes(sub.id)
                }
                Result.failure(e)
            },
        )
    }

    fun remove(id: String) {
        store.updateSubscriptions { list -> list.filterNot { it.id == id } }
        store.removeNodes(id)
        routing.removeForSubscription(id)
        if (store.selected.value?.sourceId == id) store.select(null)
        stopIfRunning { it.sourceId == id }
    }

    /** Туннель на сервере, которого больше нет в списке, оставлять нельзя: пользователь его удалил. */
    private fun stopIfRunning(removed: (ProxyNode) -> Boolean) {
        val node = when (val s = VpnBus.state.value) {
            is VpnState.Connected -> s.node
            is VpnState.Connecting -> s.node
            is VpnState.Failed -> s.node
            VpnState.Idle -> null
        } ?: return
        if (removed(node)) app.rvc.vpn.RvcVpnService.stop(context)
    }

    suspend fun updateAll(force: Boolean = true, reprobeCompat: Boolean = false): Int = withContext(Dispatchers.IO) {
        var ok = 0
        for (sub in store.subscriptions.value) {
            val due = force || System.currentTimeMillis() - sub.updatedAt > sub.effectiveIntervalHours * 3_600_000L
            if (due && update(sub.id, reprobeCompat = reprobeCompat).isSuccess) ok++
        }
        ok
    }

    suspend fun update(id: String, reprobeCompat: Boolean = false): Result<Unit> = withContext(Dispatchers.IO) {
        val sub = store.subscriptions.value.firstOrNull { it.id == id } ?: return@withContext Result.failure(IllegalStateException("нет подписки"))
        val target = SubscriptionUrl.parse(sub.url)
        val timeout = (sub.meta.requestTimeoutSec ?: 12) * 1000L
        val now = System.currentTimeMillis()
        val cacheFresh = sub.compatCheckedAt > 0L && now - sub.compatCheckedAt < COMPAT_CACHE_MS
        val preferCompat = !reprobeCompat && sub.compatUserAgent && cacheFresh
        val allowCompatProbe = reprobeCompat || !cacheFresh

        fun request(url: String, userAgent: String = Hwid.USER_AGENT, proxy: String? = null) = FetchRequest(
            url = url,
            headers = headers(userAgent),
            privateHeaders = privateHeaders(),
            timeoutMs = timeout,
            proxy = proxy,
            resolve = target.resolveAddress?.takeIf { url == target.fetchUrl }?.let { addr ->
                val host = runCatching { java.net.URI(url).host }.getOrNull()
                if (host != null && addr.all { it.isDigit() || it == '.' || it == ':' }) mapOf(host.removeSurrounding("[", "]") to addr) else emptyMap()
            }.orEmpty(),
            hostHeader = target.host.takeIf { url == target.fetchUrl },
        )

        val compatUa = SubscriptionDelivery.COMPAT_USER_AGENT
        val loaded = SubscriptionDelivery.load(
            current = sub.url,
            sourceId = id,
            previousFallback = sub.meta.fallbackUrl,
            fetch = { RustNet.fetch(request(it)) },
            fetchThroughTunnel = { throughTunnel { proxy -> RustNet.fetch(request(target.fetchUrl, proxy = proxy)) } },
            preferCompat = preferCompat,
            fetchCompat = if (allowCompatProbe || preferCompat) {
                { url -> RustNet.fetch(request(url, userAgent = compatUa)) }
            } else {
                null
            },
            fetchCompatThroughTunnel = if (allowCompatProbe || preferCompat) {
                { throughTunnel { proxy -> RustNet.fetch(request(target.fetchUrl, userAgent = compatUa, proxy = proxy)) } }
            } else {
                null
            },
        ).getOrElse { error ->
            store.updateSubscription(id) { it.copy(error = error.message) }
            return@withContext Result.failure(error)
        }
        val parsed = loaded.subscription

        val previous = store.nodes.value[id].orEmpty()
        store.setNodes(id, parsed.nodes)
        refreshSelection(previous, parsed.nodes)
        store.updateSubscription(id) {
            it.copy(
                url = loaded.migratedUrl ?: it.url,
                updatedAt = now,
                error = when {
                    parsed.meta.hwidMaxDevicesReached -> "Достигнут лимит устройств для подписки"
                    parsed.meta.hwidNotSupported && parsed.nodes.isEmpty() -> "Провайдер требует HWID"
                    parsed.nodes.isEmpty() -> parsed.notices.firstOrNull() ?: "В подписке нет серверов"
                    else -> null
                },
                meta = parsed.meta,
                rawMeta = parsed.rawMeta,
                notices = parsed.notices,
                nodeCount = parsed.nodes.size,
                compatUserAgent = loaded.usedCompatUserAgent,
                compatCheckedAt = if (loaded.compatProbed || (allowCompatProbe && !loaded.usedCompatUserAgent)) now else it.compatCheckedAt,
            )
        }
        applyProviderSettings(id, parsed.meta, parsed.routingLinks)
        ProviderNotifier.onSubscriptionUpdated(context, store, store.subscriptions.value.first { it.id == id })
        Result.success(Unit)
    }

    /** Если сервер узла пропал из подписки, выбор переносится на узел с тем же именем. */
    private fun refreshSelection(previous: List<ProxyNode>, fresh: List<ProxyNode>) {
        val selected = store.selected.value ?: return
        if (previous.none { it.id == selected.id }) return
        val same = fresh.firstOrNull { it.id == selected.id } ?: fresh.firstOrNull { it.name == selected.name }
        if (same != null) store.select(same)
    }

    private suspend fun applyProviderSettings(id: String, meta: ProviderMeta, bodyRouting: List<String>) {
        // Приоритет источников маршрутизации как у INCY: autorouting-заголовок → URL в теле → routing-заголовок → base64 в теле.
        val links = buildList {
            meta.autorouting?.let(::add)
            addAll(bodyRouting.filter { "autorouting" in it.lowercase() })
            meta.routing?.let(::add)
            addAll(bodyRouting.filter { "autorouting" !in it.lowercase() })
        }
        if (meta.routingEnabled == false) {
            routing.apply(RoutingCommand.Off, id)
        } else links.firstNotNullOfOrNull { link ->
            val command = if (RoutingLinks.isRoutingLink(link)) RoutingLinks.parse(link) else RoutingCommand.Import(link, activate = true, autoUpdate = false)
            command
        }?.let { routing.apply(it, id) }

        meta.perApp?.let { applyPerApp(it) }
        meta.autoUpdateEnabled?.let { v -> store.updateSettings { it.copy(autoUpdateSubs = v) } }
        meta.updateOnOpen?.let { v -> store.updateSettings { it.copy(updateOnOpen = v) } }
        meta.pingOnOpen?.let { v -> store.updateSettings { it.copy(pingOnOpen = v) } }
        meta.autoconnect?.let { v -> store.updateSettings { it.copy(autoConnect = v) } }
        meta.sniffing?.let { v -> store.updateSettings { it.copy(sniffing = v) } }
        meta.hideVpnIcon?.let { v -> store.updateSettings { it.copy(hideVpnIcon = v) } }
        meta.pingType?.let { type ->
            val mapped = when (type) {
                "tcp" -> PingType.TCP
                "icmp" -> PingType.ICMP
                "proxy-head" -> PingType.PROXY_HEAD
                "proxy" -> PingType.PROXY
                else -> null
            }
            if (mapped != null) store.updateSettings { it.copy(pingType = mapped) }
        }
        meta.checkUrl?.let { url -> store.updateSettings { it.copy(testUrl = url) } }
        meta.sortOrder?.let { order ->
            SortOrder.entries.firstOrNull { it.name.equals(order, true) }?.let { o -> store.updateSettings { it.copy(sortOrder = o) } }
        }
        meta.tunMtu?.let { mtu -> store.updateSettings { it.copy(mtu = mtu) } }
    }

    private fun applyPerApp(d: PerAppDirective) {
        val remote = d.listUrl?.let { url ->
            RustNet.fetch(FetchRequest(url, headers = mapOf("User-Agent" to Hwid.USER_AGENT), timeoutMs = 10_000, maxBytes = 512 * 1024))
                .takeIf { it.ok }?.body?.split(',', '\n', ';', ' ')?.map { it.trim() }?.filter { '.' in it }
        }.orEmpty()
        store.updateSettings { s ->
            var mode = when (d.mode) {
                "proxy" -> PerAppMode.PROXY
                "bypass" -> PerAppMode.BYPASS
                else -> s.perAppMode
            }
            if (d.enabled == false) mode = PerAppMode.OFF
            if (d.enabled == true && mode == PerAppMode.OFF) mode = PerAppMode.BYPASS
            var list = s.perAppList
            d.set?.let { list = it.toSet() }
            list = list + d.add + remote
            // «Все, кроме списка» равносильно противоположному режиму с тем же списком.
            d.invert?.let { inv ->
                list = inv.toSet()
                mode = if (mode == PerAppMode.PROXY) PerAppMode.BYPASS else PerAppMode.PROXY
            }
            s.copy(perAppMode = mode, perAppList = list)
        }
    }

    /**
     * Загрузка через туннель, когда адрес подписки заблокирован. Поднимается отдельный экземпляр ядра
     * с SOCKS на случайном порту и случайными логином/паролем; живёт он только на время запроса.
     */
    private fun <T> throughTunnel(block: (String) -> T): T? {
        if (VpnBus.state.value !is VpnState.Connected) return null
        val node = store.selected.value ?: return null
        return app.rvc.engine.ProbeProxy.use(node, block)
    }

    /** Ручное добавление узлов из текста (ссылки, .conf, JSON). Возвращает число новых. */
    fun importNodes(text: String): Int {
        val parsed = SubscriptionParser.parse(text, ProxyNode.MANUAL_SOURCE)
        val nodes = parsed.nodes.ifEmpty { listOfNotNull(LinkParser.parse(text)) }
        if (nodes.isEmpty()) return 0
        val existing = store.nodes.value[ProxyNode.MANUAL_SOURCE].orEmpty()
        val fresh = nodes.filter { n -> existing.none { it.id == n.id } }
        store.setNodes(ProxyNode.MANUAL_SOURCE, existing + fresh)
        return fresh.size
    }

    fun removeManual(nodeId: String) {
        val existing = store.nodes.value[ProxyNode.MANUAL_SOURCE].orEmpty()
        store.setNodes(ProxyNode.MANUAL_SOURCE, existing.filterNot { it.id == nodeId })
        stopIfRunning { it.id == nodeId }
    }

    private companion object {
        const val COMPAT_CACHE_MS = 24 * 3_600_000L
    }
}
