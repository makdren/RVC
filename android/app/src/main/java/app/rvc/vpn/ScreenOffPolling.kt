package app.rvc.vpn

/** Schedules monitoring only. The tunnel processes traffic independently of these samples. */
internal class ScreenOffPolling {
    companion object {
        const val IDLE_GRACE_MS = 10_000L
        private const val ACTIVE_SAMPLE_MS = 30_000L
        private const val ACTIVE_CHECK_MS = 5 * 60_000L
        private const val QUIET_CHECK_MS = 15 * 60_000L
    }

    private var needsBaseline = true
    var quiet = false
        private set

    fun nextSampleDelay(traffic: Pair<Long, Long>?, transportOverheadBytes: Long = 0L): Long {
        if (needsBaseline) {
            needsBaseline = false
            return IDLE_GRACE_MS
        }
        quiet = traffic != null &&
            traffic.first <= transportOverheadBytes && traffic.second <= transportOverheadBytes
        return when {
            quiet -> QUIET_CHECK_MS
            traffic == null -> ACTIVE_CHECK_MS
            else -> ACTIVE_SAMPLE_MS
        }
    }

    fun checkDelay(failures: Int, stalled: Boolean): Long = when {
        stalled -> 120_000L
        failures > 0 -> 30_000L
        quiet -> QUIET_CHECK_MS
        else -> ACTIVE_CHECK_MS
    }
}
