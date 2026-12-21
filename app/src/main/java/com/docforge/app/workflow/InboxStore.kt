package com.docforge.app.workflow

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Where an incoming document came from, so the Inbox settings can opt out per source. */
enum class InboxSource(val key: String, val label: String) {
    SHARE("share", "Shared to DocForge"),
    OPEN("open", "Opened with DocForge"),
    SCAN("scan", "New scans"),
    DROP("drop", "Drag and drop"),
    FIRST_OPEN("first_open", "First open of a file");

    companion object {
        fun fromKey(key: String?): InboxSource = entries.firstOrNull { it.key == key } ?: OPEN
    }
}

/** One document waiting to be processed. */
data class InboxItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val name: String,
    val source: InboxSource = InboxSource.OPEN,
    val addedAt: Long = System.currentTimeMillis(),
    val docType: String = "",
    val note: String = ""
)

/** Per-source opt-out settings for the Inbox. */
class InboxSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("docforge_inbox", Context.MODE_PRIVATE)

    var masterEnabled: Boolean
        get() = prefs.getBoolean("master", true)
        set(value) = prefs.edit().putBoolean("master", value).apply()

    fun incomingEnabled(source: InboxSource): Boolean = prefs.getBoolean("in:" + source.key, true)

    fun setIncomingEnabled(source: InboxSource, enabled: Boolean) {
        prefs.edit().putBoolean("in:" + source.key, enabled).apply()
    }
}

/**
 * The document Inbox: files/ inbox.json. An inbox item is a pointer to a document the user
 * already opened, plus where it came from. Marking an item done removes the pointer only; the
 * document itself stays where it is.
 */
class InboxStore(context: Context) {

    private val appContext = context.applicationContext
    private val settings = InboxSettings(appContext)

    private val file: File
        get() = File(appContext.filesDir, "inbox.json")

    fun load(): List<InboxItem> {
        val raw = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val o = array.optJSONObject(index) ?: return@mapNotNull null
                InboxItem(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    uri = o.optString("uri"),
                    name = o.optString("name"),
                    source = InboxSource.fromKey(o.optString("source")),
                    addedAt = o.optLong("addedAt"),
                    docType = o.optString("docType"),
                    note = o.optString("note")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(items: List<InboxItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("uri", item.uri)
                    .put("name", item.name)
                    .put("source", item.source.key)
                    .put("addedAt", item.addedAt)
                    .put("docType", item.docType)
                    .put("note", item.note)
            )
        }
        runCatching { file.writeText(array.toString()) }
    }

    /** Adds a document unless it is already waiting in the Inbox. */
    fun add(uri: Uri, name: String, source: InboxSource, docType: String = ""): InboxItem? {
        if (!settings.masterEnabled || !settings.incomingEnabled(source)) return null
        val existing = load().firstOrNull { it.uri == uri.toString() }
        if (existing != null) return existing
        val item = InboxItem(uri = uri.toString(), name = name, source = source, docType = docType)
        save(load() + item)
        return item
    }

    fun remove(id: String) {
        save(load().filterNot { it.id == id })
    }

    fun update(item: InboxItem) {
        save(load().map { if (it.id == item.id) item else it })
    }

    /** Moves an item to the end of the queue. */
    fun skip(id: String) {
        val all = load()
        val item = all.firstOrNull { it.id == id } ?: return
        save(all.filterNot { it.id == id } + item)
    }

    fun count(): Int = load().size

    fun clear() = save(emptyList())
}
