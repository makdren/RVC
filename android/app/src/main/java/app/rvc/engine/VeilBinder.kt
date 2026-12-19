package app.rvc.engine

import android.os.Binder
import android.os.IBinder
import android.os.Parcel

data class VeilSessionInfo(val handle: Long, val port: Int, val error: String? = null)

/**
 * IPC-протокол между VPN-сервисом / тестером и изолированным процессом `:veil` ([VeilService]).
 * Написан вручную (без AIDL), аналогично [AwgApi].
 */
interface VeilApi {
    fun start(link: String, nodeId: String, deviceId: String, deviceName: String, user: String, pass: String): VeilSessionInfo
    fun stop(handle: Long)
    fun stopAll()
    fun delay(link: String, nodeId: String, deviceId: String, deviceName: String, url: String): Long
    fun version(): String?

    companion object {
        private const val DESCRIPTOR = "app.rvc.engine.VeilApi"
        private const val START = IBinder.FIRST_CALL_TRANSACTION
        private const val STOP = START + 1
        private const val STOP_ALL = START + 2
        private const val DELAY = START + 3
        private const val VERSION = START + 4

        fun stub(impl: VeilApi): Binder = object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                if (code !in START..VERSION) return super.onTransact(code, data, reply, flags)
                data.enforceInterface(DESCRIPTOR)
                reply ?: return false
                reply.writeNoException()
                when (code) {
                    START -> {
                        val info = impl.start(
                            data.readString().orEmpty(),
                            data.readString().orEmpty(),
                            data.readString().orEmpty(),
                            data.readString().orEmpty(),
                            data.readString().orEmpty(),
                            data.readString().orEmpty(),
                        )
                        reply.writeLong(info.handle)
                        reply.writeInt(info.port)
                        reply.writeString(info.error)
                    }
                    STOP -> impl.stop(data.readLong())
                    STOP_ALL -> impl.stopAll()
                    DELAY -> reply.writeLong(
                        impl.delay(
                            data.readString().orEmpty(),
                            data.readString().orEmpty(),
                            data.readString().orEmpty(),
                            data.readString().orEmpty(),
                            data.readString().orEmpty(),
                        ),
                    )
                    VERSION -> reply.writeString(impl.version())
                }
                return true
            }
        }

        fun proxy(binder: IBinder): VeilApi = object : VeilApi {
            private fun <T> call(code: Int, write: Parcel.() -> Unit = {}, read: Parcel.() -> T): T {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.write()
                    binder.transact(code, data, reply, 0)
                    reply.readException()
                    return reply.read()
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }

            override fun start(link: String, nodeId: String, deviceId: String, deviceName: String, user: String, pass: String) =
                call(START, {
                    writeString(link); writeString(nodeId); writeString(deviceId)
                    writeString(deviceName); writeString(user); writeString(pass)
                }) {
                    VeilSessionInfo(readLong(), readInt(), readString())
                }

            override fun stop(handle: Long) = call(STOP, { writeLong(handle) }) { }
            override fun stopAll() = call(STOP_ALL) { }
            override fun delay(link: String, nodeId: String, deviceId: String, deviceName: String, url: String) =
                call(DELAY, {
                    writeString(link); writeString(nodeId); writeString(deviceId); writeString(deviceName); writeString(url)
                }) { readLong() }
            override fun version() = call(VERSION) { readString() }
        }
    }
}
