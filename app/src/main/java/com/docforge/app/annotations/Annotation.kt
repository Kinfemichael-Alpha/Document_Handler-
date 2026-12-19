package com.docforge.app.annotations

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * All annotation kinds the app knows about. The value in [key] is what is written to the
 * sidecar JSON. New kinds can be added later: the sidecar stores type-specific geometry in
 * the free-form metadata map, so the schema does not have to change for a new kind.
 */
enum class AnnotationType(val key: String, val displayName: String) {
    HIGHLIGHT("highlight", "Highlight"),
    UNDERLINE("underline", "Underline"),
    STRIKETHROUGH("strikethrough", "Strikethrough"),
    STICKY_NOTE("stickyNote", "Note"),
    FREEHAND("freehand", "Drawing"),
    TEXT_BOX("textBox", "Text"),
    RECTANGLE("rectangle", "Rectangle"),
    ELLIPSE("ellipse", "Ellipse"),
    LINE("line", "Line"),
    ARROW("arrow", "Arrow"),
    SIGNATURE("signature", "Signature"),
    REDACTION("redaction", "Redaction"),
    // v8a kinds. All of them keep their geometry in the metadata map, so the schema stays 1.
    CALLOUT("callout", "Callout"),
    STAMP("stamp", "Stamp"),
    DIMENSION("dimension", "Dimension"),
    MEASURE("measure", "Measurement");

    companion object {
        fun fromKey(key: String?): AnnotationType? = entries.firstOrNull { it.key == key }
    }
}

/** Normalized rectangle in page space. Origin is the top-left corner of the page. */
data class Bounds(val x: Float, val y: Float, val w: Float, val h: Float) {
    val right: Float get() = x + w
    val bottom: Float get() = y + h
    val centerX: Float get() = x + w / 2f
    val centerY: Float get() = y + h / 2f

    fun contains(px: Float, py: Float, pad: Float = 0f): Boolean =
        px >= x - pad && px <= right + pad && py >= y - pad && py <= bottom + pad

    fun intersects(other: Bounds, pad: Float = 0f): Boolean =
        other.x - pad <= right && other.right + pad >= x && other.y - pad <= bottom && other.bottom + pad >= y

    fun union(other: Bounds): Bounds {
        val nx = minOf(x, other.x)
        val ny = minOf(y, other.y)
        return Bounds(nx, ny, maxOf(right, other.right) - nx, maxOf(bottom, other.bottom) - ny)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("w", w.toDouble())
        .put("h", h.toDouble())

    companion object {
        fun fromJson(o: JSONObject): Bounds = Bounds(
            o.optDouble("x", 0.0).toFloat(),
            o.optDouble("y", 0.0).toFloat(),
            o.optDouble("w", 0.0).toFloat(),
            o.optDouble("h", 0.0).toFloat()
        )

        fun fromCorners(x1: Float, y1: Float, x2: Float, y2: Float): Bounds =
            Bounds(minOf(x1, x2), minOf(y1, y2), kotlin.math.abs(x2 - x1), kotlin.math.abs(y2 - y1))
    }
}

/** One line/word rectangle used for text-hugging annotations (highlight, underline, strike). */
data class Quad(val x: Float, val y: Float, val w: Float, val h: Float) {
    fun toBounds(): Bounds = Bounds(x, y, w, h)

    fun toJson(): JSONObject = JSONObject()
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("w", w.toDouble())
        .put("h", h.toDouble())

    companion object {
        fun fromJson(o: JSONObject): Quad = Quad(
            o.optDouble("x", 0.0).toFloat(),
            o.optDouble("y", 0.0).toFloat(),
            o.optDouble("w", 0.0).toFloat(),
            o.optDouble("h", 0.0).toFloat()
        )
    }
}

/** A normalized point used by freehand drawings and line/arrow endpoints. */
data class NormPoint(val x: Float, val y: Float) {
    fun toJson(): JSONObject = JSONObject().put("x", x.toDouble()).put("y", y.toDouble())

    companion object {
        fun fromJson(o: JSONObject): NormPoint =
            NormPoint(o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat())
    }
}

/**
 * Visual style shared by all annotation types. Only the fields that make sense for a type are
 * used. [fillColor] is null when a shape has no fill.
 */
data class AnnotationStyle(
    val color: String = "#FFFF00",
    val opacity: Float = 1f,
    val strokeWidth: Float = 2f,
    val fontFamily: String = FontCatalog.DEFAULT,
    val fontSize: Float = 12f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val fillColor: String? = null
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
            .put("color", color)
            .put("opacity", opacity.toDouble())
            .put("strokeWidth", strokeWidth.toDouble())
            .put("fontFamily", fontFamily)
            .put("fontSize", fontSize.toDouble())
            .put("bold", bold)
            .put("italic", italic)
            .put("underline", underline)
        if (fillColor != null) o.put("fillColor", fillColor)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject?): AnnotationStyle {
            if (o == null) return AnnotationStyle()
            return AnnotationStyle(
                color = o.optString("color", "#FFFF00"),
                opacity = o.optDouble("opacity", 1.0).toFloat(),
                strokeWidth = o.optDouble("strokeWidth", 2.0).toFloat(),
                fontFamily = o.optString("fontFamily", FontCatalog.DEFAULT),
                fontSize = o.optDouble("fontSize", 12.0).toFloat(),
                bold = o.optBoolean("bold", false),
                italic = o.optBoolean("italic", false),
                underline = o.optBoolean("underline", false),
                fillColor = if (o.has("fillColor") && !o.isNull("fillColor")) o.optString("fillColor") else null
            )
        }
    }
}

/**
 * One annotation on one page. Geometry that is specific to a type lives in [metadata] so new
 * types (signatures, redaction, watermark, ...) can be added without a schema version bump.
 *
 * Reserved metadata keys:
 *  - "quads":     array of {x, y, w, h} line rectangles (text-hugging annotations)
 *  - "points":    array of {x, y} normalized points (freehand, line, arrow)
 *  - "rotation":  rotation in degrees around the bounds center
 *  - "strokes":   array of point arrays (drawn signatures, coordinates relative to the bounds)
 *  - "measureKind": "distance" | "area" | "angle" (measure annotations)
 *  - "dimKind":   "horizontal" | "vertical" | "aligned" (dimension annotations)
 *  - "target":    {x, y} page point a callout pointer points at
 */
data class Annotation(
    val id: String = UUID.randomUUID().toString(),
    val type: AnnotationType,
    val pageIndex: Int,
    val bounds: Bounds,
    val style: AnnotationStyle = defaultStyleFor(type),
    val content: String = "",
    val metadata: JSONObject = JSONObject()
) {
    private fun metadataCopy(): JSONObject = JSONObject(metadata.toString())

    fun quads(): List<Quad> {
        val arr = metadata.optJSONArray(META_QUADS) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { Quad.fromJson(it) } }
    }

    fun points(): List<NormPoint> {
        val arr = metadata.optJSONArray(META_POINTS) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { NormPoint.fromJson(it) } }
    }

    fun rotation(): Float = metadata.optDouble(META_ROTATION, 0.0).toFloat()

    /** Multi-stroke paths of a drawn signature, relative to [bounds] (0..1 inside the box). */
    fun strokes(): List<List<NormPoint>> {
        val arr = metadata.optJSONArray(META_STROKES) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val stroke = arr.optJSONArray(i) ?: return@mapNotNull null
            (0 until stroke.length()).mapNotNull { j -> stroke.optJSONObject(j)?.let { NormPoint.fromJson(it) } }
        }.filter { it.size >= 2 }
    }

    fun withStrokes(newStrokes: List<List<NormPoint>>): Annotation {
        val meta = metadataCopy()
        meta.put(META_STROKES, JSONArray().apply {
            newStrokes.forEach { stroke ->
                put(JSONArray().apply { stroke.forEach { put(it.toJson()) } })
            }
        })
        return copy(metadata = meta)
    }

    fun withQuads(newQuads: List<Quad>): Annotation {
        val meta = metadataCopy()
        meta.put(META_QUADS, JSONArray().apply { newQuads.forEach { put(it.toJson()) } })
        return copy(metadata = meta)
    }

    fun withPoints(newPoints: List<NormPoint>): Annotation {
        val meta = metadataCopy()
        meta.put(META_POINTS, JSONArray().apply { newPoints.forEach { put(it.toJson()) } })
        return copy(metadata = meta)
    }

    fun metaString(key: String, fallback: String = ""): String = metadata.optString(key, fallback)

    fun withMeta(key: String, value: Any): Annotation {
        val meta = metadataCopy()
        meta.put(key, value)
        return copy(metadata = meta)
    }

    fun withRotation(degrees: Float): Annotation {
        val meta = metadataCopy()
        meta.put(META_ROTATION, degrees.toDouble())
        return copy(metadata = meta)
    }

    fun withStyle(newStyle: AnnotationStyle): Annotation = copy(style = newStyle)

    fun withContent(text: String): Annotation = copy(content = text)

    fun withBounds(newBounds: Bounds): Annotation = copy(bounds = newBounds)

    /** A copy with a new id, used by "Duplicate". */
    fun duplicate(): Annotation = copy(id = UUID.randomUUID().toString(), metadata = metadataCopy())

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("type", type.key)
        .put("pageIndex", pageIndex)
        .put("bounds", bounds.toJson())
        .put("style", style.toJson())
        .put("content", content)
        .put("metadata", metadataCopy())

    companion object {
        const val META_QUADS = "quads"
        const val META_POINTS = "points"
        const val META_ROTATION = "rotation"
        const val META_STROKES = "strokes"
        const val META_MEASURE_KIND = "measureKind"
        const val META_DIM_KIND = "dimKind"
        const val META_TARGET = "target"
        const val META_VALUE = "value"

        fun defaultStyleFor(type: AnnotationType): AnnotationStyle = when (type) {
            AnnotationType.HIGHLIGHT -> AnnotationStyle(color = "#FFFF00", opacity = 0.4f)
            AnnotationType.UNDERLINE, AnnotationType.STRIKETHROUGH -> AnnotationStyle(color = "#E53935", opacity = 1f, strokeWidth = 2f)
            AnnotationType.STICKY_NOTE -> AnnotationStyle(color = "#FFD54F", opacity = 1f)
            AnnotationType.FREEHAND -> AnnotationStyle(color = "#E53935", opacity = 1f, strokeWidth = 3f)
            AnnotationType.TEXT_BOX -> AnnotationStyle(color = "#212121", opacity = 1f, fontSize = 14f)
            AnnotationType.RECTANGLE, AnnotationType.ELLIPSE, AnnotationType.LINE, AnnotationType.ARROW ->
                AnnotationStyle(color = "#1E88E5", opacity = 1f, strokeWidth = 2f, fillColor = null)
            AnnotationType.SIGNATURE -> AnnotationStyle(
                color = "#1A237E", opacity = 1f, strokeWidth = 3f,
                fontFamily = FontCatalog.GREAT_VIBES, fontSize = 36f
            )
            AnnotationType.REDACTION -> AnnotationStyle(color = "#000000", opacity = 1f, strokeWidth = 1f)
            AnnotationType.CALLOUT -> AnnotationStyle(
                color = "#212121", opacity = 1f, strokeWidth = 1.5f, fontSize = 12f, fillColor = "#FFFFFF"
            )
            AnnotationType.STAMP -> AnnotationStyle(color = "#C62828", opacity = 1f, strokeWidth = 3f, bold = true, fontSize = 20f)
            AnnotationType.DIMENSION -> AnnotationStyle(color = "#1565C0", opacity = 1f, strokeWidth = 1.5f)
            AnnotationType.MEASURE -> AnnotationStyle(color = "#00897B", opacity = 1f, strokeWidth = 2f)
        }

        fun fromJson(o: JSONObject?): Annotation? {
            if (o == null) return null
            val type = AnnotationType.fromKey(o.optString("type")) ?: return null
            val bounds = o.optJSONObject("bounds")?.let { Bounds.fromJson(it) } ?: return null
            return Annotation(
                id = o.optString("id", UUID.randomUUID().toString()),
                type = type,
                pageIndex = o.optInt("pageIndex", 0),
                bounds = bounds,
                style = AnnotationStyle.fromJson(o.optJSONObject("style")),
                content = o.optString("content", ""),
                metadata = o.optJSONObject("metadata")?.let { JSONObject(it.toString()) } ?: JSONObject()
            )
        }
    }
}

/** Envelope for the sidecar JSON file. */
data class AnnotationDocument(val documentUri: String, val annotations: List<Annotation>)

/** Reads and writes the versioned sidecar JSON. */
object AnnotationCodec {
    const val SCHEMA_VERSION = 1

    fun encode(documentUri: String, annotations: List<Annotation>): String {
        val root = JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("documentUri", documentUri)
        val arr = JSONArray()
        annotations.forEach { arr.put(it.toJson()) }
        root.put("annotations", arr)
        return root.toString(2)
    }

    /**
     * Returns null when the JSON cannot be read at all. Unknown annotation types are skipped
     * so a file written by a newer app version still opens.
     */
    fun decode(raw: String): AnnotationDocument? = runCatching {
        val root = JSONObject(raw)
        val uri = root.optString("documentUri", "")
        val arr = root.optJSONArray("annotations") ?: JSONArray()
        val list = (0 until arr.length()).mapNotNull { i -> Annotation.fromJson(arr.optJSONObject(i)) }
        AnnotationDocument(uri, list)
    }.getOrNull()
}

/** Pure geometry helpers shared by the editor and the flatten pipeline. */
object AnnotationTransforms {

    fun boundsOfPoints(points: List<NormPoint>): Bounds {
        if (points.isEmpty()) return Bounds(0f, 0f, 0f, 0f)
        val minX = points.minOf { it.x }
        val minY = points.minOf { it.y }
        val maxX = points.maxOf { it.x }
        val maxY = points.maxOf { it.y }
        return Bounds(minX, minY, maxX - minX, maxY - minY)
    }

    fun boundsOfQuads(quads: List<Quad>): Bounds {
        if (quads.isEmpty()) return Bounds(0f, 0f, 0f, 0f)
        val minX = quads.minOf { it.x }
        val minY = quads.minOf { it.y }
        val maxX = quads.maxOf { it.x + it.w }
        val maxY = quads.maxOf { it.y + it.h }
        return Bounds(minX, minY, maxX - minX, maxY - minY)
    }

    fun move(a: Annotation, dx: Float, dy: Float): Annotation {
        val movedBounds = Bounds(a.bounds.x + dx, a.bounds.y + dy, a.bounds.w, a.bounds.h)
        var result = a.withBounds(movedBounds)
        if (a.quads().isNotEmpty()) {
            result = result.withQuads(a.quads().map { Quad(it.x + dx, it.y + dy, it.w, it.h) })
        }
        if (a.points().isNotEmpty()) {
            result = result.withPoints(a.points().map { NormPoint(it.x + dx, it.y + dy) })
        }
        return result
    }

    /** Scales quads/points so the annotation fills [newBounds]. */
    fun resize(a: Annotation, newBounds: Bounds): Annotation {
        val old = a.bounds
        val w = if (newBounds.w > 0f) newBounds.w else 0.001f
        val h = if (newBounds.h > 0f) newBounds.h else 0.001f
        fun sx(x: Float): Float = if (old.w > 0f) newBounds.x + (x - old.x) / old.w * w else newBounds.x
        fun sy(y: Float): Float = if (old.h > 0f) newBounds.y + (y - old.y) / old.h * h else newBounds.y

        var result = a.withBounds(newBounds)
        if (a.quads().isNotEmpty()) {
            result = result.withQuads(a.quads().map {
                Quad(sx(it.x), sy(it.y), it.w / maxOf(old.w, 0.001f) * w, it.h / maxOf(old.h, 0.001f) * h)
            })
        }
        if (a.points().isNotEmpty()) {
            result = result.withPoints(a.points().map { NormPoint(sx(it.x), sy(it.y)) })
        }
        return result
    }

    fun setRotation(a: Annotation, degrees: Float): Annotation = a.withRotation(normalizeDegrees(degrees))

    fun normalizeDegrees(degrees: Float): Float = ((degrees % 360f) + 360f) % 360f
}
