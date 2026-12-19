package com.docforge.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.docforge.app.annotations.Annotation
import com.docforge.app.annotations.AnnotationTransforms
import com.docforge.app.annotations.AnnotationType
import com.docforge.app.annotations.Bounds
import com.docforge.app.annotations.Calibration
import com.docforge.app.annotations.DimensionKind
import com.docforge.app.annotations.FontCatalog
import com.docforge.app.annotations.MeasureKind
import com.docforge.app.annotations.MeasureMath
import com.docforge.app.annotations.MeasureUnit
import com.docforge.app.annotations.NormPoint
import com.docforge.app.annotations.PageText
import com.docforge.app.annotations.PdfTextLayout
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

/**
 * Maps between normalized page coordinates (top-left origin, page unrotated) and pixel
 * coordinates of the on-screen page box for a given view rotation (quarter turns).
 */
class PageTransform(val displayW: Float, val displayH: Float, rotation: Int) {
    private val rot = ((rotation % 4) + 4) % 4
    val pageW: Float = if (rot % 2 == 0) displayW else displayH
    val pageH: Float = if (rot % 2 == 0) displayH else displayW

    /** Normalized page point -> display pixel. */
    fun toDisplay(nx: Float, ny: Float): Offset = when (rot) {
        1 -> Offset((1f - ny) * displayW, nx * displayH)
        2 -> Offset((1f - nx) * displayW, (1f - ny) * displayH)
        3 -> Offset(ny * displayW, (1f - nx) * displayH)
        else -> Offset(nx * displayW, ny * displayH)
    }

    /** Display pixel -> normalized page point. */
    fun toNormalized(p: Offset): Offset {
        val ux: Float
        val uy: Float
        when (rot) {
            1 -> { ux = p.y; uy = displayW - p.x }
            2 -> { ux = displayW - p.x; uy = displayH - p.y }
            3 -> { ux = displayH - p.y; uy = p.x }
            else -> { ux = p.x; uy = p.y }
        }
        return Offset((ux / pageW).coerceIn(0f, 1f), (uy / pageH).coerceIn(0f, 1f))
    }
}

/** Selection handle positions in display pixels: corners TL, TR, BR, BL and the rotate handle. */
private fun handlePoints(b: Bounds, map: PageTransform, rotateOffsetPx: Float): List<Offset> {
    val tl = map.toDisplay(b.x, b.y)
    val tr = map.toDisplay(b.right, b.y)
    val br = map.toDisplay(b.right, b.bottom)
    val bl = map.toDisplay(b.x, b.bottom)
    val topCenter = map.toDisplay(b.centerX, b.y)
    return listOf(tl, tr, br, bl, Offset(topCenter.x, topCenter.y - rotateOffsetPx))
}

private fun hitAnnotation(
    items: List<Annotation>,
    u: Float,
    v: Float,
    pageIndex: Int,
    hidden: Set<AnnotationType>,
    pad: Float
): Annotation? = items.lastOrNull { it.pageIndex == pageIndex && it.type !in hidden && touches(it, u, v, pad) }

private fun touches(a: Annotation, u: Float, v: Float, radius: Float): Boolean {
    if (a.type == AnnotationType.FREEHAND) {
        if (a.points().any { abs(it.x - u) <= radius && abs(it.y - v) <= radius }) return true
    }
    return a.bounds.contains(u, v, radius)
}

/**
 * Transparent overlay that draws the annotations of one page and (in annotate mode) handles all
 * touch input: selection, move, resize, rotate, drawing, text-hugging drags and the eraser.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun AnnotationLayer(
    pageIndex: Int,
    pageWidthPt: Float,
    pageHeightPt: Float,
    rotation: Int,
    annotations: List<Annotation>,
    selectedId: String?,
    tool: AnnotateTool,
    activeStyle: AnnotationStyleValue,
    interactive: Boolean,
    editor: AnnotationEditorState,
    textPage: PageText?,
    onEditText: (Annotation) -> Unit,
    onOpenNote: (Annotation) -> Unit,
    onPlaceSignature: (NormPoint) -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    // v8a: measure / dimension / stamp input.
    measureKind: MeasureKind = MeasureKind.DISTANCE,
    dimensionKind: DimensionKind = DimensionKind.ALIGNED,
    calibration: Calibration = Calibration(),
    measureUnit: MeasureUnit = MeasureUnit.POINTS,
    measureFinishTick: Int = 0,
    onMeasurePoints: (Int) -> Unit = {},
    onMeasureCommit: (Annotation) -> Unit = {},
    onCalibrate: (List<NormPoint>) -> Unit = {},
    onPlaceStamp: (NormPoint) -> Unit = {}
) {
    val context = LocalContext.current
    val fonts = rememberDocFonts(context)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var draft by remember { mutableStateOf<Annotation?>(null) }

    // Points tapped so far for the measure tool, and the page they belong to.
    val measurePoints = remember { mutableStateOf<List<NormPoint>>(emptyList()) }
    val measurePage = remember { androidx.compose.runtime.mutableIntStateOf(pageIndex) }

    val measureKindS = rememberUpdatedState(measureKind)
    val dimensionKindS = rememberUpdatedState(dimensionKind)
    val calibrationS = rememberUpdatedState(calibration)
    val measureUnitS = rememberUpdatedState(measureUnit)
    val onMeasurePointsS = rememberUpdatedState(onMeasurePoints)
    val onMeasureCommitS = rememberUpdatedState(onMeasureCommit)
    val onCalibrateS = rememberUpdatedState(onCalibrate)
    val onPlaceStampS = rememberUpdatedState(onPlaceStamp)

    /** Builds a measurement annotation with the label computed at the current scale. */
    fun buildMeasure(points: List<NormPoint>, kind: MeasureKind, pageIdx: Int): Annotation {
        val label = if (kind == MeasureKind.CALIBRATION) {
            MeasureMath.formatLength(
                MeasureMath.distance(
                    MeasureMath.toPagePoints(points, pageWidthPt, pageHeightPt).firstOrNull() ?: (0f to 0f),
                    MeasureMath.toPagePoints(points, pageWidthPt, pageHeightPt).getOrNull(1) ?: (0f to 0f)
                ),
                calibrationS.value, measureUnitS.value
            )
        } else {
            MeasureMath.label(kind, points, pageWidthPt, pageHeightPt, calibrationS.value, measureUnitS.value)
        }
        return Annotation(
            type = AnnotationType.MEASURE,
            pageIndex = pageIdx,
            bounds = AnnotationTransforms.boundsOfPoints(points),
            style = Annotation.defaultStyleFor(AnnotationType.MEASURE),
            content = label
        )
            .withPoints(points)
            .withMeta(Annotation.META_MEASURE_KIND, kind.key)
            .withMeta(Annotation.META_VALUE, label)
            .withMeta("unit", measureUnitS.value.key)
    }

    /** Builds a dimension annotation with its measured label. */
    fun buildDimension(points: List<NormPoint>): Annotation {
        val pagePts = MeasureMath.toPagePoints(points, pageWidthPt, pageHeightPt)
        val lengthPt = MeasureMath.dimensionLength(pagePts, dimensionKindS.value)
        val label = MeasureMath.formatLength(lengthPt, calibrationS.value, measureUnitS.value)
        return Annotation(
            type = AnnotationType.DIMENSION,
            pageIndex = measurePage.intValue,
            bounds = AnnotationTransforms.boundsOfPoints(points),
            style = Annotation.defaultStyleFor(AnnotationType.DIMENSION),
            content = label
        )
            .withPoints(points)
            .withMeta(Annotation.META_DIM_KIND, dimensionKindS.value.key)
            .withMeta(Annotation.META_VALUE, label)
    }

    // "Finish area" from the viewer bar commits the polygon that is on the page.
    LaunchedEffect(measureFinishTick) {
        if (measureFinishTick > 0) {
            val pts = measurePoints.value
            measurePoints.value = emptyList()
            onMeasurePointsS.value(0)
            if (pts.size >= 3 && measureKindS.value == MeasureKind.AREA) {
                onMeasureCommitS.value(buildMeasure(pts, MeasureKind.AREA, measurePage.intValue))
            }
        }
    }

    val editorS = rememberUpdatedState(editor)
    val annotationsS = rememberUpdatedState(annotations)
    val selectedS = rememberUpdatedState(selectedId)
    val toolS = rememberUpdatedState(tool)
    val rotationS = rememberUpdatedState(rotation)
    val interactiveS = rememberUpdatedState(interactive)
    val textPageS = rememberUpdatedState(textPage)
    val activeStyleS = rememberUpdatedState(activeStyle)
    val editTextS = rememberUpdatedState(onEditText)
    val openNoteS = rememberUpdatedState(onOpenNote)
    val placeSignatureS = rememberUpdatedState(onPlaceSignature)
    val messageS = rememberUpdatedState(onMessage)

    val selectionColor = androidx.compose.material3.MaterialTheme.colorScheme.primary

    // Mouse right-click: annotate menu on an annotation, copy on text.
    val clipboard = LocalClipboardManager.current
    var contextMenu by remember { mutableStateOf<Pair<Annotation, Offset>?>(null) }

    val canvasModifier = modifier.fillMaxSize().then(
        if (interactive) {
            Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (!interactiveS.value) continue
                        if (event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed) continue
                        val position = event.changes.firstOrNull()?.position ?: continue
                        val map = PageTransform(size.width.toFloat(), size.height.toFloat(), rotationS.value)
                        val point = map.toNormalized(position)
                        val target = hitAnnotation(
                            editorS.value.items.toList(),
                            point.x,
                            point.y,
                            pageIndex,
                            editorS.value.hiddenTypes,
                            HIT_PAD
                        )
                        if (target != null) {
                            editorS.value.select(target.id)
                            contextMenu = target to position
                        } else {
                            val words = PdfTextLayout.quadsIn(textPageS.value, Bounds(point.x, point.y, 0.001f, 0.001f), 0.01f)
                            if (words.isNotEmpty()) {
                                val page = textPageS.value
                                val text = page?.boxes
                                    ?.filter { box -> words.any { it.toBounds().intersects(box.quad.toBounds(), 0.004f) } }
                                    ?.joinToString(" ") { it.text }
                                if (!text.isNullOrBlank()) {
                                    clipboard.setText(AnnotatedString(text))
                                    messageS.value("Text copied.")
                                }
                            }
                        }
                        event.changes.forEach { it.consume() }
                    }
                }
            }
        } else {
            Modifier
        }
    ).then(
        if (interactive) {
            Modifier.pointerInput(Unit) {
                val rotateOffsetPx = with(density) { 28.dp.toPx() }
                val touchSlop = viewConfiguration.touchSlop

                awaitEachGesture {
                    if (!interactiveS.value) return@awaitEachGesture
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val fromStylus = down.type == PointerType.Stylus || down.type == PointerType.Eraser
                    if (fromStylus) {
                        PenState.stylusDown = true
                    } else if (PenState.stylusDown) {
                        // Palm rejection: a finger on the glass while the pen is down is ignored.
                        return@awaitEachGesture
                    }
                    var pressurePeak = down.pressure
                    val ed = editorS.value
                    val toolNow = toolS.value
                    val pageIdx = pageIndex
                    val snapshot = ed.items.toList()
                    val map = PageTransform(size.width.toFloat(), size.height.toFloat(), rotationS.value)
                    val start = map.toNormalized(down.position)
                    var lastNorm = start
                    var moved = false
                    var lastDisplay = down.position

                    // SELECT state
                    var kind = -1 // 0 move, 1 resize, 2 rotate
                    var corner = -1
                    var dragOrig: Annotation? = null
                    var hit: Annotation? = null
                    var editStarted = false

                    // FREEHAND / shape draft state
                    var penPoints: MutableList<NormPoint>? = null
                    var shapeStart = start

                    if (toolNow == AnnotateTool.SELECT) {
                        val sel = ed.selected()?.takeIf { it.pageIndex == pageIdx }
                        if (sel != null) {
                            val handles = handlePoints(sel.bounds, map, rotateOffsetPx)
                            val touchRadius = with(density) { 24.dp.toPx() }
                            if ((down.position - handles[4]).getDistance() <= touchRadius) {
                                kind = 2
                                dragOrig = sel
                            } else {
                                val ci = (0..3).firstOrNull { (down.position - handles[it]).getDistance() <= touchRadius }
                                if (ci != null) {
                                    kind = 1
                                    corner = ci
                                    dragOrig = sel
                                }
                            }
                        }
                        if (kind == -1) {
                            hit = hitAnnotation(snapshot, start.x, start.y, pageIdx, ed.hiddenTypes, HIT_PAD)
                            if (hit != null) {
                                ed.select(hit.id)
                                kind = 0
                                dragOrig = hit
                            } else {
                                ed.select(null)
                            }
                        }
                    } else if (toolNow == AnnotateTool.FREEHAND) {
                        penPoints = mutableListOf(NormPoint(start.x, start.y))
                    } else if (toolNow.isTextHugging || toolNow.isShape || toolNow.isRedaction) {
                        shapeStart = start
                    }

                    var event = awaitPointerEvent()
                    while (event.changes.any { it.pressed }) {
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change != null && change.pressed) {
                            val pos = change.position
                            if (change.pressure > pressurePeak) pressurePeak = change.pressure
                            if (!moved && (pos - down.position).getDistance() > touchSlop) moved = true
                            lastDisplay = pos
                            if (moved) {
                                val cur = map.toNormalized(pos)
                                lastNorm = cur
                                when {
                                    toolNow == AnnotateTool.SELECT && kind >= 0 && dragOrig != null -> {
                                        val orig = dragOrig
                                        if (!editStarted) {
                                            ed.beginEdit()
                                            editStarted = true
                                        }
                                        val updated = when (kind) {
                                            0 -> {
                                                val du = cur.x - start.x
                                                val dv = cur.y - start.y
                                                snapshot.map { if (it.id == orig.id) AnnotationTransforms.move(orig, du, dv) else it }
                                            }
                                            1 -> {
                                                val b = orig.bounds
                                                val nb = when (corner) {
                                                    0 -> {
                                                        val left = cur.x.coerceAtMost(b.right - MIN_SIZE)
                                                        val top = cur.y.coerceAtMost(b.bottom - MIN_SIZE)
                                                        Bounds(left, top, b.right - left, b.bottom - top)
                                                    }
                                                    1 -> {
                                                        val right = cur.x.coerceAtLeast(b.x + MIN_SIZE)
                                                        val top = cur.y.coerceAtMost(b.bottom - MIN_SIZE)
                                                        Bounds(b.x, top, right - b.x, b.bottom - top)
                                                    }
                                                    2 -> {
                                                        val right = cur.x.coerceAtLeast(b.x + MIN_SIZE)
                                                        val bottom = cur.y.coerceAtLeast(b.y + MIN_SIZE)
                                                        Bounds(b.x, b.y, right - b.x, bottom - b.y)
                                                    }
                                                    else -> {
                                                        val left = cur.x.coerceAtMost(b.right - MIN_SIZE)
                                                        val bottom = cur.y.coerceAtLeast(b.y + MIN_SIZE)
                                                        Bounds(left, b.y, b.right - left, bottom - b.y)
                                                    }
                                                }
                                                snapshot.map { if (it.id == orig.id) AnnotationTransforms.resize(orig, nb) else it }
                                            }
                                            else -> {
                                                val center = map.toDisplay(orig.bounds.centerX, orig.bounds.centerY)
                                                val startAngle = atan2(
                                                    (down.position.y - center.y).toDouble(),
                                                    (down.position.x - center.x).toDouble()
                                                )
                                                val currentAngle = atan2(
                                                    (pos.y - center.y).toDouble(),
                                                    (pos.x - center.x).toDouble()
                                                )
                                                val delta = Math.toDegrees(currentAngle - startAngle).toFloat()
                                                val newRotation = AnnotationTransforms.normalizeDegrees(orig.rotation() + delta)
                                                snapshot.map { if (it.id == orig.id) AnnotationTransforms.setRotation(orig, newRotation) else it }
                                            }
                                        }
                                        ed.updateLive(updated)
                                    }
                                    toolNow == AnnotateTool.ERASER -> {
                                        if (!editStarted) {
                                            ed.beginEdit()
                                            editStarted = true
                                        }
                                        val current = ed.items.toList()
                                        val remaining = current.filter { !touches(it, cur.x, cur.y, ERASE_RADIUS) }
                                        if (remaining.size != current.size) ed.updateLive(remaining)
                                    }
                                    toolNow == AnnotateTool.FREEHAND -> {
                                        val pts = penPoints
                                        if (pts != null) {
                                            val last = pts.last()
                                            if (abs(cur.x - last.x) > 0.0012f || abs(cur.y - last.y) > 0.0012f) {
                                                pts.add(NormPoint(cur.x, cur.y))
                                                val style = activeStyleS.value.toStyle()
                                                val a = Annotation(
                                                    type = AnnotationType.FREEHAND,
                                                    pageIndex = pageIdx,
                                                    bounds = AnnotationTransforms.boundsOfPoints(pts),
                                                    style = style
                                                ).withPoints(pts.toList())
                                                draft = a
                                            }
                                        }
                                    }
                                    toolNow.isTextHugging -> {
                                        draft = Annotation(
                                            type = toolNow.type ?: AnnotationType.HIGHLIGHT,
                                            pageIndex = pageIdx,
                                            bounds = Bounds.fromCorners(shapeStart.x, shapeStart.y, cur.x, cur.y),
                                            style = activeStyleS.value.toStyle()
                                        )
                                    }
                                    toolNow.isShape -> {
                                        val bounds = Bounds.fromCorners(shapeStart.x, shapeStart.y, cur.x, cur.y)
                                        var a = Annotation(
                                            type = toolNow.type ?: AnnotationType.RECTANGLE,
                                            pageIndex = pageIdx,
                                            bounds = bounds,
                                            style = activeStyleS.value.toStyle()
                                        )
                                        if (toolNow.type == AnnotationType.LINE || toolNow.type == AnnotationType.ARROW) {
                                            a = a.withPoints(listOf(NormPoint(shapeStart.x, shapeStart.y), NormPoint(cur.x, cur.y)))
                                        }
                                        if (toolNow.type == AnnotationType.DIMENSION) {
                                            measurePage.intValue = pageIdx
                                            a = buildDimension(
                                                listOf(NormPoint(shapeStart.x, shapeStart.y), NormPoint(cur.x, cur.y))
                                            ).withStyle(activeStyleS.value.toStyle())
                                        }
                                        if (toolNow.type == AnnotationType.CALLOUT) {
                                            a = a.withPoints(
                                                listOf(NormPoint(bounds.x, bounds.bottom))
                                            )
                                        }
                                        draft = a
                                    }
                                    toolNow.isRedaction -> {
                                        val bounds = Bounds.fromCorners(shapeStart.x, shapeStart.y, cur.x, cur.y)
                                        draft = Annotation(
                                            type = AnnotationType.REDACTION,
                                            pageIndex = pageIdx,
                                            bounds = bounds,
                                            style = Annotation.defaultStyleFor(AnnotationType.REDACTION)
                                        )
                                    }
                                    else -> Unit
                                }
                            }
                            change.consume()
                        }
                        event = awaitPointerEvent()
                    }

                    // Gesture finished: commit.
                    when {
                        toolNow == AnnotateTool.SELECT -> {
                            if (editStarted) {
                                ed.endEdit()
                            } else if (!moved && kind == 0 && hit != null) {
                                when (hit.type) {
                                    AnnotationType.STICKY_NOTE -> openNoteS.value(hit)
                                    AnnotationType.TEXT_BOX -> editTextS.value(hit)
                                    else -> Unit
                                }
                            }
                        }
                        toolNow == AnnotateTool.ERASER -> {
                            if (!moved) {
                                ed.beginEdit()
                                val remaining = ed.items.toList().filter { !touches(it, start.x, start.y, ERASE_RADIUS) }
                                ed.updateLive(remaining)
                                ed.endEdit()
                            } else if (editStarted) {
                                ed.endEdit()
                            }
                        }
                        toolNow == AnnotateTool.FREEHAND -> {
                            val d = draft
                            draft = null
                            if (d != null && d.points().size >= 2) {
                                // Pen pressure scales the stroke width; a finger keeps the set width.
                                val factor = if (pressurePeak > 0.01f && pressurePeak < 0.99f) {
                                    0.55f + 1.35f * pressurePeak
                                } else {
                                    1f
                                }
                                val styled = if (factor != 1f) {
                                    d.copy(style = d.style.copy(strokeWidth = d.style.strokeWidth * factor))
                                } else {
                                    d
                                }
                                ed.add(styled)
                            }
                        }
                        toolNow.isTextHugging -> {
                            draft = null
                            if (moved) {
                                val rect = Bounds.fromCorners(shapeStart.x, shapeStart.y, lastNorm.x, lastNorm.y)
                                val quads = PdfTextLayout.quadsIn(textPageS.value, rect)
                                if (quads.isEmpty()) {
                                    messageS.value("No text found there. Drag across text to mark it.")
                                } else {
                                    val style = activeStyleS.value.toStyle()
                                    var a = Annotation(
                                        type = toolNow.type ?: AnnotationType.HIGHLIGHT,
                                        pageIndex = pageIdx,
                                        bounds = AnnotationTransforms.boundsOfQuads(quads),
                                        style = style
                                    ).withQuads(quads)
                                    ed.add(a)
                                }
                            }
                        }
                        toolNow.isShape || toolNow.isRedaction -> {
                            val d = draft
                            draft = null
                            if (d != null && moved) {
                                val bigEnough = if (d.type == AnnotationType.LINE || d.type == AnnotationType.ARROW ||
                                    d.type == AnnotationType.DIMENSION
                                ) {
                                    val pts = d.points()
                                    pts.size == 2 && abs(pts[0].x - pts[1].x) + abs(pts[0].y - pts[1].y) > 0.01f
                                } else {
                                    d.bounds.w > 0.008f && d.bounds.h > 0.008f
                                }
                                if (bigEnough) {
                                    when (d.type) {
                                        AnnotationType.DIMENSION -> ed.add(buildDimension(d.points()))
                                        AnnotationType.CALLOUT -> {
                                            val box = d.bounds
                                            // Pointer target sits just outside the box, at its bottom-left.
                                            val created = d.withPoints(
                                                listOf(NormPoint(box.x - 0.05f, box.bottom + 0.04f))
                                            )
                                            ed.add(created)
                                            editTextS.value(created)
                                        }
                                        else -> ed.add(d)
                                    }
                                    if (toolNow.isRedaction) messageS.value("Redaction box added. Apply redactions from Tools to remove the content.")
                                }
                            }
                        }
                        toolNow == AnnotateTool.SIGNATURE -> {
                            if (!moved) placeSignatureS.value(NormPoint(start.x, start.y))
                        }
                        toolNow == AnnotateTool.STAMP -> {
                            if (!moved) onPlaceStampS.value(NormPoint(start.x, start.y))
                        }
                        toolNow == AnnotateTool.MEASURE -> {
                            if (!moved) {
                                val kind = measureKindS.value
                                val point = NormPoint(start.x.coerceIn(0f, 1f), start.y.coerceIn(0f, 1f))
                                measurePage.intValue = pageIdx
                                val existing = if (measurePoints.value.isEmpty()) emptyList() else measurePoints.value
                                val pts = existing + point
                                val commit: (List<NormPoint>) -> Unit = { list ->
                                    measurePoints.value = emptyList()
                                    onMeasurePointsS.value(0)
                                    if (kind == MeasureKind.CALIBRATION) {
                                        onCalibrateS.value(list)
                                    } else {
                                        onMeasureCommitS.value(buildMeasure(list, kind, pageIdx))
                                    }
                                }
                                when (kind) {
                                    MeasureKind.DISTANCE, MeasureKind.CALIBRATION -> {
                                        if (pts.size >= 2) commit(pts.take(2)) else {
                                            measurePoints.value = pts
                                            onMeasurePointsS.value(pts.size)
                                        }
                                    }
                                    MeasureKind.ANGLE -> {
                                        if (pts.size >= 3) commit(pts.take(3)) else {
                                            measurePoints.value = pts
                                            onMeasurePointsS.value(pts.size)
                                        }
                                    }
                                    MeasureKind.AREA -> {
                                        val first = pts.first()
                                        val closes = pts.size >= 4 && abs(point.x - first.x) < 0.03f && abs(point.y - first.y) < 0.03f
                                        if (closes) {
                                            commit(pts.dropLast(1))
                                        } else if (pts.size >= 16) {
                                            commit(pts)
                                        } else {
                                            measurePoints.value = pts
                                            onMeasurePointsS.value(pts.size)
                                        }
                                    }
                                }
                            }
                        }
                        toolNow == AnnotateTool.STICKY_NOTE -> {
                            if (!moved) {
                                val aspect = if (pageHeightPt > 0f) pageWidthPt / pageHeightPt else 0.707f
                                val w = 0.045f
                                val h = (w * aspect).coerceIn(0.02f, 0.5f)
                                val b = Bounds(
                                    (start.x - w / 2f).coerceIn(0f, 1f - w),
                                    (start.y - h / 2f).coerceIn(0f, 1f - h),
                                    w,
                                    h
                                )
                                val a = Annotation(
                                    type = AnnotationType.STICKY_NOTE,
                                    pageIndex = pageIdx,
                                    bounds = b,
                                    style = activeStyleS.value.toStyle()
                                )
                                ed.add(a)
                                openNoteS.value(a)
                            }
                        }
                        toolNow == AnnotateTool.TEXT_BOX -> {
                            if (!moved) {
                                val aspect = if (pageHeightPt > 0f) pageWidthPt / pageHeightPt else 0.707f
                                val w = 0.45f
                                val h = (w * aspect * 0.22f).coerceIn(0.025f, 0.4f)
                                val b = Bounds(
                                    start.x.coerceIn(0f, 1f - w),
                                    start.y.coerceIn(0f, 1f - h),
                                    w,
                                    h
                                )
                                val a = Annotation(
                                    type = AnnotationType.TEXT_BOX,
                                    pageIndex = pageIdx,
                                    bounds = b,
                                    style = activeStyleS.value.toStyle()
                                )
                                ed.add(a)
                                editTextS.value(a)
                            }
                        }
                        else -> Unit
                    }
                    if (fromStylus) PenState.stylusDown = false
                }
            }
        } else {
            Modifier
        }
    )

    Box(Modifier.fillMaxSize()) {
    Canvas(canvasModifier) {
        val rot = ((rotation % 4) + 4) % 4
        val map = PageTransform(size.width, size.height, rot)
        val scale = map.pageW / pageWidthPt.coerceAtLeast(1f)
        val hidden = editor.hiddenTypes

        withTransform({
            when (rot) {
                1 -> {
                    translate(size.width, 0f)
                    rotate(90f, Offset.Zero)
                }
                2 -> {
                    translate(size.width, size.height)
                    rotate(180f, Offset.Zero)
                }
                3 -> {
                    translate(0f, size.height)
                    rotate(270f, Offset.Zero)
                }
            }
        }) {
            annotations.forEach { a ->
                if (a.pageIndex == pageIndex && a.type !in hidden) {
                    drawAnnotation(a, map, scale, fonts, measurer, selectionColor, false)
                }
            }
            draft?.let { d ->
                if (d.pageIndex == pageIndex) drawAnnotation(d, map, scale, fonts, measurer, selectionColor, true)
            }
            // Points tapped so far in the measure tool.
            val pending = measurePoints.value
            if (pending.isNotEmpty() && measurePage.intValue == pageIndex) {
                val pts = pending.map { Offset(it.x * map.pageW, it.y * map.pageH) }
                val accent = hexToColor("#00897B")
                if (pts.size >= 2) {
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                        if (measureKindS.value == MeasureKind.AREA) close()
                    }
                    drawPath(
                        path,
                        color = accent,
                        style = Stroke(width = 2f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                pts.forEach { p ->
                    drawCircle(color = Color.White, radius = 4f * scale, center = p)
                    drawCircle(color = accent, radius = 4f * scale, center = p, style = Stroke(width = 1.5f * scale))
                }
            }
        }

        // Selection frame + handles are drawn in display space so they stay screen-aligned.
        if (interactive && tool == AnnotateTool.SELECT) {
            val sel = annotations.firstOrNull { it.id == selectedId && it.pageIndex == pageIndex && it.type !in hidden }
            if (sel != null) {
                val handles = handlePoints(sel.bounds, map, 28.dp.toPx())
                val xs = handles.dropLast(1).map { it.x }
                val ys = handles.dropLast(1).map { it.y }
                val rect = Rect(xs.min(), ys.min(), xs.max(), ys.max())
                drawRect(
                    color = selectionColor,
                    topLeft = rect.topLeft,
                    size = rect.size,
                    style = Stroke(width = 1.5.dp.toPx())
                )
                val hs = 10.dp.toPx()
                handles.dropLast(1).forEach { p ->
                    drawRect(
                        color = Color.White,
                        topLeft = Offset(p.x - hs / 2, p.y - hs / 2),
                        size = Size(hs, hs)
                    )
                    drawRect(
                        color = selectionColor,
                        topLeft = Offset(p.x - hs / 2, p.y - hs / 2),
                        size = Size(hs, hs),
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
                val rp = handles[4]
                drawCircle(color = Color.White, radius = 6.dp.toPx(), center = rp)
                drawCircle(color = selectionColor, radius = 6.dp.toPx(), center = rp, style = Stroke(width = 1.5.dp.toPx()))
            }
        }
    }

    // Right-click menu for the annotation under the mouse.
    val menu = contextMenu
    if (menu != null) {
        val anchor = menu.second
        DropdownMenu(
            expanded = true,
            onDismissRequest = { contextMenu = null },
            modifier = Modifier.offset(
                x = with(density) { anchor.x.toDp() },
                y = with(density) { anchor.y.toDp() }
            )
        ) {
            DropdownMenuItem(
                text = { Text("Edit") },
                onClick = {
                    contextMenu = null
                    when (menu.first.type) {
                        AnnotationType.STICKY_NOTE -> openNoteS.value(menu.first)
                        else -> editTextS.value(menu.first)
                    }
                }
            )
            DropdownMenuItem(
                text = { Text("Duplicate") },
                onClick = {
                    contextMenu = null
                    editorS.value.add(menu.first.duplicate())
                }
            )
            DropdownMenuItem(
                text = { Text("Colour") },
                onClick = {
                    contextMenu = null
                    val next = if (menu.first.style.color.equals("#FFFF00", true)) "#4CAF50" else "#FFFF00"
                    editorS.value.mutate(select = menu.first.id) { list ->
                        list.map { if (it.id == menu.first.id) it.withStyle(it.style.copy(color = next)) else it }
                    }
                }
            )
            DropdownMenuItem(
                text = { Text("Delete") },
                onClick = {
                    contextMenu = null
                    editorS.value.mutate(select = null) { list -> list.filter { it.id != menu.first.id } }
                }
            )
        }
    }
    }
}

/** Style holder used for new annotations (kept in the viewer as a Compose state). */
data class AnnotationStyleValue(
    val color: String,
    val opacity: Float,
    val strokeWidth: Float,
    val fontFamily: String = FontCatalog.DEFAULT,
    val fontSize: Float = 14f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val fillColor: String? = null
) {
    fun toStyle(color: String = this.color): com.docforge.app.annotations.AnnotationStyle =
        com.docforge.app.annotations.AnnotationStyle(
            color = color,
            opacity = opacity,
            strokeWidth = strokeWidth,
            fontFamily = fontFamily,
            fontSize = fontSize,
            bold = bold,
            italic = italic,
            underline = underline,
            fillColor = fillColor
        )

    companion object {
        fun from(style: com.docforge.app.annotations.AnnotationStyle): AnnotationStyleValue = AnnotationStyleValue(
            color = style.color,
            opacity = style.opacity,
            strokeWidth = style.strokeWidth,
            fontFamily = style.fontFamily,
            fontSize = style.fontSize,
            bold = style.bold,
            italic = style.italic,
            underline = style.underline,
            fillColor = style.fillColor
        )
    }
}

private const val HIT_PAD = 0.012f
private const val ERASE_RADIUS = 0.015f
private const val MIN_SIZE = 0.01f

@Suppress("LongParameterList", "CyclomaticComplexMethod", "LongMethod")
private fun DrawScope.drawAnnotation(
    a: Annotation,
    map: PageTransform,
    scale: Float,
    fonts: Map<String, FontFamily>,
    measurer: TextMeasurer,
    selectionColor: Color,
    isDraft: Boolean
) {
    val pw = map.pageW
    val ph = map.pageH
    val cx = a.bounds.centerX * pw
    val cy = a.bounds.centerY * ph
    val deg = a.rotation()
    val style = a.style
    val color = hexToColor(style.color).copy(alpha = style.opacity.coerceIn(0.05f, 1f))
    val stroke = (style.strokeWidth * scale).coerceAtLeast(1f)

    fun body() {
        when (a.type) {
            AnnotationType.HIGHLIGHT -> {
                a.quads().forEach { q ->
                    drawRect(
                        color = color,
                        topLeft = Offset(q.x * pw, q.y * ph),
                        size = Size(q.w * pw, q.h * ph)
                    )
                }
            }
            AnnotationType.UNDERLINE, AnnotationType.STRIKETHROUGH -> {
                a.quads().forEach { q ->
                    val y = if (a.type == AnnotationType.UNDERLINE) (q.y + q.h) * ph - stroke / 2f else (q.y + q.h * 0.55f) * ph
                    drawLine(
                        color = color,
                        start = Offset(q.x * pw, y),
                        end = Offset((q.x + q.w) * pw, y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
            }
            AnnotationType.STICKY_NOTE -> {
                val b = a.bounds
                val topLeft = Offset(b.x * pw, b.y * ph)
                val size = Size(b.w * pw, b.h * ph)
                drawRoundRect(
                    color = color,
                    topLeft = topLeft,
                    size = size,
                    cornerRadius = CornerRadius(4f * scale, 4f * scale)
                )
                drawRoundRect(
                    color = Color(0xFF5D4037).copy(alpha = 0.8f),
                    topLeft = topLeft,
                    size = size,
                    cornerRadius = CornerRadius(4f * scale, 4f * scale),
                    style = Stroke(width = 1.2f * scale)
                )
                // Folded corner + two short text lines as a note glyph.
                val fold = minOf(size.width, size.height) * 0.28f
                val foldPath = Path().apply {
                    moveTo(topLeft.x + size.width, topLeft.y + size.height - fold)
                    lineTo(topLeft.x + size.width - fold, topLeft.y + size.height)
                    lineTo(topLeft.x + size.width - fold, topLeft.y + size.height - fold)
                    close()
                }
                drawPath(foldPath, Color(0xFF5D4037).copy(alpha = 0.35f))
                val lineColor = Color(0xFF5D4037).copy(alpha = 0.55f)
                for (i in 0..1) {
                    val ly = topLeft.y + size.height * (0.42f + i * 0.2f)
                    drawLine(
                        color = lineColor,
                        start = Offset(topLeft.x + size.width * 0.2f, ly),
                        end = Offset(topLeft.x + size.width * (0.8f - i * 0.2f), ly),
                        strokeWidth = 1.2f * scale,
                        cap = StrokeCap.Round
                    )
                }
            }
            AnnotationType.FREEHAND -> {
                val pts = a.points()
                if (pts.size >= 2) {
                    val path = Path().apply {
                        val first = Offset(pts[0].x * pw, pts[0].y * ph)
                        moveTo(first.x, first.y)
                        if (pts.size == 2) {
                            lineTo(pts[1].x * pw, pts[1].y * ph)
                        } else {
                            var prev = first
                            for (i in 1 until pts.size) {
                                val cur = Offset(pts[i].x * pw, pts[i].y * ph)
                                val mid = Offset((prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
                                quadraticTo(prev.x, prev.y, mid.x, mid.y)
                                prev = cur
                            }
                            lineTo(prev.x, prev.y)
                        }
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
            AnnotationType.TEXT_BOX -> {
                if (a.content.isNotEmpty()) {
                    val family = fonts[style.fontFamily] ?: fonts[FontCatalog.DEFAULT] ?: FontFamily.Default
                    val textStyle = TextStyle(
                        color = color,
                        fontSize = (style.fontSize * scale).toSp(),
                        fontFamily = family,
                        fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = if (style.underline) TextDecoration.Underline else null
                    )
                    val maxWidth = (a.bounds.w * pw).roundToInt().coerceAtLeast(1)
                    val layout = measurer.measure(
                        text = AnnotatedString(a.content),
                        style = textStyle,
                        constraints = Constraints(maxWidth = maxWidth)
                    )
                                                        drawText(layout, topLeft = Offset(a.bounds.x * pw, a.bounds.y * ph))
                }
                if (isDraft) {
                    drawRect(
                        color = selectionColor,
                        topLeft = Offset(a.bounds.x * pw, a.bounds.y * ph),
                        size = Size(a.bounds.w * pw, a.bounds.h * ph),
                        style = Stroke(width = 1.5f * scale)
                    )
                }
            }
            AnnotationType.RECTANGLE, AnnotationType.ELLIPSE -> {
                val b = a.bounds
                val topLeft = Offset(b.x * pw, b.y * ph)
                val size = Size(b.w * pw, b.h * ph)
                val fillHex = style.fillColor
                if (fillHex != null && !fillHex.equals("none", ignoreCase = true)) {
                    val fill = hexToColor(fillHex).copy(alpha = style.opacity.coerceIn(0.05f, 1f))
                    if (a.type == AnnotationType.RECTANGLE) {
                        drawRect(color = fill, topLeft = topLeft, size = size)
                    } else {
                        drawOval(color = fill, topLeft = topLeft, size = size)
                    }
                }
                if (a.type == AnnotationType.RECTANGLE) {
                    drawRect(color = color, topLeft = topLeft, size = size, style = Stroke(width = stroke))
                } else {
                    drawOval(color = color, topLeft = topLeft, size = size, style = Stroke(width = stroke))
                }
            }
            AnnotationType.LINE, AnnotationType.ARROW -> {
                val pts = a.points().take(2)
                val start: Offset
                val end: Offset
                if (pts.size == 2) {
                    start = Offset(pts[0].x * pw, pts[0].y * ph)
                    end = Offset(pts[1].x * pw, pts[1].y * ph)
                } else {
                    start = Offset(a.bounds.x * pw, a.bounds.y * ph)
                    end = Offset(a.bounds.right * pw, a.bounds.bottom * ph)
                }
                drawLine(color = color, start = start, end = end, strokeWidth = stroke, cap = StrokeCap.Round)
                if (a.type == AnnotationType.ARROW) {
                    val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
                    val head = (10f * scale + stroke * 2f).coerceAtLeast(8f)
                    val spread = Math.toRadians(26.0)
                    val x1 = end.x - head * kotlin.math.cos(angle - spread).toFloat()
                    val y1 = end.y - head * kotlin.math.sin(angle - spread).toFloat()
                    val x2 = end.x - head * kotlin.math.cos(angle + spread).toFloat()
                    val y2 = end.y - head * kotlin.math.sin(angle + spread).toFloat()
                    drawLine(color = color, start = Offset(x1, y1), end = end, strokeWidth = stroke, cap = StrokeCap.Round)
                    drawLine(color = color, start = Offset(x2, y2), end = end, strokeWidth = stroke, cap = StrokeCap.Round)
                }
            }
            AnnotationType.REDACTION -> {
                val b = a.bounds
                drawRect(
                    color = hexToColor(style.color),
                    topLeft = Offset(b.x * pw, b.y * ph),
                    size = Size(b.w * pw, b.h * ph)
                )
            }
            AnnotationType.CALLOUT -> {
                val b = a.bounds
                val box = Rect(Offset(b.x * pw, b.y * ph), Size(b.w * pw, b.h * ph))
                val target = a.points().firstOrNull()?.let { Offset(it.x * pw, it.y * ph) }
                    ?: Offset(box.left, box.bottom)
                if (target != Offset.Unspecified) {
                    val cx = box.center.x
                    val cy = box.center.y
                    val dx = target.x - cx
                    val dy = target.y - cy
                    val kx = if (abs(dx) > 0.01f) (box.width / 2f) / abs(dx) else Float.MAX_VALUE
                    val ky = if (abs(dy) > 0.01f) (box.height / 2f) / abs(dy) else Float.MAX_VALUE
                    val k = minOf(kx, ky, 1f)
                    drawLine(
                        color = hexToColor(style.color).copy(alpha = style.opacity.coerceIn(0.05f, 1f)),
                        start = Offset(cx + dx * k, cy + dy * k),
                        end = target,
                        strokeWidth = stroke
                    )
                    drawCircle(color = hexToColor(style.color), radius = 3f * scale, center = target)
                }
                val fillHex = style.fillColor ?: "#FFFFFF"
                drawRect(
                    color = hexToColor(fillHex).copy(alpha = style.opacity.coerceIn(0.05f, 1f)),
                    topLeft = box.topLeft,
                    size = box.size,
                    style = Stroke(width = stroke)
                )
                if (a.content.isNotBlank()) {
                    val family = fonts[style.fontFamily] ?: fonts[FontCatalog.DEFAULT] ?: FontFamily.Default
                    val layout = measurer.measure(
                        text = AnnotatedString(a.content),
                        style = TextStyle(
                            color = color,
                            fontSize = (style.fontSize * scale).toSp(),
                            fontFamily = family,
                            fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
                            fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal
                        ),
                        constraints = Constraints(maxWidth = (box.width - 6f * scale).toInt().coerceAtLeast(1))
                    )
                    drawText(layout, topLeft = Offset(box.left + 3f * scale, box.top + 3f * scale))
                }
            }
            AnnotationType.STAMP -> {
                val b = a.bounds
                val topLeft = Offset(b.x * pw, b.y * ph)
                val size = Size(b.w * pw, b.h * ph)
                if (a.metadata.optBoolean("border", true)) {
                    drawRect(color = color, topLeft = topLeft, size = size, style = Stroke(width = stroke))
                    drawRect(
                        color = color,
                        topLeft = Offset(topLeft.x + 3f * scale, topLeft.y + 3f * scale),
                        size = Size((size.width - 6f * scale).coerceAtLeast(1f), (size.height - 6f * scale).coerceAtLeast(1f)),
                        style = Stroke(width = stroke * 0.5f)
                    )
                }
                if (a.content.isNotBlank()) {
                    val family = fonts[FontCatalog.DEFAULT] ?: FontFamily.Default
                    fun layoutAt(px: Float) = measurer.measure(
                        text = AnnotatedString(a.content),
                        style = TextStyle(
                            color = color,
                            fontSize = px.toSp(),
                            fontFamily = family,
                            fontWeight = FontWeight.Bold
                        ),
                        constraints = Constraints(maxWidth = Int.MAX_VALUE)
                    )
                    var layout = layoutAt((size.height * 0.62f).coerceAtLeast(6f))
                    if (layout.size.width > size.width * 0.9f) {
                        layout = layoutAt((size.height * 0.62f) * (size.width * 0.9f) / layout.size.width.toFloat())
                    }
                    drawText(
                        layout,
                        topLeft = Offset(
                            topLeft.x + (size.width - layout.size.width) / 2f,
                            topLeft.y + (size.height - layout.size.height) / 2f
                        )
                    )
                }
            }
            AnnotationType.DIMENSION -> {
                val pts = a.points()
                if (pts.size >= 2) {
                    val p1 = Offset(pts[0].x * pw, pts[0].y * ph)
                    val p2 = Offset(pts[1].x * pw, pts[1].y * ph)
                    val angle = atan2((p2.y - p1.y).toDouble(), (p2.x - p1.x).toDouble())
                    val ex = kotlin.math.cos(angle + Math.PI / 2).toFloat() * 8f * scale
                    val ey = kotlin.math.sin(angle + Math.PI / 2).toFloat() * 8f * scale
                    drawLine(color, Offset(p1.x - ex, p1.y - ey), Offset(p1.x + ex, p1.y + ey), strokeWidth = stroke)
                    drawLine(color, Offset(p2.x - ex, p2.y - ey), Offset(p2.x + ex, p2.y + ey), strokeWidth = stroke)
                    drawLine(color, p1, p2, strokeWidth = stroke)
                    val head = (6f * scale + stroke * 2f)
                    val spread = Math.toRadians(22.0)
                    listOf(p1 to angle, p2 to angle + Math.PI).forEach { (point, dir) ->
                        drawLine(
                            color,
                            point,
                            Offset(
                                point.x + head * kotlin.math.cos(dir - spread).toFloat(),
                                point.y + head * kotlin.math.sin(dir - spread).toFloat()
                            ),
                            strokeWidth = stroke
                        )
                        drawLine(
                            color,
                            point,
                            Offset(
                                point.x + head * kotlin.math.cos(dir + spread).toFloat(),
                                point.y + head * kotlin.math.sin(dir + spread).toFloat()
                            ),
                            strokeWidth = stroke
                        )
                    }
                    val label = a.metaString(Annotation.META_VALUE)
                    if (label.isNotBlank()) {
                        val layout = measurer.measure(
                            text = AnnotatedString(label),
                            style = TextStyle(
                                color = color,
                                fontSize = (style.fontSize.coerceIn(6f, 24f) * scale).toSp(),
                                fontFamily = fonts[FontCatalog.DEFAULT] ?: FontFamily.Default
                            ),
                            constraints = Constraints(maxWidth = Int.MAX_VALUE)
                        )
                        drawText(
                            layout,
                            topLeft = Offset(
                                (p1.x + p2.x) / 2f - layout.size.width / 2f,
                                (p1.y + p2.y) / 2f - layout.size.height - 2f * scale
                            )
                        )
                    }
                }
            }
            AnnotationType.MEASURE -> {
                val pts = a.points().map { Offset(it.x * pw, it.y * ph) }
                if (pts.size >= 2) {
                    val kind = a.metaString(Annotation.META_MEASURE_KIND, "distance")
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                        if (kind == "area") close()
                    }
                    if (kind == "area") {
                        drawPath(path, color = color.copy(alpha = 0.18f))
                    }
                    drawPath(path, color = color, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    pts.forEach { p -> drawRect(color, Offset(p.x - 2f, p.y - 2f), Size(4f, 4f)) }
                    val label = a.metaString(Annotation.META_VALUE)
                    if (label.isNotBlank()) {
                        val layout = measurer.measure(
                            text = AnnotatedString(label),
                            style = TextStyle(
                                color = color,
                                fontSize = (style.fontSize.coerceIn(8f, 22f) * scale).toSp(),
                                fontFamily = fonts[FontCatalog.DEFAULT] ?: FontFamily.Default,
                                fontWeight = FontWeight.Medium
                            ),
                            constraints = Constraints(maxWidth = Int.MAX_VALUE)
                        )
                        drawText(layout, topLeft = Offset(pts.last().x + 3f * scale, pts.last().y + 3f * scale))
                    }
                }
            }
            AnnotationType.SIGNATURE -> {
                val b = a.bounds
                val strokes = a.strokes()
                if (strokes.isNotEmpty()) {
                    strokes.forEach { line ->
                        if (line.size < 2) return@forEach
                        val path = Path().apply {
                            val first = line[0]
                            moveTo((b.x + first.x * b.w) * pw, (b.y + first.y * b.h) * ph)
                            var prev = Offset((b.x + first.x * b.w) * pw, (b.y + first.y * b.h) * ph)
                            for (i in 1 until line.size) {
                                val p = line[i]
                                val cur = Offset((b.x + p.x * b.w) * pw, (b.y + p.y * b.h) * ph)
                                val mid = Offset((prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
                                quadraticTo(prev.x, prev.y, mid.x, mid.y)
                                prev = cur
                            }
                            lineTo(prev.x, prev.y)
                        }
                        drawPath(
                            path = path,
                            color = color,
                            style = Stroke(width = stroke.coerceAtMost(20f), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                } else if (a.content.isNotBlank()) {
                    val family = fonts[style.fontFamily] ?: fonts[FontCatalog.GREAT_VIBES] ?: FontFamily.Default
                    val targetW = (b.w * pw).roundToInt().coerceAtLeast(8)
                    val targetH = (b.h * ph).coerceAtLeast(8f)
                    fun layoutAt(px: Float) = measurer.measure(
                        text = AnnotatedString(a.content),
                        style = TextStyle(
                            color = color,
                            fontSize = px.toSp(),
                            fontFamily = family
                        ),
                        constraints = Constraints(maxWidth = Int.MAX_VALUE)
                    )
                    var layout = layoutAt(targetH * 0.9f)
                    if (layout.size.width > targetW) {
                        layout = layoutAt((targetH * 0.9f) * targetW / layout.size.width.toFloat())
                    }
                    val top = b.y * ph + ((b.h * ph) - layout.size.height) / 2f
                    drawText(layout, topLeft = Offset(b.x * pw, top))
                }
            }
        }
    }

    if (abs(deg) > 0.01f) {
        rotate(degrees = deg, pivot = Offset(cx, cy)) { body() }
    } else {
        body()
    }
}
