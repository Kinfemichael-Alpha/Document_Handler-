package com.docforge.app.data

import android.content.Context
import android.net.Uri

/** One open document tab. */
data class OpenTab(val uri: String, val name: String)

/**
 * Remembers the open viewer tabs across app sessions in SharedPreferences.
 *
 * The entry list is stored as `uri|name` lines. Tabs are not files, only pointers to documents
 * the user already opened, so the store stays tiny and needs no cleanup beyond the count cap.
 */
class TabStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("docforge_tabs", Context.MODE_PRIVATE)

    fun tabs(): List<OpenTab> {
        val raw = prefs.getString(KEY_TABS, null) ?: return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val index = line.indexOf('|')
            if (index <= 0) return@mapNotNull null
            val uri = line.substring(0, index)
            val name = line.substring(index + 1)
            if (uri.isBlank()) null else OpenTab(uri, name)
        }
    }

    /** Adds or moves a document to the front of the tab list. */
    fun open(uri: Uri, name: String): List<OpenTab> {
        val entry = OpenTab(uri.toString(), name)
        val updated = (listOf(entry) + tabs().filter { it.uri != entry.uri }).take(MAX_TABS)
        write(updated)
        return updated
    }

    fun close(uri: String): List<OpenTab> {
        val updated = tabs().filter { it.uri != uri }
        write(updated)
        return updated
    }

    fun clear(): List<OpenTab> {
        prefs.edit().remove(KEY_TABS).apply()
        return emptyList()
    }

    private fun write(tabs: List<OpenTab>) {
        val text = tabs.joinToString("\n") { "${it.uri}|${it.name}" }
        prefs.edit().putString(KEY_TABS, text).apply()
    }

    private companion object {
        const val KEY_TABS = "open_tabs"
        const val MAX_TABS = 12
    }
}
