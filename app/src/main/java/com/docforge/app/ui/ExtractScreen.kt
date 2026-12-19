package com.docforge.app.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.AttachmentInfo
import com.docforge.app.pdf.ExtractedImage
import com.docforge.app.pdf.ExtractionTools
import com.docforge.app.pdf.FontInfo
import com.docforge.app.pdf.TextOutputFormat
import com.docforge.app.pdf.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The extraction suite: images, layout-preserving text, fonts and attachments of one PDF.
 *
 * Each card does one job and reports what it found. Everything is read-only; the source PDF is
 * opened once per action and closed again.
 */
@Composable
fun ExtractScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }

    var images by remember { mutableStateOf<List<ExtractedImage>>(emptyList()) }
    var selectedImages by remember { mutableStateOf<Set<String>>(emptySet()) }
    var imageNote by remember { mutableStateOf("") }

    var format by remember { mutableStateOf(TextOutputFormat.TEXT) }
    var extractedText by remember { mutableStateOf("") }

    var fonts by remember { mutableStateOf<List<FontInfo>>(emptyList()) }
    var pendingFont by remember { mutableStateOf<FontInfo?>(null) }

    var attachments by remember { mutableStateOf<List<AttachmentInfo>>(emptyList()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            uri = picked
            images = emptyList()
            fonts = emptyList()
            attachments = emptyList()
            extractedText = ""
            imageNote = ""
            status = ""
        }
    }

    val imageFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        val source = uri
        if (folder != null && source != null) {
            scope.launch {
                busy = true
                val chosen = images.filter { it.displayName in selectedImages }
                val result = runCatching { ExtractionTools.saveImages(context, chosen, folder) }
                busy = false
                status = result.fold(
                    onSuccess = { "Saved $it image(s)." },
                    onFailure = { "Could not save images: ${it.message}" }
                )
            }
        }
    }

    val attachmentFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        val source = uri
        if (folder != null && source != null) {
            scope.launch {
                busy = true
                val result = runCatching {
                    withContext(Dispatchers.IO) { ExtractionTools.saveAttachments(context, source, null, folder) }
                }
                busy = false
                status = result.fold(
                    onSuccess = { "Saved $it attachment(s)." },
                    onFailure = { "Could not save attachments: ${it.message}" }
                )
            }
        }
    }

    val saveTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { out ->
        if (out != null) writeText(context, out, extractedText) { status = it }
    }
    val saveMarkdown = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { out ->
        if (out != null) writeText(context, out, extractedText) { status = it }
    }
    val saveHtml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { out ->
        if (out != null) writeText(context, out, extractedText) { status = it }
    }
    val saveFont = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("font/ttf")) { out ->
        val font = pendingFont
        val source = uri
        if (out != null && font != null && source != null) {
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) { ExtractionTools.fontFile(context, source, font.name) }
                }
                result.fold(
                    onSuccess = { pair ->
                        if (pair == null) {
                            status = "\"${font.name}\" is not embedded, so it cannot be extracted."
                        } else {
                            ExtractionTools.writeBytes(context, out, pair.first)
                            status = "Font saved as .${pair.second}"
                        }
                    },
                    onFailure = { status = "Could not extract the font: ${it.message}" }
                )
                pendingFont = null
            }
        }
    }

    ToolScaffold(title = "Extract", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PickPdfButton(label = uri?.let { "PDF: ${documentName(context, it)}" } ?: "Pick a PDF") { uri = it }
            if (busy) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("  Working…", style = MaterialTheme.typography.bodySmall)
            }
            if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)

            // ---------------------------------------------------------- images
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Images", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "All embedded images are decoded to PNG, including JPEG and CCITT fax images.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = uri != null && !busy,
                            onClick = {
                                val source = uri ?: return@Button
                                scope.launch {
                                    busy = true
                                    val result = runCatching {
                                        withContext(Dispatchers.IO) { ExtractionTools.images(context, source) }
                                    }
                                    busy = false
                                    result.fold(
                                        onSuccess = { extraction ->
                                            images = extraction.images
                                            selectedImages = extraction.images.map { it.displayName }.toSet()
                                            imageNote = extraction.note
                                        },
                                        onFailure = { imageNote = "Could not read images: ${it.message}" }
                                    )
                                }
                            }
                        ) { Text("Find images") }
                        OutlinedButton(
                            enabled = images.isNotEmpty() && selectedImages.isNotEmpty() && !busy,
                            onClick = { imageFolder.launch(null) }
                        ) { Text("Save selected") }
                    }
                    if (imageNote.isNotBlank()) Text(imageNote, style = MaterialTheme.typography.bodySmall)
                    if (images.isNotEmpty()) {
                        Text(
                            "${selectedImages.size} of ${images.size} selected",
                            style = MaterialTheme.typography.labelSmall
                        )
                        images.chunked(3).forEach { rowImages ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowImages.forEach { image ->
                                    val selected = image.displayName in selectedImages
                                    Column(Modifier.clickable {
                                        selectedImages = if (selected) {
                                            selectedImages - image.displayName
                                        } else {
                                            selectedImages + image.displayName
                                        }
                                    }) {
                                        val bitmap = remember(image.displayName) {
                                            runCatching {
                                                BitmapFactory.decodeByteArray(image.png, 0, image.png.size)
                                            }.getOrNull()
                                        }
                                        Box(
                                            Modifier
                                                .size(96.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .border(
                                                    width = if (selected) 2.dp else 1.dp,
                                                    color = if (selected) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.colorScheme.outlineVariant
                                                    },
                                                    shape = RoundedCornerShape(8.dp)
                                                )
                                        ) {
                                            if (bitmap != null) {
                                                Image(
                                                    bitmap = bitmap.asImageBitmap(),
                                                    contentDescription = image.displayName,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Fit
                                                )
                                            } else {
                                                Text("?", Modifier.padding(8.dp))
                                            }
                                        }
                                        Text(
                                            "p${image.pageIndex + 1} · ${image.sizeLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 2
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ---------------------------------------------------------- text
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Text with layout", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Keeps reading order, columns, tabs and paragraph gaps.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextOutputFormat.entries.forEach { option ->
                            FilterChip(
                                selected = format == option,
                                onClick = { format = option },
                                label = { Text(option.label) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = uri != null && !busy,
                            onClick = {
                                val source = uri ?: return@Button
                                scope.launch {
                                    busy = true
                                    val result = runCatching {
                                        withContext(Dispatchers.IO) {
                                            ExtractionTools.text(context, source, format)
                                        }
                                    }
                                    busy = false
                                    result.fold(
                                        onSuccess = { extractedText = it },
                                        onFailure = { status = "Could not extract text: ${it.message}" }
                                    )
                                }
                            }
                        ) { Text("Extract") }
                        OutlinedButton(
                            enabled = extractedText.isNotBlank(),
                            onClick = {
                                when (format) {
                                    TextOutputFormat.TEXT -> saveTxt.launch("extracted.txt")
                                    TextOutputFormat.MARKDOWN -> saveMarkdown.launch("extracted.md")
                                    TextOutputFormat.HTML -> saveHtml.launch("extracted.html")
                                }
                            }
                        ) { Text("Save") }
                    }
                    if (extractedText.isNotBlank()) {
                        Text(
                            extractedText.take(1200),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 16
                        )
                    }
                }
            }

            // ---------------------------------------------------------- fonts
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Fonts", style = MaterialTheme.typography.titleSmall)
                    Button(
                        enabled = uri != null && !busy,
                        onClick = {
                            val source = uri ?: return@Button
                            scope.launch {
                                busy = true
                                val result = runCatching {
                                    withContext(Dispatchers.IO) { ExtractionTools.fonts(context, source) }
                                }
                                busy = false
                                result.fold(
                                    onSuccess = { fonts = it },
                                    onFailure = { status = "Could not read fonts: ${it.message}" }
                                )
                            }
                        }
                    ) { Text("List fonts") }
                    fonts.forEach { font ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(font.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${font.subtype} · page ${font.pageIndex + 1} · " +
                                        if (font.embedded) "embedded" else "not embedded",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (font.embedded) {
                                TextButton(onClick = {
                                    pendingFont = font
                                    saveFont.launch(font.name.replace(Regex("[^A-Za-z0-9_.-]"), "_") + ".ttf")
                                }) { Text("Extract") }
                            } else {
                                Text(
                                    "Not embedded",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }

            // ---------------------------------------------------------- attachments
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Attachments", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = uri != null && !busy,
                            onClick = {
                                val source = uri ?: return@Button
                                scope.launch {
                                    busy = true
                                    val result = runCatching {
                                        withContext(Dispatchers.IO) {
                                            ExtractionTools.attachments(context, source)
                                        }
                                    }
                                    busy = false
                                    result.fold(
                                        onSuccess = { attachments = it },
                                        onFailure = { status = "Could not read attachments: ${it.message}" }
                                    )
                                }
                            }
                        ) { Text("List attachments") }
                        OutlinedButton(
                            enabled = attachments.isNotEmpty() && !busy,
                            onClick = { attachmentFolder.launch(null) }
                        ) { Text("Save all") }
                    }
                    if (attachments.isEmpty()) {
                        Text("No attachments listed yet.", style = MaterialTheme.typography.bodySmall)
                    }
                    attachments.forEach { attachment ->
                        Column(Modifier.fillMaxWidth()) {
                            Text(attachment.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${formatBytes(attachment.sizeBytes)} · ${attachment.mimeType}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

private fun writeText(
    context: android.content.Context,
    target: Uri,
    text: String,
    report: (String) -> Unit
) {
    val result = runCatching {
        context.contentResolver.openOutputStream(target, "wt")?.use {
            it.write(text.toByteArray(Charsets.UTF_8))
        } ?: error("Cannot write output")
    }
    report(if (result.isSuccess) "Text saved." else "Could not save: ${result.exceptionOrNull()?.message}")
}
