package com.docforge.app.workflow

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * One kind of thing a recipe can do.
 *
 * [needsParam] names the parameter that must be filled before the step can run, so the UI can
 * ask for it when the recipe starts. An empty name means the step runs with defaults.
 */
enum class RecipeStepType(
    val key: String,
    val label: String,
    val help: String,
    val needsParam: String = ""
) {
    COMPRESS("compress", "Compress", "Shrink images with a preset (high, balanced, small)", "preset"),
    WATERMARK("watermark", "Watermark", "Text watermark; a saved template id can be used", ""),
    OCR("ocr", "Make searchable", "Offline OCR text layer", ""),
    CONVERT("convert", "Convert to file", "Text, Markdown or HTML output (ends the PDF chain)", "format"),
    ENCRYPT("encrypt", "Encrypt", "Password protect the result", "password"),
    DECRYPT("decrypt", "Remove password", "Open the source with a password", "password"),
    REDACT("redact", "Smart redaction", "Find and remove sensitive data with the pattern library", ""),
    ROTATE("rotate", "Rotate", "Rotate every page by 90, 180 or 270 degrees", "degrees"),
    REORDER("reorder", "Reorder pages", "New page order such as 3,1,2 or reverse", "order"),
    INSERT_BLANK("insertBlank", "Insert blank page", "Add a blank page after a page number", "after"),
    DELETE_PAGES("deletePages", "Delete pages", "Remove a page range such as 2-4", "range"),
    HEADER_FOOTER("headerFooter", "Header and footer", "Running header and footer with variables", ""),
    PAGE_NUMBER("pageNumber", "Page numbers", "Arabic, Roman or letters", "style"),
    TAG("tag", "Add tags", "Comma separated tags in the library", "tags"),
    MOVE_TO_FOLDER("moveToFolder", "Move to folder", "Set the library folder of the document", "folder"),
    RENAME("rename", "Rename", "Rename with a pattern; variables available", "pattern"),
    SHARE("share", "Share", "Offer the result to another app when the run ends", ""),
    SAVE_COPY("saveCopy", "Save a copy", "Ask for a save location at the end (default)", "");

    val isPdfStep: Boolean
        get() = this !in setOf(CONVERT, TAG, MOVE_TO_FOLDER, RENAME, SHARE, SAVE_COPY)

    companion object {
        fun fromKey(key: String?): RecipeStepType? = entries.firstOrNull { it.key == key }
    }
}

/** One recorded action inside a recipe. */
data class RecipeStep(
    val type: RecipeStepType,
    val params: Map<String, String> = emptyMap(),
    val id: String = UUID.randomUUID().toString()
) {
    fun param(key: String, fallback: String = ""): String =
        params[key]?.takeIf { it.isNotBlank() } ?: fallback

    /** Human readable one-liner shown in the library and the editor. */
    fun summary(): String {
        val detail = when (type) {
            RecipeStepType.COMPRESS -> param("preset", "balanced")
            RecipeStepType.WATERMARK -> param("templateId").ifBlank { param("text", "CONFIDENTIAL") }
            RecipeStepType.CONVERT -> param("format", "text")
            RecipeStepType.ROTATE -> param("degrees", "90") + " degrees"
            RecipeStepType.REORDER -> param("order", "reverse")
            RecipeStepType.INSERT_BLANK -> "after page " + param("after", "1")
            RecipeStepType.DELETE_PAGES -> param("range", "1")
            RecipeStepType.PAGE_NUMBER -> param("style", "arabic")
            RecipeStepType.TAG -> param("tags")
            RecipeStepType.MOVE_TO_FOLDER -> param("folder")
            RecipeStepType.RENAME -> param("pattern")
            RecipeStepType.ENCRYPT, RecipeStepType.DECRYPT -> "with a password"
            else -> ""
        }
        return if (detail.isBlank()) type.label else "${type.label} — $detail"
    }

    fun toJson(): JSONObject {
        val p = JSONObject()
        params.forEach { (key, value) -> p.put(key, value) }
        return JSONObject().put("id", id).put("type", type.key).put("params", p)
    }

    companion object {
        fun fromJson(o: JSONObject): RecipeStep? {
            val type = RecipeStepType.fromKey(o.optString("type")) ?: return null
            val params = HashMap<String, String>()
            val p = o.optJSONObject("params")
            if (p != null) {
                for (key in p.keys()) params[key] = p.optString(key)
            }
            return RecipeStep(
                type = type,
                params = params,
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
            )
        }
    }
}

/** A recorded, named, replayable sequence of actions. */
data class Recipe(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val steps: List<RecipeStep> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val lastRunAt: Long = 0L,
    val runCount: Int = 0,
    /** Optional SAF folder this recipe is bound to. Empty means no folder trigger. */
    val folderUri: String = ""
) {
    fun toJson(): JSONObject {
        val stepsArray = JSONArray()
        steps.forEach { stepsArray.put(it.toJson()) }
        return JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("id", id)
            .put("name", name)
            .put("description", description)
            .put("steps", stepsArray)
            .put("createdAt", createdAt)
            .put("lastRunAt", lastRunAt)
            .put("runCount", runCount)
            .put("folderUri", folderUri)
    }

    companion object {
        const val SCHEMA_VERSION = 1

        fun fromJson(o: JSONObject): Recipe? {
            if (o.optInt("schemaVersion", 1) > SCHEMA_VERSION) return null
            val name = o.optString("name").ifBlank { "Untitled recipe" }
            val stepsArray = o.optJSONArray("steps") ?: JSONArray()
            val steps = (0 until stepsArray.length()).mapNotNull { index ->
                stepsArray.optJSONObject(index)?.let { RecipeStep.fromJson(it) }
            }
            return Recipe(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = name,
                description = o.optString("description"),
                steps = steps,
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                lastRunAt = o.optLong("lastRunAt"),
                runCount = o.optInt("runCount"),
                folderUri = o.optString("folderUri")
            )
        }

        fun fromJsonText(raw: String): Recipe? = runCatching { JSONObject(raw) }.getOrNull()?.let { fromJson(it) }
    }
}
