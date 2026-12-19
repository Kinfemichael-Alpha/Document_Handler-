package com.docforge.app.annotations

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One reusable stamp: the text, its colour and whether a border is drawn. */
data class StampItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val color: String = "#C62828",
    val border: Boolean = true,
    val custom: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("text", text)
        .put("color", color)
        .put("border", border)

    companion object {
        fun fromJson(o: JSONObject): StampItem? {
            val text = o.optString("text").trim()
            if (text.isEmpty()) return null
            return StampItem(
                id = o.optString("id", UUID.randomUUID().toString()),
                text = text,
                color = o.optString("color", "#C62828"),
                border = o.optBoolean("border", true),
                custom = true
            )
        }
    }
}

/**
 * Built-in stamps plus the user's own stamps, kept in app-private SharedPreferences so they can
 * be reused on any document. No file is written outside the app sandbox.
 */
class StampLibrary(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("docforge_stamps", Context.MODE_PRIVATE)

    fun presets(): List<StampItem> = PRESETS

    fun custom(): List<StampItem> {
        val raw = prefs.getString(KEY_CUSTOM, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { StampItem.fromJson(it) } }
        }.getOrDefault(emptyList())
    }

    fun all(): List<StampItem> = presets() + custom()

    fun add(item: StampItem): StampItem {
        val saved = item.copy(id = UUID.randomUUID().toString(), custom = true)
        val list = custom() + saved
        write(list)
        return saved
    }

    fun remove(id: String) {
        write(custom().filter { it.id != id })
    }

    private fun write(list: List<StampItem>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_CUSTOM, arr.toString()).apply()
    }

    companion object {
        private const val KEY_CUSTOM = "custom_stamps"

        /** The classic seal look: bold, bordered, slightly rotated. */
        val PRESETS: List<StampItem> = listOf(
            StampItem(id = "preset-approved", text = "APPROVED", color = "#2E7D32"),
            StampItem(id = "preset-rejected", text = "REJECTED", color = "#C62828"),
            StampItem(id = "preset-draft", text = "DRAFT", color = "#616161"),
            StampItem(id = "preset-confidential", text = "CONFIDENTIAL", color = "#B71C1C"),
            StampItem(id = "preset-reviewed", text = "REVIEWED", color = "#1565C0"),
            StampItem(id = "preset-paid", text = "PAID", color = "#00695C"),
            StampItem(id = "preset-urgent", text = "URGENT", color = "#E65100"),
            StampItem(id = "preset-void", text = "VOID", color = "#424242")
        )
    }
}

/** Builds the annotation for a stamp placed at [point] (normalized page coordinates). */
object Stamps {

    fun create(item: StampItem, pageIndex: Int, point: NormPoint, pageAspect: Float): Annotation {
        // Stamp box: 36% of the page width, height from the text length and the page aspect.
        val width = 0.34f
        val height = (width * pageAspect * 0.30f).coerceIn(0.02f, 0.3f)
        val bounds = Bounds(
            (point.x - width / 2f).coerceIn(0f, 1f - width),
            (point.y - height / 2f).coerceIn(0f, 1f - height),
            width,
            height
        )
        val style = AnnotationStyle(
            color = item.color,
            opacity = 0.92f,
            strokeWidth = 3f,
            bold = true,
            fontSize = 20f,
            fillColor = null
        )
        return Annotation(
            type = AnnotationType.STAMP,
            pageIndex = pageIndex,
            bounds = bounds,
            style = style,
            content = item.text
        ).withMeta("border", item.border).withRotation(-8f)
    }
}
