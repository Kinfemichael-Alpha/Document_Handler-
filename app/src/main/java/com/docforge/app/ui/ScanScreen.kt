package com.docforge.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.docforge.app.ocr.OcrEngine
import com.docforge.app.ocr.OcrStore
import com.docforge.app.pdf.ScanCorner
import com.docforge.app.pdf.ScanEnhance
import com.docforge.app.pdf.ScanPage
import com.docforge.app.pdf.ScanTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.hypot

/**
 * Camera scanning: capture many pages with the system camera, correct the four page corners,
 * pick an enhancement look, reorder, then save every page into one PDF. OCR can run right after
 * saving, which makes the new file immediately searchable.
 */
@Composable
fun ScanScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pages by remember { mutableStateOf<List<ScanPage>>(emptyList()) }
    var nextEnhance by remember { mutableStateOf(ScanEnhance.ENHANCED) }
    var cropFile by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var ocrAfterSave by remember { mutableStateOf(false) }
    var continuous by remember { mutableStateOf(true) }
    var autoCrop by remember { mutableStateOf(true) }

    var captureFile by remember { mutableStateOf<File?>(null) }
    var captureRequest by remember { mutableStateOf(0) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val file = captureFile
        captureFile = null
        if (success && file != null && file.length() > 0) {
            busy = true
            message = ""
            failed = false
            scope.launch {
                val corners = if (!autoCrop) null else withContext(Dispatchers.IO) {
                    runCatching { ScanTools.load(file, 800)?.let { ScanTools.detectCorners(it) } }.getOrNull()
                }
                pages = pages + ScanPage(
                    file = file,
                    corners = corners ?: ScanPage.fullFrame(),
                    enhance = nextEnhance
                )
                busy = false
                message = "Page added. Drag its corners to tighten the crop."
                // Continuous mode goes straight back to the camera so a stack of pages can be
                // captured without a trip through the menu. The last page is closed with Done.
                if (continuous) {
                    kotlinx.coroutines.delay(350)
                    captureRequest++
                }
            }
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            captureRequest++
        } else {
            failed = true
            message = "Camera permission is needed to scan pages."
        }
    }

    // Opens the system camera once a capture is requested and the permission is settled.
    LaunchedEffect(captureRequest) {
        if (captureRequest <= 0) return@LaunchedEffect
        val file = File(context.cacheDir, "scan_${System.nanoTime()}.jpg")
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
        if (uri == null) {
            failed = true
            message = "Cannot create a capture file."
            return@LaunchedEffect
        }
        captureFile = file
        takePictureLauncher.launch(uri)
    }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { out ->
        val snapshot = pages
        if (out != null && snapshot.isNotEmpty()) {
            busy = true
            message = ""
            failed = false
            scope.launch {
                val attempted = runCatching {
                    withContext(Dispatchers.IO) { ScanTools.createPdf(context, snapshot, out) }
                }
                attempted.fold(
                    onSuccess = { count ->
                        if (ocrAfterSave) {
                            message = "Saved $count page(s). Running OCR…"
                            val ocr = runCatching {
                                OcrEngine.recognizePdf(context, out, (0 until count).toList())
                            }.getOrNull()
                            if (ocr != null) {
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        OcrStore(context.applicationContext).save(out.toString(), ocr)
                                        OcrEngine.makeSearchable(context, out, ocr, out)
                                    }
                                }
                                message = "Saved $count page(s), OCR text added and stored."
                            } else {
                                message = "Saved $count page(s). OCR could not finish; run it from the OCR screen."
                            }
                        } else {
                            message = "Saved $count page(s)."
                        }
                        pages.forEach { runCatching { it.file.delete() } }
                        pages = emptyList()
                    },
                    onFailure = { failed = true; message = "Saving failed: ${it.message}" }
                )
                busy = false
            }
        }
    }

    ToolScaffold(title = "Scan", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Capture pages with the camera. Corner detection gives a starting crop; drag the corners to fix it. Then save all pages as one PDF.",
                style = MaterialTheme.typography.bodyMedium
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) captureRequest++ else cameraPermission.launch(Manifest.permission.CAMERA)
                    },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null)
                    Text("  Add page")
                }
                OutlinedButton(
                    onClick = { createLauncher.launch("scan_${System.currentTimeMillis()}.pdf") },
                    enabled = !busy && pages.isNotEmpty()
                ) { Text(if (busy) "Working…" else "Save PDF") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = continuous,
                    onClick = { continuous = !continuous },
                    label = { Text("Continuous capture") }
                )
                Text(
                    if (pages.isEmpty()) "No page captured yet" else "Page ${pages.size}",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = autoCrop, onCheckedChange = { autoCrop = it })
                Text("Auto-crop after capture (refine with the corner editor)", style = MaterialTheme.typography.bodySmall)
            }

            Text("Default look for new pages", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScanEnhance.entries.forEach { mode ->
                    FilterChip(
                        selected = nextEnhance == mode,
                        onClick = { nextEnhance = mode },
                        label = { Text(mode.label) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = ocrAfterSave, onCheckedChange = { ocrAfterSave = it })
                Text("Run OCR after saving (makes the new PDF searchable)", style = MaterialTheme.typography.bodySmall)
            }

            if (pages.isEmpty()) {
                Text("No pages yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("${pages.size} page(s)", style = MaterialTheme.typography.titleMedium)
                pages.forEachIndexed { index, page ->
                    ScanPageCard(
                        index = index,
                        total = pages.size,
                        page = page,
                        onCrop = { cropFile = page.file },
                        onEnhance = { mode ->
                            pages = pages.mapIndexed { i, p -> if (i == index) p.copy(enhance = mode) else p }
                        },
                        onMove = { delta ->
                            val target = index + delta
                            if (target in pages.indices) {
                                val list = pages.toMutableList()
                                val item = list.removeAt(index)
                                list.add(target, item)
                                pages = list
                            }
                        },
                        onDelete = { pages = pages.filterIndexed { i, _ -> i != index } }
                    )
                }
            }

            if (message.isNotEmpty()) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        }
    }

    val file = cropFile
    if (file != null) {
        val existing = pages.firstOrNull { it.file == file }
        CropDialog(
            file = file,
            initial = existing?.corners ?: ScanPage.fullFrame(),
            onApply = { corners ->
                pages = pages.map { if (it.file == file) it.copy(corners = corners) else it }
                cropFile = null
            },
            onDismiss = { cropFile = null }
        )
    }
}

@Composable
private fun ScanPageCard(
    index: Int,
    total: Int,
    page: ScanPage,
    onCrop: () -> Unit,
    onEnhance: (ScanEnhance) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Page ${index + 1}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { onMove(-1) }, enabled = index > 0) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up")
                }
                IconButton(onClick = { onMove(1) }, enabled = index < total - 1) {
                    Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove page")
                }
            }
            ScanThumbnail(page = page)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onCrop) { Text("Crop") }
                Text("Look", style = MaterialTheme.typography.labelSmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ScanEnhance.entries.forEach { mode ->
                    FilterChip(
                        selected = page.enhance == mode,
                        onClick = { onEnhance(mode) },
                        label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    }
}

/** Small preview rendered with the current crop and look. */
@Composable
private fun ScanThumbnail(page: ScanPage) {
    val bitmap by produceState<Bitmap?>(null, page) {
        value = withContext(Dispatchers.IO) { runCatching { ScanTools.renderPage(page, 700) }.getOrNull() }
    }
    val image = bitmap
    if (image != null) {
        androidx.compose.foundation.Image(
            bitmap = image.asImageBitmap(),
            contentDescription = "Scanned page preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().aspectRatio(image.width.toFloat() / image.height.coerceAtLeast(1))
        )
    } else {
        Box(Modifier.fillMaxWidth().aspectRatio(0.72f), contentAlignment = Alignment.Center) {
            Text("Rendering…", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Full-screen corner editor. Four handles are dragged over the capture. */
@Composable
private fun CropDialog(
    file: File,
    initial: List<ScanCorner>,
    onApply: (List<ScanCorner>) -> Unit,
    onDismiss: () -> Unit
) {
    val bitmap by produceState<Bitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { ScanTools.load(file, ScanTools.PREVIEW_MAX_SIDE) }
    }
    var corners by remember(file) { mutableStateOf(initial) }
    var activeIndex by remember { mutableStateOf(-1) }
    val image = bitmap

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Adjust the page corners", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Drag each handle onto a corner of the paper. The page is straightened when saved.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (image == null) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("Loading capture…")
                    }
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(image.width.toFloat() / image.height.coerceAtLeast(1))
                        ) {
                            Canvas(
                                Modifier
                                    .fillMaxSize()
                                    .pointerInput(image) {
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                val width = size.width.toFloat()
                                                val height = size.height.toFloat()
                                                val threshold = 60.dp.toPx()
                                                val nearest = corners.indices.minByOrNull { i ->
                                                    hypot(offset.x - corners[i].x * width, offset.y - corners[i].y * height)
                                                }
                                                activeIndex = if (nearest != null) {
                                                    val distance = hypot(
                                                        offset.x - corners[nearest].x * width,
                                                        offset.y - corners[nearest].y * height
                                                    )
                                                    if (distance <= threshold) nearest else -1
                                                } else -1
                                            },
                                            onDragEnd = { activeIndex = -1 },
                                            onDragCancel = { activeIndex = -1 },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val index = activeIndex
                                                if (index >= 0) {
                                                    val width = size.width.toFloat().coerceAtLeast(1f)
                                                    val height = size.height.toFloat().coerceAtLeast(1f)
                                                    val nextX = (change.position.x / width).coerceIn(0f, 1f)
                                                    val nextY = (change.position.y / height).coerceIn(0f, 1f)
                                                    corners = corners.toMutableList().also {
                                                        it[index] = ScanCorner(nextX, nextY)
                                                    }
                                                }
                                            }
                                        )
                                    }
                            ) {
                                drawImage(
                                    image = image.asImageBitmap(),
                                    dstSize = androidx.compose.ui.unit.IntSize(
                                        size.width.toInt().coerceAtLeast(1),
                                        size.height.toInt().coerceAtLeast(1)
                                    )
                                )
                                if (corners.size == 4) {
                                    val pts = corners.map {
                                        Offset(it.x * size.width, it.y * size.height)
                                    }
                                    for (i in 0 until 4) {
                                        drawLine(
                                            color = Color(0xFF1E88E5),
                                            start = pts[i],
                                            end = pts[(i + 1) % 4],
                                            strokeWidth = 3f
                                        )
                                    }
                                    pts.forEachIndexed { i, point ->
                                        drawCircle(
                                            color = if (i == activeIndex) Color(0xFFFFC107) else Color.White,
                                            radius = 12f,
                                            center = point
                                        )
                                        drawCircle(
                                            color = Color(0xFF1E88E5),
                                            radius = 12f,
                                            center = point,
                                            style = Stroke(width = 3f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { corners = ScanPage.fullFrame() }) { Text("Whole image") }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(
                        onClick = { onApply(corners) },
                        enabled = corners.size == 4,
                        modifier = Modifier.weight(1f)
                    ) { Text("Use crop") }
                }
            }
        }
    }
}
