package com.docforge.app.workflow

import android.content.Context
import android.net.Uri
import com.docforge.app.data.SearchIndex
import com.docforge.app.smart.AutoTagger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one entry point for a document arriving in the app.
 *
 * Adds it to the Inbox (unless the user turned that source off), applies the matching auto-folder
 * rule, indexes it if needed, and logs it for suggestions. Called from share, open, drop and scan.
 */
object DocumentIntake {

    private val scope = CoroutineScope(Dispatchers.IO)

    /** Returns the Inbox item, or null when the Inbox is off for this source. */
    fun accept(context: Context, uri: Uri, name: String, source: InboxSource): InboxItem? {
        val appContext = context.applicationContext
        val item = runCatching { InboxStore(appContext).add(uri, name, source) }.getOrNull()
        scope.launch {
            runCatching {
                val dao = SearchIndex.get(appContext).dao()
                val indexed = dao.get(uri.toString()) ?: runCatching {
                    com.docforge.app.data.DocumentIndexer.index(appContext, uri, name)
                }.getOrNull()
                val type = indexed?.let { AutoTagger.analyze(it.text).tags.firstOrNull().orEmpty() }.orEmpty()
                withContext(Dispatchers.IO) {
                    AutoFolderRules(appContext).apply(uri, name)
                }
                ActionRecorder.record(appContext, null, "Added to Inbox", uri.toString())
                if (type.isNotBlank() && item != null) {
                    InboxStore(appContext).update(item.copy(docType = type))
                }
            }
        }
        return item
    }
}
