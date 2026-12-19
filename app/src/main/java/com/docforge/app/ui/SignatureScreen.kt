package com.docforge.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.docforge.app.annotations.FontCatalog
import com.docforge.app.annotations.NormPoint
import com.docforge.app.annotations.SignatureAnnotation
import com.docforge.app.annotations.SignatureItem
import com.docforge.app.annotations.SignatureKind
import com.docforge.app.annotations.SignatureStore
import kotlin.math.abs
import kotlin.math.roundToInt

private val SIGNATURE_INK = "#1A237E"

/**
 * Signature library and creator. Shown from the viewer's Signature tool. The user picks a saved
 * signature or creates a new one by drawing on the canvas or typing a name in the script font.
 * Every signature is stored in app-private storage only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignatureScreen(onBack: () -> Unit, onPick: (SignatureItem) -> Unit) {
    val context = LocalContext.current
    val store = remember { SignatureStore(context.applicationContext) }
    var items by remember { mutableStateOf(store.load()) }
    var mode by remember { mutableStateOf(SignatureKind.DRAWN) }

    // Draw mode state
    var strokes by remember { mutableStateOf<List<List<NormPoint>>>(emptyList()) }
    var currentStroke by remember { mutableStateOf<List<NormPoint>>(emptyList()) }

    // Type mode state
    var typedText by remember { mutableStateOf("") }

    fun saveDrawn() {
        if (strokes.isEmpty()) return
        val (normalized, aspect) = SignatureAnnotation.normalizeStrokes(strokes)
        if (normalized.isEmpty()) return
        val item = SignatureItem(kind = SignatureKind.DRAWN, strokes = normalized, aspect = aspect)
        items = store.add(item)
        strokes = emptyList()
        onPick(item)
    }

    fun saveTyped() {
        val text = typedText.trim()
        if (text.isEmpty()) return
        val item = SignatureItem(kind = SignatureKind.TYPED, text = text, aspect = SignatureAnnotation.typedAspect(text))
        items = store.add(item)
        typedText = ""
        onPick(item)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Signatures") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (items.isNotEmpty()) {
                Text("Saved signatures", style = MaterialTheme.typography.titleMedium)
                items.forEach { item ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(item) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SignaturePreview(
                                item = item,
                                color = SIGNATURE_INK,
                                modifier = Modifier.weight(1f).height(64.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            IconButton(onClick = {
                                items = store.delete(item.id)
                            }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete signature")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }

            Text("Create a signature", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == SignatureKind.DRAWN,
                    onClick = { mode = SignatureKind.DRAWN },
                    label = { Text("Draw") }
                )
                FilterChip(
                    selected = mode == SignatureKind.TYPED,
                    onClick = { mode = SignatureKind.TYPED },
                    label = { Text("Type") }
                )
            }

            if (mode == SignatureKind.DRAWN) {
                Text("Draw your signature in the box", style = MaterialTheme.typography.bodySmall)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val pts = mutableListOf(NormPoint(down.position.x / w, down.position.y / w))
                                currentStroke = pts.toList()
                                var event = awaitPointerEvent()
                                while (event.changes.any { it.pressed }) {
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change != null && change.pressed) {
                                        val p = NormPoint(
                                            (change.position.x / w).coerceIn(-0.5f, 1.5f),
                                            (change.position.y / w).coerceIn(-0.5f, 1.5f)
                                        )
                                        val last = pts.last()
                                        if (abs(p.x - last.x) + abs(p.y - last.y) > 0.002f) {
                                            pts.add(p)
                                            currentStroke = pts.toList()
                                        }
                                        change.consume()
                                    }
                                    event = awaitPointerEvent()
                                }
                                if (pts.size >= 2) {
                                    strokes = strokes + listOf(pts.toList())
                                }
                                currentStroke = emptyList()
                            }
                        }
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val ink = hexToColor(SIGNATURE_INK)
                        val all = strokes + if (currentStroke.isNotEmpty()) listOf(currentStroke) else emptyList()
                        all.forEach { stroke ->
                            if (stroke.size < 2) return@forEach
                            val path = Path().apply {
                                val first = stroke[0]
                                moveTo(first.x * size.width, first.y * size.width)
                                var prev = Offset(first.x * size.width, first.y * size.width)
                                for (i in 1 until stroke.size) {
                                    val p = stroke[i]
                                    val cur = Offset(p.x * size.width, p.y * size.width)
                                    val mid = Offset((prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
                                    quadraticTo(prev.x, prev.y, mid.x, mid.y)
                                    prev = cur
                                }
                                lineTo(prev.x, prev.y)
                            }
                            drawPath(
                                path = path,
                                color = ink,
                                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { strokes = emptyList() }, enabled = strokes.isNotEmpty()) {
                        Text("Clear")
                    }
                    Button(onClick = { saveDrawn() }, enabled = strokes.isNotEmpty()) {
                        Text("Save signature")
                    }
                }
            } else {
                OutlinedTextField(
                    value = typedText,
                    onValueChange = { typedText = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Type your name") }
                )
                Text("Preview", style = MaterialTheme.typography.labelMedium)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TypedSignaturePreview(text = typedText, color = SIGNATURE_INK, modifier = Modifier.fillMaxSize())
                }
                Button(onClick = { saveTyped() }, enabled = typedText.isNotBlank()) {
                    Text("Save signature")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Renders a saved signature (drawn strokes or typed script text) inside the available box. */
@Composable
fun SignaturePreview(item: SignatureItem, color: String, modifier: Modifier = Modifier) {
    if (item.kind == SignatureKind.DRAWN) {
        Canvas(modifier) {
            val ink = hexToColor(color)
            item.strokes.forEach { stroke ->
                if (stroke.size < 2) return@forEach
                val path = Path().apply {
                    val first = stroke[0]
                    moveTo(first.x * size.width, first.y * size.height)
                    var prev = Offset(first.x * size.width, first.y * size.height)
                    for (i in 1 until stroke.size) {
                        val p = stroke[i]
                        val cur = Offset(p.x * size.width, p.y * size.height)
                        val mid = Offset((prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
                        quadraticTo(prev.x, prev.y, mid.x, mid.y)
                        prev = cur
                    }
                    lineTo(prev.x, prev.y)
                }
                drawPath(
                    path = path,
                    color = ink,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    } else {
        TypedSignaturePreview(text = item.text, color = color, modifier = modifier)
    }
}

/** Renders typed text with the bundled script font, scaled to fit the box. */
@Composable
private fun TypedSignaturePreview(text: String, color: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val fonts = rememberDocFonts(context)
    val measurer = rememberTextMeasurer()
    val family = fonts[FontCatalog.GREAT_VIBES] ?: FontFamily.Cursive
    if (text.isBlank()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text("", style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    Canvas(modifier) {
        val targetW = size.width.coerceAtLeast(8f)
        val targetH = size.height.coerceAtLeast(8f)
        fun layoutAt(px: Float) = measurer.measure(
            text = AnnotatedString(text),
            style = TextStyle(color = hexToColor(color), fontSize = px.toSp(), fontFamily = family),
            constraints = Constraints(maxWidth = Int.MAX_VALUE)
        )
        var layout = layoutAt(targetH * 0.85f)
        if (layout.size.width > targetW && layout.size.width > 0) {
            layout = layoutAt((targetH * 0.85f) * targetW / layout.size.width.toFloat())
        }
        val top = (targetH - layout.size.height) / 2f
        drawText(layout, topLeft = Offset(0f, top))
    }
}
