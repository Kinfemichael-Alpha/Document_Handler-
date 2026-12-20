package com.docforge.app.data

import android.content.Context
import com.docforge.app.pdf.RedactionPattern
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pattern library state: the user's own regex patterns and the set of enabled pattern ids.
 *
 * Bundled patterns live in assets; this store only holds what the user changed, so an app
 * update can add new bundled patterns without touching the saved state.
 */
class RedactionPatternStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("docforge_redaction", Context.MODE_PRIVATE)

    fun custom(): List<RedactionPattern> {
        val raw = prefs.getString(KEY_CUSTOM, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { RedactionPattern.fromJson(it) } }
        }.getOrDefault(emptyList())
    }

    fun add(pattern: RedactionPattern) {
        val list = custom() + pattern
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_CUSTOM, array.toString()).apply()
    }

    fun remove(id: String) {
        val array = JSONArray()
        custom().filter { it.id != id }.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_CUSTOM, array.toString()).apply()
    }

    /** Enabled ids. An empty saved set means "every bundled pattern is on". */
    fun enabled(): Set<String> =
        prefs.getString(KEY_ENABLED, null)?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    fun setEnabled(ids: Set<String>) {
        prefs.edit().putString(KEY_ENABLED, ids.joinToString(",")).apply()
    }

    /** Records which pattern ids were found, so the Library can show the warning later. */
    fun recordFound(documentUri: String, ids: String) {
        prefs.edit().putString(KEY_FOUND_PREFIX + documentUri, ids).apply()
    }

    fun foundFor(documentUri: String): String =
        prefs.getString(KEY_FOUND_PREFIX + documentUri, "").orEmpty()

    private companion object {
        const val KEY_CUSTOM = "custom_patterns"
        const val KEY_ENABLED = "enabled_patterns"
        const val KEY_FOUND_PREFIX = "found:"
    }
}
