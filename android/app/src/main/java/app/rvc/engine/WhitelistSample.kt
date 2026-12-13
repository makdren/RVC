package app.rvc.engine

import java.io.InputStream
import java.net.SocketTimeoutException

internal const val WHITELIST_SAMPLE_BYTES = 64 * 1024
private const val WARMUP_BYTES = 8 * 1024
private const val MIN_SAMPLE_BYTES = 48 * 1024
private const val SAMPLE_WINDOW_MS = 1_500
private const val FAST_BYTES_PER_SECOND = 128 * 1024
private const val CONTROL_BYTES_PER_SECOND = 192 * 1024
private const val SLOW_BYTES_PER_SECOND = 48 * 1024

internal sealed interface WhitelistSample {
    data class Speed(val bytesPerSecond: Long) : WhitelistSample
    data object Stalled : WhitelistSample
    data object Unusable : WhitelistSample
}

internal fun readWhitelistSample(
    input: InputStream,
    deadline: Long,
    now: () -> Long,
    active: () -> Boolean,
): WhitelistSample {
    val buffer = ByteArray(WARMUP_BYTES)
    var bytes = 0
    val bodyStartedAt = now()
    var warmupFinishedAt: Long? = null
    fun speed(at: Long): WhitelistSample {
        val start = warmupFinishedAt ?: return WhitelistSample.Stalled
        if (bytes <= WARMUP_BYTES) return WhitelistSample.Stalled
        return WhitelistSample.Speed((bytes - WARMUP_BYTES) * 1000L / (at - start).coerceAtLeast(1))
    }
    try {
        while (bytes < WHITELIST_SAMPLE_BYTES) {
            if (!active()) return WhitelistSample.Unusable
            val at = now()
            if (at >= deadline || at - (warmupFinishedAt ?: bodyStartedAt) >= SAMPLE_WINDOW_MS) return speed(at)
            val boundary = if (bytes < WARMUP_BYTES) WARMUP_BYTES else WHITELIST_SAMPLE_BYTES
            val count = input.read(buffer, 0, minOf(buffer.size, boundary - bytes))
            if (count <= 0) break
            bytes += count
            if (bytes == WARMUP_BYTES) warmupFinishedAt = now()
        }
    } catch (_: SocketTimeoutException) {
        return WhitelistSample.Stalled
    }
    return if (bytes < MIN_SAMPLE_BYTES) WhitelistSample.Unusable else speed(now())
}

/** Частичные результаты годятся только при согласии двух зарубежных проб. */
internal fun whitelistConclusion(
    controls: List<WhitelistSample>,
    foreign: List<WhitelistSample>,
): WhitelistState? {
    if (foreign.size < 2) return null
    if (foreign.all { it is WhitelistSample.Speed && it.bytesPerSecond >= FAST_BYTES_PER_SECOND }) {
        return WhitelistState.OPEN
    }
    val controlSpeed = controls.filterIsInstance<WhitelistSample.Speed>().maxOfOrNull { it.bytesPerSecond } ?: return null
    if (controlSpeed < CONTROL_BYTES_PER_SECOND) return null
    return WhitelistState.WHITELIST.takeIf {
        foreign.all { sample ->
            when (sample) {
                WhitelistSample.Stalled -> true
                WhitelistSample.Unusable -> false
                is WhitelistSample.Speed -> sample.bytesPerSecond <= minOf(SLOW_BYTES_PER_SECOND.toLong(), controlSpeed / 5)
            }
        }
    }
}
