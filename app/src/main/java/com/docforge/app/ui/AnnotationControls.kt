package com.docforge.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.SquareFoot
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.annotations.FontCatalog
import kotlin.math.roundToInt

/** Icon for each tool. Kept as one mapping so the toolbar and layers panel agree. */
fun toolIcon(tool: AnnotateTool): ImageVector = when (tool) {
    AnnotateTool.SELECT -> Icons.Filled.TouchApp
    AnnotateTool.HIGHLIGHT -> Icons.Filled.Highlight
    AnnotateTool.UNDERLINE -> Icons.Filled.FormatUnderlined
    AnnotateTool.STRIKETHROUGH -> Icons.Filled.FormatStrikethrough
    AnnotateTool.STICKY_NOTE -> Icons.AutoMirrored.Filled.StickyNote2
    AnnotateTool.FREEHAND -> Icons.Filled.Gesture
    AnnotateTool.ERASER -> Icons.AutoMirrored.Filled.Backspace
    AnnotateTool.TEXT_BOX -> Icons.Filled.TextFields
    AnnotateTool.RECTANGLE -> Icons.Filled.CropSquare
    AnnotateTool.ELLIPSE -> Icons.Filled.RadioButtonUnchecked
    AnnotateTool.LINE -> Icons.Filled.HorizontalRule
    AnnotateTool.ARROW -> Icons.Filled.NorthEast
    AnnotateTool.SIGNATURE -> Icons.Filled.Draw
    AnnotateTool.REDACTION -> Icons.Filled.Block
    AnnotateTool.CALLOUT -> Icons.Filled.Comment
    AnnotateTool.STAMP -> Icons.Filled.CheckCircle
    AnnotateTool.DIMENSION -> Icons.Filled.Straighten
    AnnotateTool.MEASURE -> Icons.Filled.SquareFoot
}

fun typeIcon(type: AnnotationType): ImageVector = when (type) {
    AnnotationType.HIGHLIGHT -> Icons.Filled.Highlight
    AnnotationType.UNDERLINE -> Icons.Filled.FormatUnderlined
    AnnotationType.STRIKETHROUGH -> Icons.Filled.FormatStrikethrough
    AnnotationType.STICKY_NOTE -> Icons.AutoMirrored.Filled.StickyNote2
    AnnotationType.FREEHAND -> Icons.Filled.Gesture
    AnnotationType.TEXT_BOX -> Icons.Filled.TextFields
    AnnotationType.RECTANGLE -> Icons.Filled.CropSquare
    AnnotationType.ELLIPSE -> Icons.Filled.RadioButtonUnchecked
    AnnotationType.LINE -> Icons.Filled.HorizontalRule
    AnnotationType.ARROW -> Icons.Filled.NorthEast
    AnnotationType.SIGNATURE -> Icons.Filled.Draw
    AnnotationType.REDACTION -> Icons.Filled.Block
    AnnotationType.CALLOUT -> Icons.Filled.Comment
    AnnotationType.STAMP -> Icons.Filled.CheckCircle
    AnnotationType.DIMENSION -> Icons.Filled.Straighten
    AnnotationType.MEASURE -> Icons.Filled.SquareFoot
}

/** Compact bottom toolbar shown in annotate mode: icon buttons only. */
@Composable
fun AnnotationToolbar(
    tool: AnnotateTool,
    onToolChange: (AnnotateTool) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onLayers: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 3.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onUndo, enabled = canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
            }
            IconButton(onClick = onRedo, enabled = canRedo) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
            }
            IconButton(onClick = onLayers) {
                Icon(Icons.Filled.Layers, contentDescription = "Layers")
            }
            LazyRow(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(AnnotateTool.entries.toList(), key = { it.name }) { t ->
                    val selected = t == tool
                    IconButton(
                        onClick = { onToolChange(t) },
                        colors = if (selected) {
                            IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        } else {
                            IconButtonDefaults.iconButtonColors()
                        }
                    ) {
                        Icon(toolIcon(t), contentDescription = t.label)
                    }
                }
            }
        }
    }
}

/** Shows the color swatch and stroke width for the active drawing tool. */
@Composable
fun ToolOptionsBar(
    tool: AnnotateTool,
    style: AnnotationStyleValue,
    onStyleChange: (AnnotationStyleValue) -> Unit,
    onOpenMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!tool.hasStyleOptions) return
    val showWidth = tool == AnnotateTool.FREEHAND || tool.isShape ||
        tool == AnnotateTool.UNDERLINE || tool == AnnotateTool.STRIKETHROUGH
    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 1.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(hexToColor(style.color))
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onOpenMore() }
            )
            if (showWidth) {
                Text("${style.strokeWidth.roundToInt()} pt", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = style.strokeWidth.coerceIn(1f, 20f),
                    onValueChange = { onStyleChange(style.copy(strokeWidth = it)) },
                    valueRange = 1f..20f,
                    modifier = Modifier.weight(1f).height(36.dp)
                )
            } else {
                Text(
                    tool.label,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            IconButton(onClick = onOpenMore) {
                Icon(Icons.Filled.Tune, contentDescription = "Style options")
            }
        }
    }
}

/** Context actions for the selected annotation. */
@Composable
fun SelectionBar(
    annotation: Annotation,
    onDelete: () -> Unit,
    onDuplicate: () -> Unit,
    onStyle: () -> Unit,
    onEdit: (() -> Unit)?,
    onDeselect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 2.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                typeIcon(annotation.type),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp)
            )
            Text(
                annotation.type.displayName,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (onEdit != null) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit text")
                }
            }
            IconButton(onClick = onDuplicate) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate")
            }
            if (annotation.type != AnnotationType.SIGNATURE && annotation.type != AnnotationType.REDACTION) {
                IconButton(onClick = onStyle) {
                    Icon(Icons.Filled.Palette, contentDescription = "Style")
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete")
            }
            TextButton(onClick = onDeselect) { Text("Done") }
        }
    }
}

/** Bottom sheet to edit color, fill, width and opacity of one annotation or of the active tool. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StyleSheet(
    title: String,
    style: AnnotationStyleValue,
    allowFill: Boolean,
    showWidth: Boolean,
    showOpacity: Boolean,
    recentColors: List<String>,
    onStyleChange: (AnnotationStyleValue) -> Unit,
    onColorRemembered: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text("Color", style = MaterialTheme.typography.labelMedium)
            ColorGrid(
                selected = style.color,
                recent = recentColors,
                onSelect = { hex ->
                    if (hex != null) {
                        onStyleChange(style.copy(color = hex))
                        onColorRemembered(hex)
                    }
                }
            )
            CustomColorButton(selected = style.color) { hex ->
                onStyleChange(style.copy(color = hex))
                onColorRemembered(hex)
            }
            if (allowFill) {
                Text("Fill", style = MaterialTheme.typography.labelMedium)
                ColorGrid(
                    selected = style.fillColor,
                    allowNone = true,
                    onSelect = { hex ->
                        onStyleChange(style.copy(fillColor = hex))
                        if (hex != null) onColorRemembered(hex)
                    }
                )
            }
            if (showWidth) {
                Text("Stroke width: ${style.strokeWidth.roundToInt()} pt", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = style.strokeWidth.coerceIn(1f, 20f),
                    onValueChange = { onStyleChange(style.copy(strokeWidth = it)) },
                    valueRange = 1f..20f
                )
            }
            if (showOpacity) {
                Text("Opacity: ${(style.opacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = style.opacity.coerceIn(0.1f, 1f),
                    onValueChange = { onStyleChange(style.copy(opacity = it)) },
                    valueRange = 0.1f..1f
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Layers panel: visibility per type, list of annotations, tap to select. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayersSheet(
    editor: AnnotationEditorState,
    onSelect: (Annotation) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Annotations", style = MaterialTheme.typography.titleMedium)
            val presentTypes = editor.items.map { it.type }.distinct()
            if (presentTypes.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(presentTypes, key = { it.name }) { type ->
                        val visible = type !in editor.hiddenTypes
                        FilterChip(
                            selected = visible,
                            onClick = { editor.toggleTypeVisibility(type) },
                            label = { Text(type.displayName) },
                            leadingIcon = {
                                Icon(
                                    if (visible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = if (visible) "Hide ${type.displayName}" else "Show ${type.displayName}",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        )
                    }
                }
            }
            if (editor.items.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No annotations yet", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(editor.items.toList(), key = { it.id }) { a ->
                        val hidden = a.type in editor.hiddenTypes
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth().clickable {
                                editor.select(a.id)
                                onSelect(a)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    typeIcon(a.type),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        a.type.displayName,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val preview = a.content.takeIf { it.isNotBlank() } ?: "Page ${a.pageIndex + 1}"
                                    Text(
                                        preview,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { editor.toggleTypeVisibility(a.type) }) {
                                    Icon(
                                        if (hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (hidden) "Show" else "Hide"
                                    )
                                }
                                IconButton(onClick = {
                                    editor.mutate(select = if (editor.selectedId == a.id) null else editor.selectedId) { list ->
                                        list.filter { it.id != a.id }
                                    }
                                }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete")
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** Editor for text boxes (with typography) and sticky notes (text only). */
@Composable
fun TextEditorDialog(
    annotation: Annotation,
    showTypography: Boolean,
    recentColors: List<String>,
    onApply: (Annotation) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(annotation.id) { mutableStateOf(annotation.content) }
    var style by remember(annotation.id) { mutableStateOf(AnnotationStyleValue.from(annotation.style)) }
    var showColors by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (showTypography) "Edit text" else "Edit note") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    placeholder = { Text(if (showTypography) "Text" else "Note") }
                )
                if (showTypography) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(FontCatalog.families) { family ->
                            FilterChip(
                                selected = style.fontFamily == family,
                                onClick = { style = style.copy(fontFamily = family) },
                                label = { Text(family, maxLines = 1) }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconToggleButton(checked = style.bold, onCheckedChange = { style = style.copy(bold = it) }) {
                            Text("B", fontWeight = FontWeight.Bold)
                        }
                        IconToggleButton(checked = style.italic, onCheckedChange = { style = style.copy(italic = it) }) {
                            Text("I", fontWeight = FontWeight.Bold)
                        }
                        IconToggleButton(checked = style.underline, onCheckedChange = { style = style.copy(underline = it) }) {
                            Text("U", fontWeight = FontWeight.Bold)
                        }
                        Text("${style.fontSize.roundToInt()} pt", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = style.fontSize.coerceIn(8f, 48f),
                            onValueChange = { style = style.copy(fontSize = it) },
                            valueRange = 8f..48f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(hexToColor(style.color))
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            .clickable { showColors = !showColors }
                    )
                    TextButton(onClick = { showColors = !showColors }) { Text("Color") }
                }
                if (showColors) {
                    ColorGrid(
                        selected = style.color,
                        recent = recentColors,
                        onSelect = { hex -> if (hex != null) style = style.copy(color = hex) }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val updated = annotation.withContent(text).withStyle(style.toStyle())
                onApply(updated)
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** Popup preview for a tapped sticky note, with a shortcut to edit it. */
@Composable
fun NotePreviewDialog(
    annotation: Annotation,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Note") },
        text = {
            Text(
                annotation.content.ifBlank { "Empty note" },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(onClick = onEdit) { Text("Edit") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}
