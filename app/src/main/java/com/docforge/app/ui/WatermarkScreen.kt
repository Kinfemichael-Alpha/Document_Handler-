package com.docforge.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.docforge.app.annotations.FontCatalog
import com.docforge.app.data.AppSettings
import com.docforge.app.pdf.WatermarkPageMode
import com.docforge.app.pdf.WatermarkPosition
import com.docforge.app.pdf.WatermarkSpec
import com.docforge.app.pdf.WatermarkTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt
import com.docforge.app.data.WatermarkTemplateStore
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.horizontalScroll

/** Text or image watermark with a live preview of the first affected page. */
@Composable
fun WatermarkScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { AppSettings(context.applicationContext) }
    val fonts = rememberDocFonts(context)
    val measurer = rememberTextMeasurer()

    var uri by remember { mutableStateOf<Uri?>(null) }
    val name = rememberDocumentName(uri)
    var useImage by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("CONFIDENTIAL") }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
    var fontFamily by remember { mutableStateOf(FontCatalog.INTER) }
    var fontSize by remember { mutableFloatStateOf(48f) }
    var colorHex by remember { mutableStateOf("#808080") }
    var opacity by remember { mutableFloatStateOf(0.3f) }
    var rotation by remember { mutableFloatStateOf(45f) }
    var position by remember { mutableStateOf(WatermarkPosition.CENTER) }
    var pageMode by remember { mutableStateOf(WatermarkPageMode.ALL) }
    var pageRange by remember { mutableStateOf("") }
    var imageFraction by remember { mutableFloatStateOf(0.4f) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    val spec = WatermarkSpec(
        text = text,
        imageUri = if (useImage) imageUri else null,
        fontFamily = fontFamily,
        fontSize = fontSize,
        color = colorHex,
        opacity = opacity,
        rotation = rotation,
        position = position,
        pageMode = pageMode,
        pageRange = pageRange,
        imageWidthFraction = imageFraction
    )

    // Cached copy of the source plus its page count, used for the live preview.
    val source by produceState<Pair<File, Int>?>(null, uri) {
        val picked = uri
        value = null
        if (picked != null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(context.cacheDir, "wm_preview_source.pdf")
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
    DisposableEffect(uri) {
        onDispose {
            runCatching { File(context.cacheDir, "wm_preview_source.pdf").delete() }
        }
    }

    val previewIndex = remember(source, spec.pageMode, spec.pageRange, spec.position) {
        val src = source
        if (src == null) 0 else WatermarkTools.targetPages(src.second, spec).firstOrNull() ?: 0
    }
    val previewImage by produceState<Bitmap?>(null, source, previewIndex) {
        val src = source
        value = null
        if (src != null) {
            value = withContext(Dispatchers.IO) { renderPreview(context, src.first, previewIndex, 900) }
        }
    }
    val watermarkImage by produceState<Bitmap?>(null, spec.imageUri) {
        val imgUri = spec.imageUri
        value = if (imgUri == null) null else withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(imgUri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
    }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        val picked = uri
        if (out != null && picked != null) {
            busy = true
            message = ""
            val current = spec
            scope.launch {
                val attempted = runCatching {
                    withContext(Dispatchers.IO) { WatermarkTools.apply(context, picked, out, current) }
                }
                busy = false
                attempted.fold(
                    onSuccess = { count ->
                        // Remember the configuration so Batch can reuse it for many files.
                        settings.saveWatermark(current)
                        message = "Watermark added to $count page(s). This setup is saved for Batch."
                    },
                    onFailure = { message = "Failed: ${it.message}" }
                )
            }
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { picked ->
        if (picked != null) imageUri = picked
    }

    // v8b: named watermark templates.
    val templateStore = remember { WatermarkTemplateStore(context.applicationContext) }
    var templates by remember { mutableStateOf(templateStore.load()) }
    var templateDialog by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf("" ) }
    var manageTemplates by remember { mutableStateOf(false) }

    fun applyTemplate(saved: WatermarkSpec) {
        useImage = false
        text = saved.text
        fontFamily = saved.fontFamily
        fontSize = saved.fontSize
        colorHex = saved.color
        opacity = saved.opacity
        rotation = saved.rotation
        position = saved.position
        pageRange = saved.pageRange
    }

    ToolScaffold(title = "Watermark", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uri == null) {
                Text("Choose a PDF to add a watermark to.", style = MaterialTheme.typography.bodyMedium)
                PickPdfButton(label = "Choose PDF") { uri = it }
                return@Column
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { uri = null; message = "" }, enabled = !busy) { Text("Change") }
            }

            // Quick pick of saved templates.
            if (templates.isNotEmpty()) {
                V8SectionLabel("Saved templates")
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    templates.forEach { template ->
                        FilterChip(
                            selected = spec.text == template.spec.text && spec.fontFamily == template.spec.fontFamily,
                            onClick = { applyTemplate(template.spec) },
                            label = { Text(template.name) }
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { templateName = spec.text.take(24); templateDialog = true }) {
                    Text("Save as template")
                }
                if (templates.isNotEmpty()) {
                    OutlinedButton(onClick = { manageTemplates = true }) { Text("Manage") }
                }
            }
            if (templateDialog) {
                AlertDialog(
                    onDismissRequest = { templateDialog = false },
                    title = { Text("Save watermark template") },
                    text = {
                        OutlinedTextField(
                            value = templateName,
                            onValueChange = { templateName = it },
                            label = { Text("Name") },
                            singleLine = true
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            templateStore.add(templateName.ifBlank { "Template" }, spec)
                            templates = templateStore.load()
                            templateDialog = false
                            message = "Template saved."
                        }) { Text("Save") }
                    },
                    dismissButton = { TextButton(onClick = { templateDialog = false }) { Text("Cancel") } }
                )
            }
            if (manageTemplates) {
                AlertDialog(
                    onDismissRequest = { manageTemplates = false },
                    title = { Text("Templates") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            templates.forEach { template ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(template.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    TextButton(onClick = {
                                        templateStore.delete(template.id)
                                        templates = templateStore.load()
                                    }) { Text("Delete") }
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { manageTemplates = false }) { Text("Close") } }
                )
            }

            // Live preview of the first affected page.
            val bitmap = previewImage
            if (bitmap != null) {
                val previewAspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(previewAspect.coerceIn(0.3f, 3f))
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Preview of page ${previewIndex + 1}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                    Canvas(Modifier.fillMaxSize()) {
                        drawWatermarkPreview(
                            spec = spec,
                            fontFamily = fonts[spec.fontFamily] ?: FontFamily.Default,
                            measurer = measurer,
                            image = watermarkImage
                        )
                    }
                }
                Text("Preview: page ${previewIndex + 1}", style = MaterialTheme.typography.labelSmall)
            } else {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Text("Loading preview…", style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !useImage, onClick = { useImage = false }, label = { Text("Text") })
                FilterChip(selected = useImage, onClick = { useImage = true }, label = { Text("Image") })
            }

            if (!useImage) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Watermark text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Font", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FontCatalog.families.forEach { family ->
                        FilterChip(
                            selected = fontFamily == family,
                            onClick = { fontFamily = family },
                            label = { Text(family) }
                        )
                    }
                }
                Text("Size: ${fontSize.roundToInt()} pt", style = MaterialTheme.typography.labelMedium)
                Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 12f..120f)
                Text("Color", style = MaterialTheme.typography.labelMedium)
                ColorGrid(selected = colorHex, onSelect = { hex -> if (hex != null) colorHex = hex })
            } else {
                Button(onClick = { imagePicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (imageUri == null) "Pick image (PNG / JPEG)" else "Change image")
                }
                Text("Width: ${(imageFraction * 100).roundToInt()}% of the page", style = MaterialTheme.typography.labelMedium)
                Slider(value = imageFraction, onValueChange = { imageFraction = it }, valueRange = 0.1f..1f)
            }

            Text("Opacity: ${(opacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium)
            Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.05f..1f)
            Text("Rotation: ${rotation.roundToInt()}°", style = MaterialTheme.typography.labelMedium)
            Slider(value = rotation, onValueChange = { rotation = it }, valueRange = -90f..90f)

            Text("Position", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WatermarkPosition.entries.forEach { pos ->
                    FilterChip(selected = position == pos, onClick = { position = pos }, label = { Text(pos.label) })
                }
            }

            Text("Pages", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WatermarkPageMode.entries.forEach { m ->
                    FilterChip(selected = pageMode == m, onClick = { pageMode = m }, label = { Text(m.label) })
                }
            }
            if (pageMode == WatermarkPageMode.CUSTOM) {
                OutlinedTextField(
                    value = pageRange,
                    onValueChange = { pageRange = it },
                    label = { Text("Page range, e.g. 1-3,5") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = { createLauncher.launch(name.removeSuffix(".pdf") + "_watermark.pdf") },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (busy) "Applying…" else "Apply and save") }
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Renders one page of a cached PDF file at [widthPx] pixels wide. */
private fun renderPreview(context: Context, file: File, pageIndex: Int, widthPx: Int): Bitmap? = runCatching {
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

/** Live Compose preview of the watermark. Mirrors the placement rules used for the PDF. */
private fun DrawScope.drawWatermarkPreview(
    spec: WatermarkSpec,
    fontFamily: FontFamily,
    measurer: TextMeasurer,
    image: Bitmap?
) {
    val alpha = spec.opacity.coerceIn(0.05f, 1f)
    val color = hexToColor(spec.color).copy(alpha = alpha)
    if (spec.imageUri != null) {
        if (image == null) return
        val w = size.width * spec.imageWidthFraction.coerceIn(0.05f, 1f)
        val h = w * image.height / image.width.coerceAtLeast(1)
        val img = image.asImageBitmap()
        fun place(cx: Float, cy: Float) {
            rotate(degrees = spec.rotation, pivot = Offset(cx, cy)) {
                drawImage(
                    image = img,
                    dstOffset = androidx.compose.ui.unit.IntOffset((cx - w / 2f).roundToInt(), (cy - h / 2f).roundToInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1)),
                    alpha = alpha
                )
            }
        }
        when (spec.position) {
            WatermarkPosition.CENTER -> place(size.width / 2f, size.height / 2f)
            WatermarkPosition.CORNER -> place(size.width - 20f - w / 2f, size.height - 20f - h / 2f)
            WatermarkPosition.TILED -> {
                val stepX = w * 1.8f
                val stepY = h * 2.2f
                var y = stepY / 2f
                while (y < size.height + stepY) {
                    var x = stepX / 2f
                    while (x < size.width + stepX) {
                        place(x, y)
                        x += stepX
                    }
                    y += stepY
                }
            }
        }
        return
    }
    if (spec.text.isBlank()) return
    // Preview uses a font size relative to the displayed page width so it matches the PDF.
    val pxSize = (spec.fontSize / 595f * size.width).coerceAtLeast(6f)
    val layout = measurer.measure(
        text = AnnotatedString(spec.text),
        style = TextStyle(color = color, fontFamily = fontFamily, fontSize = pxSize.toSp()),
        maxLines = 1
    )
    val tw = layout.size.width.toFloat()
    val th = layout.size.height.toFloat()
    fun place(cx: Float, cy: Float) {
        rotate(degrees = spec.rotation, pivot = Offset(cx, cy)) {
            drawText(layout, topLeft = Offset(cx - tw / 2f, cy - th / 2f))
        }
    }
    when (spec.position) {
        WatermarkPosition.CENTER -> place(size.width / 2f, size.height / 2f)
        WatermarkPosition.CORNER -> place(size.width - 20f - tw / 2f, size.height - 20f - th / 2f)
        WatermarkPosition.TILED -> {
            val stepX = (tw * 1.6f + pxSize * 2f).coerceAtLeast(60f)
            val stepY = (th * 2.2f).coerceAtLeast(40f)
            var y = stepY / 2f
            var row = 0
            while (y < size.height + stepY) {
                var x = if (row % 2 == 0) stepX / 2f else stepX
                while (x < size.width + stepX) {
                    place(x, y)
                    x += stepX
                }
                y += stepY
                row++
            }
        }
    }
}

/** Unused helper kept for colour parsing consistency with the rest of the UI. */
@Suppress("unused")
private fun previewColor(hex: String): Color = hexToColor(hex)
