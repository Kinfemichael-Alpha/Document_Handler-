package com.docforge.app.workflow

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Recipes live in app-private storage, one JSON file per recipe: files/recipes/<uuid>.json.
 * One file per recipe means a broken file never hides the whole library.
 */
class RecipeStore(context: Context) {

    private val appContext = context.applicationContext

    private val dir: File
        get() = File(appContext.filesDir, "recipes").apply { if (!exists()) mkdirs() }

    fun load(): List<Recipe> = dir.listFiles()
        ?.filter { it.isFile && it.extension == "json" }
        ?.mapNotNull { file ->
            runCatching { Recipe.fromJsonText(file.readText()) }.getOrNull()
        }
        ?.sortedByDescending { it.lastRunAt.takeIf { run -> run > 0 } ?: it.createdAt }
        ?: emptyList()

    fun byId(id: String): Recipe? = load().firstOrNull { it.id == id }

    fun save(recipe: Recipe) {
        runCatching { File(dir, recipe.id + ".json").writeText(recipe.toJson().toString(2)) }
    }

    fun delete(id: String) {
        runCatching { File(dir, id + ".json").delete() }
    }

    fun duplicate(recipe: Recipe): Recipe {
        val copy = recipe.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = recipe.name + " copy",
            createdAt = System.currentTimeMillis(),
            lastRunAt = 0L,
            runCount = 0
        )
        save(copy)
        return copy
    }

    /** Marks a run: bumps the counter and the timestamp. */
    fun recordRun(recipe: Recipe) {
        save(recipe.copy(lastRunAt = System.currentTimeMillis(), runCount = recipe.runCount + 1))
    }

    /** JSON text for export or sharing. */
    fun exportText(recipe: Recipe): String = recipe.toJson().toString(2)

    /** Reads an imported file. A new id is given so it never overwrites a local recipe. */
    fun importText(raw: String): Recipe? {
        val parsed = Recipe.fromJsonText(raw) ?: return null
        val imported = parsed.copy(
            id = java.util.UUID.randomUUID().toString(),
            createdAt = System.currentTimeMillis(),
            lastRunAt = 0L,
            runCount = 0
        )
        save(imported)
        return imported
    }
}

// ---------------------------------------------------------------------------------------------
// Run history
// ---------------------------------------------------------------------------------------------

/** One line of the recipe run history. */
data class RecipeRunRecord(
    val recipeId: String,
    val recipeName: String,
    val documentName: String,
    val documentUri: String,
    val startedAt: Long,
    val durationMs: Long,
    val ok: Boolean,
    val message: String
)

/** Every recipe run is logged here: files/recipe_runs.json, newest first, capped. */
class RecipeHistoryStore(context: Context) {

    private val appContext = context.applicationContext

    private val file: File
        get() = File(appContext.filesDir, "recipe_runs.json")

    fun load(): List<RecipeRunRecord> {
        val raw = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val o = array.optJSONObject(index) ?: return@mapNotNull null
                RecipeRunRecord(
                    recipeId = o.optString("recipeId"),
                    recipeName = o.optString("recipeName"),
                    documentName = o.optString("documentName"),
                    documentUri = o.optString("documentUri"),
                    startedAt = o.optLong("startedAt"),
                    durationMs = o.optLong("durationMs"),
                    ok = o.optBoolean("ok"),
                    message = o.optString("message")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun add(record: RecipeRunRecord) {
        val list = (listOf(record) + load()).take(MAX_RECORDS)
        val array = JSONArray()
        list.forEach { item ->
            array.put(
                JSONObject()
                    .put("recipeId", item.recipeId)
                    .put("recipeName", item.recipeName)
                    .put("documentName", item.documentName)
                    .put("documentUri", item.documentUri)
                    .put("startedAt", item.startedAt)
                    .put("durationMs", item.durationMs)
                    .put("ok", item.ok)
                    .put("message", item.message)
            )
        }
        runCatching { file.writeText(array.toString()) }
    }

    fun clear() {
        runCatching { file.delete() }
    }

    companion object {
        private const val MAX_RECORDS = 200

        fun timeLabel(at: Long): String =
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(at))
    }
}
