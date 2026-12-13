package app.rvc.vpn

/** The status notification needs fewer counter reads after several empty samples. */
internal class NotificationTrafficPolling {
    companion object {
        const val NORMAL_MS = 3_000L
        private const val IDLE_MS = 15_000L
        private const val EMPTY_SAMPLES = 3
    }

    private var empty = 0

    fun reset() { empty = 0 }

    fun nextInterval(up: Long, down: Long): Long {
        empty = if (up == 0L && down == 0L) (empty + 1).coerceAtMost(EMPTY_SAMPLES) else 0
        return if (empty == EMPTY_SAMPLES) IDLE_MS else NORMAL_MS
    }
}
