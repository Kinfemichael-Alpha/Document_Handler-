package com.docforge.app.workflow

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File

/** Every suggestion type the engine can produce, with a settings label. */
enum class SuggestionKind(val key: String, val label: String, val description: String) {
    REPEAT_RECIPE("repeat_recipe", "Save repeated steps as a recipe", "You do the same three actions on many documents."),
    TAG_INHERITANCE("tag_inheritance", "Suggest tags for similar documents", "Documents of the same kind usually get the same tag."),
    FOLDER_HABIT("folder_habit", "Suggest a folder", "You usually file documents of this kind in one folder."),
    AUTO_TITLE("auto_title", "Suggest a document title", "The title is empty but the first page has text."),
    SIMILAR_FILES("similar_files", "Suggest related documents", "A new document looks like documents you already have."),
    NOT_YET_TAGGED("not_yet_tagged", "Remind me to tag", "You tag most documents but this one has no tag."),
    COMPRESS_LARGE("compress_large", "Suggest compression for big files", "You compress large files regularly."),
    OCR_SCANNED("ocr_scanned", "Suggest OCR for scans", "The document has no text layer, so it is probably a scan.");

    companion object {
        fun fromKey(key: String?): SuggestionKind? = entries.firstOrNull { it.key == key }
    }
}

/** What the engine knows about the document in front of the user. */
data class SuggestionContext(
    val uri: String,
    val name: String,
    val tags: String = "",
    val pageCount: Int = 0,
    val sizeBytes: Long = 0L,
    val hasTextLayer: Boolean = true,
    val titleBlank: Boolean = false,
    val docType: String = ""
)

/** One suggestion ready to show. */
data class Suggestion(
    val kind: SuggestionKind,
    val text: String,
    val detail: String = ""
)

/**
 * The settings for suggestions: a master switch, one switch per type, and dismissal counts.
 * Three dismissals of the same type disable that type until the user turns it back on.
 */
class SuggestionSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("docforge_suggestions", Context.MODE_PRIVATE)

    var masterEnabled: Boolean
        get() = prefs.getBoolean("master", true)
        set(value) = prefs.edit().putBoolean("master", value).apply()

    fun enabled(kind: SuggestionKind): Boolean =
        prefs.getBoolean("on:" + kind.key, true) && !prefs.getBoolean("off:" + kind.key, false)

    fun setEnabled(kind: SuggestionKind, enabled: Boolean) {
        prefs.edit()
            .putBoolean("on:" + kind.key, enabled)
            .putBoolean("off:" + kind.key, !enabled)
            .apply()
        if (enabled) prefs.edit().putInt("dismiss:" + kind.key, 0).apply()
    }

    fun dismissCount(kind: SuggestionKind): Int = prefs.getInt("dismiss:" + kind.key, 0)

    /** Returns true when this dismissal disabled the type. */
    fun recordDismiss(kind: SuggestionKind): Boolean {
        val count = dismissCount(kind) + 1
        prefs.edit().putInt("dismiss:" + kind.key, count).apply()
        if (count >= MAX_DISMISSALS) {
            setEnabled(kind, false)
            return true
        }
        return false
    }

    fun isAutoDisabled(kind: SuggestionKind): Boolean =
        !enabled(kind) && dismissCount(kind) >= MAX_DISMISSALS

    fun reset() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val MAX_DISMISSALS = 3
    }
}

/**
 * Pattern-based suggestions. Nothing is uploaded and no model is involved: the engine counts
 * action kinds, tags and folders in local JSON and turns those counts into one quiet suggestion.
 */
class SuggestionEngine(context: Context) {

    private val appContext = context.applicationContext
    private val settings = SuggestionSettings(appContext)

    private val file: File
        get() = File(appContext.filesDir, "learned.json")

    /** learned data: tag pairs, folder habits, how often large files are compressed. */
    private fun read(): JSONObject =
        runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: JSONObject()

    private fun write(root: JSONObject) {
        runCatching { file.writeText(root.toString(2)) }
    }

    /** Updates the learned data after an action. */
    fun learn(entry: ActionEntry) {
        val root = read()
        when (entry.kind) {
            "tag" -> {
                val tags = entry.params["tags"].orEmpty().split(',').map { it.trim() }.filter { it.isNotBlank() }
                if (tags.isNotEmpty()) {
                    root.put("taggingHabit", root.optInt("taggingHabit") + 1)
                    val last = root.optJSONArray("recentTags") ?: org.json.JSONArray()
                    tags.take(3).forEach { last.put(it) }
                    val trimmed = (0 until last.length()).map { last.optString(it) }.takeLast(20)
                    val array = org.json.JSONArray()
                    trimmed.forEach { array.put(it) }
                    root.put("recentTags", array)
                }
            }
            "moveToFolder" -> {
                val folder = entry.params["folder"].orEmpty()
                if (folder.isNotBlank()) {
                    val folders = root.optJSONObject("folders") ?: JSONObject()
                    folders.put(folder, folders.optInt(folder) + 1)
                    root.put("folders", folders)
                }
            }
            "compress" -> root.put("compressions", root.optInt("compressions") + 1)
            "ocr" -> root.put("ocrRuns", root.optInt("ocrRuns") + 1)
            else -> Unit
        }
        root.put("actions", root.optInt("actions") + 1)
        write(root)
    }

    /** Remembers that a tag was accepted for a detected document type. */
    fun learnTagForType(type: String, tag: String) {
        if (type.isBlank() || tag.isBlank()) return
        val root = read()
        val pairs = root.optJSONObject("tagPairs") ?: JSONObject()
        val forType = pairs.optJSONObject(type) ?: JSONObject()
        forType.put(tag, forType.optInt(tag) + 1)
        pairs.put(type, forType)
        root.put("tagPairs", pairs)
        write(root)
    }

    /**
     * Returns at most one suggestion for the document. Suppressed types are skipped, so the app
     * never nags about the same thing again.
     */
    fun suggest(doc: SuggestionContext): Suggestion? {
        if (!settings.masterEnabled) return null
        val root = read()
        val candidates = ArrayList<Suggestion>()

        // 1. The user repeated the same three actions on many documents.
        val log = ActionLogStore(appContext).load()
        val recent = log.takeLast(12)
        if (recent.size >= 3) {
            val kinds = recent.takeLast(3).map { it.kind }
            val docs = recent.takeLast(6).map { it.documentUri }.filter { it.isNotBlank() }.distinct()
            if (kinds.distinct().size >= 2 && docs.size >= 3) {
                candidates += Suggestion(
                    SuggestionKind.REPEAT_RECIPE,
                    "Want to save these steps as a recipe?",
                    kinds.joinToString(" → ")
                )
            }
        }

        // 2. Documents of this type usually carry the same tag.
        if (doc.docType.isNotBlank()) {
            val forType = root.optJSONObject("tagPairs")?.optJSONObject(doc.docType)
            if (forType != null) {
                val best = forType.keys().asSequence()
                    .maxByOrNull { forType.optInt(it) }
                    ?.takeIf { forType.optInt(it) >= 2 }
                if (best != null && !doc.tags.split(',').map { it.trim() }.contains(best)) {
                    candidates += Suggestion(
                        SuggestionKind.TAG_INHERITANCE,
                        "Tag this as \"$best\"?",
                        "You tagged ${forType.optInt(best)} ${doc.docType} documents that way."
                    )
                }
            }
        }

        // 3. Folder habit.
        val folders = root.optJSONObject("folders")
        if (folders != null) {
            val best = folders.keys().asSequence()
                .maxByOrNull { folders.optInt(it) }
                ?.takeIf { folders.optInt(it) >= 3 }
            if (best != null) {
                candidates += Suggestion(
                    SuggestionKind.FOLDER_HABIT,
                    "Move this to \"$best\"?",
                    "You filed ${folders.optInt(best)} documents there."
                )
            }
        }

        // 4. Empty title with a text layer.
        if (doc.titleBlank && doc.hasTextLayer) {
            candidates += Suggestion(
                SuggestionKind.AUTO_TITLE,
                "Use the first line as the title?",
                "The document has no title yet."
            )
        }

        // 5. Large file plus a compression habit.
        if (doc.sizeBytes > LARGE_FILE_BYTES && root.optInt("compressions") >= 3) {
            candidates += Suggestion(
                SuggestionKind.COMPRESS_LARGE,
                "Compress this file?",
                "It is ${com.docforge.app.pdf.formatBytes(doc.sizeBytes)}."
            )
        }

        // 6. Scanned document.
        if (!doc.hasTextLayer && doc.pageCount > 0) {
            candidates += Suggestion(
                SuggestionKind.OCR_SCANNED,
                "Make this scan searchable?",
                "No text layer was found."
            )
        }

        // 7. Tagging habit, this document not tagged.
        if (root.optInt("taggingHabit") >= 5 && doc.tags.isBlank()) {
            val tags = root.optJSONArray("recentTags")
            val last = tags?.let { array -> (0 until array.length()).map { array.optString(it) } }?.lastOrNull()
            if (!last.isNullOrBlank()) {
                candidates += Suggestion(
                    SuggestionKind.NOT_YET_TAGGED,
                    "Add the tag \"$last\"?",
                    "You tag most documents."
                )
            }
        }

        return candidates.firstOrNull { settings.enabled(it.kind) }
    }

    /** What the app has learned, in plain sentences, for the transparency screen. */
    fun learnedSummary(): List<String> {
        val root = read()
        val out = ArrayList<String>()
        val actions = root.optInt("actions")
        if (actions > 0) out += "$actions actions were recorded on this device."
        root.optJSONObject("folders")?.let { folders ->
            folders.keys().asSequence().sortedByDescending { folders.optInt(it) }.take(3).forEach { folder ->
                out += "You moved ${folders.optInt(folder)} documents to $folder."
            }
        }
        root.optJSONObject("tagPairs")?.let { pairs ->
            pairs.keys().asSequence().forEach { type ->
                val forType = pairs.optJSONObject(type) ?: return@forEach
                val best = forType.keys().asSequence().maxByOrNull { forType.optInt(it) } ?: return@forEach
                out += "You tag $type documents as ${best} (${forType.optInt(best)} times)."
            }
        }
        if (root.optInt("compressions") > 0) out += "You compressed ${root.optInt("compressions")} documents."
        if (root.optInt("ocrRuns") > 0) out += "You ran OCR ${root.optInt("ocrRuns")} times."
        if (root.optInt("taggingHabit") > 0) out += "You tagged ${root.optInt("taggingHabit")} documents."
        return if (out.isEmpty()) listOf("Nothing learned yet.") else out
    }

    /** Clears the learned data and the action log. */
    fun resetLearned() {
        runCatching { file.delete() }
        ActionLogStore(appContext).clear()
    }

    /** First line of a document as a title proposal (empty when it cannot be read). */
    fun firstLine(uri: Uri): String = runCatching {
        com.docforge.app.pdf.ConversionTools.pdfToPlainText(appContext, uri)
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.length in 3..90 && it.any { ch -> ch.isLetter() } }
            .orEmpty()
    }.getOrDefault("")

    private companion object {
        const val LARGE_FILE_BYTES = 5L * 1024L * 1024L
    }
}
