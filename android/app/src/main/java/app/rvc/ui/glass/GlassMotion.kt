package app.rvc.ui.glass

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.rvc.ui.components.animationScales
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.abs
import kotlin.math.sqrt

internal val LocalGlassTilt = compositionLocalOf<State<Offset>?> { null }

@Composable
internal fun GlassMotion(enabled: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val tilt = remember { mutableStateOf(Offset.Zero) }
    if (enabled) {
        LaunchedEffect(context, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                animationScales(context).map { it > 0f }.distinctUntilChanged().collectLatest { animate ->
                    if (!animate) return@collectLatest
                    try {
                        deviceTilt(context).collect { tilt.value = it }
                    } finally {
                        tilt.value = Offset.Zero
                    }
                }
            }
        }
    }
    CompositionLocalProvider(LocalGlassTilt provides tilt.takeIf { enabled }, content = content)
}

@Suppress("DEPRECATION")
private fun deviceTilt(context: Context) = callbackFlow {
    val manager = context.getSystemService(SensorManager::class.java) ?: run { close(); return@callbackFlow }
    // TYPE_GRAVITY сглажен сенсорным хабом и почти не шумит в покое; акселерометр — запасной вариант.
    val sensor = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: run { close(); return@callbackFlow }
    val displayManager = context.getSystemService(DisplayManager::class.java)
    val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        ?: context.getSystemService(WindowManager::class.java)?.defaultDisplay
    val thread = HandlerThread("rvc-glass-tilt", android.os.Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    val handler = Handler(thread.looper)

    // Оба слушателя (дисплей и датчик) работают на одном потоке handler — синхронизация не нужна.
    var rotation = display?.rotation ?: Surface.ROTATION_0
    val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: rotation
            }
        }
    }
    displayManager?.registerDisplayListener(displayListener, handler)

    var lastRotation = rotation
    var origin: Offset? = null
    var originDepth = 0f
    var filtered = Offset.Zero
    var published = Offset.Zero
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val x = event.values[0] / SensorManager.GRAVITY_EARTH
            val y = event.values[1] / SensorManager.GRAVITY_EARTH
            val depth = event.values[2] / SensorManager.GRAVITY_EARTH
            val orientation = rotation
            if (orientation != lastRotation) {
                lastRotation = orientation
                origin = null
                filtered = Offset.Zero
            }
            val axes = when (orientation) {
                Surface.ROTATION_90 -> Offset(y, x)
                Surface.ROTATION_180 -> Offset(x, -y)
                Surface.ROTATION_270 -> Offset(-y, -x)
                else -> Offset(-x, y)
            }
            val rest = origin ?: axes.also {
                origin = it
                originDepth = depth
            }
            // Projection onto the initial pitch tangent also distinguishes forward and back
            // when the phone starts nearly upright and changes in screen Y alone are small.
            val pitchScale = sqrt(rest.y * rest.y + originDepth * originDepth).coerceAtLeast(0.25f)
            val pitch = (axes.y * originDepth - depth * rest.y) / pitchScale
            val target = Offset((axes.x - rest.x).coerceIn(-1f, 1f), pitch.coerceIn(-1f, 1f))
            filtered += (target - filtered) * 0.18f
            if (abs(filtered.x - published.x) >= 0.008f || abs(filtered.y - published.y) >= 0.008f) {
                published = filtered
                trySend(filtered)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    if (!manager.registerListener(listener, sensor, 25_000, 25_000, handler)) {
        displayManager?.unregisterDisplayListener(displayListener)
        thread.quitSafely()
        close()
        return@callbackFlow
    }
    awaitClose {
        manager.unregisterListener(listener)
        displayManager?.unregisterDisplayListener(displayListener)
        thread.quitSafely()
    }
}

/** Keeps the shader until the angle changes, including during scroll and text redraws. */
internal class RimGlint(
    private val size: Size,
    private val dark: Boolean,
    private val edge: Int = 0,
    private val perimeter: Boolean = false,
) {
    private val color = when {
        dark -> Color(0xFFE6F2FF)
        edge == 0 -> Color(0xFF8898C4)
        else -> Color.White
    }
    private val rimColors = glassRim(dark)
    private var last: Offset? = null
    private var brush: Brush? = null
    private var lastRimTilt: Offset? = null
    private var dynamicRim: Brush? = null

    /**
     * Единый вращающийся градиент всей обводки: в покое совпадает со статическим диагональным ободом
     * (верхний левый → нижний правый), при наклоне плавно поворачивает весь свет по периметру без рывков
     * и без «застывших» неподвижных бликов.
     */
    fun rimAt(tilt: Offset): Brush {
        if (tilt == lastRimTilt && dynamicRim != null) return dynamicRim!!
        lastRimTilt = tilt
        val lx = -0.65f + tilt.x * 1.45f
        val ly = -0.65f + tilt.y * 1.45f
        val len = sqrt(lx * lx + ly * ly).coerceAtLeast(0.001f)
        val nx = lx / len
        val ny = ly / len
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val rx = size.width * 0.55f
        val ry = size.height * 0.55f
        val start = Offset(cx + nx * rx, cy + ny * ry)
        val end = Offset(cx - nx * rx, cy - ny * ry)
        return Brush.linearGradient(rimColors, start = start, end = end).also { dynamicRim = it }
    }

    fun at(tilt: Offset): Brush? {
        if (tilt == last) return brush
        last = tilt
        if (perimeter) {
            brush = perimeterBrush(tilt)
            return brush
        }
        val x = tilt.x.coerceIn(-0.7f, 0.7f)
        val y = tilt.y.coerceIn(-0.7f, 0.7f)
        val strength = sqrt(x * x + y * y).coerceAtMost(0.75f)
        brush = if (strength < 0.005f) null else {
            val centerX = size.width * (0.5f + x * 0.61f)
            val centerY = when {
                edge < 0 -> 0f
                edge > 0 -> size.height
                else -> size.height * (0.50f + y * 0.90f)
            }
            val ramp = (strength / 0.14f).coerceIn(0f, 1f)
            val alpha = if (edge == 0) (0.28f + 0.42f * strength) * ramp
            else (0.58f + edge * y * 0.36f) * strength
            Brush.radialGradient(
                0f to color.copy(alpha = alpha),
                0.46f to color.copy(alpha = alpha * 0.42f),
                1f to color.copy(alpha = 0f),
                center = Offset(centerX, centerY),
                radius = (size.maxDimension * if (edge == 0) 0.65f else 0.32f).coerceAtLeast(1f),
            )
        }
        return brush
    }

    private fun perimeterBrush(tilt: Offset): Brush? {
        val magnitude = sqrt(tilt.x * tilt.x + tilt.y * tilt.y)
        if (magnitude < 0.005f) return null
        val lx = -0.65f + tilt.x * 1.45f
        val ly = -0.65f + tilt.y * 1.45f
        val len = sqrt(lx * lx + ly * ly).coerceAtLeast(0.001f)
        val nx = lx / len
        val ny = ly / len
        // Плавный блик движется по эллипсу вдоль направления света без «перепрыгивания» через углы прямоугольника.
        val highlight = Offset(size.width * (0.5f + 0.50f * nx), size.height * (0.5f + 0.50f * ny))
        val alpha = 0.58f * (magnitude / 0.42f).coerceIn(0f, 1f)
        return Brush.radialGradient(
            0f to color.copy(alpha = alpha),
            0.52f to color.copy(alpha = alpha * 0.42f),
            1f to color.copy(alpha = 0f),
            center = highlight,
            radius = (size.maxDimension * 0.52f).coerceAtLeast(1f),
        )
    }
}
