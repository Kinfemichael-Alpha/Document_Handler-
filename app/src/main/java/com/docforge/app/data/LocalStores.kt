package com.docforge.app.data

import android.content.Context
import android.net.Uri
import com.docforge.app.pdf.WatermarkPosition
import com.docforge.app.pdf.WatermarkSpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

// ---------------------------------------------------------------------------------------------
// Reading list
// ---------------------------------------------------------------------------------------------

data class ReadingItem(
    val uri: String,
    val name: String,
    val page: Int = 0,
    val total: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val done: Boolean = false
)

/** Queue of documents to read, kept in app-private preferences. */
class ReadingListStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("docforge_reading", Context.MODE_PRIVATE)

    fun load(): List<ReadingItem> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                ReadingItem(
                    uri = o.optString("uri"),
                    name = o.optString("name"),
                    page = o.optInt("page"),
                    total = o.optInt("total"),
                    addedAt = o.optLong("addedAt"),
                    done = o.optBoolean("done")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(items: List<ReadingItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("uri", item.uri)
                    .put("name", item.name)
                    .put("page", item.page)
                    .put("total", item.total)
                    .put("addedAt", item.addedAt)
                    .put("done", item.done)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun add(uri: Uri, name: String, total: Int): List<ReadingItem> {
        val existing = load().filterNot { it.uri == uri.toString() }
        val updated = existing + ReadingItem(uri = uri.toString(), name = name, total = total)
        save(updated)
        return updated
    }

    fun remove(uri: String): List<ReadingItem> = load().filterNot { it.uri == uri }.also { save(it) }

    fun progress(uri: String, page: Int): List<ReadingItem> =
        load().map { if (it.uri == uri) it.copy(page = page) else it }.also { save(it) }

    fun markRead(uri: String, done: Boolean): List<ReadingItem> =
        load().map { if (it.uri == uri) it.copy(done = done) else it }.also { save(it) }

    private companion object {
        const val KEY = "reading_list"
    }
}

// ---------------------------------------------------------------------------------------------
// Per-document notes
// ---------------------------------------------------------------------------------------------

/** Free-form notes about a document (not annotations). One text file per document. */
class DocumentNotesStore(context: Context) {

    private val appContext = context.applicationContext

    private fun fileFor(documentUri: String): File {
        val dir = File(appContext.filesDir, "notes").apply { if (!exists()) mkdirs() }
        return File(dir, sha256(documentUri) + ".txt")
    }

    fun load(documentUri: String): String =
        runCatching { fileFor(documentUri).takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()

    fun save(documentUri: String, text: String) {
        runCatching {
            if (text.isBlank()) fileFor(documentUri).delete() else fileFor(documentUri).writeText(text)
        }
    }

    fun preview(documentUri: String, length: Int = 80): String =
        load(documentUri).replace('\n', ' ').take(length)

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}

// ---------------------------------------------------------------------------------------------
// Portfolio
// ---------------------------------------------------------------------------------------------

data class PortfolioDoc(val uri: String, val name: String, val caption: String = "")

data class Portfolio(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String = "",
    val documents: List<PortfolioDoc> = emptyList()
)

/** Portfolios are definitions only; the PDF is built on demand. */
class PortfolioStore(context: Context) {

    private val appContext = context.applicationContext

    private val file: File
        get() = File(appContext.filesDir, "portfolios.json")

    fun load(): List<Portfolio> {
        val raw = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val docs = o.optJSONArray("documents") ?: JSONArray()
                Portfolio(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    title = o.optString("title"),
                    description = o.optString("description"),
                    documents = (0 until docs.length()).mapNotNull { index ->
                        val d = docs.optJSONObject(index) ?: return@mapNotNull null
                        PortfolioDoc(d.optString("uri"), d.optString("name"), d.optString("caption"))
                    }
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<Portfolio>) {
        val array = JSONArray()
        list.forEach { portfolio ->
            val docs = JSONArray()
            portfolio.documents.forEach { doc ->
                docs.put(JSONObject().put("uri", doc.uri).put("name", doc.name).put("caption", doc.caption))
            }
            array.put(
                JSONObject()
                    .put("id", portfolio.id)
                    .put("title", portfolio.title)
                    .put("description", portfolio.description)
                    .put("documents", docs)
            )
        }
        runCatching { file.writeText(array.toString()) }
    }

    fun upsert(portfolio: Portfolio) {
        val list = load().filterNot { it.id == portfolio.id } + portfolio
        save(list)
    }

    fun delete(id: String) = save(load().filterNot { it.id == id })
}

// ---------------------------------------------------------------------------------------------
// Watermark templates
// ---------------------------------------------------------------------------------------------

data class WatermarkTemplate(val id: String, val name: String, val spec: WatermarkSpec)

/** Named watermark presets saved from the Watermark screen. */
class WatermarkTemplateStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("docforge_watermarks", Context.MODE_PRIVATE)

    fun load(): List<WatermarkTemplate> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                WatermarkTemplate(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name"),
                    spec = WatermarkSpec(
                        text = o.optString("text"),
                        fontFamily = o.optString("font", "Inter"),
                        fontSize = o.optDouble("size", 48.0).toFloat(),
                        color = o.optString("color", "#808080"),
                        opacity = o.optDouble("opacity", 0.3).toFloat(),
                        rotation = o.optDouble("rotation", 45.0).toFloat(),
                        position = runCatching {
                            WatermarkPosition.valueOf(o.optString("position", WatermarkPosition.CENTER.name))
                        }.getOrDefault(WatermarkPosition.CENTER),
                        pageRange = o.optString("range", "")
                    )
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<WatermarkTemplate>) {
        val array = JSONArray()
        list.forEach { template ->
            array.put(
                JSONObject()
                    .put("id", template.id)
                    .put("name", template.name)
                    .put("text", template.spec.text)
                    .put("font", template.spec.fontFamily)
                    .put("size", template.spec.fontSize.toDouble())
                    .put("color", template.spec.color)
                    .put("opacity", template.spec.opacity.toDouble())
                    .put("rotation", template.spec.rotation.toDouble())
                    .put("position", template.spec.position.name)
                    .put("range", template.spec.pageRange)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun add(name: String, spec: WatermarkSpec) {
        save(load() + WatermarkTemplate(UUID.randomUUID().toString(), name, spec))
    }

    fun delete(id: String) = save(load().filterNot { it.id == id })

    private companion object {
        const val KEY = "templates"
    }
}

// ---------------------------------------------------------------------------------------------
// Imported fonts
// ---------------------------------------------------------------------------------------------

/**
 * Fonts the user imported, stored as files in filesDir/fonts. The name is the family name used
 * by annotation styles, so a style that names an imported font keeps working after a restart.
 */
class UserFontStore(context: Context) {

    private val appContext = context.applicationContext

    private val dir: File
        get() = File(appContext.filesDir, "fonts").apply { if (!exists()) mkdirs() }

    fun families(): List<String> = dir.listFiles()
        ?.filter { it.isFile && (it.extension == "ttf" || it.extension == "otf") }
        ?.map { it.nameWithoutExtension }
        ?.sorted()
        ?: emptyList()

    fun fileFor(family: String): File? =
        dir.listFiles()?.firstOrNull {
            it.nameWithoutExtension.equals(family, ignoreCase = true) &&
                (it.extension == "ttf" || it.extension == "otf")
        }

    /**
     * Copies a picked font into app storage. The caller validates it with PdfBox first.
     * Returns the stored family name, or null on failure.
     */
    fun import(family: String, extension: String, bytes: ByteArray): String? = runCatching {
        val safe = family.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "Custom font" }
        val target = File(dir, "$safe.${if (extension == "otf") "otf" else "ttf"}")
        target.writeBytes(bytes)
        safe
    }.getOrNull()

    fun delete(family: String) {
        fileFor(family)?.delete()
    }
}

// ---------------------------------------------------------------------------------------------
// Reading stats
// ---------------------------------------------------------------------------------------------

/** Local, offline reading statistics: pages, minutes and documents per day. */
class ReadingStatsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("docforge_stats", Context.MODE_PRIVATE)

    fun recordPage(count: Int = 1) {
        val key = today()
        prefs.edit().putInt("pages:$key", prefs.getInt("pages:$key", 0) + count).apply()
    }

    fun recordOpen() {
        val key = today()
        prefs.edit().putInt("opens:$key", prefs.getInt("opens:$key", 0) + 1).apply()
    }

    fun recordSeconds(seconds: Int) {
        if (seconds <= 0) return
        val key = today()
        prefs.edit().putInt("seconds:$key", prefs.getInt("seconds:$key", 0) + seconds).apply()
    }

    data class Day(val label: String, val pages: Int, val seconds: Int, val opens: Int)

    /** Last [days] days, oldest first. Days without activity are included as zero rows. */
    fun series(days: Int = 30): List<Day> {
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_YEAR, -(days - 1))
        val out = ArrayList<Day>(days)
        repeat(days) {
            val key = format.format(calendar.time)
            out += Day(
                label = key.substring(5),
                pages = prefs.getInt("pages:$key", 0),
                seconds = prefs.getInt("seconds:$key", 0),
                opens = prefs.getInt("opens:$key", 0)
            )
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        return out
    }

    fun totals(): Triple<Int, Int, Int> {
        val all = prefs.all
        var pages = 0
        var seconds = 0
        var opens = 0
        all.forEach { (key, value) ->
            val amount = (value as? Int) ?: return@forEach
            when {
                key.startsWith("pages:") -> pages += amount
                key.startsWith("seconds:") -> seconds += amount
                key.startsWith("opens:") -> opens += amount
            }
        }
        return Triple(pages, seconds, opens)
    }

    fun reset() = prefs.edit().clear().apply()

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}

// ---------------------------------------------------------------------------------------------
// Text-to-speech voice profiles
// ---------------------------------------------------------------------------------------------

data class VoiceProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val voice: String = "",
    val pitch: Float = 1f,
    val rate: Float = 1f
)

/** Named speech profiles, so the same voice settings come back per document. */
class VoiceProfileStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("docforge_voices", Context.MODE_PRIVATE)

    fun profiles(): List<VoiceProfile> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                VoiceProfile(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    name = o.optString("name"),
                    voice = o.optString("voice"),
                    pitch = o.optDouble("pitch", 1.0).toFloat(),
                    rate = o.optDouble("rate", 1.0).toFloat()
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(profiles: List<VoiceProfile>) {
        val array = JSONArray()
        profiles.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("voice", it.voice)
                    .put("pitch", it.pitch.toDouble())
                    .put("rate", it.rate.toDouble())
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun upsert(profile: VoiceProfile) {
        save(profiles().filterNot { it.id == profile.id } + profile)
    }

    fun delete(id: String) = save(profiles().filterNot { it.id == id })

    /** Last profile id used, so a document reopens with the same voice. */
    var activeId: String
        get() = prefs.getString(KEY_ACTIVE, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_ACTIVE, value).apply()
        }

    fun active(): VoiceProfile? = profiles().firstOrNull { it.id == activeId }

    private companion object {
        const val KEY = "profiles"
        const val KEY_ACTIVE = "active"
    }
}
