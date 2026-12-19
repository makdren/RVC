package app.rvc.engine

/**
 * JNI-интерфейс к libveil-go.so (клиентский мост VWP/1).
 * Загружается только в изолированном процессе `:veil` ([VeilService]), чтобы второй
 * рантайм Go не конфликтовал с libgojni.so из Xray-core.
 */
object VeilNative {
    val isAvailable: Boolean = try {
        System.loadLibrary("veil-go")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    @JvmStatic external fun nativeStart(
        link: String,
        nodeId: String,
        deviceId: String,
        deviceName: String,
        user: String,
        pass: String,
    ): Long

    @JvmStatic external fun nativePort(handle: Long): Int

    @JvmStatic external fun nativeStop(handle: Long)

    @JvmStatic external fun nativeStopAll()

    @JvmStatic external fun nativeDelay(
        link: String,
        nodeId: String,
        deviceId: String,
        deviceName: String,
        url: String,
    ): Long

    @JvmStatic external fun nativeStatus(handle: Long): String

    @JvmStatic external fun nativeLastError(): String

    @JvmStatic external fun nativeVersion(): String
}
