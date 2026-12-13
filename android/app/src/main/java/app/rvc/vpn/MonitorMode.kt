package app.rvc.vpn

internal enum class MonitorMode(val trafficInterval: Long, val checkInterval: Long) {
    SCREEN_OFF(0L, 0L),
    HEALTH_ONLY(Long.MAX_VALUE, 3 * 60_000L),
    NOTIFICATION(NotificationTrafficPolling.NORMAL_MS, 3 * 60_000L),
    HOTSPOT(NotificationTrafficPolling.NORMAL_MS, 3 * 60_000L),
    MAIN_SCREEN(1_000L, 60_000L);

    fun firstTrafficDeadline(now: Long): Long =
        if (this == HEALTH_ONLY) Long.MAX_VALUE else now + trafficInterval

    companion object {
        fun select(interactive: Boolean, observers: Int, hotspot: Boolean, showSpeed: Boolean): MonitorMode = when {
            interactive && observers > 0 -> MAIN_SCREEN
            hotspot -> HOTSPOT
            !interactive -> SCREEN_OFF
            showSpeed -> NOTIFICATION
            else -> HEALTH_ONLY
        }
    }
}
