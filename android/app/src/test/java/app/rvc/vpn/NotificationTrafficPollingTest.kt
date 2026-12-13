package app.rvc.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationTrafficPollingTest {
    @Test fun idleNotificationReadsCountersSixTimesInFirstMinute() {
        val polling = NotificationTrafficPolling()
        var next = NotificationTrafficPolling.NORMAL_MS
        var samples = 0
        while (next <= 60_000L) {
            samples++
            next += polling.nextInterval(0, 0)
        }
        assertEquals(6, samples)
    }

    @Test fun activityOrModeChangeRestoresNormalCadence() {
        val polling = NotificationTrafficPolling()
        for ((up, down) in listOf(1L to 0L, 0L to 1L)) {
            repeat(3) { polling.nextInterval(0, 0) }
            assertEquals(3_000L, polling.nextInterval(up, down))
        }
        repeat(3) { polling.nextInterval(0, 0) }
        polling.reset()
        assertEquals(3_000L, polling.nextInterval(0, 0))
    }
}
