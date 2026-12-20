package com.docforge.app.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.docforge.app.ocr.Handwriting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Write with a finger or stylus, then read the writing with the bundled recognizer.
 *
 * The ink is drawn into a bitmap in memory only; the bitmap is handed straight to ML Kit and is
 * never written to storage.
 */
@Composable
fun HandwritingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var canvasWidth by remember { mutableStateOf(0) }
    var canvasHeight by remember { mutableStateOf(0) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var document by remember { mutableStateOf<Uri?>(null) }
    var page by remember { mutableStateOf("1") }

    val pick = rememberPdfPicker { document = it }

    ToolScaffold(title = "Handwriting OCR", onBack = onBack) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                "Write on the pad below, then tap Recognize. Printed-style handwriting reads best; the offline model is the same English recognizer the OCR screen uses.",
                style = MaterialTheme.typography.bodySmall
            )
            Surface(
                color = Color.White,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(260.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { start -> strokes.add(listOf(start)) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val last = strokes.lastOrNull()
                                        if (last != null) strokes[strokes.lastIndex] = last + change.position
                                    }
                                )
                            }
                    ) {
                        canvasWidth = size.width.toInt()
                        canvasHeight = size.height.toInt()
                        strokes.forEach { stroke ->
                            if (stroke.size < 2) return@forEach
                            val path = Path()
                            path.moveTo(stroke.first().x, stroke.first().y)
                            stroke.drop(1).forEach { point -> path.lineTo(point.x, point.y) }
                            drawPath(path, color = Color.Black, style = Stroke(width = 3f, cap = StrokeCap.Round))
                        }
                    }
                    if (strokes.isEmpty()) {
                        Text(
                            "Write here",
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val bitmap = renderInk(strokes.map { stroke -> stroke.map { Offset(it.x, it.y) } }, canvasWidth, canvasHeight)
                        if (bitmap == null) {
                            message = "Write something first."
                            return@Button
                        }
                        busy = true
                        message = ""
                        scope.launch {
                            val result = runCatching {
                                withContext(Dispatchers.IO) { Handwriting.recognize(context, bitmap) }
                            }
                            val recognized = result.getOrNull()
                            if (recognized.isNullOrBlank()) {
                                message = "Nothing recognized. Write larger and try again."
                            } else {
                                text = if (text.isBlank()) recognized else "$text\n$recognized"
                                message = "Recognized ${recognized.length} character(s)."
                            }
                            bitmap.recycle()
                            busy = false
                        }
                    },
                    enabled = !busy && strokes.isNotEmpty()
                ) { Text(if (busy) "Reading…" else "Recognize") }
                OutlinedButton(onClick = { strokes.clear(); text = ""; message = "" }) { Text("Clear") }
                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(text)) }, enabled = text.isNotBlank()) {
                    Text("Copy")
                }
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Recognized text") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            if (message.isNotEmpty()) {
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            V8SectionLabel("Save into a document's OCR text")
            SourcePdfRow(uri = document, onPick = pick)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = page,
                    onValueChange = { page = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("Page") },
                    singleLine = true,
                    modifier = Modifier.height(64.dp)
                )
                OutlinedButton(
                    onClick = {
                        val uri = document ?: return@OutlinedButton
                        Handwriting.saveToSidecar(context, uri.toString(), (page.toIntOrNull() ?: 1) - 1, text)
                        message = "Saved to the OCR text of page ${page.toIntOrNull() ?: 1}. Run OCR to write the searchable layer."
                    },
                    enabled = document != null && text.isNotBlank()
                ) { Text("Save to OCR text") }
            }
        }
    }
}

/** Draws the strokes into a white bitmap at the display size, ready for recognition. */
private fun renderInk(strokes: List<List<Offset>>, width: Int, height: Int): Bitmap? {
    if (width < 8 || height < 8) return null
    if (strokes.all { it.size < 2 }) return null
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    val paint = Paint().apply {
        color = android.graphics.Color.BLACK
        strokeWidth = 4f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        isAntiAlias = true
    }
    strokes.forEach { stroke ->
        if (stroke.size < 2) return@forEach
        val path = android.graphics.Path()
        path.moveTo(stroke.first().x, stroke.first().y)
        stroke.drop(1).forEach { path.lineTo(it.x, it.y) }
        canvas.drawPath(path, paint)
    }
    return bitmap
}
