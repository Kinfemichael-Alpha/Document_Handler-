package com.docforge.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.SearchHit
import com.docforge.app.pdf.SearchTools
import com.docforge.app.pdf.TextSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Search across the whole document. The text comes from the OCR sidecar when it exists (so
 * scanned pages are searchable), otherwise from the PDF text layer. Results jump to their page.
 */
@Composable
fun TextSearchDialog(
    pages: List<String>?,
    source: TextSource,
    onGoToPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    LaunchedEffect(query) {
        if (pages == null || query.trim().length < 2) {
            hits = emptyList()
            return@LaunchedEffect
        }
        searching = true
        hits = withContext(Dispatchers.Default) { SearchTools.search(pages, query) }
        searching = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Search document")
                Text(
                    "Text source: ${source.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Find text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val stateText = when {
                    pages == null -> "Reading document text…"
                    query.trim().length < 2 -> "Type at least two letters."
                    searching -> "Searching…"
                    hits.isEmpty() -> "No matches."
                    else -> "${hits.size} match(es)"
                }
                Text(stateText, style = MaterialTheme.typography.bodySmall)
                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    items(hits) { hit ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onGoToPage(hit.pageIndex)
                                    onDismiss()
                                }
                                .padding(vertical = 6.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "Page ${hit.pageIndex + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                hit.snippet,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 3
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
