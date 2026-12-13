package app.rvc.engine

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhitelistSampleTest {
    @Test fun rapidArrivalOfFirstBytesDoesNotHideSlowBody() {
        var now = 0L
        var reads = 0
        val source = object : InputStream() {
            override fun read(): Int = error("Expected buffered reading")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                now += if (reads++ == 0) 10 else 1_000
                return length
            }
        }
        val sample = readWhitelistSample(source, 4_000L, { now }) { true }
        assertEquals(WhitelistSample.Speed(8_192), sample)
        assertEquals(3, reads)
    }

    @Test fun aPauseAfterWarmupIsDetected() {
        var reads = 0
        val source = object : InputStream() {
            override fun read(): Int = error("Expected buffered reading")
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (reads++ > 0) throw SocketTimeoutException()
                return length
            }
        }
        assertEquals(WhitelistSample.Stalled, readWhitelistSample(source, 4_000, { 0 }) { true })
    }

    @Test fun undersizedResponseIsNotEvidenceAndReadingStopsAtTheByteLimit() {
        val short = ByteArrayInputStream(ByteArray(15_000))
        assertEquals(WhitelistSample.Unusable, readWhitelistSample(short, 4_000, { 0 }) { true })
        val long = ByteArrayInputStream(ByteArray(2 * WHITELIST_SAMPLE_BYTES))
        readWhitelistSample(long, 4_000, { 0 }) { true }
        assertEquals(WHITELIST_SAMPLE_BYTES, long.available())
    }

    @Test fun comparesTwoForeignSitesWithAWorkingControl() {
        val fast = WhitelistSample.Speed(300 * 1024L)
        val slow = WhitelistSample.Speed(16 * 1024L)
        assertEquals(WhitelistState.OPEN, whitelistConclusion(listOf(slow), listOf(fast, fast)))
        assertEquals(WhitelistState.WHITELIST, whitelistConclusion(listOf(fast), listOf(slow, WhitelistSample.Stalled)))
        assertNull(whitelistConclusion(listOf(slow), listOf(slow, WhitelistSample.Stalled)))
        assertNull(whitelistConclusion(listOf(fast), listOf(fast, slow)))
        assertNull(whitelistConclusion(listOf(fast), listOf(slow, WhitelistSample.Unusable)))
        assertNull(whitelistConclusion(listOf(fast), listOf(slow)))
    }
}
