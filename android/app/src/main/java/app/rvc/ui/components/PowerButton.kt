package app.rvc.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.rvc.ui.glass.GlassStyle
import app.rvc.ui.glass.liquidGlass
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcMotion

enum class PowerState { OFF, CONNECTING, ON, ERROR }

@Composable
/** [halo] — поле вокруг кнопки под свечение при подключении. */
fun PowerButton(state: PowerState, onClick: () -> Unit, modifier: Modifier = Modifier, diameter: Dp = 184.dp, halo: Dp = 56.dp) {
    val c = Rvc.colors
    val still = reducedMotion()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val motion = !still && lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    val on = state == PowerState.ON
    val ring = animateColorAsState(
        when (state) {
            PowerState.ON -> c.connected
            PowerState.CONNECTING -> c.accent
            PowerState.ERROR -> c.danger
            PowerState.OFF -> c.text.copy(alpha = 0.18f)
        },
        if (motion) RvcMotion.medium() else snap(),
        label = "ring",
    )
    val iconTint by animateColorAsState(if (on) c.connected else if (state == PowerState.ERROR) c.danger else c.text,
        if (motion) RvcMotion.medium() else snap(), label = "icon")
    val glow = animateFloatAsState(if (on) 1f else 0f, if (motion) RvcMotion.medium() else snap(), label = "glow")
    val ripple = remember { Animatable(1f) }
    var wasOn by remember { mutableStateOf(on) }
    LaunchedEffect(on, motion) {
        val started = on && !wasOn
        wasOn = on
        ripple.snapTo(if (started && motion) 0f else 1f)
        if (started && motion) ripple.animateTo(1f, RvcMotion.feedback())
    }

    Box(
        modifier
            .size(diameter + halo)
            .semantics { contentDescription = if (on) "Отключить VPN" else "Подключить VPN" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().drawWithCache {
            val buttonRadius = diameter.toPx() / 2f
            val spread = (size.minDimension / 2f - buttonRadius - 1.dp.toPx()).coerceAtLeast(0f)
            val haloBrush = Brush.radialGradient(
                0f to Color.Transparent,
                0.67f to c.connected.copy(alpha = if (c.dark) 0.36f else 0.23f),
                1f to Color.Transparent,
                radius = size.minDimension / 2f,
            )
            val primaryStroke = Stroke(1.5.dp.toPx())
            val echoStroke = Stroke(0.8.dp.toPx())
            onDrawBehind {
                val brightness = if (motion) glow.value else if (on) 1f else 0f
                if (brightness > 0f) drawCircle(haloBrush, alpha = brightness)
                if (motion && on && spread > 0f) {
                    val phase = ripple.value
                    if (phase < 1f) {
                        drawCircle(c.connected, buttonRadius + spread * phase, alpha = (1f - phase) * 0.64f, style = primaryStroke)
                        val echo = ((phase - 0.22f) / 0.78f).coerceIn(0f, 1f)
                        if (echo > 0f) drawCircle(c.connected, buttonRadius + spread * echo,
                            alpha = (1f - echo) * (echo * 5f).coerceAtMost(1f) * 0.31f, style = echoStroke)
                    }
                }
            }
        })
        Box(
            Modifier
                .size(diameter)
                // Кнопка прокручивается вместе со списком — без захвата фона, иначе линза пересчитывается на каждом кадре.
                .liquidGlass(LocalBackdrop.current, CircleShape, GlassStyle(blur = 10.dp, lensHeight = 26.dp, lensAmount = 30.dp, elevation = 18.dp), sampleBackdrop = false)
                .clip(CircleShape)
                .pressable(scale = 0.95f, haptic = true, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (state == PowerState.CONNECTING && motion) {
                ConnectingArc(ring.value)
            } else {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 3.dp.toPx()
                    val r = size.minDimension / 2 - (diameter * 0.055f).toPx()
                    drawCircle(ring.value, radius = r, style = Stroke(if (on) stroke * 1.4f else stroke))
                }
            }
            Icon(
                Icons.Rounded.PowerSettingsNew,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(diameter * 0.32f),
            )
        }
    }
}

/**
 * Дуга подключения. Бесконечная анимация существует только пока идёт подключение,
 * а значения читаются в фазе рисования — перекомпоновки на каждый кадр нет.
 */
@Composable
private fun ConnectingArc(color: Color) {
    val spin = rememberInfiniteTransition(label = "spin")
    val angle = spin.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "angle")
    val sweep = spin.animateFloat(70f, 150f, infiniteRepeatable(tween(900, easing = RvcMotion.EaseInOut), RepeatMode.Reverse), label = "sweep")
    Canvas(Modifier.fillMaxSize()) {
        val stroke = 3.dp.toPx()
        val r = size.minDimension / 2 - 10.dp.toPx()
        drawArc(
            color = color,
            startAngle = angle.value,
            sweepAngle = sweep.value,
            useCenter = false,
            topLeft = Offset(center.x - r, center.y - r),
            size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}
