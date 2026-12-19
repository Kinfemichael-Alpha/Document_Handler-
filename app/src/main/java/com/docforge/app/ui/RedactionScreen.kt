package com.docforge.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationStore
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.pdf.RedactionTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Applies structural redactions: every redaction box stored in the annotation sidecar of the
 * chosen PDF is burned into a new copy, the text under the boxes is removed from the content
 * stream, intersecting images are dropped and a verification pass must pass before saving.
 */
@Composable
fun RedactionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    val name = rememberDocumentName(uri)
    var refresh by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    val redactions by produceState<List<Annotation>>(emptyList(), uri, refresh) {
        val picked = uri
        value = if (picked == null) emptyList() else withContext(Dispatchers.IO) {
            AnnotationStore(context.applicationContext).load(picked.toString())
                .filter { it.type == AnnotationType.REDACTION }
        }
    }

    // Cached copy of the picked PDF + page count for rendering the preview.
    val source by produceState<Pair<File, Int>?>(null, uri) {
        val picked = uri
        value = null
        if (picked != null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(context.cacheDir, "redact_preview_source.pdf")
                    context.contentResolver.openInputStream(picked)?.use { src ->
                        file.outputStream().use { dst -> src.copyTo(dst) }
                    } ?: error("Cannot open the PDF")
                    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    val count = pfd.use { PdfRenderer(it).use { r -> r.pageCount } }
                    file to count
                }.getOrNull()
            }
        }
    }

    val previewPage = remember(redactions) { redactions.minOfOrNull { it.pageIndex } ?: 0 }
    val previewBitmap by produceState<Bitmap?>(null, source, previewPage) {
        val src = source
        value = null
        if (src != null) {
            value = withContext(Dispatchers.IO) { renderRedactPreview(src.first, previewPage, 900) }
        }
    }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        val picked = uri
        if (out != null && picked != null) {
            busy = true
            message = ""
            failed = false
            val boxes = redactions
            scope.launch {
                val attempted = runCatching {
                    withContext(Dispatchers.IO) { RedactionTools.apply(context, picked, boxes, out) }
                }
                busy = false
                attempted.fold(
                    onSuccess = { result ->
                        // The applied boxes are burned in now; drop them from the sidecar list.
                        withContext(Dispatchers.IO) {
                            val store = AnnotationStore(context.applicationContext)
                            val remaining = store.load(picked.toString()).filter { it.type != AnnotationType.REDACTION }
                            store.save(picked.toString(), remaining)
                        }
                        refresh++
                        message = "Redaction complete: ${result.redactedCharacters} character(s) and " +
                            "${result.removedImages} image(s) removed on ${result.redactedPages} page(s). Verification passed."
                    },
                    onFailure = {
                        failed = true
                        message = "Redaction failed: ${it.message}"
                    }
                )
            }
        }
    }

    ToolScaffold(title = "Redaction", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (uri == null) {
                Text(
                    "Redaction removes content from the PDF itself, not just visually. Add redaction boxes in the viewer (annotate mode → Redaction tool), then apply them here.",
                    style = MaterialTheme.typography.bodyMedium
                )
                PickPdfButton(label = "Choose PDF") { picked ->
                    uri = picked
                    message = ""
                    failed = false
                }
                return@Column
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { refresh++ }, enabled = !busy) { Text("Refresh") }
                OutlinedButton(onClick = { uri = null; message = "" }, enabled = !busy) { Text("Change") }
            }

            val pageCount = redactions.map { it.pageIndex }.distinct().size
            Text(
                if (redactions.isEmpty()) "No redaction boxes in this document"
                else "${redactions.size} redaction box(es) on $pageCount page(s)",
                style = MaterialTheme.typography.titleMedium
            )

            if (redactions.isNotEmpty()) {
                val bitmap = previewBitmap
                if (bitmap != null) {
                    val aspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
                    Box(Modifier.fillMaxWidth().aspectRatio(aspect.coerceIn(0.3f, 3f))) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Preview of page ${previewPage + 1}",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                        Canvas(Modifier.fillMaxSize()) {
                            redactions.filter { it.pageIndex == previewPage }.forEach { a ->
                                val b = a.bounds
                                drawRect(
                                    color = androidx.compose.ui.graphics.Color.Black,
                                    topLeft = Offset(b.x * size.width, b.y * size.height),
                                    size = Size(b.w * size.width, b.h * size.height)
                                )
                            }
                        }
                    }
                    Text("Preview: page ${previewPage + 1}", style = MaterialTheme.typography.labelSmall)
                }
            } else {
                Text(
                    "Open this PDF in the viewer, turn on annotate mode, pick the Redaction tool and drag a box over the content. Then return here.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = { createLauncher.launch(name.removeSuffix(".pdf") + "_redacted.pdf") },
                enabled = !busy && redactions.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Applying redactions…" else "Apply redactions and save") }

            Text(
                "How it works: text inside each box is removed from the page content stream, images that touch a box are removed, a solid black box is drawn over the area, and the saved file is verified by re-extracting its text. If verification fails, nothing is saved.",
                style = MaterialTheme.typography.bodySmall
            )
            if (message.isNotEmpty()) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

private fun renderRedactPreview(file: File, pageIndex: Int, widthPx: Int): Bitmap? = runCatching {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            val index = pageIndex.coerceIn(0, renderer.pageCount - 1)
            renderer.openPage(index).use { page ->
                val width = widthPx.coerceAtLeast(200)
                val scale = width.toFloat() / page.width
                val bitmap = Bitmap.createBitmap(width, (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }
}.getOrNull()
