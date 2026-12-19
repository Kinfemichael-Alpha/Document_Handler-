package com.docforge.app.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

@Composable
fun ShortcutsHelp(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Keyboard shortcuts") },
        text = { Text("Ctrl+O Open\\nCtrl+S Save\\nCtrl+F Find in document\\nCtrl+Z Undo\\nCtrl+Y Redo\\nCtrl+P Print\\nCtrl+Shift+E Export\\nEsc Close dialog / go back") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}