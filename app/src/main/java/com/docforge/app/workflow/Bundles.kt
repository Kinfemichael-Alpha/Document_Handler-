package com.docforge.app.workflow

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.docforge.app.pdf.PdfIo
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** One document inside a bundle. */
data class BundleDoc(val uri: String, val name: String)

/** Bundle templates pre-fill the name and description. */
enum class BundleTemplate(val label: String, val defaultName: String, val description: String) {
    CASE_FILE("Case File", "Case file — ", "All documents for one case, in reading order."),
    INVOICE_SET("Invoice Set", "Invoices — ", "Invoices for one period or client."),
    PROJECT_FOLDER("Project Folder", "Project — ", "Plans, notes and reports for one project."),
    RECEIPT_BATCH("Receipt Batch", "Receipts — ", "Receipts kept together for expenses."),
    CONTRACT_PACKAGE("Contract Package", "Contract — ", "Contract, annexes and signed copies.");

    companion object {
        fun fromLabel(label: String?): BundleTemplate? = entries.firstOrNull { it.label == label }
    }
}

/**
 * A bundle: a named collection with a purpose, a cover and actions. Definitions only; the PDF is
 * built on demand, so the library stays small.
 */
data class Bundle(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val templateLabel: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val docs: List<BundleDoc> = emptyList(),
    val coverTitle: String = "",
    val coverSubtitle: String = "",
    val coverColor: String = "#15213A",
    val coverImageUri: String = ""
) {
    fun toJson(): JSONObject {
        val docsArray = JSONArray()
        docs.forEach { docsArray.put(JSONObject().put("uri", it.uri).put("name", it.name)) }
        return JSONObject()
            .put("schemaVersion", 1)
            .put("id", id)
            .put("name", name)
            .put("description", description)
            .put("template", templateLabel)
            .put("createdAt", createdAt)
            .put("docs", docsArray)
            .put("coverTitle", coverTitle)
            .put("coverSubtitle", coverSubtitle)
            .put("coverColor", coverColor)
            .put("coverImageUri", coverImageUri)
    }

    companion object {
        const val SCHEMA_VERSION = 1

        fun fromJson(o: JSONObject): Bundle? {
            if (o.optInt("schemaVersion", 1) > SCHEMA_VERSION) return null
            val docsArray = o.optJSONArray("docs") ?: JSONArray()
            return Bundle(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.optString("name").ifBlank { "Bundle" },
                description = o.optString("description"),
                templateLabel = o.optString("template"),
                createdAt = o.optLong("createdAt"),
                docs = (0 until docsArray.length()).mapNotNull { index ->
                    docsArray.optJSONObject(index)?.let {
                        BundleDoc(it.optString("uri"), it.optString("name"))
                    }
                },
                coverTitle = o.optString("coverTitle"),
                coverSubtitle = o.optString("coverSubtitle"),
                coverColor = o.optString("coverColor", "#15213A"),
                coverImageUri = o.optString("coverImageUri")
            )
        }
    }
}

/** Bundle storage: files/bundles.json plus manifest import and export. */
class BundleStore(context: Context) {

    private val appContext = context.applicationContext

    private val file: File
        get() = File(appContext.filesDir, "bundles.json")

    fun load(): List<Bundle> {
        val raw = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { Bundle.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<Bundle>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        runCatching { file.writeText(array.toString()) }
    }

    fun upsert(bundle: Bundle) {
        save(load().filterNot { it.id == bundle.id } + bundle)
    }

    fun delete(id: String) = save(load().filterNot { it.id == id })

    fun byId(id: String): Bundle? = load().firstOrNull { it.id == id }

    /** The bundle manifest as JSON text (share this file to move a bundle). */
    fun manifest(bundle: Bundle): String = bundle.toJson().toString(2)

    /** Reads a manifest. A new id is given so it never replaces a local bundle. */
    fun importManifest(raw: String): Bundle? {
        val parsed = runCatching { JSONObject(raw) }.getOrNull()?.let { Bundle.fromJson(it) } ?: return null
        val imported = parsed.copy(id = UUID.randomUUID().toString(), createdAt = System.currentTimeMillis())
        upsert(imported)
        return imported
    }
}

/**
 * Builds one PDF from a bundle: cover page (title, subtitle, description, optional logo),
 * table of contents with real page numbers, then a divider page before each document.
 */
object BundleBuilder {

    fun build(context: Context, bundle: Bundle, output: Uri) {
        if (bundle.docs.isEmpty()) error("Add at least one document to the bundle.")
        val sources = bundle.docs.map { doc -> runCatching { PdfIo.open(context, Uri.parse(doc.uri)) }.getOrNull() }
        try {
            val counts = sources.map { it?.numberOfPages ?: 0 }
            val starts = ArrayList<Int>()
            var running = 2 // cover + contents
            counts.forEach { count ->
                starts += running + 1
                running += 1 + count
            }
            val temp = File(context.cacheDir, "bundle_${System.nanoTime()}.pdf")
            try {
                PDDocument().use { doc ->
                    addCover(context, doc, bundle)
                    addContents(doc, bundle, starts)
                    bundle.docs.forEachIndexed { index, entry ->
                        addDivider(doc, entry.name, index + 1)
                        sources.getOrNull(index)?.let { source ->
                            for (page in 0 until source.numberOfPages) doc.importPage(source.getPage(page))
                        }
                    }
                    doc.save(temp)
                }
                PdfIo.saveTempToUri(context, temp, output)
            } finally {
                temp.delete()
            }
        } finally {
            sources.forEach { runCatching { it?.close() } }
        }
    }

    private fun addCover(context: Context, doc: PDDocument, bundle: Bundle) {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val width = page.mediaBox.width
        val height = page.mediaBox.height
        val color = runCatching { Color.parseColor(bundle.coverColor) }.getOrDefault(Color.rgb(21, 33, 58))
        PDPageContentStream(doc, page).use { cs ->
            cs.setNonStrokingColor(Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
            cs.addRect(0f, height - 210f, width, 210f)
            cs.fill()
            val logo = bundle.coverImageUri.takeIf { it.isNotBlank() }?.let { uri ->
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
            }
            var textTop = height - 100f
            if (logo != null) {
                val image = LosslessFactory.createFromImage(doc, logo)
                cs.drawImage(image, 56f, height - 120f, 80f, 80f)
                textTop = height - 70f
            }
            val title = bundle.coverTitle.ifBlank { bundle.name }
            cs.beginText()
            cs.setNonStrokingColor(1f, 1f, 1f)
            cs.setFont(PDType1Font.HELVETICA_BOLD, 24f)
            cs.newLineAtOffset(56f, textTop - 40f)
            cs.showText(title.take(56))
            cs.endText()
            val subtitle = bundle.coverSubtitle.ifBlank { bundle.description }
            if (subtitle.isNotBlank()) {
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(56f, height - 165f)
                wrap(subtitle, 84).take(3).forEachIndexed { index, line ->
                    if (index > 0) cs.newLineAtOffset(0f, -15f)
                    cs.showText(line)
                }
                cs.endText()
            }
            cs.beginText()
            cs.setNonStrokingColor(0.2f, 0.2f, 0.2f)
            cs.setFont(PDType1Font.HELVETICA, 11f)
            cs.newLineAtOffset(56f, height - 250f)
            wrap(bundle.description.takeIf { it != subtitle }.orEmpty(), 84).forEach { line ->
                cs.showText(line)
                cs.newLineAtOffset(0f, -16f)
            }
            cs.endText()
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA, 10f)
            cs.newLineAtOffset(56f, 56f)
            cs.showText(
                "${bundle.docs.size} document(s) · " +
                    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            )
            cs.endText()
        }
    }

    private fun addContents(doc: PDDocument, bundle: Bundle, starts: List<Int>) {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            var y = page.mediaBox.height - 90f
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
            cs.newLineAtOffset(56f, y)
            cs.showText("Contents")
            cs.endText()
            y -= 32f
            bundle.docs.forEachIndexed { index, entry ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(56f, y)
                cs.showText("${index + 1}. ${entry.name.take(70)}")
                cs.endText()
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 10f)
                cs.newLineAtOffset(page.mediaBox.width - 70f, y)
                cs.showText((starts.getOrNull(index) ?: 0).toString())
                cs.endText()
                y -= 18f
            }
        }
    }

    private fun addDivider(doc: PDDocument, name: String, number: Int) {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA_BOLD, 12f)
            cs.newLineAtOffset(56f, page.mediaBox.height - 100f)
            cs.showText("Part $number")
            cs.endText()
            cs.beginText()
            cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
            cs.newLineAtOffset(56f, page.mediaBox.height - 130f)
            cs.showText(name.take(60))
            cs.endText()
        }
    }

    private fun wrap(text: String, width: Int): List<String> {
        if (text.isBlank()) return emptyList()
        val out = ArrayList<String>()
        text.split('\n').forEach { paragraph ->
            var line = StringBuilder()
            paragraph.split(' ').forEach { word ->
                if (line.isNotEmpty() && line.length + word.length + 1 > width) {
                    out += line.toString()
                    line = StringBuilder()
                }
                if (line.isNotEmpty()) line.append(' ')
                line.append(word)
            }
            if (line.isNotEmpty()) out += line.toString()
        }
        return out
    }
}
