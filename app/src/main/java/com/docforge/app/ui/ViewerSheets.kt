package com.docforge.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.docforge.app.data.DocumentInfo
import com.docforge.app.pdf.DetectedMetadata
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Bottom sheet with page count, file size, dates and PDF title/author.
 *
 * v8b adds a Notes tab (free text kept per document), the detected metadata with an accept
 * action, the sensitive-data warning left by Smart redaction, and a Reading list shortcut.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentInfoSheet(
    info: DocumentInfo?,
    onDismiss: () -> Unit,
    detected: DetectedMetadata? = null,
    notes: String = "",
    sensitive: String = "",
    inReadingList: Boolean = false,
    onSaveNotes: (String) -> Unit = {},
    onAcceptDetected: () -> Unit = {},
    onAddReadingList: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var tab by remember { mutableIntStateOf(0) }
    var noteText by remember(notes) { mutableStateOf(notes) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Document info", style = MaterialTheme.typography.titleMedium)
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Details") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Notes") })
            }

            if (tab == 0) {
                if (info == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Reading document…", style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    InfoRow("Name", info.name)
                    InfoRow("Pages", info.pageCount?.toString() ?: "Unknown")
                    InfoRow("Size", info.sizeBytes?.let { formatSize(it) } ?: "Unknown")
                    InfoRow(
                        "Created",
                        info.createdAt?.let { DateFormat.getDateTimeInstance().format(Date(it)) } ?: "Unknown"
                    )
                    info.title?.let { InfoRow("Title", it + if (detected?.titleDetected == true) " (detected)" else "") }
                    info.author?.let { InfoRow("Author", it + if (detected?.authorDetected == true) " (detected)" else "") }
                }
                if (detected != null && detected.hasAnything) {
                    Text(
                        "Detected: ${detected.title?.take(60).orEmpty()}" +
                            (detected.author?.let { " · by $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onAcceptDetected) { Text("Save detected metadata to the PDF") }
                }
                if (sensitive.isNotBlank()) {
                    Text(
                        "Contains sensitive data: $sensitive",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!inReadingList) {
                        OutlinedButton(onClick = onAddReadingList) { Text("Add to reading list") }
                    } else {
                        Text("On your reading list", style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note about this document") },
                    placeholder = { Text("What it is, why you saved it, what to do with it…") },
                    minLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onSaveNotes(noteText) }) { Text("Save note") }
                    TextButton(onClick = { noteText = ""; onSaveNotes("") }) { Text("Clear") }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp)
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

/** Locale-stable size label used by the info sheet. */
private fun formatSize(bytes: Long): String {
    val kb = bytes / 1024.0
    return when {
        kb < 1024 -> String.format(Locale.US, "%.0f KB", kb)
        else -> String.format(Locale.US, "%.1f MB", kb / 1024.0)
    }
}
