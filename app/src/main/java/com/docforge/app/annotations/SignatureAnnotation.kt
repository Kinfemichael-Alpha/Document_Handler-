package com.docforge.app.annotations

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.max

/** How a reusable signature was made. */
enum class SignatureKind(val key: String) {
    DRAWN("drawn"),
    TYPED("typed");

    companion object {
        fun fromKey(key: String?): SignatureKind = if (key == TYPED.key) TYPED else DRAWN
    }
}

/**
 * A reusable signature in the library. Drawn signatures store strokes normalized to 0..1 inside
 * the signature box, so they scale cleanly to any size. Typed signatures store their text and
 * are rendered with the bundled script font (Great Vibes).
 */
data class SignatureItem(
    val id: String = UUID.randomUUID().toString(),
    val kind: SignatureKind = SignatureKind.DRAWN,
    val text: String = "",
    val strokes: List<List<NormPoint>> = emptyList(),
    val aspect: Float = 3f,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("kind", kind.key)
        .put("text", text)
        .put("aspect", aspect.toDouble())
        .put("createdAt", createdAt)
        .put("strokes", JSONArray().apply {
            strokes.forEach { stroke ->
                put(JSONArray().apply { stroke.forEach { put(it.toJson()) } })
            }
        })

    companion object {
        fun fromJson(o: JSONObject): SignatureItem? {
            val kind = SignatureKind.fromKey(o.optString("kind"))
            val text = o.optString("text", "")
            val arr = o.optJSONArray("strokes")
            val strokes = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i ->
                val s = arr.optJSONArray(i) ?: return@mapNotNull null
                (0 until s.length()).mapNotNull { j -> s.optJSONObject(j)?.let { NormPoint.fromJson(it) } }
                    .takeIf { it.size >= 2 }
            }
            if (kind == SignatureKind.TYPED && text.isBlank()) return null
            if (kind == SignatureKind.DRAWN && strokes.isEmpty()) return null
            return SignatureItem(
                id = o.optString("id", UUID.randomUUID().toString()),
                kind = kind,
                text = text,
                strokes = strokes,
                aspect = o.optDouble("aspect", 3.0).toFloat().coerceIn(0.4f, 12f),
                createdAt = o.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}

/**
 * Builds signature annotations from library items and keeps the free-form metadata contract
 * used by the rest of the annotation model (no schema change needed).
 */
object SignatureAnnotation {

    /**
     * Normalizes raw pen strokes (page-normalized coordinates in the drawing box) so their
     * bounding box fills 0..1, and returns the strokes with the box aspect (width / height).
     */
    fun normalizeStrokes(raw: List<List<NormPoint>>): Pair<List<List<NormPoint>>, Float> {
        val all = raw.flatten()
        if (all.isEmpty()) return emptyList<List<NormPoint>>() to 3f
        val minX = all.minOf { it.x }
        val minY = all.minOf { it.y }
        val maxX = all.maxOf { it.x }
        val maxY = all.maxOf { it.y }
        val w = max(maxX - minX, 1e-4f)
        val h = max(maxY - minY, 1e-4f)
        val normalized = raw.filter { it.size >= 2 }.map { stroke ->
            stroke.map { NormPoint((it.x - minX) / w, (it.y - minY) / h) }
        }
        return normalized to (w / h).coerceIn(0.5f, 10f)
    }

    /** Estimate the aspect ratio of a typed signature string. */
    fun typedAspect(text: String): Float {
        val chars = text.trim().length.coerceAtLeast(1)
        return (chars * 0.62f + 0.6f).coerceIn(1.2f, 9f)
    }

    /** Bounds for placing [item] centered on a normalized tap point on a page. */
    fun boundsAt(item: SignatureItem, point: NormPoint, pageAspect: Float): Bounds {
        // pageAspect = pageWidthPt / pageHeightPt; normalized height = w * pageAspect / aspect
        val w = 0.42f.coerceAtMost(0.9f)
        val h = (w * pageAspect / item.aspect.coerceAtLeast(0.3f)).coerceIn(0.035f, 0.6f)
        val x = (point.x - w / 2f).coerceIn(0f, 1f - w)
        val y = (point.y - h / 2f).coerceIn(0f, 1f - h)
        return Bounds(x, y, w, h)
    }

    /** Creates the signature annotation for the page at [bounds]. */
    fun create(item: SignatureItem, pageIndex: Int, bounds: Bounds, color: String): Annotation {
        return if (item.kind == SignatureKind.DRAWN) {
            Annotation(
                type = AnnotationType.SIGNATURE,
                pageIndex = pageIndex,
                bounds = bounds,
                style = AnnotationStyle(color = color, opacity = 1f, strokeWidth = 3f),
                content = ""
            ).withStrokes(item.strokes)
        } else {
            Annotation(
                type = AnnotationType.SIGNATURE,
                pageIndex = pageIndex,
                bounds = bounds,
                style = AnnotationStyle(
                    color = color,
                    opacity = 1f,
                    strokeWidth = 2f,
                    fontFamily = FontCatalog.GREAT_VIBES,
                    fontSize = 36f
                ),
                content = item.text.trim()
            )
        }
    }
}

/**
 * App-private signature library stored as one small JSON file: files/signatures.json.
 * Nothing leaves the device.
 */
class SignatureStore(private val context: Context) {

    private val file: File
        get() = File(context.filesDir, "signatures.json")

    fun load(): List<SignatureItem> {
        val f = file
        if (!f.exists()) return emptyList()
        val raw = runCatching { f.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { SignatureItem.fromJson(it) } }
        }.getOrDefault(emptyList())
    }

    private fun save(items: List<SignatureItem>) {
        runCatching { file.writeText(JSONArray().apply { items.forEach { put(it.toJson()) } }.toString()) }
    }

    fun add(item: SignatureItem): List<SignatureItem> {
        val updated = listOf(item) + load()
        save(updated)
        return updated
    }

    fun delete(id: String): List<SignatureItem> {
        val updated = load().filter { it.id != id }
        save(updated)
        return updated
    }
}
