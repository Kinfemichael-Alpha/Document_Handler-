package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.PdfIo
import com.docforge.app.pdf.TextMatch
import com.docforge.app.pdf.TextReplaceTools
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Find and replace inside a PDF. Regex mode supports `$1`, `$2` backreferences in the
 * replacement, and a preview lists every hit before anything is written.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FindReplaceScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var regex by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<TextMatch>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            uri = u
            matches = emptyList()
            status = ""
        }
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        u ?: return@rememberLauncherForActivityResult
        val src = uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            status = "Working…"
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val doc = PDDocument.load(context.contentResolver.openInputStream(src)!!)
                    try {
                        val n = TextReplaceTools.replaceAll(doc, query, replacement, regex)
                        PdfIo.saveToUri(context, doc, u, "replaced")
                        n
                    } finally {
                        doc.close()
                    }
                }
            }
            status = result.fold(
                onSuccess = { "Replaced text on $it page(s)." },
                onFailure = { "Replace failed: ${it.message}" }
            )
        }
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Find & Replace") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        })
    }) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(onClick = { picker.launch(arrayOf("application/pdf")) }) {
                Text(uri?.let { documentName(context, it) } ?: "Pick PDF")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !regex, onClick = { regex = false }, label = { Text("Text") })
                FilterChip(selected = regex, onClick = { regex = true }, label = { Text("Regex") })
            }
            OutlinedTextField(
                query,
                { query = it },
                label = { Text(if (regex) "Pattern" else "Find") },
                supportingText = {
                    if (regex) Text("Example: (\\d{4})-(\\d{2})-(\\d{2})", style = MaterialTheme.typography.labelSmall)
                },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                replacement,
                { replacement = it },
                label = { Text("Replace with") },
                supportingText = {
                    if (regex) Text("Use \$1, \$2 for groups", style = MaterialTheme.typography.labelSmall)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = {
                val u = uri ?: return@Button
                scope.launch {
                    val found = runCatching {
                        withContext(Dispatchers.IO) {
                            val doc = PDDocument.load(context.contentResolver.openInputStream(u)!!)
                            try {
                                TextReplaceTools.find(doc, query, regex)
                            } finally {
                                doc.close()
                            }
                        }
                    }
                    found.fold(
                        onSuccess = { matches = it; status = "${it.size} match(es)." },
                        onFailure = { status = "Search failed: ${it.message}" }
                    )
                }
            }) { Text("Preview matches") }
            Text(status, style = MaterialTheme.typography.bodySmall)
            matches.take(20).forEach { match ->
                Column {
                    Text("Page ${match.pageIndex + 1}", style = MaterialTheme.typography.labelMedium)
                    Text(match.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    if (replacement.isNotBlank()) {
                        val after = if (regex) {
                            runCatching { Regex(query).replace(match.snippet, replacement) }.getOrDefault("")
                        } else {
                            match.snippet.replace(query, replacement)
                        }
                        Text("→ $after", style = MaterialTheme.typography.labelSmall, maxLines = 2)
                    }
                }
            }
            Button(
                onClick = { saver.launch("replaced.pdf") },
                enabled = uri != null && query.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save replaced PDF") }
        }
    }
}
