package com.docforge.app.workflow

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One action the user performed, kept for suggestions and for the recent actions palette. */
data class ActionEntry(
    val kind: String,
    val label: String,
    val documentUri: String = "",
    val at: Long = System.currentTimeMillis(),
    val params: Map<String, String> = emptyMap()
) {
    fun toJson(): JSONObject {
        val p = JSONObject()
        params.forEach { (key, value) -> p.put(key, value) }
        return JSONObject()
            .put("kind", kind)
            .put("label", label)
            .put("documentUri", documentUri)
            .put("at", at)
            .put("params", p)
    }

    companion object {
        fun fromJson(o: JSONObject): ActionEntry {
            val params = HashMap<String, String>()
            o.optJSONObject("params")?.let { p ->
                for (key in p.keys()) params[key] = p.optString(key)
            }
            return ActionEntry(
                kind = o.optString("kind"),
                label = o.optString("label"),
                documentUri = o.optString("documentUri"),
                at = o.optLong("at"),
                params = params
            )
        }
    }
}

/**
 * Rolling window of the last actions, in app-private storage. Only the action type, a label and
 * the document URI are stored — never document content.
 */
class ActionLogStore(context: Context) {

    private val appContext = context.applicationContext

    private val file: File
        get() = File(appContext.filesDir, "action_log.json")

    fun load(): List<ActionEntry> {
        val raw = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { ActionEntry.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun append(entry: ActionEntry) {
        val list = (load() + entry).takeLast(MAX_ENTRIES)
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        runCatching { file.writeText(array.toString()) }
    }

    fun clear() {
        runCatching { file.delete() }
    }

    fun recent(count: Int): List<ActionEntry> = load().takeLast(count).reversed()

    companion object {
        private const val MAX_ENTRIES = 300
    }
}

/**
 * The central place every tool calls when the user does something.
 *
 * It always appends to the action log (for suggestions and the recent actions palette) and, when
 * recording is on, turns the same call into a recipe step. Tools call it with the step type they
 * map to; actions without a recipe step pass `null` and are only logged.
 */
object ActionRecorder {

    @Volatile
    private var recorded: MutableList<RecipeStep>? = null

    fun isRecording(): Boolean = recorded != null

    fun start() {
        recorded = mutableListOf()
    }

    fun cancel() {
        recorded = null
    }

    fun recordedSteps(): List<RecipeStep> = recorded?.toList().orEmpty()

    /** Stops recording and saves the steps as a named recipe. Null when nothing was recorded. */
    fun stopRecording(context: Context, name: String, description: String): Recipe? {
        val steps = recorded?.toList().orEmpty()
        recorded = null
        if (steps.isEmpty()) return null
        val recipe = Recipe(
            name = name.ifBlank { "Recorded recipe" },
            description = description,
            steps = steps
        )
        RecipeStore(context).save(recipe)
        return recipe
    }

    /** Logs an action, and records it as a step when recording is on. */
    fun record(
        context: Context,
        type: RecipeStepType?,
        label: String,
        documentUri: String,
        params: Map<String, String> = emptyMap()
    ) {
        val kind = type?.key ?: label.lowercase().replace(' ', '_')
        ActionLogStore(context).append(
            ActionEntry(kind = kind, label = label, documentUri = documentUri, params = params)
        )
        if (type != null) {
            recorded?.add(RecipeStep(type = type, params = params))
        }
        runCatching { SuggestionEngine(context).learn(ActionEntry(kind, label, documentUri, params = params)) }
    }

    /** Starts a document-scoped suggestion check after an action batch (called by the UI). */
    fun lastSequence(context: Context, length: Int = 3): List<ActionEntry> =
        ActionLogStore(context).recent(length).reversed()
}
