package app.rvc.engine

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.Proxy
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection

enum class WhitelistState { UNKNOWN, CHECKING, OPEN, WHITELIST, OFFLINE, UNAVAILABLE }

/** Проверка доступности сайтов через одну конкретную сеть провайдера. */
object WhitelistDetector {
    internal const val REFRESH_INTERVAL_MS = 15 * 60_000L
    private const val RETRY_INTERVAL_MS = 60_000L
    private const val CACHE_MS = 3 * 60_000L
    private const val CHECK_TIMEOUT_MS = 4_000L
    private const val CONNECT_TIMEOUT_MS = 1_800
    private const val READ_TIMEOUT_MS = 1_300
    private val targets = listOf(
        Target("https://yandex.ru/pogoda/ru/moscow", control = true),
        Target("https://www.gstatic.com/webp/gallery/2.jpg", control = false),
        Target("https://cloud.cybershoke.net/img/maps/2/bhop_emevaelx3.jpg", control = false, delayMs = 200),
        Target("https://www.gosuslugi.ru/", control = true, delayMs = 400),
    )
    private val transports = listOf(
        NetworkCapabilities.TRANSPORT_WIFI,
        NetworkCapabilities.TRANSPORT_CELLULAR,
        NetworkCapabilities.TRANSPORT_ETHERNET,
        NetworkCapabilities.TRANSPORT_BLUETOOTH,
    )
    private data class Target(val url: String, val control: Boolean, val delayMs: Long = 0)

    private val mutex = Mutex()
    private val _state = MutableStateFlow(WhitelistState.UNKNOWN)
    val state = _state.asStateFlow()
    private var checkedAt = 0L
    private var checkedNetwork: Network? = null

    @Suppress("DEPRECATION") // Для API 26+ нужен список сетей, если активной сетью является VPN.
    private fun directNetwork(manager: ConnectivityManager): Network? {
        val active = manager.activeNetwork
        val activeCaps = active?.let(manager::getNetworkCapabilities)
        if (activeCaps?.isDirectInternet() == true) return active

        val direct = manager.allNetworks.mapNotNull { network ->
            val caps = manager.getNetworkCapabilities(network)
            if (caps?.isDirectInternet() == true) network to caps else null
        }
        if (direct.size <= 1) return direct.singleOrNull()?.first
        // Android может указать транспорт нижележащей сети в возможностях VPN.
        // При нескольких совпадениях статус для конкретной сети определить нельзя.
        return direct.singleOrNull { (_, caps) ->
            transports.any { caps.hasTransport(it) && activeCaps?.hasTransport(it) == true }
        }?.first
    }

    private fun NetworkCapabilities.isDirectInternet() =
        hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
            !hasTransport(NetworkCapabilities.TRANSPORT_VPN)

    // Блокирующие сетевые операции имеют собственный таймаут, а число потоков ограничено.
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(4))

    private fun probe(network: Network, target: Target, deadline: Long) = io.async {
        delay(target.delayMs)
        val sample = try {
            val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1).toInt()
            val connection = network.openConnection(URL(target.url), Proxy.NO_PROXY) as HttpsURLConnection
            try {
                connection.connectTimeout = minOf(CONNECT_TIMEOUT_MS, remaining)
                connection.readTimeout = minOf(READ_TIMEOUT_MS, remaining)
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.setRequestProperty("User-Agent", "RVC")
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.setRequestProperty("Range", "bytes=0-${WHITELIST_SAMPLE_BYTES - 1}")
                val status = connection.responseCode
                val validResponse = status == 200 ||
                    (status == 206 && connection.getHeaderField("Content-Range")?.startsWith("bytes 0-") == true)
                // Зарубежные пробы — изображения. HTML-заглушка не подтверждает доступ к файлу.
                val expectedType = if (target.control) "text/html" else "image/"
                val validType = connection.contentType?.startsWith(expectedType, ignoreCase = true) == true
                if (!validResponse || !validType) WhitelistSample.Unusable
                else connection.inputStream.use { readWhitelistSample(it, deadline - 100, SystemClock::elapsedRealtime) { isActive } }
            } finally {
                connection.disconnect()
            }
        } catch (_: SocketTimeoutException) {
            WhitelistSample.Stalled
        } catch (_: SocketException) {
            WhitelistSample.Stalled
        } catch (_: UnknownHostException) {
            WhitelistSample.Stalled
        } catch (_: IOException) {
            WhitelistSample.Unusable
        } catch (_: SecurityException) {
            WhitelistSample.Unusable
        }
        target to sample
    }

    private suspend fun measure(network: Network): WhitelistState {
        val deadline = SystemClock.elapsedRealtime() + CHECK_TIMEOUT_MS
        val pending = targets.map { probe(network, it, deadline) }.toMutableList()
        val controls = mutableListOf<WhitelistSample>()
        val foreign = mutableListOf<WhitelistSample>()
        return try {
            withTimeoutOrNull(CHECK_TIMEOUT_MS) {
                while (pending.isNotEmpty()) {
                    val done = select { pending.forEach { request -> request.onAwait { request } } }
                    pending.remove(done)
                    val (target, sample) = done.await()
                    (if (target.control) controls else foreign).add(sample)
                    whitelistConclusion(controls, foreign)?.let { return@withTimeoutOrNull it }
                }
                WhitelistState.UNAVAILABLE
            } ?: WhitelistState.UNAVAILABLE
        } finally {
            pending.forEach { it.cancel() }
        }
    }

    suspend fun check(manager: ConnectivityManager, force: Boolean = false): WhitelistState = mutex.withLock {
        val network = directNetwork(manager)
        if (network == null) {
            checkedNetwork = null
            val result = if (manager.activeNetwork == null) WhitelistState.OFFLINE else WhitelistState.UNAVAILABLE
            _state.value = result
            return result
        }
        val cached = _state.value
        val maxCacheAge = when (cached) {
            WhitelistState.OPEN, WhitelistState.WHITELIST -> CACHE_MS
            WhitelistState.OFFLINE, WhitelistState.UNAVAILABLE -> RETRY_INTERVAL_MS
            else -> 0L
        }
        if (!force && network == checkedNetwork && SystemClock.elapsedRealtime() - checkedAt < maxCacheAge) {
            return cached
        }

        _state.value = WhitelistState.CHECKING
        val result = measure(network)
        checkedAt = SystemClock.elapsedRealtime()
        checkedNetwork = network
        _state.value = if (directNetwork(manager) == network) result else WhitelistState.UNAVAILABLE
        return _state.value
    }
}
