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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.docforge.app.pdf.ConversionTools
import com.docforge.app.pdf.HtmlPdf
import com.docforge.app.pdf.ImageFormat
import com.docforge.app.pdf.PageSizeOption
import com.docforge.app.pdf.PdfIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Every conversion that the screen offers. All of them run fully offline. */
private enum class Conversion(val title: String, val subtitle: String, val icon: ImageVector) {
    PDF_TEXT("PDF → Text", "Plain .txt with the text of every page", Icons.Filled.Description),
    PDF_HTML("PDF → HTML", "Structured .html with headings and paragraphs", Icons.Filled.Code),
    PDF_MARKDOWN("PDF → Markdown", "Basic .md with headings and paragraphs", Icons.Filled.TextFields),
    PDF_IMAGES("PDF → Images", "PNG or JPEG per page, page range and DPI", Icons.Filled.Image),
    IMAGES_PDF("Images → PDF", "One page per picked image", Icons.Filled.PictureAsPdf),
    TEXT_PDF("Text → PDF", "A .txt file on A4 or Letter pages", Icons.Filled.Description),
    MARKDOWN_PDF("Markdown → PDF", "Headings, lists, code, bold and italic", Icons.Filled.TextFields),
    HTML_PDF("HTML → PDF", "Rendered with the Android print engine", Icons.Filled.Code),
    EPUB_TEXT("EPUB → Text", "Chapter text of an EPUB book", Icons.AutoMirrored.Filled.MenuBook)
}

/**
 * Convert screen. One card per conversion; each card picks an input, then a CreateDocument
 * target (or a folder for image export). The DOCX conversions are intentionally absent: a
 * correct offline DOCX writer needs a large office-format library, so it is listed as a later
 * item in the README instead of shipping something that produces broken files.
 */
@Composable
fun ConvertScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var active by remember { mutableStateOf<Conversion?>(null) }
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var pdfPages by remember { mutableIntStateOf(0) }
    var otherUri by remember { mutableStateOf<Uri?>(null) }
    var images by remember { mutableStateOf<List<Uri>>(emptyList()) }

    var pageSize by remember { mutableStateOf(PageSizeOption.A4) }
    var pageRange by remember { mutableStateOf("") }
    var dpi by remember { mutableStateOf(150f) }
    var quality by remember { mutableStateOf(85f) }
    var imageFormat by remember { mutableStateOf(ImageFormat.PNG) }

    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun baseName(uri: Uri?): String =
        (uri?.let { documentName(context, it) } ?: "document")
            .substringBeforeLast('.')
            .ifBlank { "document" }

    fun runAction(label: String, block: suspend () -> String) {
        busy = true
        message = ""
        failed = false
        scope.launch {
            val result = runCatching { block() }
            busy = false
            result.fold(
                onSuccess = { message = it },
                onFailure = { failed = true; message = "$label failed: ${it.message}" }
            )
        }
    }

    // ---------------------------------------------------------------- output launchers

    val savePdf = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        if (out == null) return@rememberLauncherForActivityResult
        val kind = active
        val pdf = pdfUri
        val input = otherUri
        runAction("Conversion") {
            when (kind) {
                Conversion.IMAGES_PDF -> {
                    val pages = withContext(Dispatchers.IO) {
                        ConversionTools.imagesToPdf(context, images, pageSize, out)
                    }
                    "$pages page(s) written to the PDF."
                }
                Conversion.TEXT_PDF -> {
                    val pages = withContext(Dispatchers.IO) {
                        ConversionTools.textFileToPdf(
                            context,
                            input ?: error("Pick a text file first"),
                            pageSize,
                            out
                        )
                    }
                    "PDF saved with $pages page(s)."
                }
                Conversion.MARKDOWN_PDF -> {
                    val pages = withContext(Dispatchers.IO) {
                        ConversionTools.markdownFileToPdf(
                            context,
                            input ?: error("Pick a Markdown file first"),
                            pageSize,
                            out
                        )
                    }
                    "PDF saved with $pages page(s)."
                }
                Conversion.HTML_PDF -> {
                    if (pdf == null) error("Pick an HTML file first")
                    val html = withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(pdf)?.use { it.readBytes() }
                            ?: error("Cannot open the HTML file")
                        ConversionTools.decodeText(bytes)
                    }
                    val pages = HtmlPdf.convert(context, html, out)
                    "PDF saved with $pages page(s)."
                }
                else -> error("No active conversion")
            }
        }
    }

    val saveText = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { out ->
        if (out == null) return@rememberLauncherForActivityResult
        val pdf = pdfUri
        val input = otherUri
        runAction("Conversion") {
            when (active) {
                Conversion.PDF_TEXT -> {
                    val pages = withContext(Dispatchers.IO) {
                        ConversionTools.exportPlainText(context, pdf ?: error("Pick a PDF first"), out)
                    }
                    "Text saved ($pages page(s))."
                }
                Conversion.EPUB_TEXT -> {
                    val chapters = withContext(Dispatchers.IO) {
                        ConversionTools.epubToText(context, input ?: error("Pick an EPUB first"), out)
                    }
                    "Text saved from $chapters chapter(s)."
                }
                else -> error("No active conversion")
            }
        }
    }

    val saveHtml = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { out ->
        val pdf = pdfUri
        if (out != null && pdf != null) {
            runAction("Conversion") {
                val pages = withContext(Dispatchers.IO) {
                    ConversionTools.exportMarkup(context, pdf, out, markdown = false, title = baseName(pdf))
                }
                "HTML saved ($pages page(s))."
            }
        }
    }

    val saveMarkdown = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { out ->
        val pdf = pdfUri
        if (out != null && pdf != null) {
            runAction("Conversion") {
                val pages = withContext(Dispatchers.IO) {
                    ConversionTools.exportMarkup(context, pdf, out, markdown = true, title = baseName(pdf))
                }
                "Markdown saved ($pages page(s))."
            }
        }
    }

    val saveImagesFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { folder ->
        val pdf = pdfUri
        if (folder != null && pdf != null) {
            runAction("Image export") {
                val written = withContext(Dispatchers.IO) {
                    val indices = ConversionTools.pageIndices(pageRange, pdfPages)
                    ConversionTools.pdfToImages(
                        context = context,
                        source = pdf,
                        folder = folder,
                        pageIndices = indices,
                        dpi = dpi.roundToInt(),
                        format = imageFormat,
                        quality = quality.roundToInt(),
                        baseName = baseName(pdf)
                    )
                }
                "$written image(s) written to the chosen folder."
            }
        }
    }

    // ---------------------------------------------------------------- input launchers

    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pdfUri = uri
        val kind = active
        when (kind) {
            Conversion.PDF_TEXT -> saveText.launch(baseName(uri) + ".txt")
            Conversion.PDF_HTML -> saveHtml.launch(baseName(uri) + ".html")
            Conversion.PDF_MARKDOWN -> saveMarkdown.launch(baseName(uri) + ".md")
            Conversion.PDF_IMAGES -> {
                busy = true
                scope.launch {
                    pdfPages = withContext(Dispatchers.IO) {
                        runCatching { PdfIo.open(context, uri).use { it.numberOfPages } }.getOrDefault(0)
                    }
                    busy = false
                    if (pdfPages > 0) {
                        saveImagesFolder.launch(null)
                    } else {
                        failed = true
                        message = "Cannot read the page count of this PDF."
                    }
                }
            }
            else -> Unit
        }
    }

    val pickSingleFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        otherUri = uri
        when (active) {
            Conversion.TEXT_PDF -> savePdf.launch(baseName(uri) + ".pdf")
            Conversion.MARKDOWN_PDF -> savePdf.launch(baseName(uri) + ".pdf")
            Conversion.HTML_PDF -> {
                pdfUri = uri
                savePdf.launch(baseName(uri) + ".pdf")
            }
            Conversion.EPUB_TEXT -> saveText.launch(baseName(uri) + ".txt")
            else -> Unit
        }
    }

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        images = uris
        savePdf.launch("images.pdf")
    }

    // ---------------------------------------------------------------- screen

    ToolScaffold(title = "Convert", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "All conversions run on this device. Nothing is uploaded.",
                style = MaterialTheme.typography.bodyMedium
            )

            Text("From PDF", style = MaterialTheme.typography.titleMedium)
            ConvertCard(Conversion.PDF_TEXT, active == Conversion.PDF_TEXT) {
                active = Conversion.PDF_TEXT; message = ""; failed = false
                pickPdf.launch(arrayOf("application/pdf"))
            }
            ConvertCard(Conversion.PDF_HTML, active == Conversion.PDF_HTML) {
                active = Conversion.PDF_HTML; message = ""; failed = false
                pickPdf.launch(arrayOf("application/pdf"))
            }
            ConvertCard(Conversion.PDF_MARKDOWN, active == Conversion.PDF_MARKDOWN) {
                active = Conversion.PDF_MARKDOWN; message = ""; failed = false
                pickPdf.launch(arrayOf("application/pdf"))
            }
            ConvertCard(Conversion.PDF_IMAGES, active == Conversion.PDF_IMAGES) {
                active = Conversion.PDF_IMAGES; message = ""; failed = false
                pickPdf.launch(arrayOf("application/pdf"))
            }

            Text("To PDF", style = MaterialTheme.typography.titleMedium)
            ConvertCard(Conversion.IMAGES_PDF, active == Conversion.IMAGES_PDF) {
                active = Conversion.IMAGES_PDF; message = ""; failed = false
                pickImages.launch(arrayOf("image/*"))
            }
            ConvertCard(Conversion.TEXT_PDF, active == Conversion.TEXT_PDF) {
                active = Conversion.TEXT_PDF; message = ""; failed = false
                pickSingleFile.launch(arrayOf("text/plain"))
            }
            ConvertCard(Conversion.MARKDOWN_PDF, active == Conversion.MARKDOWN_PDF) {
                active = Conversion.MARKDOWN_PDF; message = ""; failed = false
                pickSingleFile.launch(arrayOf("text/markdown", "text/plain"))
            }
            ConvertCard(Conversion.HTML_PDF, active == Conversion.HTML_PDF) {
                active = Conversion.HTML_PDF; message = ""; failed = false
                pickSingleFile.launch(arrayOf("text/html", "text/plain"))
            }

            Text("Other", style = MaterialTheme.typography.titleMedium)
            ConvertCard(Conversion.EPUB_TEXT, active == Conversion.EPUB_TEXT) {
                active = Conversion.EPUB_TEXT; message = ""; failed = false
                pickSingleFile.launch(arrayOf("application/epub+zip", "*/*"))
            }

            if (active == Conversion.PDF_IMAGES) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Image export options", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = pageRange,
                            onValueChange = { pageRange = it },
                            label = { Text("Pages, e.g. 1-3,5 (empty = all)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImageFormat.entries.forEach { format ->
                                FilterChip(
                                    selected = imageFormat == format,
                                    onClick = { imageFormat = format },
                                    label = { Text(format.label) }
                                )
                            }
                        }
                        Text("DPI: ${dpi.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                        Slider(value = dpi, onValueChange = { dpi = it }, valueRange = 72f..300f)
                        if (imageFormat == ImageFormat.JPEG) {
                            Text("JPEG quality: ${quality.roundToInt()}", style = MaterialTheme.typography.labelMedium)
                            Slider(value = quality, onValueChange = { quality = it }, valueRange = 30f..100f)
                        }
                    }
                }
            }

            if (active == Conversion.TEXT_PDF || active == Conversion.MARKDOWN_PDF ||
                active == Conversion.HTML_PDF || active == Conversion.IMAGES_PDF
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageSizeOption.entries.forEach { option ->
                        FilterChip(
                            selected = pageSize == option,
                            onClick = { pageSize = option },
                            label = { Text(option.label) }
                        )
                    }
                }
            }

            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (message.isNotEmpty()) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }

            Text(
                "Not included: PDF → DOCX and DOCX → PDF. A correct Word writer needs a large office-format library that this offline app does not ship. See the README for the plan.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

}

/** One conversion card. */
@Composable
private fun ConvertCard(conversion: Conversion, selected: Boolean, onOpen: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(conversion.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(16.dp))
            Column {
                Text(conversion.title, style = MaterialTheme.typography.titleMedium)
                Text(conversion.subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
