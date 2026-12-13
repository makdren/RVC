package app.rvc.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.rvc.ui.components.reducedMotion
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcMotion
import app.rvc.ui.theme.RvcType
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.exp

private val pingThreshold = 72.dp
private val pingRevealWidth = 112.dp

@Composable
internal fun SwipePingRow(onPing: () -> Boolean, content: @Composable () -> Unit) {
    val reduced = reducedMotion()
    val onPingState by rememberUpdatedState(onPing)
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thresholdPx = with(density) { pingThreshold.toPx() }
    val limitPx = with(density) { pingRevealWidth.toPx() }
    val offsetState = remember { mutableFloatStateOf(0f) }
    var returnAnimation by remember { mutableStateOf<Job?>(null) }

    // Не читаем offsetState в композиции: строка не перекомпонуется на каждом кадре свайпа,
    // а анимации подложки и пилюли создаются только во время реального жеста.
    val revealed by remember { derivedStateOf { offsetState.floatValue > 0f } }
    val armed by remember(thresholdPx) { derivedStateOf { offsetState.floatValue >= thresholdPx } }

    Box(
        Modifier.fillMaxWidth().clipToBounds()
            .semantics { customActions = listOf(CustomAccessibilityAction("Проверить пинг", onPing)) }
            .pointerInput(reduced, haptics, thresholdPx, limitPx) {
                fun settle(triggered: Boolean) {
                    val start = offsetState.floatValue
                    if (start == 0f) return
                    if (reduced) {
                        offsetState.floatValue = 0f
                    } else {
                        val spec = if (triggered) RvcMotion.bouncy<Float>() else RvcMotion.ui<Float>()
                        returnAnimation = scope.launch {
                            animate(start, 0f, animationSpec = spec) { value, _ -> offsetState.floatValue = value }
                        }
                    }
                }
                fun mapRubberBand(raw: Float): Float {
                    if (raw <= 0f) return 0f
                    if (raw <= thresholdPx) return raw
                    val extra = raw - thresholdPx
                    val maxExtra = (limitPx - thresholdPx).coerceAtLeast(1f)
                    return thresholdPx + maxExtra * (1f - exp(-extra / (maxExtra * 1.35f)))
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var initialOver = 0f
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        initialOver = over
                    } ?: return@awaitEachGesture

                    returnAnimation?.cancel()
                    var raw = (offsetState.floatValue + initialOver).coerceAtLeast(0f)
                    offsetState.floatValue = mapRubberBand(raw)
                    var wasArmed = offsetState.floatValue >= thresholdPx
                    if (wasArmed) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                    val completed = horizontalDrag(drag.id) { change ->
                        val dx = change.positionChange().x
                        if (dx != 0f) change.consume()
                        raw = (raw + dx).coerceAtLeast(0f)
                        offsetState.floatValue = mapRubberBand(raw)
                        val nowArmed = offsetState.floatValue >= thresholdPx
                        if (nowArmed && !wasArmed) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        wasArmed = nowArmed
                    }
                    val triggered = completed && offsetState.floatValue >= thresholdPx && onPingState()
                    if (triggered) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    settle(triggered)
                }
            },
    ) {
        if (revealed) {
            SwipePingReveal(offsetState, thresholdPx, armed, reduced)
        }
        Box(Modifier.graphicsLayer { translationX = offsetState.floatValue }) { content() }
    }
}

@Composable
private fun BoxScope.SwipePingReveal(
    offsetState: FloatState,
    thresholdPx: Float,
    armed: Boolean,
    reduced: Boolean,
) {
    val c = Rvc.colors
    val pillBg by animateColorAsState(
        if (armed) c.accent else c.accent.copy(alpha = if (c.dark) 0.22f else 0.14f),
        if (reduced) snap() else RvcMotion.fast(),
        label = "ping pill bg",
    )
    val pillContent by animateColorAsState(
        if (armed) c.onAccent else c.accent,
        if (reduced) snap() else RvcMotion.fast(),
        label = "ping pill fg",
    )
    val armedBoost = animateFloatAsState(
        if (armed) 1.05f else 1f,
        if (reduced) snap() else RvcMotion.bouncy(),
        label = "ping pill boost",
    )
    val armedAlpha = if (c.dark) 0.24f else 0.18f
    val idleAlpha = if (c.dark) 0.14f else 0.10f

    Box(
        Modifier.matchParentSize().clearAndSetSemantics { }.drawWithCache {
            val unitGradient = Brush.horizontalGradient(
                colors = listOf(c.accent, Color.Transparent),
                startX = 0f,
                endX = 1f,
            )
            onDrawWithContent {
                val offset = offsetState.floatValue
                if (offset > 0f) {
                    val width = offset.coerceAtMost(size.width)
                    val progress = (offset / thresholdPx).coerceIn(0f, 1f)
                    val startAlpha = if (offset >= thresholdPx) armedAlpha else idleAlpha * progress
                    scale(scaleX = width.coerceAtLeast(1f), scaleY = 1f, pivot = Offset.Zero) {
                        drawRect(brush = unitGradient, size = Size(1f, size.height), alpha = startAlpha)
                    }
                    clipRect(right = width) { this@onDrawWithContent.drawContent() }
                }
            }
        },
    ) {
        Row(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp)
                .graphicsLayer {
                    val progress = (offsetState.floatValue / thresholdPx).coerceIn(0f, 1f)
                    val scale = (0.82f + 0.18f * progress) * armedBoost.value
                    scaleX = scale
                    scaleY = scale
                    alpha = progress
                }
                .clip(CircleShape)
                .background(pillBg)
                .padding(horizontal = 11.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Speed,
                contentDescription = null,
                tint = pillContent,
                modifier = Modifier.size(16.dp).graphicsLayer {
                    val progress = (offsetState.floatValue / thresholdPx).coerceIn(0f, 1f)
                    rotationZ = if (reduced) 0f else -18f * (1f - progress)
                },
            )
            Text("Пинг", style = RvcType.caption, color = pillContent)
        }
    }
}
