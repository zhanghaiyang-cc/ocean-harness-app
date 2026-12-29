package com.oceanharness.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.oceanharness.app.data.QueuedMessage
import kotlin.math.roundToInt

private val QueueRowHeight = 44.dp

@Composable
fun ChatQueuePanel(
    items: List<QueuedMessage>,
    onInterject: (String) -> Unit,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val rowHeightPx = with(density) { QueueRowHeight.toPx() }
    val scrollState = rememberScrollState()

    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var hoverIndex by remember { mutableIntStateOf(-1) }
    val fromIndex = items.indexOfFirst { it.id == draggingId }

    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = 220.dp)
                .verticalScroll(scrollState),
        ) {
            items.forEachIndexed { index, item ->
                val dragging = item.id == draggingId
                val targetShift = when {
                    draggingId == null || dragging -> 0f
                    fromIndex >= 0 && fromIndex < hoverIndex && index in (fromIndex + 1)..hoverIndex ->
                        -rowHeightPx
                    fromIndex > hoverIndex && index in hoverIndex until fromIndex -> rowHeightPx
                    else -> 0f
                }
                val shift by animateFloatAsState(
                    targetValue = targetShift,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "queue-shift",
                )
                val scale by animateFloatAsState(
                    targetValue = if (dragging) 1.03f else 1f,
                    animationSpec = tween(160),
                    label = "queue-scale",
                )
                QueueRow(
                    item = item,
                    modifier = Modifier
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (dragging) dragOffset else shift
                            scaleX = scale
                            scaleY = scale
                            shadowElevation = if (dragging) with(density) { 8.dp.toPx() } else 0f
                        }
                        .pointerInput(item.id, items) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingId = item.id
                                    dragOffset = 0f
                                    hoverIndex = index
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                    val target = (index + (dragOffset / rowHeightPx).roundToInt())
                                        .coerceIn(0, items.lastIndex)
                                    if (target != hoverIndex) {
                                        hoverIndex = target
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onDragEnd = {
                                    val target = hoverIndex
                                    draggingId = null
                                    dragOffset = 0f
                                    hoverIndex = -1
                                    if (target >= 0 && target != index) onMove(item.id, target)
                                },
                                onDragCancel = {
                                    draggingId = null
                                    dragOffset = 0f
                                    hoverIndex = -1
                                },
                            )
                        },
                    onInterject = { onInterject(item.id) },
                    onEdit = { onEdit(item.id) },
                    onDelete = { onDelete(item.id) },
                )
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: QueuedMessage,
    modifier: Modifier = Modifier,
    onInterject: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val failed = item.status == QueuedMessage.STATUS_FAILED
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(QueueRowHeight)
            .padding(start = 14.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(
            imageVector = Icons.Rounded.SubdirectoryArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = item.text.ifBlank { "[附件]" },
            style = MaterialTheme.typography.bodyMedium,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (item.attachments.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = "附件 ${item.attachments.size}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        TextButton(
            onClick = onInterject,
            contentPadding = PaddingValues(horizontal = 8.dp),
            modifier = Modifier.height(36.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Reply,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = if (failed) "重试" else "插话",
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "编辑",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = "删除",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}