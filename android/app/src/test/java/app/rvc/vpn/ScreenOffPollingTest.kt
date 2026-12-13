package app.rvc.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenOffPollingTest {
    @Test fun readsBaselineAndWaitsTenSecondsBeforeGoingQuiet() {
        val polling = ScreenOffPolling()
        assertEquals(10_000L, polling.nextSampleDelay(0L to 0L))
        assertFalse(polling.quiet)
        assertEquals(15 * 60_000L, polling.nextSampleDelay(0L to 0L))
        assertTrue(polling.quiet)
        assertEquals(15 * 60_000L, polling.checkDelay(0, stalled = false))
    }

    @Test fun bothDirectionsAndMissingCountersPreventIdleAssumption() {
        val polling = ScreenOffPolling()
        polling.nextSampleDelay(null)
        for (traffic in listOf(1L to 0L, 0L to 1L)) {
            assertEquals(30_000L, polling.nextSampleDelay(traffic))
            assertFalse(polling.quiet)
            assertEquals(5 * 60_000L, polling.checkDelay(0, stalled = false))
        }
        polling.nextSampleDelay(0L to 0L)
        assertEquals(5 * 60_000L, polling.nextSampleDelay(null))
        assertFalse(polling.quiet)
    }

    @Test fun knownFailuresKeepRetryingEvenInQuietMode() {
        val polling = ScreenOffPolling()
        repeat(2) { polling.nextSampleDelay(0L to 0L) }
        assertEquals(30_000L, polling.checkDelay(1, stalled = false))
        assertEquals(30_000L, polling.checkDelay(2, stalled = false))
        assertEquals(120_000L, polling.checkDelay(3, stalled = true))
    }

    @Test fun transportKeepaliveAllowanceDoesNotMaskTransfers() {
        val polling = ScreenOffPolling()
        polling.nextSampleDelay(0L to 0L)
        polling.nextSampleDelay(32L to 64L, transportOverheadBytes = 1024L)
        assertTrue(polling.quiet)
        polling.nextSampleDelay(32L to 16_384L, transportOverheadBytes = 1024L)
        assertFalse(polling.quiet)
    }
}
