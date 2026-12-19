package app.rvc.engine

import android.content.Context
import android.net.VpnService
import org.xrayrust.mobile.XrayCore
import org.xrayrust.mobile.XrayGeodataSearchPolicy
import org.xrayrust.mobile.XrayTunFdClosePolicy
import org.xrayrust.mobile.XrayTunFdPacketFormat
import org.xrayrust.mobile.XrayTunFileDescriptor
import org.xrayrust.mobile.XrayTunInterface
import org.xrayrust.mobile.XrayTunRuntimeProfile
import java.io.File

/**
 * Обёртка над нативным Rust-ядром xray-rust (`io.github.aimalygin:xray-rust-mobile`).
 *
 * Работает как в режиме VPN (raw IP TUN fd с защитой сокетов через [VpnService.protect]
 * и локальным DNS anchor `198.18.0.1`), так и в режиме локального прокси (SOCKS5/HTTP без TUN).
 * Нативные библиотеки загружаются лениво — только когда пользователь выбирает xray-rust
 * или открывает экран «О приложении».
 */
object XrayRustEngine {
    const val CORE_VERSION = "0.12.0"
    const val DNS_ANCHOR = XrayTunInterface.DNS_ANCHOR
    private const val MEASURE_TIMEOUT_MS = 10_000L

    @Volatile private var geodataDir: File? = null
    @Volatile private var core: XrayCore? = null
    @Volatile private var hasTun = false
    @Volatile private var primaryOutboundTag: String? = null
    private var lastUpBytes = 0L
    private var lastDownBytes = 0L

    var lastError: String? = null
        private set

    fun init(context: Context) {
        geodataDir = XrayEngine.assetDir(context)
    }

    val isAvailable: Boolean by lazy {
        runCatching { XrayCore.ffiInfo(); true }.getOrDefault(false)
    }

    val version: String? by lazy {
        runCatching {
            val v = XrayCore.ffiInfo().version
            "$CORE_VERSION (ABI ${v.major}.${v.minor})"
        }.getOrNull()
    }

    val isRunning: Boolean get() = core != null

    fun supportedTunMtu(requested: Int): Int {
        val clamped = requested.coerceIn(XrayTunInterface.MIN_MTU, XrayTunInterface.MAX_MTU)
        return runCatching { XrayCore.supportedTunMtu(clamped) }.getOrDefault(XrayTunInterface.MTU)
    }

    @Synchronized
    fun start(
        context: Context,
        config: String,
        tunFd: Int,
        tunMtu: Int = XrayTunInterface.MTU,
        vpnService: VpnService? = null,
    ): Result<Unit> = runCatching {
        check(isAvailable) { "ядро xray-rust недоступно на этом устройстве" }
        stop()
        val assets = XrayEngine.assetDir(context)
        geodataDir = assets
        val prepared = XrayRustConfig.prepare(config, forTest = false)
        val tunDescriptor = if (tunFd > 0) {
            XrayTunFileDescriptor(
                fd = tunFd,
                packetFormat = XrayTunFdPacketFormat.RawIp,
                closePolicy = XrayTunFdClosePolicy.Borrowed,
            )
        } else {
            null
        }
        val effectiveMtu = if (tunFd > 0) supportedTunMtu(tunMtu) else XrayTunInterface.MTU
        val created = XrayCore.create(
            configJson = prepared,
            vpnService = vpnService,
            tunFileDescriptor = tunDescriptor,
            tunRuntimeProfile = XrayTunRuntimeProfile.Mobile,
            geodataSearchDirectory = assets,
            geodataSearchPolicy = XrayGeodataSearchPolicy.Exclusive,
            tunMtu = effectiveMtu,
        )
        try {
            created.start()
        } catch (e: Throwable) {
            runCatching { created.close() }
            throw e
        }
        lastUpBytes = 0L
        lastDownBytes = 0L
        hasTun = tunFd > 0
        primaryOutboundTag = XrayRustConfig.primaryProxyTag(prepared)
        core = created
        lastError = null
    }.onFailure { err ->
        val formatted = formatError((err.cause ?: err).message)
        lastError = formatted
        android.util.Log.e("RVC", "xray-rust start failed: $formatted")
    }

    private fun formatError(raw: String?): String {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return "неизвестная ошибка"
        val counts = LinkedHashMap<String, Int>()
        text.split(';').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            counts[part] = (counts[part] ?: 0) + 1
        }
        return counts.entries.joinToString("; ") { (msg, n) -> if (n > 1) "$msg (×$n)" else msg }
    }

    @Synchronized
    fun stop() {
        val current = core ?: return
        core = null
        hasTun = false
        primaryOutboundTag = null
        lastUpBytes = 0L
        lastDownBytes = 0L
        runCatching { current.stop() }
        runCatching { current.close() }
    }

    /** Байты (вверх, вниз) с прошлого вызова: в VPN без JSON через `stats()`, в Прокси — через `outboundAccountingSnapshot()`. */
    @Synchronized
    fun takeTraffic(): Pair<Long, Long>? {
        val current = core ?: return null
        val totals = if (hasTun) {
            runCatching { current.stats() }.getOrNull()?.let { it.uplinkBytes to it.downlinkBytes }
        } else {
            runCatching { current.outboundAccountingSnapshot() }.getOrNull()?.let { snapshot ->
                var up = 0L
                var down = 0L
                for (entry in snapshot.outbounds) {
                    up += entry.uplinkBytes + (entry.activeUplinkBytes ?: 0L)
                    down += entry.downlinkBytes + (entry.activeDownlinkBytes ?: 0L)
                }
                up to down
            }
        } ?: return null
        val upDelta = (totals.first - lastUpBytes).coerceAtLeast(0L)
        val downDelta = (totals.second - lastDownBytes).coerceAtLeast(0L)
        lastUpBytes = totals.first
        lastDownBytes = totals.second
        return upDelta to downDelta
    }

    /** Задержка через запущенное ядро (прямой HTTP(S) GET через активный outbound), -1 если не прошёл. */
    fun measureRunning(url: String): Long {
        val current = core ?: return -1L
        return runCatching {
            val result = current.probeOutboundUrl(url = url, timeoutMs = MEASURE_TIMEOUT_MS, outboundTag = primaryOutboundTag)
            if (result.isReachable) result.delayMs ?: -1L else -1L
        }.getOrDefault(-1L)
    }

    /**
     * Задержка через временный экземпляр xray-rust без TUN и локальных портов.
     * Возвращает `null`, если `xray-rust` не смог принять конфигурацию (повод для fallback на Xray-core),
     * и `-1L`, если сервер не ответил.
     */
    fun measureDelayOrNull(config: String, url: String): Long? {
        if (!isAvailable) return null
        val prepared = XrayRustConfig.prepare(config, forTest = true)
        val tag = XrayRustConfig.primaryProxyTag(prepared)
        val assets = geodataDir?.takeIf { it.isDirectory }
        var probe: XrayCore? = null
        val prevPriority = runCatching { android.os.Process.getThreadPriority(android.os.Process.myTid()) }.getOrNull()
        runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
        return try {
            probe = XrayCore.create(
                configJson = prepared,
                geodataSearchDirectory = assets,
                geodataSearchPolicy = XrayGeodataSearchPolicy.Exclusive,
            )
            probe.start()
            val result = try {
                probe.probeOutboundUrl(url = url, timeoutMs = MEASURE_TIMEOUT_MS, outboundTag = tag)
            } catch (_: Throwable) {
                return -1L
            }
            if (result.isReachable) result.delayMs ?: -1L else -1L
        } catch (err: Throwable) {
            android.util.Log.e("RVC", "xray-rust probe config rejected: ${formatError((err.cause ?: err).message)}")
            null
        } finally {
            runCatching { probe?.stop() }
            runCatching { probe?.close() }
            prevPriority?.let { p -> runCatching { android.os.Process.setThreadPriority(p) } }
        }
    }

    fun measureDelay(config: String, url: String): Long = measureDelayOrNull(config, url) ?: -1L

    /** Отдельный экземпляр xray-rust с SOCKS-входом без TUN (для ProbeProxy: HEAD-пинг и загрузка подписки). */
    fun startProbe(config: String): XrayCore? {
        if (!isAvailable) return null
        val prepared = XrayRustConfig.prepare(config, forTest = false)
        val assets = geodataDir?.takeIf { it.isDirectory }
        var probe: XrayCore? = null
        return try {
            probe = XrayCore.create(
                configJson = prepared,
                geodataSearchDirectory = assets,
                geodataSearchPolicy = XrayGeodataSearchPolicy.Exclusive,
            )
            probe.start()
            probe
        } catch (err: Throwable) {
            android.util.Log.e("RVC", "xray-rust socks probe rejected: ${formatError((err.cause ?: err).message)}")
            runCatching { probe?.close() }
            null
        }
    }

    fun stopProbe(probe: XrayCore?) {
        val current = probe ?: return
        runCatching { current.stop() }
        runCatching { current.close() }
    }
}
