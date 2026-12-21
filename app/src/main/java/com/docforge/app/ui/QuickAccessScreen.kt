package com.docforge.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.workflow.ActionLogStore
import com.docforge.app.workflow.GestureAction
import com.docforge.app.workflow.GestureKey
import com.docforge.app.workflow.GestureMatcher
import com.docforge.app.workflow.GestureStore
import com.docforge.app.workflow.RecipeStore

/**
 * Universal quick access: the last actions, the gesture bindings and the voice command list.
 *
 * Gesture macros are shape-matched: the drawn path is resampled and compared with the templates,
 * so a rough S still counts as an S. Sensitivity controls how strict that comparison is.
 */
@Composable
fun QuickAccessScreen(onBack: () -> Unit, onRunRecipe: () -> Unit = {}) {
    val context = LocalContext.current
    val log = remember { ActionLogStore(context) }
    val gestures = remember { GestureStore(context) }
    val recipes = remember { RecipeStore(context) }
    var recent by remember { mutableStateOf(log.recent(10)) }
    var sensitivity by remember { mutableStateOf(gestures.sensitivity) }
    var version by remember { mutableStateOf(0) }
    var menuFor by remember { mutableStateOf<GestureKey?>(null) }
    var drawn by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var detected by remember { mutableStateOf("") }

    WfScaffold("Quick access", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WfCard("Recent actions") {
                if (recent.isEmpty()) {
                    Text("No actions yet.", style = MaterialTheme.typography.bodySmall)
                }
                recent.forEach { entry ->
                    Text(
                        "${entry.label} · ${RecipeTimes.label(entry.at)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { recent = log.recent(10) }) { Text("Refresh") }
                    TextButton(onClick = { log.clear(); recent = emptyList() }) { Text("Clear") }
                }
                Text(
                    "Tip: the command palette in Tools also lists your recipes and recent actions.",
                    style = MaterialTheme.typography.labelSmall
                )
            }

            WfCard("Draw a gesture") {
                val ink = MaterialTheme.colorScheme.primary
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .pointerInput(sensitivity) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val points = mutableListOf(down.position)
                                drawn = emptyList()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: break
                                    if (!change.pressed) break
                                    points += change.position
                                    change.consume()
                                }
                                val width = size.width.toFloat().coerceAtLeast(1f)
                                val height = size.height.toFloat().coerceAtLeast(1f)
                                val normalized = points.map { (it.x / width) to (it.y / height) }
                                drawn = normalized
                                val match = GestureMatcher.match(normalized, sensitivity)
                                detected = if (match == null) {
                                    "Not recognized. Draw the shape larger, or lower the sensitivity."
                                } else {
                                    "${match.label} → ${gestures.actionFor(match).label}"
                                }
                            }
                        }
                ) {
                    val path = Path()
                    drawn.forEachIndexed { index, point ->
                        val x = point.first * size.width
                        val y = point.second * size.height
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    if (drawn.size > 1) {
                        drawPath(path, color = ink, style = Stroke(width = 6f))
                    }
                }
                Text(
                    if (detected.isBlank()) "Draw an S or an X in the box." else detected,
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Sensitivity ${(sensitivity * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = sensitivity,
                    onValueChange = {
                        sensitivity = it
                        gestures.sensitivity = it
                    },
                    valueRange = 0.4f..1f
                )
            }

            WfCard("Gesture bindings") {
                GestureKey.entries.forEach { gesture ->
                    // Keyboard-ish gestures are handled by the viewer; all of them can be rebound.
                    val action = remember(version, gesture) { gestures.actionFor(gesture) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(gesture.label, style = MaterialTheme.typography.bodyMedium)
                            Text(gesture.help, style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = { menuFor = gesture }) { Text(action.label) }
                        DropdownMenu(expanded = menuFor == gesture, onDismissRequest = { menuFor = null }) {
                            GestureAction.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        gestures.setAction(gesture, option)
                                        menuFor = null
                                        version++
                                    }
                                )
                            }
                        }
                    }
                }
                Text(
                    "Two-finger and three-finger gestures work on the viewer. Drawn gestures work in the box above and in the viewer's gesture mode.",
                    style = MaterialTheme.typography.labelSmall
                )
                TextButton(onClick = { gestures.reset(); version++ }) { Text("Reset bindings") }
            }

            WfCard("Voice commands (offline)") {
                Text(
                    "Tap the microphone in the viewer and say one of these. Recognition uses the device's offline speech engine only.",
                    style = MaterialTheme.typography.bodySmall
                )
                listOf(
                    "next page", "previous page", "page 5",
                    "zoom in", "zoom out", "fit page",
                    "highlight this", "compress", "share",
                    "undo", "redo", "open last document",
                    "run <recipe name>", "read aloud"
                ).forEach { command ->
                    Text("• \"$command\"", style = MaterialTheme.typography.bodySmall)
                }
                if (recipes.load().isNotEmpty()) {
                    Text(
                        "Recipes available to \"run …\": " + recipes.load().joinToString(", ") { it.name },
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                OutlinedButton(onClick = onRunRecipe) { Text("Open recipes") }
            }
        }
    }
}
