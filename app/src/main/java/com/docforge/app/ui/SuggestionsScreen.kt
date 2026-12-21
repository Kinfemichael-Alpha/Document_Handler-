package com.docforge.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.workflow.SuggestionEngine
import com.docforge.app.workflow.SuggestionKind
import com.docforge.app.workflow.SuggestionSettings

/**
 * Smart Suggestions settings and the transparency view.
 *
 * Every type has a switch. A type that the user dismissed three times shows as turned off with a
 * note; turning it back on clears the count.
 */
@Composable
fun SuggestionsScreen(onBack: () -> Unit, onOpenInboxSettings: () -> Unit = {}) {
    val context = LocalContext.current
    val settings = remember { SuggestionSettings(context) }
    val engine = remember { SuggestionEngine(context) }
    var master by remember { mutableStateOf(settings.masterEnabled) }
    var version by remember { mutableStateOf(0) }
    var learned by remember { mutableStateOf(engine.learnedSummary()) }
    var confirmReset by remember { mutableStateOf(false) }

    WfScaffold("Smart suggestions", onBack) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            WfCard("Suggestions") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Show suggestions", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "One quiet line at a time. Nothing leaves the device.",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Switch(
                        checked = master,
                        onCheckedChange = {
                            master = it
                            settings.masterEnabled = it
                        }
                    )
                }
                TextButton(onClick = onOpenInboxSettings) { Text("Inbox settings") }
            }

            SuggestionKind.entries.forEach { kind ->
                // Depend on the version counter so the switches redraw after a change.
                val enabled = remember(version, kind) { settings.enabled(kind) }
                val dismissals = remember(version, kind) { settings.dismissCount(kind) }
                WfCard(kind.label) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            kind.description,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = enabled,
                            onCheckedChange = {
                                settings.setEnabled(kind, it)
                                version++
                            }
                        )
                    }
                    if (dismissals > 0) {
                        Text(
                            if (enabled) "Dismissed $dismissals time(s)."
                            else "Turned off after $dismissals dismissals. Turn it on to allow it again.",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            WfCard("What the app has learned") {
                learned.forEach { line ->
                    Text("• $line", style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { confirmReset = true }) { Text("Reset learned data") }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset learned data?") },
            text = {
                Text("The action log and all learned patterns are removed. Suggestions start from zero.")
            },
            confirmButton = {
                TextButton(onClick = {
                    engine.resetLearned()
                    learned = engine.learnedSummary()
                    confirmReset = false
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } }
        )
    }
}
