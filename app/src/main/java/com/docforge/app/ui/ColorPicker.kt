package com.docforge.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Preset annotation colors plus a "no fill" entry where the caller allows it. */
val PRESET_COLORS: List<String> = listOf(
    "#FFFF00", "#FFC107", "#FF7043", "#F44336",
    "#E91E63", "#9C27B0", "#3F51B5", "#2196F3",
    "#00BCD4", "#4CAF50", "#8BC34A", "#795548",
    "#FFFFFF", "#9E9E9E", "#607D8B", "#212121"
)

fun hexToColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Black)

/**
 * Exact colour entry. The dialog takes `#RRGGBB` and shows the swatch as you type, so a colour
 * from a style guide can be used without a colour wheel.
 */
@Composable
fun CustomColorButton(selected: String?, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var hex by remember(open) { mutableStateOf(selected ?: "#FFFF00") }
    val valid = Regex("^#[0-9A-Fa-f]{6}$").matches(hex)
    OutlinedButton(onClick = { open = true }) { Text("Custom color") }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("Custom color") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { hex = it.trim() },
                        singleLine = true,
                        isError = !valid,
                        label = { Text("#RRGGBB") }
                    )
                    if (valid) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(hexToColor(hex))
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = valid,
                    onClick = {
                        onSelect(hex.uppercase())
                        open = false
                    }
                ) { Text("Use") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
        )
    }
}

/**
 * Compact color grid: presets, optional recent colors, and an optional "No fill" swatch.
 */
@Composable
fun ColorGrid(
    selected: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
    recent: List<String> = emptyList(),
    allowNone: Boolean = false
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ColorRow(colors = PRESET_COLORS.take(8), selected = selected, allowNone = allowNone, onSelect = onSelect)
        ColorRow(colors = PRESET_COLORS.drop(8), selected = selected, allowNone = false, onSelect = onSelect)
        if (recent.isNotEmpty() && !allowNone) {
            Text("Recent", style = MaterialTheme.typography.labelSmall)
            ColorRow(colors = recent.take(8), selected = selected, allowNone = false, onSelect = onSelect)
        }
    }
}

@Composable
private fun ColorRow(
    colors: List<String>,
    selected: String?,
    allowNone: Boolean,
    onSelect: (String?) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (allowNone) {
            val isSelected = selected == null
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        shape = CircleShape
                    )
                    .clickable { onSelect(null) }
            ) {
                Canvas(Modifier.size(28.dp)) {
                    drawLine(
                        color = Color.Gray,
                        start = Offset(size.width * 0.2f, size.height * 0.8f),
                        end = Offset(size.width * 0.8f, size.height * 0.2f),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }
        }
        colors.forEach { hex ->
            val isSelected = selected != null && selected.equals(hex, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(hexToColor(hex))
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
                    .clickable { onSelect(hex) }
            )
        }
    }
}
