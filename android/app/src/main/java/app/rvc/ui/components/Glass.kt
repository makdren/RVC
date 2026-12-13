package app.rvc.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import android.provider.Settings
import android.os.PowerManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick as semanticsClick
import androidx.compose.ui.semantics.onLongClick as semanticsLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.repeatOnLifecycle
import app.rvc.data.BackgroundStyle
import app.rvc.ui.glass.GlassBackdrop
import app.rvc.ui.glass.GlassStyle
import app.rvc.ui.glass.GlassStyles
import app.rvc.ui.glass.glassSource
import app.rvc.ui.glass.glassSupported
import app.rvc.ui.glass.liquidGlass
import app.rvc.ui.glass.rememberGlassBackdrop
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcMotion

val LocalBackdrop = compositionLocalOf<GlassBackdrop?> { null }
private val LocalBackgroundBase = compositionLocalOf<State<Color>?> { null }
private val LocalReducedMotion = compositionLocalOf { false }

@Composable
internal fun MotionPreferences(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var reduced by remember(context) {
        mutableStateOf(
            context.getSystemService(PowerManager::class.java).isPowerSaveMode ||
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f,
        )
    }
    LaunchedEffect(context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            animationScales(context).collect { reduced = it <= 0f }
        }
    }
    CompositionLocalProvider(LocalReducedMotion provides reduced, content = content)
}

@Composable
fun reducedMotion(): Boolean = LocalReducedMotion.current

/**
 * При смене состояния VPN пятна перемещаются и меняют оттенок, а однотонный фон
 * меняет только цвет. После перехода фон неподвижен.
 */
@Composable
fun LiveBackground(
    connected: Boolean,
    style: BackgroundStyle,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val c = Rvc.colors
    val still = reducedMotion()
    val move = tween<Float>(if (still) 0 else 1400, easing = RvcMotion.EaseInOut)
    val progress by animateFloatAsState(
        if (connected && style != BackgroundStyle.PLAIN) 1f else 0f,
        move,
        label = "background position",
    )
    val custom = when (style) {
        BackgroundStyle.BLUE -> if (c.dark) {
            if (connected) Color(0xFF235EAA) else Color(0xFF193E7C)
        } else {
            if (connected) Color(0xFFAFCEF6) else Color(0xFFBED7F4)
        }
        BackgroundStyle.TEAL -> if (c.dark) {
            if (connected) Color(0xFF177E82) else Color(0xFF11555A)
        } else {
            if (connected) Color(0xFFA4DFD8) else Color(0xFFB9E4DF)
        }
        BackgroundStyle.PURPLE -> if (c.dark) {
            if (connected) Color(0xFF7046A6) else Color(0xFF4E317A)
        } else {
            if (connected) Color(0xFFCFB7F0) else Color(0xFFDAC9F4)
        }
        else -> null
    }
    val automatic = style == BackgroundStyle.DEFAULT
    val target = if (connected) c.blobsOn else c.blobsIdle
    val colorMotion = tween<Color>(if (still) 0 else 900, easing = RvcMotion.EaseInOut)
    val b0 by animateColorAsState(if (automatic) target[0] else custom ?: Color.Transparent, colorMotion, label = "b0")
    val b1 by animateColorAsState(if (automatic) target[1] else Color.Transparent, colorMotion, label = "b1")
    val b2 by animateColorAsState(if (automatic) target[2] else Color.Transparent, colorMotion, label = "b2")
    val base = animateColorAsState(
        if (style == BackgroundStyle.PLAIN && connected) lerp(c.background, c.connected, 0.1f) else c.background,
        colorMotion,
        label = "background base",
    )
    val alpha = if (c.dark) 0.5f else 0.7f
    val solid = style == BackgroundStyle.PLAIN
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val backdrop = when {
        solid -> remember(base) { GlassBackdrop(base) }
        lifecycle.isAtLeast(Lifecycle.State.STARTED) -> rememberGlassBackdrop()
        else -> null
    }

    Box(modifier.fillMaxSize().then(if (solid) Modifier.drawBehind { drawRect(base.value) } else Modifier)) {
        if (!solid) {
            Box(
                Modifier.matchParentSize().then(if (backdrop == null) Modifier else Modifier.glassSource(backdrop)).drawWithCache {
                    val w = size.width
                    val h = size.height
                    val scale = size.minDimension
                    val p = progress
                    fun blob(color: Color, x: Float, y: Float, radius: Float): BackgroundBlob {
                        val center = Offset(x, y)
                        val brush = Brush.radialGradient(
                            0f to color.copy(alpha = alpha),
                            0.45f to color.copy(alpha = alpha * 0.45f),
                            1f to color.copy(alpha = 0f),
                            center = center,
                            radius = radius,
                        )
                        return BackgroundBlob(brush, center, radius)
                    }
                    val blobs = when {
                        scale <= 0f -> emptyList()
                        automatic -> {
                            val p1 = 0.2f + 0.65f * p
                            val p2 = 0.7f - 0.55f * p
                            listOf(
                                blob(b0, w * (0.15f + 0.35f * p1), h * (0.12f + 0.12f * p2), scale * 0.75f),
                                blob(b1, w * (0.95f - 0.4f * p2), h * (0.35f + 0.15f * p1), scale * 0.7f),
                                blob(b2, w * (0.3f + 0.4f * p2), h * (0.85f - 0.12f * p1), scale * 0.8f),
                            )
                        }
                        else -> listOf(
                            blob(b0, w * (0.2f + 0.29f * p), h * (0.18f + 0.1f * p), scale * 0.85f),
                            blob(b0, w * (0.85f - 0.3f * p), h * (0.84f - 0.12f * p), scale * 0.8f),
                        )
                    }
                    onDrawBehind {
                        drawRect(base.value)
                        for (blob in blobs) drawCircle(blob.brush, blob.radius, blob.center)
                    }
                },
            )
        }
        CompositionLocalProvider(LocalBackdrop provides backdrop, LocalBackgroundBase provides base) { content() }
    }
}

private data class BackgroundBlob(val brush: Brush, val center: Offset, val radius: Float)

/**
 * Подложка неподвижной шапки: тот же живой фон, что под всем экраном, поэтому шапка не выглядит
 * отдельной полосой — контент просто уходит под неё и растворяется в нижних [fade].
 * Фон берётся из уже записанного RenderNode, лишней отрисовки нет.
 */
@Composable
fun HeaderBackdrop(
    height: Dp,
    modifier: Modifier = Modifier,
    fade: Dp = 12.dp,
    /** Смещение прокрутки списка: в самом верху подложка прозрачна и не затуманивает верхнюю карточку. */
    scrollOffset: () -> Int = { Int.MAX_VALUE },
) {
    val c = Rvc.colors
    val backdrop = LocalBackdrop.current
    val base = LocalBackgroundBase.current
    val hasTexture = backdrop != null && backdrop.solidColor == null && glassSupported
    Box(
        modifier
            .fillMaxWidth()
            .height(height + fade)
            .graphicsLayer {
                if (hasTexture) compositingStrategy = CompositingStrategy.Offscreen
                val scrolled = scrollOffset()
                val fadeRange = 20.dp.toPx().coerceAtLeast(1f)
                alpha = if (scrolled == Int.MAX_VALUE) 1f else (scrolled / fadeRange).coerceIn(0f, 1f)
            }
            .drawWithCache {
                val color = base?.value ?: c.background
                val solid = (height.toPx() / size.height).coerceIn(0f, 1f)
                val fill = if (hasTexture) Color.Black else color
                val fadeBrush = Brush.verticalGradient(0f to fill, solid to fill, 1f to fill.copy(alpha = 0f))
                onDrawBehind {
                    if (hasTexture && backdrop != null) {
                        val source = backdrop.layer
                        if (source == null) drawRect(color) else drawLayer(source)
                        drawRect(fadeBrush, blendMode = BlendMode.DstIn)
                    } else {
                        drawRect(fadeBrush)
                    }
                }
            },
    )
}

/** Стеклянная панель поверх живого фона. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(26.dp),
    style: GlassStyle = GlassStyles.Bar,
    tint: Color = Color.Unspecified,
    padding: Dp = 16.dp,
    /** Живое стекло только для неподвижных панелей; карточки в списках рисуются без захвата фона. */
    live: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .liquidGlass(LocalBackdrop.current, shape, style, tint, sampleBackdrop = live)
            .clip(shape)
            .padding(padding),
        content = content,
    )
}

/**
 * Отклик на нажатие: масштаб 0,97 сразу при касании (а не при отпускании), пружина без перелёта.
 * Тактильный отклик — только на значимых действиях.
 */
fun Modifier.pressable(
    enabled: Boolean = true,
    scale: Float = 0.97f,
    haptic: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (pressed) scale else 1f, RvcMotion.press(), label = "press")
    val feedback = LocalHapticFeedback.current
    val currentClick by rememberUpdatedState(onClick)
    val currentLongClick by rememberUpdatedState(onLongClick)
    this
        .graphicsLayer { scaleX = s; scaleY = s }
        .semantics(mergeDescendants = true) {
            role = Role.Button
            if (enabled) {
                semanticsClick {
                    currentClick()
                    true
                }
                if (onLongClick != null) {
                    semanticsLongClick {
                        currentLongClick?.invoke()
                        true
                    }
                }
            } else {
                disabled()
            }
        }
        .pointerInput(enabled, onLongClick != null) {
            if (!enabled) return@pointerInput
            // Gesture detector Compose корректно отменяет касание при прокрутке и вызывает
            // onLongPress в момент удержания, не дожидаясь отпускания пальца.
            if (currentLongClick == null) {
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onTap = { if (haptic) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove); currentClick() },
                )
            } else {
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onLongPress = {
                        feedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentLongClick?.invoke()
                    },
                    onTap = { if (haptic) feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove); currentClick() },
                )
            }
        }
}

@Composable
fun GlassIconButton(icon: ImageVector, contentDescription: String, modifier: Modifier = Modifier, size: Dp = 48.dp, tint: Color = Rvc.colors.text, onClick: () -> Unit) {
    Box(
        modifier
            .size(size)
            .liquidGlass(LocalBackdrop.current, CircleShape, GlassStyles.Toast)
            .clip(CircleShape)
            .pressable(scale = 0.92f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(size * 0.45f))
    }
}
