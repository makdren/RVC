package app.rvc.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import app.rvc.core.model.ProxyNode
import app.rvc.data.PingResult
import app.rvc.ui.NodeGroup
import app.rvc.ui.components.Divider
import app.rvc.ui.components.reducedMotion
import app.rvc.ui.glass.LocalGlassTilt
import app.rvc.ui.glass.RimGlint
import app.rvc.ui.glass.glassTint
import app.rvc.ui.theme.Rvc

private val groupTop = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
private val groupBottom = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
private val singleRow = RoundedCornerShape(24.dp)

internal fun LazyListScope.locationRows(
    group: NodeGroup,
    pings: Map<String, PingResult>,
    current: ProxyNode?,
    pingingLocation: String?,
    onDelete: (ProxyNode) -> Unit,
    onPing: (ProxyNode) -> Boolean,
    pageOffset: () -> Float = { 0f },
    onSelect: (ProxyNode) -> Unit,
) {
    itemsIndexed(group.nodes, key = { _, node -> "location-${group.id}-${node.id}" },
        contentType = { _, _ -> "location" }) { index, node ->
        val last = index == group.nodes.lastIndex
        val shape = when {
            index == 0 && last -> singleRow
            index == 0 -> groupTop
            last -> groupBottom
            else -> RectangleShape
        }
        val still = reducedMotion()
        val glide = if (still) Modifier else Modifier.graphicsLayer {
            val fraction = pageOffset().coerceIn(-1f, 1f)
            if (fraction != 0f) {
                translationX = -fraction * 24.dp.toPx()
                alpha = 1f - 0.30f * kotlin.math.abs(fraction)
            }
        }
        val dark = Rvc.colors.dark
        Column(
            glide.padding(bottom = if (last) 12.dp else 0.dp).fillMaxWidth()
                .locationRim(first = index == 0, last = last, dark = dark)
                .clip(shape)
                .background(glassTint(dark).copy(alpha = if (dark) 0.70f else 0.78f)),
        ) {
            val ping = pings[node.id]
            SwipePingRow(onPing = { onPing(node) }) {
                NodeRow(node, ping?.ms, selected = node.id == current?.id && node.sourceId == current.sourceId,
                    stale = ping?.isStale == true, pinging = node.id == pingingLocation,
                    onLongClick = if (node.sourceId == ProxyNode.MANUAL_SOURCE) ({ onDelete(node) }) else null,
                ) { onSelect(node) }
            }
            if (!last) Divider()
        }
    }
}

/** One outline around the group, without horizontal borders between lazy rows. */
private fun Modifier.locationRim(first: Boolean, last: Boolean, dark: Boolean): Modifier = composed {
    val tilt = if (first || last) LocalGlassTilt.current else null
    val border = if (dark) Color(0xFFDBE5FF).copy(alpha = 0.29f) else Color(0xFF444D70).copy(alpha = 0.32f)
    drawWithCache {
        val stroke = Stroke(1.25.dp.toPx())
        val left = stroke.width / 2
        val right = size.width - left
        val radius = 24.dp.toPx().coerceAtMost(size.minDimension / 2)
        val top = left
        val bottom = size.height - left
        val sides = Path().apply {
            val start = if (first) radius else 0f
            val end = if (last) size.height - radius else size.height
            moveTo(left, start)
            lineTo(left, end)
            moveTo(right, start)
            lineTo(right, end)
        }
        val topRim = if (!first) null else Path().apply {
            moveTo(left, radius)
            quadraticTo(left, top, radius, top)
            lineTo(size.width - radius, top)
            quadraticTo(right, top, right, radius)
        }
        val bottomRim = if (!last) null else Path().apply {
            moveTo(left, size.height - radius)
            quadraticTo(left, bottom, radius, bottom)
            lineTo(size.width - radius, bottom)
            quadraticTo(right, bottom, right, size.height - radius)
        }
        val upperGlint = if (first && tilt != null) RimGlint(size, dark, edge = -1) else null
        val lowerGlint = if (last && tilt != null) RimGlint(size, dark, edge = 1) else null
        onDrawWithContent {
            drawContent()
            drawPath(sides, border, style = stroke)
            topRim?.let { path ->
                drawPath(path, border, style = stroke)
                if (tilt != null) upperGlint?.at(tilt.value)?.let { drawPath(path, it, style = stroke) }
            }
            bottomRim?.let { path ->
                drawPath(path, border, style = stroke)
                if (tilt != null) lowerGlint?.at(tilt.value)?.let { drawPath(path, it, style = stroke) }
            }
        }
    }
}
