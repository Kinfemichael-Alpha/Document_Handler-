package com.docforge.app.ui

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.docforge.app.data.AppSettings
import kotlin.math.roundToInt

/**
 * Custom shortcuts: reorder the Tools grid (long-press a row and drag) and pin up to three tools
 * as quick actions on the Home screen. Order and pins are stored in [AppSettings], so the Tools
 * screen and Home follow them immediately.
 */
@Composable
fun CustomizeScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context.applicationContext) }
    var ordered by remember { mutableStateOf(ToolCatalog.ordered(settings.toolOrder)) }
    var pinned by remember { mutableStateOf(settings.pinnedTools) }
    var message by remember { mutableStateOf("") }

    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowHeight = 80.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }

    fun persist(list: List<ToolEntry>, pins: List<String>) {
        settings.toolOrder = list.map { it.key }
        settings.pinnedTools = pins
    }

    ToolScaffold(title = "Custom shortcuts", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Long-press a tool and drag to change the order. Tap the star to pin up to 3 quick actions.",
                style = MaterialTheme.typography.bodySmall
            )
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)

            ordered.forEachIndexed { index, tool ->
                val isDragging = draggingIndex == index
                val isPinned = pinned.contains(tool.key)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .zIndex(if (isDragging) 1f else 0f)
                        .offset { IntOffset(0, if (isDragging) dragOffset.roundToInt() else 0) }
                        .pointerInput(ordered) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingIndex = index
                                    dragOffset = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                },
                                onDragEnd = {
                                    val shift = (dragOffset / rowHeightPx).roundToInt()
                                    val target = (index + shift).coerceIn(0, ordered.lastIndex)
                                    if (target != index) {
                                        val updated = ordered.toMutableList()
                                        val moved = updated.removeAt(index)
                                        updated.add(target, moved)
                                        ordered = updated
                                        persist(updated, pinned)
                                        message = "Order saved."
                                    }
                                    draggingIndex = -1
                                    dragOffset = 0f
                                },
                                onDragCancel = {
                                    draggingIndex = -1
                                    dragOffset = 0f
                                }
                            )
                        },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDragging) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.DragIndicator, contentDescription = "Drag to reorder")
                        Icon(tool.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tool.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(tool.subtitle, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                        IconButton(
                            onClick = {
                                val updated = if (isPinned) pinned - tool.key else {
                                    if (pinned.size >= 3) {
                                        message = "You can pin up to 3 tools."
                                        pinned
                                    } else {
                                        pinned + tool.key
                                    }
                                }
                                pinned = updated
                                persist(ordered, updated)
                                message = if (updated.size == 3) "3 quick actions pinned." else "Quick actions updated."
                            }
                        ) {
                            Icon(
                                if (isPinned) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = if (isPinned) "Unpin ${tool.title}" else "Pin ${tool.title}",
                                tint = if (isPinned) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    ordered = ToolCatalog.tools
                    pinned = emptyList()
                    persist(ordered, pinned)
                    message = "Order and pins reset."
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Reset to default") }

            Button(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Done") }
        }
    }
}

