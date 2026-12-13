package app.rvc.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

internal fun Modifier.tvFocusRing(focused: Boolean, shape: Shape): Modifier {
    if (!focused) return this
    return drawWithCache {
        val inset = 2.5.dp.toPx()
        val outline = shape.createOutline(
            Size((size.width - inset * 2).coerceAtLeast(0f), (size.height - inset * 2).coerceAtLeast(0f)),
            layoutDirection,
            this,
        )
        val keyline = Stroke(5.dp.toPx())
        val rim = Stroke(3.dp.toPx())
        onDrawWithContent {
            drawContent()
            translate(inset, inset) {
                drawOutline(outline, Color(0xFF53566B), style = keyline)
                drawOutline(outline, Color.White, style = rim)
            }
        }
    }
}
