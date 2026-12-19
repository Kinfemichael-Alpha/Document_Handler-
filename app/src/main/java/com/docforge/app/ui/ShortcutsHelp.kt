package com.docforge.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Keyboard shortcut reference, shown from F1, the Tools screen and the command palette. */
@Composable
fun ShortcutsHelp(onDismiss: () -> Unit) {
    val shortcuts = listOf(
        "Ctrl+O" to "Open a PDF",
        "Ctrl+S" to "Save annotations",
        "Ctrl+F" to "Find in the document",
        "Ctrl+Z / Ctrl+Y" to "Undo / redo",
        "Ctrl+P" to "Print",
        "Ctrl+B" to "Bookmarks",
        "Ctrl+N" to "Open another document",
        "Ctrl+W" to "Close the current tab",
        "Ctrl+Tab / Ctrl+Shift+Tab" to "Next / previous tab",
        "Ctrl+1 … Ctrl+9" to "Open a tool",
        "Ctrl+Shift+F" to "Search the library",
        "Arrow keys" to "Next / previous page",
        "F1" to "This list",
        "Esc" to "Close a dialog or leave annotating"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Keyboard shortcuts") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
            ) {
                shortcuts.forEach { (keys, action) ->
                    Text(keys, style = MaterialTheme.typography.labelLarge)
                    Text(
                        action,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.heightIn(min = 20.dp)
                    )
                }
                Text(
                    "An external keyboard is required. Shortcuts still work in DeX and Chrome OS " +
                        "desktop mode.",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.heightIn(min = 32.dp)
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
