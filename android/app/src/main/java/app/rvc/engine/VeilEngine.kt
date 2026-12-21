package app.rvc.engine

import android.content.Context
import android.os.Build
import app.rvc.BuildConfig
import app.rvc.core.model.ProxyNode
import app.rvc.data.Hwid
import app.rvc.net.RustNet
import app.rvc.net.VeilStartRequest
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Клиент встроенного в librvcnet.so ядра Veil (VWP/1):
 * запуск локального SOCKS5-моста, замер задержки и получение версии.
 */
object VeilEngine {
    private val activeHandles = CopyOnWriteArraySet<Long>()
    @Volatile private var vpnHandle: Long = -1L

    val isRunning: Boolean get() = vpnHandle > 0L

    private fun deviceName(): String {
        val raw = "${Hwid.deviceModel} · Android ${Build.VERSION.RELEASE} · RVC ${BuildConfig.VERSION_NAME}"
        var s = raw
        while (s.toByteArray(Charsets.UTF_8).size > 64 && s.isNotEmpty()) {
            s = s.dropLast(1)
        }
        return s
    }

    fun version(context: Context): String? {
        val _unused = context
        return RustNet.veilVersion
    }

    fun start(
        context: Context,
        node: ProxyNode,
        user: String,
        pass: String,
        forVpn: Boolean = true,
    ): Result<Pair<Long, Int>> = runCatching {
        if (forVpn) stopVpn(context)
        val reply = RustNet.veilStart(
            VeilStartRequest(
                link = node.raw,
                node = node.params["veil_node"].orEmpty(),
                deviceId = Hwid.get(context),
                deviceName = deviceName(),
                user = user,
                pass = pass,
                mobileLimits = true,
            ),
        )
        check(reply.ok && reply.handle > 0L && reply.port > 0) {
            reply.error ?: "Veil не запустился"
        }
        activeHandles.add(reply.handle)
        if (forVpn) vpnHandle = reply.handle
        reply.handle to reply.port
    }

    fun delay(context: Context, node: ProxyNode, url: String): Long =
        RustNet.veilDelay(
            link = node.raw,
            node = node.params["veil_node"].orEmpty(),
            deviceId = Hwid.get(context),
            deviceName = deviceName(),
            url = url,
        )

    fun stop(context: Context, handle: Long) {
        val _unused = context
        if (handle <= 0L) return
        activeHandles.remove(handle)
        if (vpnHandle == handle) vpnHandle = -1L
        RustNet.veilStop(handle)
    }

    fun stopVpn(context: Context) {
        val _unused = context
        val h = vpnHandle
        vpnHandle = -1L
        if (h > 0L) {
            activeHandles.remove(h)
            RustNet.veilStop(h)
        }
    }

    fun stopAll(context: Context) {
        val _unused = context
        vpnHandle = -1L
        activeHandles.clear()
        RustNet.veilStopAll()
    }
}
