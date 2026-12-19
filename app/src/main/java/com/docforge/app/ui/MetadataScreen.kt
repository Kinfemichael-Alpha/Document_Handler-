package com.docforge.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.MetadataTools
import com.docforge.app.pdf.PdfMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads, edits and scrubs the PDF document info fields. Saves through CreateDocument. */
@Composable
fun MetadataScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    val name = rememberDocumentName(uri)
    var info by remember { mutableStateOf<PdfMetadata?>(null) }
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var keywords by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var pendingScrub by remember { mutableStateOf(false) }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        val source = uri
        val scrub = pendingScrub
        if (out != null && source != null) {
            busy = true
            message = ""
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        if (scrub) MetadataTools.scrub(context, source, out)
                        else MetadataTools.write(context, source, out, title, author, subject, keywords)
                    }
                }
                busy = false
                message = if (result.isSuccess) {
                    if (scrub) "Metadata removed. Saved a clean copy." else "Metadata saved."
                } else {
                    "Failed: ${result.exceptionOrNull()?.message}"
                }
            }
        }
    }

    fun pick(picked: Uri) {
        uri = picked
        busy = true
        message = ""
        scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { MetadataTools.read(context, picked) } }
            busy = false
            result.fold(
                onSuccess = { meta ->
                    info = meta
                    title = meta.title
                    author = meta.author
                    subject = meta.subject
                    keywords = meta.keywords
                },
                onFailure = { message = "Cannot read metadata: ${it.message}" }
            )
        }
    }

    ToolScaffold(title = "Metadata editor", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uri == null) {
                Text("Choose a PDF to view or edit its metadata.", style = MaterialTheme.typography.bodyMedium)
                PickPdfButton(label = "Choose PDF") { pick(it) }
                return@Column
            }

            Text(name, style = MaterialTheme.typography.titleSmall)
            OutlinedButton(
                onClick = { uri = null; info = null; message = "" },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Choose another PDF") }

            if (busy && info == null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.height(20.dp).padding(end = 4.dp))
                    Text("Reading metadata…")
                }
            }

            info?.let { meta ->
                Text("Editable fields", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = author, onValueChange = { author = it },
                    label = { Text("Author") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = subject, onValueChange = { subject = it },
                    label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = keywords, onValueChange = { keywords = it },
                    label = { Text("Keywords") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )

                Text("Read-only fields", style = MaterialTheme.typography.titleMedium)
                ReadOnlyRow("Creator", meta.creator)
                ReadOnlyRow("Producer", meta.producer)
                ReadOnlyRow("Creation date", meta.creationDate)
                ReadOnlyRow("Modification date", meta.modificationDate)

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            pendingScrub = false
                            createLauncher.launch(name.removeSuffix(".pdf") + "_metadata.pdf")
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("Save") }
                    OutlinedButton(
                        onClick = {
                            pendingScrub = true
                            createLauncher.launch(name.removeSuffix(".pdf") + "_clean.pdf")
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) { Text("Scrub metadata") }
                }
                Text(
                    "Scrub metadata clears Title, Author, Subject, Keywords, Creator, Producer, dates and XMP data in the saved copy.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (busy && info != null) {
                CircularProgressIndicator(Modifier.height(20.dp))
            }
            if (message.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ReadOnlyRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium)
    }
}
