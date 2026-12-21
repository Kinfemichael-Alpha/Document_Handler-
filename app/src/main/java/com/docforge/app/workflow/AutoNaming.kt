package com.docforge.app.workflow

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.docforge.app.data.IndexedDoc
import com.docforge.app.data.SearchIndex
import com.docforge.app.pdf.ConversionTools
import com.docforge.app.smart.AutoTagger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** Filename pattern placeholders used by auto-naming and batch rename. */
object NamePatterns {

    const val DEFAULT = "{type}_{date}_{entity}"

    val tokens: List<Pair<String, String>> = listOf(
        "{type}" to "Detected document type",
        "{date}" to "First date found, or today",
        "{entity}" to "Company or person from the top lines",
        "{title}" to "Document title or original name",
        "{pages}" to "Page count",
        "{counter}" to "Number in the batch (001, 002 …)",
        "{original}" to "Original file name"
    )

    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun expand(
        pattern: String,
        original: String,
        type: String,
        date: String,
        entity: String,
        pages: Int,
        counter: String
    ): String {
        var value = pattern.ifBlank { DEFAULT }
        value = value.replace("{type}", type.ifBlank { "Document" })
        value = value.replace("{date}", date.ifBlank { today() })
        value = value.replace("{entity}", entity.ifBlank { original })
        value = value.replace("{title}", original)
        value = value.replace("{pages}", pages.toString())
        value = value.replace("{counter}", counter)
        value = value.replace("{original}", original)
        // File names must be safe on every provider.
        val safe = value.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), " ").trim()
        return safe.replace(Regex("\\s+"), " ").take(120)
    }

    /** Null when the expanded name is empty. */
    fun validate(name: String): String? = name.trim().takeIf { it.isNotEmpty() }

    /** Adds _1, _2 … until the name is not used by [taken]. */
    fun resolveConflict(name: String, taken: Set<String>): String {
        if (name !in taken) return name
        val base = name.substringBeforeLast('.', name)
        val extension = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var index = 1
        while (true) {
            val candidate = "${base}_$index$extension"
            if (candidate !in taken) return candidate
            index++
        }
    }
}

/** A saved rename pattern. */
data class NamingTemplate(val id: String, val name: String, val pattern: String) {
    fun toJson() = JSONObject().put("id", id).put("name", name).put("pattern", pattern)

    companion object {
        fun fromJson(o: JSONObject) = NamingTemplate(
            o.optString("id").ifBlank { UUID.randomUUID().toString() },
            o.optString("name"),
            o.optString("pattern", NamePatterns.DEFAULT)
        )

        val builtIn: List<NamingTemplate> = listOf(
            NamingTemplate("builtin_date_type_entity", "Date + Type + Entity", "{date}_{type}_{entity}"),
            NamingTemplate("builtin_date_counter", "Date + Counter", "{date}_{counter}"),
            NamingTemplate("builtin_type_counter", "Type + Counter", "{type}_{counter}")
        )
    }
}

/** User naming templates, stored in preferences as JSON. */
class NamingTemplateStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("docforge_naming", Context.MODE_PRIVATE)

    fun saved(): List<NamingTemplate> {
        val raw = prefs.getString("templates", null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { NamingTemplate.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun all(): List<NamingTemplate> = NamingTemplate.builtIn + saved()

    fun add(template: NamingTemplate) {
        val list = saved() + template.copy(id = UUID.randomUUID().toString())
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        prefs.edit().putString("templates", array.toString()).apply()
    }

    fun delete(id: String) {
        val array = JSONArray()
        saved().filterNot { it.id == id }.forEach { array.put(it.toJson()) }
        prefs.edit().putString("templates", array.toString()).apply()
    }
}

/** A filename proposal plus the pieces that produced it. */
data class NameSuggestion(
    val name: String,
    val type: String,
    val date: String,
    val entity: String,
    val usedText: Boolean
)

/**
 * Reads the top of a document and proposes a file name: type, date and entity in the pattern
 * {type}_{date}_{entity}. Everything is local text matching; nothing is uploaded.
 */
object AutoNamer {

    fun suggest(context: Context, uri: Uri, originalName: String, pattern: String = NamePatterns.DEFAULT): NameSuggestion {
        val text = runCatching { ConversionTools.pdfToPlainText(context, uri).take(6000) }.getOrDefault("")
        val tags = if (text.isBlank()) emptyList() else AutoTagger.analyze(text).tags
        val type = tags.firstOrNull()?.replaceFirstChar { it.uppercase() } ?: "Document"
        val date = firstDate(text) ?: NamePatterns.today()
        val entity = firstEntity(text) ?: originalName.removeSuffix(".pdf").take(24)
        val name = NamePatterns.expand(
            pattern,
            original = originalName.removeSuffix(".pdf"),
            type = type,
            date = date,
            entity = entity,
            pages = 0,
            counter = ""
        )
        return NameSuggestion(
            name = if (name.endsWith(".pdf")) name else "$name.pdf",
            type = type,
            date = date,
            entity = entity,
            usedText = text.isNotBlank()
        )
    }

    /** First ISO or slash date in the text. */
    fun firstDate(text: String): String? {
        val iso = Regex("\\b(20\\d{2}|19\\d{2})-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])\\b").find(text)
        if (iso != null) return iso.value
        val slash = Regex("\\b(0?[1-9]|1[0-2])/(0?[1-9]|[12]\\d|3[01])/(20\\d{2}|\\d{2})\\b").find(text)
        if (slash != null) {
            val parts = slash.value.split('/')
            val month = parts[0].padStart(2, '0')
            val day = parts[1].padStart(2, '0')
            val year = if (parts[2].length == 2) "20" + parts[2] else parts[2]
            return "$year-$month-$day"
        }
        return null
    }

    /**
     * Best guess at a company or person name: the first short line with capitalised words and no
     * digits, skipping lines that look like labels ("Invoice", "Total", "Page").
     */
    fun firstEntity(text: String): String? {
        val skip = setOf("invoice", "receipt", "total", "page", "date", "contract", "agreement", "to", "from", "bill to")
        return text.lineSequence()
            .map { it.trim() }
            .filter { line ->
                line.length in 3..48 &&
                    line.split(' ').size in 1..5 &&
                    line.firstOrNull()?.isUpperCase() == true &&
                    line.none { it.isDigit() } &&
                    line.lowercase() !in skip &&
                    line.count { it.isLetter() } >= 3
            }
            .firstOrNull()
            ?.replace(Regex("\\s+"), " ")
    }
}

// ---------------------------------------------------------------------------------------------
// Auto-folder rules
// ---------------------------------------------------------------------------------------------

/** What a rule looks at. */
enum class RuleCondition(val key: String, val label: String) {
    TYPE_IS("type_is", "Detected type is"),
    TAG_INCLUDES("tag_includes", "Tag includes"),
    NAME_CONTAINS("name_contains", "File name contains"),
    SIZE_OVER_MB("size_over_mb", "Size is over (MB)"),
    PAGES_OVER("pages_over", "Page count is over");

    companion object {
        fun fromKey(key: String?): RuleCondition? = entries.firstOrNull { it.key == key }
    }
}

/** What a matching rule does. */
enum class RuleAction(val key: String, val label: String) {
    MOVE_TO_FOLDER("move_folder", "Move to folder"),
    ADD_TAG("add_tag", "Add tag"),
    ADD_TO_BUNDLE("add_bundle", "Add to bundle"),
    RUN_RECIPE("run_recipe", "Run recipe");

    companion object {
        fun fromKey(key: String?): RuleAction? = entries.firstOrNull { it.key == key }
    }
}

data class AutoFolderRule(
    val id: String = UUID.randomUUID().toString(),
    val condition: RuleCondition,
    val conditionValue: String,
    val action: RuleAction,
    val actionValue: String,
    val enabled: Boolean = true
) {
    fun summary(): String = "${condition.label} \"$conditionValue\" → ${action.label} \"$actionValue\""

    fun toJson() = JSONObject()
        .put("id", id)
        .put("condition", condition.key)
        .put("conditionValue", conditionValue)
        .put("action", action.key)
        .put("actionValue", actionValue)
        .put("enabled", enabled)

    companion object {
        fun fromJson(o: JSONObject): AutoFolderRule? {
            val condition = RuleCondition.fromKey(o.optString("condition")) ?: return null
            val action = RuleAction.fromKey(o.optString("action")) ?: return null
            return AutoFolderRule(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                condition = condition,
                conditionValue = o.optString("conditionValue"),
                action = action,
                actionValue = o.optString("actionValue"),
                enabled = o.optBoolean("enabled", true)
            )
        }
    }
}

/** Rules in list order; the first matching rule wins. */
class AutoFolderRuleStore(context: Context) {

    private val appContext = context.applicationContext

    private val file: File
        get() = File(appContext.filesDir, "folder_rules.json")

    fun load(): List<AutoFolderRule> {
        val raw = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { AutoFolderRule.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun save(rules: List<AutoFolderRule>) {
        val array = JSONArray()
        rules.forEach { array.put(it.toJson()) }
        runCatching { file.writeText(array.toString(2)) }
    }

    fun upsert(rule: AutoFolderRule) = save(load().filterNot { it.id == rule.id } + rule)

    fun delete(id: String) = save(load().filterNot { it.id == id })

    fun move(from: Int, to: Int) {
        val list = load().toMutableList()
        if (from !in list.indices || to !in list.indices) return
        val item = list.removeAt(from)
        list.add(to, item)
        save(list)
    }

    /** Returns the first enabled rule that matches, or null. */
    fun matching(
        rules: List<AutoFolderRule>,
        type: String,
        tags: String,
        name: String,
        sizeBytes: Long,
        pageCount: Int
    ): AutoFolderRule? = rules.firstOrNull { rule ->
        if (!rule.enabled) return@firstOrNull false
        when (rule.condition) {
            RuleCondition.TYPE_IS -> type.equals(rule.conditionValue.trim(), ignoreCase = true)
            RuleCondition.TAG_INCLUDES -> tags.split(',').any {
                it.trim().equals(rule.conditionValue.trim(), ignoreCase = true)
            }
            RuleCondition.NAME_CONTAINS -> name.contains(rule.conditionValue.trim(), ignoreCase = true)
            RuleCondition.SIZE_OVER_MB -> sizeBytes > (rule.conditionValue.toDoubleOrNull() ?: 5.0) * 1024 * 1024
            RuleCondition.PAGES_OVER -> pageCount > (rule.conditionValue.toIntOrNull() ?: 5)
        }
    }
}

/**
 * Applies rules when a document enters the Inbox or is edited. Only the actions that make sense
 * without opening a document run here: folder, tag and bundle. A recipe action is reported back
 * to the UI, which runs the recipe with a visible progress dialog.
 */
class AutoFolderRules(context: Context) {

    private val appContext = context.applicationContext
    private val store = AutoFolderRuleStore(appContext)

    data class Outcome(val rule: AutoFolderRule, val message: String, val recipeId: String = "")

    /** Runs the matching rule for a document. [recipeId] is returned for the UI to start. */
    suspend fun apply(uri: Uri, name: String): Outcome? {
        val dao = SearchIndex.get(appContext).dao()
        val doc = dao.get(uri.toString())
        val type = doc?.let { AutoTagger.analyze(it.text).tags.firstOrNull().orEmpty() }.orEmpty()
        val size = com.docforge.app.pdf.PdfIo.sizeOf(appContext, uri)
        val pages = doc?.pageCount ?: 0
        val rule = store.matching(store.load(), type, doc?.tags.orEmpty(), name, size, pages) ?: return null
        return when (rule.action) {
            RuleAction.MOVE_TO_FOLDER -> {
                val updated = (doc ?: IndexedDoc(uri = uri.toString(), name = name, indexedAt = System.currentTimeMillis()))
                    .copy(folder = rule.actionValue)
                dao.upsert(updated)
                Outcome(rule, "Moved to ${rule.actionValue}")
            }
            RuleAction.ADD_TAG -> {
                val tags = (doc?.tags.orEmpty().split(',') + rule.actionValue.split(','))
                    .map { it.trim() }.filter { it.isNotBlank() }.distinct().joinToString(",")
                dao.upsert(
                    (doc ?: IndexedDoc(uri = uri.toString(), name = name, indexedAt = System.currentTimeMillis()))
                        .copy(tags = tags)
                )
                Outcome(rule, "Tagged ${rule.actionValue}")
            }
            RuleAction.ADD_TO_BUNDLE -> {
                val bundles = BundleStore(appContext)
                val bundle = bundles.byId(rule.actionValue)
                    ?: bundles.load().firstOrNull { it.name.equals(rule.actionValue, ignoreCase = true) }
                if (bundle == null) {
                    Outcome(rule, "Bundle \"${rule.actionValue}\" was not found")
                } else {
                    bundles.upsert(
                        bundle.copy(
                            docs = bundle.docs.filterNot { it.uri == uri.toString() } + BundleDoc(uri.toString(), name)
                        )
                    )
                    Outcome(rule, "Added to ${bundle.name}")
                }
            }
            RuleAction.RUN_RECIPE -> Outcome(rule, "Recipe ready to run", recipeId = rule.actionValue)
        }
    }
}

/** Batch rename with a live preview. */
object BatchRenamer {

    data class Preview(val uri: String, val oldName: String, val newName: String)

    /** Builds the new names for [documents] with conflict handling inside this batch. */
    fun preview(
        documents: List<Pair<String, String>>,
        pattern: String,
        typeResolver: (String) -> String = { "" }
    ): List<Preview> {
        val taken = documents.map { it.second }.toMutableSet()
        return documents.mapIndexed { index, (uri, name) ->
            val base = name.removeSuffix(".pdf")
            val expanded = NamePatterns.expand(
                pattern,
                original = base,
                type = typeResolver(uri).ifBlank { "Document" },
                date = NamePatterns.today(),
                entity = base.take(24),
                pages = 0,
                counter = (index + 1).toString().padStart(3, '0')
            )
            val withExtension = if (expanded.endsWith(".pdf")) expanded else "$expanded.pdf"
            val resolved = NamePatterns.resolveConflict(withExtension, taken)
            taken += resolved
            Preview(uri = uri, oldName = name, newName = resolved)
        }
    }

    /** Renames one document through its provider. Returns true on success. */
    fun rename(context: Context, uri: Uri, newName: String): Boolean = runCatching {
        DocumentsContract.renameDocument(context.contentResolver, uri, newName) != null
    }.getOrDefault(false)
}
