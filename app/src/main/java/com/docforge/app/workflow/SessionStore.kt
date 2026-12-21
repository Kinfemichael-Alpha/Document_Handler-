package com.docforge.app.workflow

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The state the app restores after a restart: tabs, document, page and tool. */
data class SessionState(
    val tabs: List<OpenTabRef> = emptyList(),
    val documentUri: String = "",
    val documentName: String = "",
    val page: Int = 0,
    val activeTool: String = "",
    val savedAt: Long = 0L
)

data class OpenTabRef(val uri: String, val name: String)

/** One saved checkpoint of the editing work in progress. */
data class Checkpoint(
    val documentUri: String,
    val documentName: String,
    val page: Int,
    val label: String,
    val savedAt: Long,
    val payload: String
)

/**
 * Session restore, checkpoints and crash detection.
 *
 * A small marker file is written when the app comes to the front and removed when it goes to the
 * background. If the marker is still there on the next start, the process died without that
 * normal step, so the last session is offered back.
 */
class SessionStore(context: Context) {

    private val appContext = context.applicationContext

    private val sessionFile: File
        get() = File(appContext.filesDir, "session.json")

    private val marker: File
        get() = File(appContext.filesDir, "session_open.marker")

    private val checkpointDir: File
        get() = File(appContext.filesDir, "checkpoints").apply { if (!exists()) mkdirs() }

    fun load(): SessionState? {
        val raw = runCatching { sessionFile.takeIf { it.exists() }?.readText() }.getOrNull() ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val tabsArray = o.optJSONArray("tabs") ?: JSONArray()
            SessionState(
                tabs = (0 until tabsArray.length()).mapNotNull { index ->
                    tabsArray.optJSONObject(index)?.let { OpenTabRef(it.optString("uri"), it.optString("name")) }
                },
                documentUri = o.optString("documentUri"),
                documentName = o.optString("documentName"),
                page = o.optInt("page"),
                activeTool = o.optString("activeTool"),
                savedAt = o.optLong("savedAt")
            )
        }.getOrNull()
    }

    fun save(state: SessionState) {
        val tabsArray = JSONArray()
        state.tabs.take(12).forEach { tabsArray.put(JSONObject().put("uri", it.uri).put("name", it.name)) }
        val json = JSONObject()
            .put("tabs", tabsArray)
            .put("documentUri", state.documentUri)
            .put("documentName", state.documentName)
            .put("page", state.page)
            .put("activeTool", state.activeTool)
            .put("savedAt", System.currentTimeMillis())
        runCatching { sessionFile.writeText(json.toString(2)) }
    }

    fun remember(documentUri: String, documentName: String, page: Int) {
        val current = load() ?: SessionState()
        val tabs = (listOf(OpenTabRef(documentUri, documentName)) +
            current.tabs.filterNot { it.uri == documentUri }).take(12)
        save(current.copy(tabs = tabs, documentUri = documentUri, documentName = documentName, page = page))
    }

    /** Writes the marker at the start of a foreground session. */
    fun markForeground() {
        runCatching { marker.writeText(System.currentTimeMillis().toString()) }
    }

    /** Removes the marker when the app goes to the background normally. */
    fun markBackground() {
        runCatching { marker.delete() }
    }

    /** True when the previous session did not end normally. */
    fun crashDetected(): Boolean = marker.exists()

    fun clearCrashMarker() {
        runCatching { marker.delete() }
    }

    // ------------------------------------------------------------------ checkpoints

    fun saveCheckpoint(documentUri: String, documentName: String, page: Int, label: String, payload: String) {
        if (documentUri.isBlank()) return
        val json = JSONObject()
            .put("documentUri", documentUri)
            .put("documentName", documentName)
            .put("page", page)
            .put("label", label)
            .put("savedAt", System.currentTimeMillis())
            .put("payload", payload)
        runCatching { File(checkpointDir, hash(documentUri) + ".json").writeText(json.toString()) }
    }

    fun latestCheckpoint(): Checkpoint? = checkpointDir.listFiles()
        ?.filter { it.isFile && it.extension == "json" }
        ?.mapNotNull { file ->
            runCatching {
                val o = JSONObject(file.readText())
                Checkpoint(
                    documentUri = o.optString("documentUri"),
                    documentName = o.optString("documentName"),
                    page = o.optInt("page"),
                    label = o.optString("label"),
                    savedAt = o.optLong("savedAt"),
                    payload = o.optString("payload")
                )
            }.getOrNull()
        }
        ?.maxByOrNull { it.savedAt }

    fun clearCheckpoint(documentUri: String) {
        runCatching { File(checkpointDir, hash(documentUri) + ".json").delete() }
    }

    private fun hash(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray())
            .joinToString("") { "%02x".format(it) }
}

/** "Continue working" entries: the last documents with their page and last action. */
data class ContinueEntry(
    val uri: String,
    val name: String,
    val page: Int,
    val lastAction: String,
    val at: Long
)

/**
 * Builds the "Continue working" list from the session and the action log, so each entry shows
 * where the user stopped and what they did last.
 */
class ContinueWorking(context: Context) {

    private val appContext = context.applicationContext

    fun entries(limit: Int = 3): List<ContinueEntry> {
        val session = SessionStore(appContext).load()
        val log = ActionLogStore(appContext).load()
        val byDoc = LinkedHashMap<String, ContinueEntry>()
        if (session != null && session.documentUri.isNotBlank()) {
            byDoc[session.documentUri] = ContinueEntry(
                uri = session.documentUri,
                name = session.documentName,
                page = session.page,
                lastAction = log.lastOrNull { it.documentUri == session.documentUri }?.label
                    ?: "Last opened",
                at = session.savedAt
            )
        }
        log.asReversed().forEach { entry ->
            if (entry.documentUri.isBlank() || byDoc.containsKey(entry.documentUri)) return@forEach
            byDoc[entry.documentUri] = ContinueEntry(
                uri = entry.documentUri,
                name = entry.documentUri.substringAfterLast('/').substringBefore('?'),
                page = 0,
                lastAction = entry.label,
                at = entry.at
            )
        }
        return byDoc.values.take(limit)
    }
}
