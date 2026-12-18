package com.docforge.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class RecentDoc(val uri: String, val name: String, val openedAt: Long)

class RecentStore(private val context: Context) {

    private val prefs = context.getSharedPreferences("docforge_recents", Context.MODE_PRIVATE)

    fun load(): List<RecentDoc> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                RecentDoc(o.getString("uri"), o.getString("name"), o.getLong("at"))
            }
        }.getOrDefault(emptyList())
    }

    fun add(uri: Uri, name: String) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val updated = listOf(RecentDoc(uri.toString(), name, System.currentTimeMillis())) +
            load().filter { it.uri != uri.toString() }
        val array = JSONArray()
        updated.take(MAX_ITEMS).forEach { doc ->
            array.put(JSONObject().put("uri", doc.uri).put("name", doc.name).put("at", doc.openedAt))
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    /** Removes all stored recent documents. */
    fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private companion object {
        const val KEY = "recent_docs"
        const val MAX_ITEMS = 10
    }
}
