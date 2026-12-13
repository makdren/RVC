package app.rvc.ui.screens

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rvc.core.HomeLayout
import app.rvc.ui.MainViewModel
import app.rvc.ui.components.RvcDialog
import app.rvc.ui.components.DialogAction
import app.rvc.ui.components.RvcActionButton

@Composable
fun HomeLayoutDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val settings by vm.store.settings.collectAsStateWithLifecycle()
    val order = HomeLayout.normalize(settings.homeBlocks)
    val step = with(LocalDensity.current) { 56.dp.toPx() }
    val move by rememberUpdatedState<(String, Int) -> Unit>({ id, offset ->
        vm.updateSettings { it.copy(homeBlocks = HomeLayout.move(it.homeBlocks, id, offset)) }
    })
    RvcDialog(
        "Блоки главного экрана", onDismiss = onDismiss,
        confirm = DialogAction("Готово", onClick = onDismiss),
        dismiss = DialogAction("По умолчанию") { vm.updateSettings { it.copy(homeBlocks = HomeLayout.defaults) } },
    ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Удерживайте ≡ и перетаскивайте блок. На пульте используйте кнопки вверх и вниз. Порядок сохраняется автоматически.")
                order.forEachIndexed { index, id -> key(id) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("≡", Modifier.padding(12.dp).pointerInput(id, step) {
                            var distance = 0f
                            detectDragGesturesAfterLongPress(
                                onDragStart = { distance = 0f },
                                onDragCancel = { distance = 0f },
                                onDragEnd = { distance = 0f },
                            ) { change, drag ->
                                change.consume()
                                distance += drag.y
                                if (kotlin.math.abs(distance) >= step) {
                                    move(id, if (distance > 0) 1 else -1)
                                    distance = 0f
                                }
                            }
                        })
                        Text(HomeLayout.titles.getValue(id), Modifier.weight(1f))
                        RvcActionButton("↑", modifier = Modifier.semantics { contentDescription = "Переместить блок вверх" }, primary = false, enabled = index > 0) { move(id, -1) }
                        RvcActionButton("↓", modifier = Modifier.semantics { contentDescription = "Переместить блок вниз" }, primary = false, enabled = index < order.lastIndex) { move(id, 1) }
                    }
                } }
            }
    }
}
