package app.rvc.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.rvc.ui.glass.LocalGlassTilt
import app.rvc.ui.theme.Rvc
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private val darkLights = listOf(Color(0xFFF6CF94), Color(0xFF9AD3BF), Color(0xFFEFAEB6))
private val lightLights = listOf(Color(0xFF97601D), Color(0xFF346B5A), Color(0xFFA04557))
internal const val NEW_YEAR_GARLAND_KEY = "new-year-garland"
private const val UPDATE_INTERVAL_MS = 50L

private data class SnowParticle(
    val x: Float,
    val phase: Float,
    val speed: Float,
    val size: Float,
)

internal fun animationScales(context: Context): Flow<Float> = callbackFlow {
    val resolver = context.contentResolver
    val power = context.getSystemService(PowerManager::class.java)
    val setting = Settings.Global.ANIMATOR_DURATION_SCALE
    fun currentScale() = if (power.isPowerSaveMode) 0f else Settings.Global.getFloat(resolver, setting, 1f)
    val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            trySend(currentScale())
        }
    }
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { trySend(currentScale()) }
    }
    ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
        ContextCompat.RECEIVER_NOT_EXPORTED)
    resolver.registerContentObserver(Settings.Global.getUriFor(setting), false, observer)
    trySend(currentScale())
    awaitClose {
        resolver.unregisterContentObserver(observer)
        context.unregisterReceiver(receiver)
    }
}

/** Декоративная полоса без фокуса, действий и влияния на цвета остального экрана. */
@Composable
internal fun NewYearGarland(listState: LazyListState, television: Boolean = false) {
    val dark = Rvc.colors.dark
    val wire = if (dark) Color(0xFF789485) else Color(0xFF536C60)
    val lights = if (dark) darkLights else lightLights
    val lightReflection = if (dark) Color(0xFFFFF7EA) else Color(0xFFFFEAD0)
    val snow = if (dark) Color(0xFFD6EAFF) else Color(0xFF526780)
    val star = if (dark) Color(0xFFFFDFAB) else Color(0xFF936023)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val tilt = LocalGlassTilt.current
    val elapsedMillis = remember { mutableLongStateOf(0L) }
    LaunchedEffect(lifecycle, listState, context, television) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow {
                !listState.isScrollInProgress && listState.layoutInfo.visibleItemsInfo.any { it.key == NEW_YEAR_GARLAND_KEY }
            }.combine(animationScales(context)) { visible, scale ->
                if (visible) scale else 0f
            }.distinctUntilChanged().collectLatest { scale ->
                if (scale <= 0f) return@collectLatest
                val start = SystemClock.uptimeMillis()
                val previous = elapsedMillis.longValue
                while (true) {
                    delay(UPDATE_INTERVAL_MS)
                    elapsedMillis.longValue = previous + ((SystemClock.uptimeMillis() - start) / scale).toLong()
                }
            }
        }
    }

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.widthIn(max = 840.dp).fillMaxWidth().height(if (television) 62.dp else 48.dp).clipToBounds()
                .drawWithCache {
                    val unit = if (television) 1.28.dp.toPx() else 1.dp.toPx()
                    val xInset = 4 * unit
                    val cableWidth = (size.width - xInset * 2).coerceAtLeast(0f)
                    val bulbCount = (cableWidth / (39 * unit)).toInt().coerceIn(3, 19)
                    val phase = 2 * PI

                    fun cablePoint(fraction: Float): Offset {
                        val sag = sin(phase * fraction).toFloat()
                        return Offset(xInset + cableWidth * fraction, (4 + 7 * sag * sag) * unit)
                    }

                    val cable = Path().apply {
                        moveTo(xInset, 4 * unit)
                        for (step in 1..64) {
                            val point = cablePoint(step / 64f)
                            lineTo(point.x, point.y)
                        }
                    }
                    val anchors = List(bulbCount) { cablePoint((it + 0.5f) / bulbCount) }
                    val bulb = Path().apply {
                        moveTo(-2.1f * unit, 4 * unit)
                        cubicTo(-3.4f * unit, 6 * unit, -4.4f * unit, 8.5f * unit, -4.4f * unit, 11 * unit)
                        cubicTo(-4.4f * unit, 15.8f * unit, 4.4f * unit, 15.8f * unit, 4.4f * unit, 11 * unit)
                        cubicTo(4.4f * unit, 8.5f * unit, 3.4f * unit, 6 * unit, 2.1f * unit, 4 * unit)
                        close()
                    }
                    val random = Random(2026)
                    val particles = List(bulbCount + 5) { index ->
                        SnowParticle(
                            x = 0.04f + (index + random.nextFloat()) * 0.92f / (bulbCount + 5),
                            phase = random.nextFloat(),
                            speed = 0.08f + random.nextFloat() * 0.075f,
                            size = (0.7f + random.nextFloat() * 0.8f) * unit,
                        )
                    }
                    val flake = Path().apply {
                        for (arm in 0..2) {
                            val angle = arm * PI / 3
                            val x = (sin(angle) * 3.2 * unit).toFloat()
                            val y = (sin(angle + PI / 2) * 3.2 * unit).toFloat()
                            moveTo(-x, -y)
                            lineTo(x, y)
                        }
                    }
                    val starShape = Path().apply {
                        moveTo(0f, -4.2f * unit)
                        lineTo(1.1f * unit, -1.1f * unit)
                        lineTo(3.2f * unit, 0f)
                        lineTo(1.1f * unit, 1.1f * unit)
                        lineTo(0f, 4.2f * unit)
                        lineTo(-1.1f * unit, 1.1f * unit)
                        lineTo(-3.2f * unit, 0f)
                        lineTo(-1.1f * unit, -1.1f * unit)
                        close()
                    }
                    val starCount = (bulbCount / 2).coerceAtLeast(2)

                    val wireStroke = Stroke(1.25f * unit, cap = StrokeCap.Round)
                    val flakeStroke = Stroke(0.75f * unit, cap = StrokeCap.Round)
                    val bulbCenter = Offset(0f, 10f * unit)
                    val haloRadius = 10f * unit
                    val halos = lights.map { color ->
                        Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), bulbCenter, haloRadius)
                    }

                    onDrawBehind {
                        val offset = tilt?.value ?: Offset.Zero
                        val seconds = elapsedMillis.longValue / 1000.0
                        for ((index, particle) in particles.withIndex()) {
                            val progress = ((particle.phase + seconds * particle.speed) % 1.0).toFloat()
                            val alpha = sin(PI * progress).toFloat() * if (dark) 0.48f else 0.42f
                            val depth = particle.size / unit
                            val x = particle.x * size.width + (sin(seconds * 0.8 + index).toFloat() * 6 + offset.x * 11 * depth) * unit
                            val y = 3 * unit + progress * (size.height - 6 * unit) + offset.y * 4 * depth * unit
                            if (index % 5 == 0) {
                                translate(x, y) {
                                    rotate((seconds * 12 + index * 17).rem(360).toFloat(), pivot = Offset.Zero) {
                                        drawPath(flake, snow, alpha = alpha, style = flakeStroke)
                                    }
                                }
                            } else {
                                drawCircle(snow, particle.size, Offset(x, y), alpha = alpha)
                            }
                        }
                        repeat(starCount) { index ->
                            val fraction = (index + 0.65f) / starCount
                            val x = xInset + fraction * cableWidth
                            val y = size.height - (8 + index % 2 * 5) * unit
                            val shine = (0.5 + sin(seconds * 1.35 + index * 2.4) * 0.5).toFloat()
                            translate(x, y) {
                                drawPath(starShape, star, alpha = 0.24f + shine * 0.35f)
                            }
                        }
                        drawPath(cable, wire, style = wireStroke)
                        for ((index, anchor) in anchors.withIndex()) {
                            val glow = (0.5 + sin(seconds * 1.1 + index * 0.9) * 0.5).toFloat()
                            val color = lerp(lights[index % lights.size], lightReflection, glow * if (dark) 0.48f else 0.24f)
                            val restingAngle = if (index % 2 == 0) 10f else -10f
                            val angle = restingAngle - offset.x * 13f + sin(seconds * 1.2 + index * 0.9).toFloat() * 4
                            translate(anchor.x, anchor.y) {
                                rotate(angle, pivot = Offset.Zero) {
                                    drawCircle(halos[index % halos.size], haloRadius, bulbCenter,
                                        alpha = (0.08f + glow * 0.48f) * if (dark) 1f else 0.65f)
                                    drawPath(bulb, color, alpha = 0.74f + glow * 0.26f)
                                    drawRoundRect(
                                        wire,
                                        topLeft = Offset(-2.25f * unit, 1.25f * unit),
                                        size = Size(4.5f * unit, 3.6f * unit),
                                        cornerRadius = CornerRadius(unit),
                                    )
                                    drawLine(
                                        lightReflection,
                                        Offset(-1.65f * unit, 8.5f * unit),
                                        Offset(-2.05f * unit, 10.75f * unit),
                                        strokeWidth = unit,
                                        cap = StrokeCap.Round,
                                        alpha = 0.55f + glow * 0.4f,
                                    )
                                }
                            }
                        }
                    }
                },
        )
    }
}
