package com.docforge.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docforge.app.annotations.Calibration
import com.docforge.app.annotations.DimensionKind
import com.docforge.app.annotations.MeasureKind
import com.docforge.app.annotations.MeasureUnit
import com.docforge.app.annotations.StampItem
import com.docforge.app.data.OpenTab
import androidx.compose.runtime.staticCompositionLocalOf
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.NormPoint
import kotlin.math.abs

/**
 * Measure, dimension and stamp settings for the page being shown.
 *
 * A composition local keeps the page slots unchanged: the viewer provides one config, and every
 * page slot hands it to the annotation layer, so the newest page also gets the newest scale.
 */
data class MeasureConfig(
    val kind: MeasureKind = MeasureKind.DISTANCE,
    val dimensionKind: DimensionKind = DimensionKind.ALIGNED,
    val calibration: Calibration = Calibration(),
    val unit: MeasureUnit = MeasureUnit.POINTS,
    val finishTick: Int = 0,
    val onPoints: (Int) -> Unit = {},
    val onCommit: (Annotation) -> Unit = {},
    val onCalibrate: (List<NormPoint>) -> Unit = {},
    val onStamp: (NormPoint) -> Unit = {}
)

val LocalMeasureConfig = staticCompositionLocalOf { MeasureConfig() }

/**
 * Tab bar for the viewer. Tabs are documents the user opened in this app; a tap switches to a
 * tab, the small cross closes it, and a horizontal swipe on the strip moves to the next or the
 * previous tab. (The page area keeps its own gestures for scrolling, so the swipe lives here.)
 */
@Composable
fun ViewerTabStrip(
    tabs: List<OpenTab>,
    activeUri: String,
    onSelect: (OpenTab) -> Unit,
    onClose: (OpenTab) -> Unit,
    onNew: () -> Unit
) {
    if (tabs.size < 2) return
    val state = rememberLazyListState()
    LazyRow(
        state = state,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .pointerInput(tabs, activeUri) {
                detectHorizontalDragGestures { _, dragAmount ->
                    val current = tabs.indexOfFirst { it.uri == activeUri }
                    if (current < 0) return@detectHorizontalDragGestures
                    val next = if (dragAmount < 0) current + 1 else current - 1
                    if (next in tabs.indices && abs(dragAmount) > 24f) onSelect(tabs[next])
                }
            }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(tabs, key = { it.uri }) { tab ->
            val selected = tab.uri == activeUri
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier.clickable { onSelect(tab) }
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tab.name,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.heightIn(max = 30.dp).padding(vertical = 6.dp)
                    )
                    IconButton(onClick = { onClose(tab) }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Close tab", modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
        item {
            IconButton(onClick = onNew, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Filled.Add, contentDescription = "Open another document", modifier = Modifier.size(16.dp))
            }
        }
    }
}

/**
 * Bar shown while the measure tool is active: what is measured, the unit, how many points are
 * placed, and the buttons that finish or cancel the current measurement.
 */
@Composable
fun MeasureBar(
    kind: MeasureKind,
    unit: MeasureUnit,
    calibration: Calibration,
    pointCount: Int,
    onKindChange: (MeasureKind) -> Unit,
    onUnitChange: (MeasureUnit) -> Unit,
    onFinish: () -> Unit,
    onCancel: () -> Unit,
    onCalibrate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier.fillMaxWidth(), tonalElevation = 2.dp) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MeasureKind.entries.filter { it != MeasureKind.CALIBRATION }.forEach { option ->
                    FilterChip(
                        selected = kind == option,
                        onClick = { onKindChange(option) },
                        label = { Text(option.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MeasureUnit.entries.forEach { option ->
                    FilterChip(
                        selected = unit == option,
                        onClick = { onUnitChange(option) },
                        label = { Text(option.shortLabel, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    when (kind) {
                        MeasureKind.DISTANCE -> "Tap two points."
                        MeasureKind.AREA -> "Tap points; tap the first point again to close."
                        MeasureKind.ANGLE -> "Tap three points (the middle one is the vertex)."
                        MeasureKind.CALIBRATION -> "Tap two points on a known length."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
                Text("$pointCount", style = MaterialTheme.typography.labelSmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = onFinish, enabled = pointCount >= 3) { Text("Finish area") }
                TextButton(onClick = onCancel) { Text("Cancel") }
                TextButton(onClick = onCalibrate) { Text("Calibrate") }
                if (!calibration.isUsable || calibration.unit != MeasureUnit.POINTS) {
                    Text(
                        "Scale: %s per point".format(calibration.unitsPerPoint),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

/** Stamp chooser: the eight presets first, then the user's own stamps. */
@Composable
fun StampPickerDialog(
    presets: List<StampItem>,
    custom: List<StampItem>,
    onPick: (StampItem) -> Unit,
    onCreate: (String, String) -> Unit,
    onDeleteCustom: (StampItem) -> Unit,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var color by remember { mutableStateOf("#C62828") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (creating) "New stamp" else "Choose a stamp") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (creating) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Stamp text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Colour", style = MaterialTheme.typography.labelMedium)
                    ColorGrid(selected = color, onSelect = { hex -> if (hex != null) color = hex })
                } else {
                    presets.forEach { stamp ->
                        StampRow(stamp) { onPick(stamp) }
                    }
                    if (custom.isNotEmpty()) {
                        Text("Your stamps", style = MaterialTheme.typography.labelMedium)
                        custom.forEach { stamp ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StampRow(stamp, Modifier.weight(1f)) { onPick(stamp) }
                                IconButton(onClick = { onDeleteCustom(stamp) }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Delete stamp", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(
                    enabled = text.isNotBlank(),
                    onClick = {
                        onCreate(text.trim(), color)
                        creating = false
                        text = ""
                    }
                ) { Text("Save stamp") }
            } else {
                TextButton(onClick = { creating = true }) { Text("New stamp") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun StampRow(stamp: StampItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stamp.text, style = MaterialTheme.typography.titleSmall, color = hexToColor(stamp.color))
        }
    }
}

/** Asks for the real length of the line the user drew, then stores the scale. */
@Composable
fun CalibrationDialog(
    drawnLengthPt: Float,
    initialUnit: MeasureUnit,
    onApply: (Calibration) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(initialUnit) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Calibrate scale") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "The line you drew is %.2f points long. Enter the real length it stands for."
                        .format(drawnLengthPt),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { text -> value = text.filter { it.isDigit() || it == '.' } },
                    label = { Text("Real length") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = KeyboardType.Decimal
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MeasureUnit.entries.forEach { option ->
                        FilterChip(
                            selected = unit == option,
                            onClick = { unit = option },
                            label = { Text(option.shortLabel) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = value.toFloatOrNull() != null && value.toFloat() > 0f,
                onClick = {
                    val known = value.toFloatOrNull() ?: return@TextButton
                    onApply(Calibration.fromKnownLength(known, unit, drawnLengthPt))
                }
            ) { Text("Use scale") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Chip row used by the dimension tool to pick horizontal, vertical or aligned. */
@Composable
fun DimensionKindChips(
    selected: DimensionKind,
    onSelect: (DimensionKind) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DimensionKind.entries.forEach { kind ->
            FilterChip(
                selected = selected == kind,
                onClick = { onSelect(kind) },
                label = { Text(kind.label, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}
