package app.rvc.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class MonitorModeTest {
    @Test fun noIndependentCounterPollWhenSpeedIsHidden() {
        val mode = MonitorMode.select(interactive = true, observers = 0, hotspot = false, showSpeed = false)
        assertEquals(MonitorMode.HEALTH_ONLY, mode)
        assertEquals(Long.MAX_VALUE, mode.firstTrafficDeadline(10_000L))
        assertEquals(MonitorMode.NOTIFICATION.checkInterval, mode.checkInterval)
    }

    @Test fun enabledNotificationOrVisibleStatsKeepsLiveSampling() {
        val notification = MonitorMode.select(interactive = true, observers = 0, hotspot = false, showSpeed = true)
        val app = MonitorMode.select(interactive = true, observers = 1, hotspot = false, showSpeed = false)
        assertEquals(MonitorMode.NOTIFICATION, notification)
        assertEquals(MonitorMode.MAIN_SCREEN, app)
    }

    @Test fun keepsNormalMonitoringWithScreenOffAndHotspotOn() {
        val mode = MonitorMode.select(interactive = false, observers = 0, hotspot = true, showSpeed = false)
        assertEquals(MonitorMode.HOTSPOT, mode)
        assertEquals(MonitorMode.NOTIFICATION.trafficInterval, mode.trafficInterval)
        assertEquals(MonitorMode.NOTIFICATION.checkInterval, mode.checkInterval)
    }

    @Test fun screenOffSavingsReturnWhenSharingEnds() {
        assertEquals(MonitorMode.SCREEN_OFF, MonitorMode.select(interactive = false, observers = 1, hotspot = false, showSpeed = false))
    }

    @Test fun visibleTrafficKeepsTheFastRefreshWhileSharing() {
        assertEquals(MonitorMode.MAIN_SCREEN, MonitorMode.select(interactive = true, observers = 1, hotspot = true, showSpeed = true))
    }
}
