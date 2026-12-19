package app.rvc.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import app.rvc.BuildConfig
import app.rvc.core.model.ProxyNode
import app.rvc.data.Hwid
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Клиент процесса `:veil` ([VeilService]) для запуска локального моста Veil (SOCKS5),
 * замера задержки VWP/1 и получения версии библиотеки.
 */
object VeilEngine {
    private val activeHandles = CopyOnWriteArraySet<Long>()
    private val activeCalls = AtomicInteger(0)
    private val idleReleaser = Executors.newSingleThreadScheduledExecutor {
        Thread(it, "rvc-veil-idle").apply { isDaemon = true }
    }
    private var pendingRelease: ScheduledFuture<*>? = null
    @Volatile private var vpnHandle: Long = -1L
    @Volatile private var remote: VeilApi? = null
    @Volatile private var remoteBinder: IBinder? = null
    private var connection: ServiceConnection? = null

    val isRunning: Boolean get() = vpnHandle > 0L

    @Synchronized
    private fun cancelIdleRelease() {
        pendingRelease?.cancel(false)
        pendingRelease = null
    }

    @Synchronized
    private fun scheduleIdleRelease(context: Context, delayMs: Long = 5_000L) {
        if (activeHandles.isNotEmpty() || activeCalls.get() > 0 || connection == null) return
        pendingRelease?.cancel(false)
        val appCtx = context.applicationContext
        pendingRelease = idleReleaser.schedule({
            synchronized(this@VeilEngine) {
                if (activeHandles.isEmpty() && activeCalls.get() == 0) release(appCtx)
            }
        }, delayMs, TimeUnit.MILLISECONDS)
    }

    @Synchronized
    private fun bind(context: Context): VeilApi {
        cancelIdleRelease()
        remote?.takeIf { remoteBinder?.isBinderAlive == true }?.let { return it }
        val ready = CountDownLatch(1)
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder) {
                remoteBinder = service
                remote = VeilApi.proxy(service)
                ready.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                remote = null
                remoteBinder = null
                vpnHandle = -1L
                activeHandles.clear()
            }
        }
        connection?.let { old -> runCatching { context.applicationContext.unbindService(old) } }
        val flags = Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT
        check(context.applicationContext.bindService(Intent(context, VeilService::class.java), conn, flags)) {
            "не удалось запустить процесс Veil"
        }
        connection = conn
        check(ready.await(5, TimeUnit.SECONDS)) { "процесс Veil не ответил" }
        return remote ?: error("процесс Veil не ответил")
    }

    private fun deviceName(): String {
        val raw = "${Hwid.deviceModel} · Android ${Build.VERSION.RELEASE} · RVC ${BuildConfig.VERSION_NAME}"
        var s = raw
        while (s.toByteArray(Charsets.UTF_8).size > 64 && s.isNotEmpty()) {
            s = s.dropLast(1)
        }
        return s
    }

    fun version(context: Context): String? {
        activeCalls.incrementAndGet()
        cancelIdleRelease()
        return try {
            runCatching { bind(context).version() }.getOrNull()
        } finally {
            if (activeCalls.decrementAndGet() == 0 && activeHandles.isEmpty()) scheduleIdleRelease(context)
        }
    }

    fun start(
        context: Context,
        node: ProxyNode,
        user: String,
        pass: String,
        forVpn: Boolean = true,
    ): Result<Pair<Long, Int>> {
        activeCalls.incrementAndGet()
        cancelIdleRelease()
        return try {
            runCatching {
                if (forVpn) stopVpn(context)
                val api = bind(context)
                val info = api.start(
                    node.raw,
                    node.params["veil_node"].orEmpty(),
                    Hwid.get(context),
                    deviceName(),
                    user,
                    pass,
                )
                check(info.handle > 0L && info.port > 0) {
                    info.error ?: "Veil не запустился (код ${info.handle})"
                }
                activeHandles.add(info.handle)
                if (forVpn) vpnHandle = info.handle
                info.handle to info.port
            }
        } finally {
            if (activeCalls.decrementAndGet() == 0 && activeHandles.isEmpty()) scheduleIdleRelease(context)
        }
    }

    fun delay(context: Context, node: ProxyNode, url: String): Long {
        activeCalls.incrementAndGet()
        cancelIdleRelease()
        return try {
            runCatching {
                bind(context).delay(
                    node.raw,
                    node.params["veil_node"].orEmpty(),
                    Hwid.get(context),
                    deviceName(),
                    url,
                )
            }.getOrDefault(-1L)
        } finally {
            if (activeCalls.decrementAndGet() == 0 && activeHandles.isEmpty()) scheduleIdleRelease(context)
        }
    }

    fun stop(context: Context, handle: Long) {
        if (handle <= 0L) return
        activeHandles.remove(handle)
        if (vpnHandle == handle) vpnHandle = -1L
        runCatching { remote?.stop(handle) }
        if (activeHandles.isEmpty() && activeCalls.get() == 0) release(context)
    }

    fun stopVpn(context: Context) {
        val h = vpnHandle
        vpnHandle = -1L
        if (h > 0L) {
            activeHandles.remove(h)
            runCatching { remote?.stop(h) }
        }
        if (activeHandles.isEmpty() && activeCalls.get() == 0) release(context)
    }

    fun stopAll(context: Context) {
        vpnHandle = -1L
        activeHandles.clear()
        runCatching { remote?.stopAll() }
        release(context)
    }

    @Synchronized
    private fun release(context: Context) {
        cancelIdleRelease()
        connection?.let { runCatching { context.applicationContext.unbindService(it) } }
        connection = null
        remote = null
        remoteBinder = null
    }
}
