package com.docforge.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.TemplateInfo
import com.docforge.app.pdf.TemplateLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Template library. Built-in pages (blank, lined, grid, meeting notes, invoice, receipt, to-do and
 * cover) are generated as real PDFs in app-private storage, so a tap opens the normal viewer and
 * every annotation, fill and export tool works on them. A page of any document can also be saved
 * here as a template.
 */
@Composable
fun TemplatesScreen(
    onBack: () -> Unit,
    onOpen: (Uri, String) -> Unit
) {
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val templates by produceState<List<TemplateInfo>?>(null, refresh) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching { TemplateLibrary.templates(context.applicationContext) }.getOrNull()
        }
    }
    var message by remember { mutableStateOf("") }
    var saveSource by remember { mutableStateOf<Uri?>(null) }
    var savesDialog by remember { mutableStateOf(false) }

    val pickSource = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            saveSource = uri
            savesDialog = true
        }
    }

    ToolScaffold(title = "Templates", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { pickSource.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Save a page as template")
                }
            }
            if (message.isNotEmpty()) {
                Text(message, style = MaterialTheme.typography.bodySmall)
            }

            val list = templates
            if (list == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list, key = { it.id }) { template ->
                        TemplateCard(
                            template = template,
                            onOpen = { onOpen(template.uri(context), "${template.name}.pdf") },
                            onDelete = if (template.builtIn) null else {
                                {
                                    val removed = TemplateLibrary.delete(template)
                                    message = if (removed) "Template deleted." else "Could not delete the template."
                                    refresh++
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (savesDialog) {
        SaveTemplateDialog(
            source = saveSource,
            onDismiss = { savesDialog = false },
            onSave = { page, name ->
                val source = saveSource
                savesDialog = false
                if (source != null) {
                    val outcome = runCatching {
                        TemplateLibrary.savePageAsTemplate(context.applicationContext, source, page - 1, name)
                    }
                    message = outcome.fold(
                        onSuccess = { "Template \"${it.name}\" saved." },
                        onFailure = { "Could not save the template: ${it.message}" }
                    )
                    refresh++
                }
            }
        )
    }
}

@Composable
private fun TemplateCard(
    template: TemplateInfo,
    onOpen: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val preview by produceState<Bitmap?>(null, template.file) {
        value = withContext(Dispatchers.IO) { renderTemplate(template.file, 420) }
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.707f)
                    .background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(12.dp))
            ) {
                val bitmap = preview
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = template.name,
                        modifier = Modifier.fillMaxSize().padding(2.dp),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Dashboard, contentDescription = null, tint = androidx.compose.ui.graphics.Color.LightGray)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        template.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (template.builtIn) "Built-in" else "Saved page",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete template")
                    }
                }
            }
        }
    }
}

@Composable
private fun SaveTemplateDialog(
    source: Uri?,
    onDismiss: () -> Unit,
    onSave: (page: Int, name: String) -> Unit
) {
    val context = LocalContext.current
    val name = rememberDocumentName(source)
    var page by remember { mutableStateOf("1") }
    var templateName by remember { mutableStateOf(name.substringBeforeLast('.').ifBlank { "Template" }) }
    val pageCount by produceState(0, source) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                source?.let { uri ->
                    context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                        PdfRenderer(pfd).use { it.pageCount }
                    }
                } ?: 0
            }.getOrDefault(0)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save page as template") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${source?.let { documentName(context, it) } ?: "Document"} · $pageCount page(s)",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = page,
                    onValueChange = { page = it.filter(Char::isDigit) },
                    label = { Text("Page number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = templateName,
                    onValueChange = { templateName = it },
                    label = { Text("Template name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val number = page.toIntOrNull() ?: 1
                    onSave(number.coerceIn(1, maxOf(pageCount, 1)), templateName)
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** First page of a template file as a white-backed bitmap. */
private fun renderTemplate(file: java.io.File, widthPx: Int): Bitmap? = runCatching {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            renderer.openPage(0).use { page ->
                val width = widthPx.coerceAtLeast(120)
                val scale = width.toFloat() / page.width
                val bitmap = Bitmap.createBitmap(
                    width,
                    (page.height * scale).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888
                )
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }
}.getOrNull()
