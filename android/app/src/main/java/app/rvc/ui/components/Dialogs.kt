package app.rvc.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.rvc.ui.glass.GlassStyles
import app.rvc.ui.glass.liquidGlass
import app.rvc.ui.theme.Rvc
import app.rvc.ui.theme.RvcType

/** Кнопка диалога. [danger] — необратимое действие (удаление, отключение): красная заливка. */
data class DialogAction(val label: String, val danger: Boolean = false, val enabled: Boolean = true, val onClick: () -> Unit)

/**
 * Диалог в стиле приложения: та же стеклянная панель с ободом и бликом, что у карточек,
 * заголовок слева, кнопки на всю ширину — основная залита акцентом, вторая на заливке.
 * Закрывается касанием вне панели и кнопкой «Назад».
 */
@Composable
fun RvcDialog(
    title: String,
    onDismiss: () -> Unit,
    text: String? = null,
    confirm: DialogAction? = null,
    dismiss: DialogAction? = null,
    maxWidth: Dp = 440.dp,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val c = Rvc.colors
    val shape = RoundedCornerShape(28.dp)
    val configuration = LocalConfiguration.current
    val availableHeight = (configuration.screenHeightDp - 40).coerceAtLeast(160).dp
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalTextStyle provides RvcType.body,
            androidx.compose.material3.LocalContentColor provides c.text,
        ) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .imePadding()
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .heightIn(max = availableHeight)
                // Внутри окна диалога живой фон недоступен: та же панель, но с плотной подложкой.
                .liquidGlass(null, shape, GlassStyles.Dialog, fallback = c.bar)
                .clip(shape)
                .padding(20.dp),
        ) {
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Text(title, style = RvcType.title, color = c.text)
                if (text != null) {
                    Text(text, style = RvcType.body, color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
                }
                if (content != null) {
                    Spacer(Modifier.size(12.dp))
                    content()
                }
            }
            if (confirm != null || dismiss != null) DialogActions(confirm, dismiss)
        }
        }
    }
}

@Composable
private fun DialogActions(confirm: DialogAction?, dismiss: DialogAction?) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val gap = 10.dp
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        val availablePx = with(density) { ((maxWidth - gap) / 2 - 32.dp).roundToPx().coerceAtLeast(1) }
        val stack = confirm != null && dismiss != null && listOf(confirm, dismiss).any {
            val measured = measurer.measure(
                it.label,
                style = RvcType.headline,
                maxLines = 1,
                softWrap = true,
                constraints = Constraints(maxWidth = availablePx),
            )
            measured.hasVisualOverflow || measured.lineCount > 1 || measured.multiParagraph.maxIntrinsicWidth > availablePx
        }
        if (stack) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton(confirm, primary = true, Modifier.fillMaxWidth())
                DialogButton(dismiss, primary = false, Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                dismiss?.let { DialogButton(it, primary = false, Modifier.weight(1f).fillMaxHeight(), maxLines = 1) }
                confirm?.let { DialogButton(it, primary = true, Modifier.weight(1f).fillMaxHeight(), maxLines = 1) }
            }
        }
    }
}

@Composable
private fun DialogButton(action: DialogAction, primary: Boolean, modifier: Modifier, maxLines: Int = 2) {
    RvcActionButton(
        text = action.label,
        modifier = modifier,
        primary = primary,
        enabled = action.enabled,
        danger = action.danger,
        maxLines = maxLines,
        onClick = action.onClick,
    )
}

/** Поле ввода в стиле приложения: заливка вместо рамки Material, как у поиска. */
@Composable
fun RvcTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 6,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val c = Rvc.colors
    BasicTextField(
        value,
        onValueChange,
        singleLine = singleLine,
        maxLines = maxLines,
        textStyle = RvcType.body.copy(color = c.text),
        cursorBrush = SolidColor(c.accent),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.fill)
                    .padding(horizontal = 14.dp, vertical = 13.dp),
            ) {
                if (value.isEmpty() && placeholder != null) Text(placeholder, style = RvcType.body, color = c.textTertiary)
                inner()
            }
        },
    )
}

/** Вариант в [ChoiceDialog]. */
data class Choice<T>(val value: T, val title: String, val subtitle: String? = null)

/** Выбор одного варианта: строки как в списках настроек, у выбранного — отметка. Выбор сразу закрывает диалог. */
@Composable
fun <T> ChoiceDialog(title: String, options: List<Choice<T>>, selected: T, onDismiss: () -> Unit, onSelect: (T) -> Unit) {
    val c = Rvc.colors
    RvcDialog(title, onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(18.dp)).background(c.fill)) {
            options.forEachIndexed { i, option ->
                val active = option.value == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pressable(scale = 0.985f, onClick = { onSelect(option.value) })
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(option.title, style = RvcType.bodyMedium, color = c.text)
                        if (option.subtitle != null) {
                            Text(option.subtitle, style = RvcType.caption, color = c.textSecondary, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    SelectionMark(active)
                }
                if (i < options.lastIndex) Divider()
            }
        }
    }
}
