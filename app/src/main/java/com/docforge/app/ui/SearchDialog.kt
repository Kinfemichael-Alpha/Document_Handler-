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
import androidx.compose.material3.FilterChip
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
import com.docforge.app.pdf.AdvancedSearch
import com.docforge.app.pdf.SearchHit
import com.docforge.app.pdf.SearchMode
import com.docforge.app.pdf.TextSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Search across the whole document. The text comes from the OCR sidecar when it exists (so
 * scanned pages are searchable), otherwise from the PDF text layer. Four modes share one box:
 * plain text, regex, boolean (AND / OR / NOT / "phrase") and fuzzy (edit distance 1–2).
 */
@Composable
fun TextSearchDialog(
    pages: List<String>?,
    source: TextSource,
    onGoToPage: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(SearchMode.LITERAL) }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query, mode, pages) {
        error = AdvancedSearch.validate(query, mode)
        if (pages == null || error != null) {
            hits = emptyList()
            return@LaunchedEffect
        }
        searching = true
        hits = withContext(Dispatchers.Default) { AdvancedSearch.search(pages, query, mode) }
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
                    isError = error != null && query.isNotEmpty(),
                    supportingText = {
                        Text(error ?: mode.hint, style = MaterialTheme.typography.labelSmall)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SearchMode.entries.forEach { option ->
                        FilterChip(
                            selected = mode == option,
                            onClick = { mode = option },
                            label = { Text(option.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                val stateText = when {
                    pages == null -> "Reading document text…"
                    error != null -> "Fix the query to search."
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
