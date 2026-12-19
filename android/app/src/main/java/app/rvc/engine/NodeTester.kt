package app.rvc.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.rvc.App
import app.rvc.core.model.Protocol
import app.rvc.core.model.ProxyNode
import app.rvc.core.xray.BuildOptions
import app.rvc.core.xray.XrayConfigBuilder
import app.rvc.data.CoreEngine
import app.rvc.data.PingType
import app.rvc.net.RustNet
import app.rvc.vpn.VpnBus
import app.rvc.vpn.VpnState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Пинг серверов. TCP и ICMP считает Rust-модуль; «через прокси» — настоящий HTTP-запрос через
 * отдельный экземпляр ядра: GET меряет само ядро, HEAD — Rust через временный SOCKS этого экземпляра.
 */
object NodeTester {
    // Каждая проверка «через прокси» — отдельный экземпляр ядра (~20 МБ у Xray-core, ~2–3 МБ у xray-rust).
    // Для фонового автопинга после импорта снижаем параллелизм, чтобы не нагружать UI.
    private const val PROXY_CONCURRENCY = 3
    private const val PROXY_CONCURRENCY_BACKGROUND = 2
    private const val PROXY_CONCURRENCY_RUST = 5
    private const val PROXY_CONCURRENCY_RUST_BACKGROUND = 3
    private const val PROXY_PING_TIMEOUT_MS = 5_000L

    /**
     * Включён VPN другого приложения (а не RVC): трафик RVC идёт через его туннель, и тот сам отвечает
     * на TCP-рукопожатия и ICMP за 1 мс. Такие замеры ничего не говорят о сервере.
     */
    fun foreignVpnActive(context: Context): Boolean {
        val own = VpnBus.state.value.let { it is VpnState.Connected || it is VpnState.Connecting }
        if (own) return false
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    fun testAll(
        nodes: List<ProxyNode>,
        requested: PingType,
        url: String,
        foreignVpn: Boolean,
        background: Boolean = false,
    ): Flow<Pair<String, Long>> = channelFlow {
        // Под чужим VPN TCP/ICMP недостоверны — меряем через ядро.
        val type = if (foreignVpn && requested in setOf(PingType.TCP, PingType.ICMP)) PingType.PROXY else requested
        val useRust = App.store.settings.value.coreEngine == CoreEngine.XRAY_RUST && XrayRustEngine.isAvailable
        val proxyConcurrency = when {
            useRust && background -> PROXY_CONCURRENCY_RUST_BACKGROUND
            useRust -> PROXY_CONCURRENCY_RUST
            background -> PROXY_CONCURRENCY_BACKGROUND
            else -> PROXY_CONCURRENCY
        }
        val veilGate = Semaphore(if (background) 2 else 4)
        suspend fun measureWithVeilGate(node: ProxyNode, measure: () -> Long): Long =
            if (node.usesVeilEngine) veilGate.withPermit { runInterruptible { measure() } } else runInterruptible { measure() }

        val (udpOnly, rest) = nodes.partition {
            it.protocol == Protocol.AMNEZIAWG || it.protocol == Protocol.WIREGUARD ||
                (it.protocol == Protocol.VEIL && it.params["udp_only"] == "1")
        }
        if (udpOnly.isNotEmpty()) launch(Dispatchers.IO) {
            val gate = Semaphore(if (background) 8 else 16)
            udpOnly.forEach { node ->
                launch {
                    gate.withPermit {
                        // WireGuard через Xray и Veil через собственный мост проверяются по-настоящему; AmneziaWG — только ICMP.
                        val ms = when {
                            node.usesVeilEngine && type != PingType.ICMP -> measureWithVeilGate(node) { proxyDelay(node, url) }
                            node.protocol == Protocol.WIREGUARD && type != PingType.ICMP -> proxyDelay(node, url)
                            else -> runInterruptible { RustNet.icmpPing(node.address) }
                        }
                        send(node.id to ms)
                    }
                }
            }
        }
        when (type) {
            PingType.TCP -> launch(Dispatchers.IO) {
                val tcpable = rest.filter { it.protocol != Protocol.HYSTERIA2 && !it.isJson }
                val results = runInterruptible { RustNet.tcpPing(tcpable.map { it.address to it.port }) }
                tcpable.zip(results).forEach { (n, ms) -> send(n.id to ms) }
                (rest - tcpable.toSet()).forEach { n -> send(n.id to measureWithVeilGate(n) { proxyDelay(n, url) }) }
            }
            PingType.ICMP -> launch(Dispatchers.IO) {
                val gate = Semaphore(if (background) 8 else 16)
                rest.forEach { node -> launch { gate.withPermit { send(node.id to runInterruptible { RustNet.icmpPing(node.address) }) } } }
            }
            PingType.PROXY -> launch(Dispatchers.IO) {
                val gate = Semaphore(proxyConcurrency)
                rest.forEach { node -> launch { gate.withPermit { send(node.id to measureWithVeilGate(node) { proxyDelay(node, url) }) } } }
            }
            PingType.PROXY_HEAD -> launch(Dispatchers.IO) {
                val gate = Semaphore(proxyConcurrency)
                rest.forEach { node -> launch { gate.withPermit { send(node.id to measureWithVeilGate(node) { headDelay(node, url) }) } } }
            }
        }
    }

    /** GET через отдельный экземпляр ядра (выбранного в настройках; при несовместимом конфиге — fallback на Xray-core). */
    fun proxyDelay(node: ProxyNode, url: String): Long {
        if (node.usesAwgEngine) return RustNet.icmpPing(node.address)
        if (node.usesVeilEngine) return VeilEngine.delay(App.instance, node, url)
        val useRust = App.store.settings.value.coreEngine == CoreEngine.XRAY_RUST && XrayRustEngine.isAvailable
        if (!useRust && !XrayEngine.isAvailable) return RustNet.tcpPing(listOf(node.address to node.port)).first()
        if (useRust) {
            val prevPriority = runCatching { android.os.Process.getThreadPriority(android.os.Process.myTid()) }.getOrNull()
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
            try {
                // probeOutboundUrl в xray-rust делает один холодный запрос (3–4 RTT + загрузка системных CA);
                // 2 keep-alive запроса через временный SOCKS дают честный 1 RTT, сопоставимый с Xray-core.
                if (RustNet.isAvailable) {
                    ProbeProxy.use(node) { proxy ->
                        RustNet.delay(url, proxy, method = "GET", timeoutMs = PROXY_PING_TIMEOUT_MS)
                    }?.let { return it }
                }
                val config = runCatching { XrayConfigBuilder.build(node, BuildOptions(routing = null), forTest = true) }.getOrNull() ?: return -1
                XrayRustEngine.measureDelayOrNull(config, url)?.let { return it }
                if (XrayEngine.isAvailable) return XrayEngine.measureDelay(config, url)
                return -1L
            } finally {
                prevPriority?.let { p -> runCatching { android.os.Process.setThreadPriority(p) } }
            }
        }
        val config = runCatching { XrayConfigBuilder.build(node, BuildOptions(routing = null), forTest = true) }.getOrNull() ?: return -1
        return XrayEngine.measureDelay(config, url)
    }

    /** HEAD-запрос через временный SOCKS экземпляра ядра — без загрузки тела ответа. */
    fun headDelay(node: ProxyNode, url: String): Long {
        if (node.usesAwgEngine) return RustNet.icmpPing(node.address)
        if (node.usesVeilEngine) return VeilEngine.delay(App.instance, node, url)
        return ProbeProxy.use(node) { proxy ->
            RustNet.delay(url, proxy, method = "HEAD", timeoutMs = PROXY_PING_TIMEOUT_MS)
        } ?: -1
    }

    /** Проверка работающего туннеля: запрос идёт через запущенное ядро. */
    fun checkTunnel(url: String): Long =
        if (XrayRustEngine.isRunning) XrayRustEngine.measureRunning(url) else XrayEngine.measureRunning(url)
}
