package app.rvc.engine

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Изолированный процесс `:veil` для libveil-go.so.
 * Отдельный процесс нужен по той же причине, что и `:awg`: каждый Go-рантайм (Xray, AWG, Veil)
 * должен жить в собственном адресном пространстве.
 */
class VeilService : Service() {
    private val binder = VeilApi.stub(object : VeilApi {
        override fun start(
            link: String,
            nodeId: String,
            deviceId: String,
            deviceName: String,
            user: String,
            pass: String,
        ): VeilSessionInfo {
            if (!VeilNative.isAvailable) {
                return VeilSessionInfo(-100L, -1, "В сборке отсутствует библиотека Veil")
            }
            val handle = VeilNative.nativeStart(link, nodeId, deviceId, deviceName, user, pass)
            if (handle <= 0L) {
                return VeilSessionInfo(-1L, -1, VeilNative.nativeLastError().ifBlank { "Не удалось запустить Veil" })
            }
            val port = VeilNative.nativePort(handle)
            if (port <= 0) {
                VeilNative.nativeStop(handle)
                return VeilSessionInfo(-1L, -1, "Veil не открыл локальный порт")
            }
            return VeilSessionInfo(handle, port, null)
        }

        override fun stop(handle: Long) {
            if (VeilNative.isAvailable && handle > 0L) {
                runCatching { VeilNative.nativeStop(handle) }
            }
        }

        override fun stopAll() {
            if (VeilNative.isAvailable) {
                runCatching { VeilNative.nativeStopAll() }
            }
        }

        override fun delay(
            link: String,
            nodeId: String,
            deviceId: String,
            deviceName: String,
            url: String,
        ): Long = if (VeilNative.isAvailable) VeilNative.nativeDelay(link, nodeId, deviceId, deviceName, url) else -1L

        override fun version(): String? = if (VeilNative.isAvailable) VeilNative.nativeVersion() else null
    })

    override fun onBind(intent: Intent?): IBinder = binder
}
