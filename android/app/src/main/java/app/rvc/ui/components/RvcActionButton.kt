package app.rvc.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rvc.ui.LocalTvInterface
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcType

/** Shared phone/TV action: RVC colors and type, with keyboard/D-pad focus and semantics. */
@Composable
fun RvcActionButton(
    text: String, modifier: Modifier = Modifier, primary: Boolean = true,
    enabled: Boolean = true, danger: Boolean = false, maxLines: Int = 2, onClick: () -> Unit,
) {
    val c = Rvc.colors
    val tv = LocalTvInterface.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Button(
        onClick, modifier.heightIn(min = 48.dp).onFocusChanged { focused = it.isFocused }
            .then(
                if (tv) Modifier.tvFocusRing(focused && enabled, shape)
                else if (focused) Modifier.border(BorderStroke(3.dp, c.accent), shape)
                else Modifier,
            ),
        enabled = enabled, shape = shape,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 13.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (danger && primary) c.danger else if (primary) c.accent else c.fill,
            contentColor = if (danger && primary) Color.White else if (primary) c.onAccent else c.text,
            disabledContainerColor = c.fill, disabledContentColor = c.textTertiary,
        ),
    ) {
        Text(
            text,
            style = RvcType.headline,
            textAlign = TextAlign.Center,
            maxLines = maxLines,
            softWrap = maxLines > 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
