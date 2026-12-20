package com.docforge.app.ui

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.data.UserFontStore
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream

/**
 * Imported fonts. A picked TTF/OTF is parsed with the same PdfBox loader that embeds it in an
 * exported PDF, so an unusable file is rejected before it is stored.
 */
@Composable
fun FontsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { UserFontStore(context.applicationContext) }
    var fonts by remember { mutableStateOf(store.families()) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        message = ""
        failed = false
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Cannot read the file")
                    val display = androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)?.name
                        ?: "Custom font"
                    val family = display.substringBeforeLast('.').replace('_', ' ')
                    val extension = display.substringAfterLast('.', "ttf").lowercase()
                    if (extension != "ttf" && extension != "otf") error("Pick a .ttf or .otf file")
                    PDDocument().use { doc ->
                        PDType0Font.load(doc, ByteArrayInputStream(bytes))
                    }
                    store.import(family, extension, bytes) ?: error("Cannot store the font")
                }
            }
            outcome.fold(
                onSuccess = { fonts = store.families(); message = "Font \"$it\" imported." },
                onFailure = { failed = true; message = "Not a usable font: ${it.message}" }
            )
        }
    }

    ToolScaffold(title = "Fonts", onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                    Text(
                        "Import a font from the device. Imported fonts appear in the text box and text watermark font pickers, and are embedded when the page is exported.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(onClick = { picker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*")) }) {
                        Text("Import font")
                    }
                }
            }
            if (message.isNotEmpty()) {
                item {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            item { HorizontalDivider() }
            if (fonts.isEmpty()) {
                item { Text("No imported fonts yet.", style = MaterialTheme.typography.bodySmall) }
            }
            items(fonts, key = { it }) { family ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(family, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "The quick brown fox jumps over the lazy dog. 1234567890",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2
                        )
                    }
                    OutlinedButton(onClick = { store.delete(family); fonts = store.families() }) { Text("Delete") }
                }
            }
        }
    }
}
