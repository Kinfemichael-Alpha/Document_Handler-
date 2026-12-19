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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.Compare3Tools
import com.docforge.app.pdf.TriResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Three-way comparison: A, B and C compared line by line, with an exportable report. */
@Composable
fun Compare3Screen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var a by remember { mutableStateOf<Uri?>(null) }
    var b by remember { mutableStateOf<Uri?>(null) }
    var c by remember { mutableStateOf<Uri?>(null) }
    var names by remember { mutableStateOf(listOf("A", "B", "C")) }
    var result by remember { mutableStateOf<TriResult?>(null) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var onlyDiffs by remember { mutableStateOf(true) }
    var columnRows by remember { mutableIntStateOf(0) }

    val pickA = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { a = uri; names = names.toMutableList().also { it[0] = documentName(context, uri) } }
    }
    val pickB = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { b = uri; names = names.toMutableList().also { it[1] = documentName(context, uri) } }
    }
    val pickC = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { c = uri; names = names.toMutableList().also { it[2] = documentName(context, uri) } }
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { out ->
        val report = result
        if (out != null && report != null) {
            val text = Compare3Tools.report(report, names)
            val ok = runCatching {
                context.contentResolver.openOutputStream(out, "wt")?.use {
                    it.write(text.toByteArray(Charsets.UTF_8))
                } ?: error("Cannot write output")
            }.isSuccess
            status = if (ok) "Report saved." else "Could not save the report."
        }
    }

    ToolScaffold(title = "Compare three PDFs", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.padding(padding).fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(onClick = { pickA.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                Text("A: " + (a?.let { documentName(context, it) } ?: "Pick a PDF"))
            }
            OutlinedButton(onClick = { pickB.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                Text("B: " + (b?.let { documentName(context, it) } ?: "Pick a PDF"))
            }
            OutlinedButton(onClick = { pickC.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                Text("C: " + (c?.let { documentName(context, it) } ?: "Pick a PDF"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = a != null && b != null && c != null && !busy,
                    onClick = {
                        val ua = a ?: return@Button
                        val ub = b ?: return@Button
                        val uc = c ?: return@Button
                        scope.launch {
                            busy = true
                            val computed = runCatching {
                                withContext(Dispatchers.IO) { Compare3Tools.compare(context, ua, ub, uc) }
                            }
                            busy = false
                            computed.fold(
                                onSuccess = {
                                    result = it
                                    status = "${it.differingPages} page(s) differ, ${it.differingRows} line(s)."
                                },
                                onFailure = { status = "Comparison failed: ${it.message}" }
                            )
                        }
                    }
                ) { Text(if (busy) "Comparing…" else "Compare") }
                OutlinedButton(enabled = result != null, onClick = { saver.launch("compare3.txt") }) {
                    Text("Export report")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = onlyDiffs, onClick = { onlyDiffs = !onlyDiffs }, label = { Text("Only differences") })
                FilterChip(selected = columnRows == 0, onClick = { columnRows = 0 }, label = { Text("Rows") })
                FilterChip(selected = columnRows == 1, onClick = { columnRows = 1 }, label = { Text("Columns") })
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)

            val current = result
            if (current != null) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(current.pages.filter { !onlyDiffs || it.rows.isNotEmpty() }) { page ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Page ${page.pageIndex + 1}", style = MaterialTheme.typography.titleSmall)
                                page.rows.forEach { row ->
                                    if (columnRows == 1) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(row.a ?: "—", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                            Text(row.b ?: "—", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                            Text(row.c ?: "—", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                        }
                                    } else {
                                        Text("A: ${row.a ?: "(missing)"}", style = MaterialTheme.typography.bodySmall)
                                        Text("B: ${row.b ?: "(missing)"}", style = MaterialTheme.typography.bodySmall)
                                        Text("C: ${row.c ?: "(missing)"}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
