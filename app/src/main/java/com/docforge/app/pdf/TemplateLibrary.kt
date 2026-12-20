package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File

/** One template the user can open. [builtIn] templates are generated on first use. */
data class TemplateInfo(
    val id: String,
    val name: String,
    val file: File,
    val builtIn: Boolean
) {
    /** Content Uri the viewer can open (the file lives in app-private storage). */
    fun uri(context: Context): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

/**
 * The built-in templates plus the pages the user saved as templates.
 *
 * All files are real PDFs in `files/templates/`, so a template opens in the normal viewer and can
 * be annotated, filled and exported with every tool. The built-in set is generated once with
 * PdfBox standard fonts (no assets, no fonts to embed) and regenerated when [VERSION] changes.
 */
object TemplateLibrary {

    private const val VERSION = 1
    private const val USER_PREFIX = "user_"
    private const val EXTRA_PREFIX = "extra_"

    fun templates(context: Context): List<TemplateInfo> {
        ensureBuiltIns(context)
        ExtraTemplates.ensure(context)
        val dir = directory(context)
        val built = builtIns.map { spec ->
            TemplateInfo(spec.id, spec.name, File(dir, "${spec.id}.pdf"), builtIn = true)
        }
        val extraNames = ExtraTemplates.names(context)
        val extra = dir.listFiles { file ->
            file.isFile && file.name.startsWith(EXTRA_PREFIX) && file.name.endsWith(".pdf")
        }?.sortedBy { it.name }?.map { file ->
            val id = file.nameWithoutExtension
            TemplateInfo(
                id = id,
                name = extraNames[id] ?: id.removePrefix(EXTRA_PREFIX).replace('_', ' '),
                file = file,
                builtIn = true
            )
        } ?: emptyList()
        val user = dir.listFiles { file ->
            file.isFile && file.name.startsWith(USER_PREFIX) && file.name.endsWith(".pdf")
        }?.sortedByDescending { it.lastModified() }?.map { file ->
            TemplateInfo(
                id = file.nameWithoutExtension,
                name = file.nameWithoutExtension.removePrefix(USER_PREFIX).replace('_', ' '),
                file = file,
                builtIn = false
            )
        } ?: emptyList()
        return built + extra + user
    }

    fun ensureBuiltIns(context: Context) {
        val dir = directory(context)
        val marker = File(dir, "builtin_version.txt")
        val current = marker.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
        if (current == VERSION && builtIns.all { File(dir, "${it.id}.pdf").exists() }) return
        builtIns.forEach { spec ->
            val target = File(dir, "${spec.id}.pdf")
            writeTemplate(target) { doc -> spec.build(doc) }
        }
        runCatching { marker.writeText(VERSION.toString()) }
    }

    /** Saves one page of [source] as a reusable template. */
    fun savePageAsTemplate(context: Context, source: Uri, pageIndex: Int, name: String): TemplateInfo {
        val dir = directory(context)
        val safe = name.trim()
            .replace(Regex("[^A-Za-z0-9 _-]"), "")
            .replace(' ', '_')
            .take(40)
            .ifBlank { "page" }
        val file = File(dir, "${USER_PREFIX}${System.currentTimeMillis()}_$safe.pdf")
        val input = context.contentResolver.openInputStream(source) ?: error("Cannot open the PDF")
        input.use { stream ->
            PDDocument.load(stream, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.numberOfPages == 0) error("The document has no pages")
                val index = pageIndex.coerceIn(0, doc.numberOfPages - 1)
                PDDocument().use { single ->
                    single.importPage(doc.pages.get(index))
                    single.save(file)
                }
            }
        }
        return TemplateInfo(
            id = file.nameWithoutExtension,
            name = safe.replace('_', ' '),
            file = file,
            builtIn = false
        )
    }

    fun delete(info: TemplateInfo): Boolean = !info.builtIn && info.file.delete()

    // ---------------------------------------------------------------- built-in set

    private class BuiltIn(
        val id: String,
        val name: String,
        val build: (PDDocument) -> Unit
    )

    private val builtIns = listOf(
        BuiltIn("blank_a4", "Blank A4") { doc -> blank(doc, PDRectangle.A4) },
        BuiltIn("blank_letter", "Blank Letter") { doc -> blank(doc, PDRectangle.LETTER) },
        BuiltIn("lined", "Lined page") { doc -> lined(doc) },
        BuiltIn("grid", "Grid page") { doc -> grid(doc) },
        BuiltIn("meeting_notes", "Meeting notes") { doc -> meetingNotes(doc) },
        BuiltIn("invoice", "Invoice") { doc -> invoice(doc) },
        BuiltIn("receipt", "Receipt") { doc -> receipt(doc) },
        BuiltIn("todo", "To-do list") { doc -> todo(doc) },
        BuiltIn("cover", "Cover page") { doc -> cover(doc) },
        BuiltIn("certificate", "Certificate") { doc -> certificate(doc) },
        BuiltIn("resume_simple", "Resume (simple)") { doc -> resumeSimple(doc) },
        BuiltIn("resume_two", "Resume (two column)") { doc -> resumeTwo(doc) }
    )

    private fun directory(context: Context): File =
        File(context.filesDir, "templates").apply { mkdirs() }

    private fun writeTemplate(target: File, build: (PDDocument) -> Unit) {
        PDDocument().use { doc ->
            build(doc)
            val temp = File(target.parentFile, target.name + ".tmp")
            doc.save(temp)
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
        }
    }

    // ---------------------------------------------------------------- pages

    private const val MARGIN = 56f

    private fun blank(doc: PDDocument, size: PDRectangle) {
        doc.addPage(PDPage(size))
    }

    private fun lined(doc: PDDocument) {
        val size = PDRectangle.A4
        val page = PDPage(size)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            rule(cs, MARGIN, size.height - MARGIN, size.width - MARGIN, size.height - MARGIN, 0.55f, 1f)
            rule(cs, MARGIN, MARGIN, size.width - MARGIN, MARGIN, 0.55f, 1f)
            var y = size.height - MARGIN - 28f
            while (y > MARGIN + 10f) {
                rule(cs, MARGIN, y, size.width - MARGIN, y, 0.8f, 0.6f)
                y -= 28f
            }
        }
    }

    private fun grid(doc: PDDocument) {
        val size = PDRectangle.A4
        val page = PDPage(size)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            val step = 20f
            var x = 40f
            while (x <= size.width - 40f) {
                rule(cs, x, 40f, x, size.height - 40f, 0.86f, 0.4f)
                x += step
            }
            var y = 40f
            while (y <= size.height - 40f) {
                rule(cs, 40f, y, size.width - 40f, y, 0.86f, 0.4f)
                y += step
            }
        }
    }

    private fun meetingNotes(doc: PDDocument) {
        val size = PDRectangle.A4
        val page = PDPage(size)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            var y = size.height - MARGIN
            text(cs, PDType1Font.HELVETICA_BOLD, 20f, MARGIN, y, "Meeting notes", 0f)
            y -= 34f
            y = field(cs, y, "Date", "Attendees")
            y = field(cs, y, "Location", "Chair")
            y -= 8f
            y = section(cs, y, "Agenda", size.width, lines = 5)
            y = section(cs, y, "Notes", size.width, lines = 12)
            y = section(cs, y, "Decisions", size.width, lines = 4)
            y -= 6f
            text(cs, PDType1Font.HELVETICA_BOLD, 12f, MARGIN, y, "Action items", 0.1f)
            y -= 22f
            repeat(5) {
                checkbox(cs, MARGIN, y - 2f, 10f)
                rule(cs, MARGIN + 18f, y - 4f, size.width - MARGIN, y - 4f, 0.72f, 0.6f)
                y -= 24f
            }
        }
    }

    private fun invoice(doc: PDDocument) {
        val size = PDRectangle.A4
        val page = PDPage(size)
        doc.addPage(page)
        val right = size.width - MARGIN
        PDPageContentStream(doc, page).use { cs ->
            var y = size.height - MARGIN - 4f
            text(cs, PDType1Font.HELVETICA_BOLD, 26f, MARGIN, y, "INVOICE", 0f)
            text(cs, PDType1Font.HELVETICA, 9f, MARGIN, y - 18f, "Your business name", 0.45f)
            text(cs, PDType1Font.HELVETICA, 9f, MARGIN, y - 30f, "Address · Phone · Email", 0.45f)
            val labelX = right - 170f
            text(cs, PDType1Font.HELVETICA_BOLD, 9f, labelX, y, "Invoice #", 0.35f)
            rule(cs, labelX + 60f, y - 2f, right, y - 2f, 0.4f, 0.6f)
            text(cs, PDType1Font.HELVETICA_BOLD, 9f, labelX, y - 18f, "Date", 0.35f)
            rule(cs, labelX + 60f, y - 20f, right, y - 20f, 0.4f, 0.6f)
            text(cs, PDType1Font.HELVETICA_BOLD, 9f, labelX, y - 36f, "Due", 0.35f)
            rule(cs, labelX + 60f, y - 38f, right, y - 38f, 0.4f, 0.6f)

            y -= 72f
            text(cs, PDType1Font.HELVETICA_BOLD, 11f, MARGIN, y, "Bill to", 0.25f)
            y -= 16f
            repeat(3) {
                rule(cs, MARGIN, y, MARGIN + 200f, y, 0.6f, 0.6f)
                y -= 16f
            }

            y -= 16f
            val columns = listOf(
                MARGIN to "Description",
                size.width * 0.58f to "Qty",
                size.width * 0.68f to "Rate",
                size.width * 0.8f to "Amount"
            )
            columns.forEach { (x, label) ->
                text(cs, PDType1Font.HELVETICA_BOLD, 10f, x, y, label, 0.1f)
            }
            y -= 6f
            rule(cs, MARGIN, y, right, y, 0.2f, 1f)
            repeat(12) { row ->
                y -= 24f
                if (row % 2 == 1) {
                    rule(cs, MARGIN, y - 6f, right, y - 6f, 0.9f, 0.5f)
                }
            }
            y -= 8f
            rule(cs, MARGIN, y, right, y, 0.2f, 1f)
            y -= 22f
            listOf("Subtotal", "Tax", "Total").forEachIndexed { index, label ->
                val bold = index == 2
                val font = if (bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                text(cs, font, 10f, size.width * 0.62f, y, label, 0.15f)
                rule(cs, size.width * 0.78f, y - 2f, right, y - 2f, 0.4f, 0.6f)
                y -= 20f
            }
            y -= 8f
            text(cs, PDType1Font.HELVETICA_BOLD, 9f, MARGIN, y, "Notes", 0.3f)
            y -= 14f
            repeat(2) {
                rule(cs, MARGIN, y, size.width * 0.55f, y, 0.72f, 0.6f)
                y -= 14f
            }
        }
    }

    private fun receipt(doc: PDDocument) {
        val size = PDRectangle.A4
        val page = PDPage(size)
        doc.addPage(page)
        val right = size.width - MARGIN
        PDPageContentStream(doc, page).use { cs ->
            var y = size.height - MARGIN
            textCentered(cs, PDType1Font.HELVETICA_BOLD, 20f, size.width / 2f, y, "RECEIPT", 0f)
            y -= 22f
            textCentered(cs, PDType1Font.HELVETICA, 9f, size.width / 2f, y, "Store name · Address · Phone", 0.45f)
            y -= 30f
            text(cs, PDType1Font.HELVETICA_BOLD, 9f, MARGIN, y, "Date", 0.35f)
            rule(cs, MARGIN + 44f, y - 2f, MARGIN + 180f, y - 2f, 0.4f, 0.6f)
            text(cs, PDType1Font.HELVETICA_BOLD, 9f, size.width * 0.55f, y, "Receipt #", 0.35f)
            rule(cs, size.width * 0.63f, y - 2f, right, y - 2f, 0.4f, 0.6f)
            y -= 24f
            text(cs, PDType1Font.HELVETICA_BOLD, 10f, MARGIN, y, "Item", 0.1f)
            text(cs, PDType1Font.HELVETICA_BOLD, 10f, size.width * 0.58f, y, "Qty", 0.1f)
            text(cs, PDType1Font.HELVETICA_BOLD, 10f, size.width * 0.7f, y, "Price", 0.1f)
            text(cs, PDType1Font.HELVETICA_BOLD, 10f, size.width * 0.84f, y, "Amount", 0.1f)
            y -= 6f
            rule(cs, MARGIN, y, right, y, 0.2f, 1f)
            repeat(14) {
                y -= 22f
                rule(cs, MARGIN, y - 4f, right, y - 4f, 0.86f, 0.5f)
            }
            y -= 8f
            rule(cs, MARGIN, y, right, y, 0.2f, 1f)
            y -= 24f
            text(cs, PDType1Font.HELVETICA_BOLD, 12f, size.width * 0.62f, y, "TOTAL", 0.1f)
            rule(cs, size.width * 0.77f, y - 2f, right, y - 2f, 0.2f, 1f)
            y -= 36f
            text(cs, PDType1Font.HELVETICA_BOLD, 9f, MARGIN, y, "Paid with", 0.35f)
            rule(cs, MARGIN + 56f, y - 2f, MARGIN + 200f, y - 2f, 0.4f, 0.6f)
            y -= 40f
            textCentered(cs, PDType1Font.HELVETICA_OBLIQUE, 10f, size.width / 2f, y, "Thank you for your purchase", 0.4f)
        }
    }

    private fun todo(doc: PDDocument) {
        val size = PDRectangle.A4
        val page = PDPage(size)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            var y = size.height - MARGIN
            text(cs, PDType1Font.HELVETICA_BOLD, 20f, MARGIN, y, "To-do list", 0f)
            rule(cs, MARGIN, y - 10f, size.width - MARGIN, y - 10f, 0.5f, 1f)
            y -= 40f
            repeat(22) {
                checkbox(cs, MARGIN, y - 2f, 11f)
                rule(cs, MARGIN + 20f, y - 4f, size.width - MARGIN, y - 4f, 0.72f, 0.6f)
                y -= 26f
            }
        }
    }

    private fun cover(doc: PDDocument) {
        val size = PDRectangle.A4
        val page = PDPage(size)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            val centerX = size.width / 2f
            rule(cs, MARGIN, size.height * 0.62f, size.width - MARGIN, size.height * 0.62f, 0.25f, 1.2f)
            textCentered(cs, PDType1Font.HELVETICA_BOLD, 9f, centerX, size.height * 0.66f, "TITLE", 0.45f)
            rule(cs, MARGIN, size.height * 0.56f, size.width - MARGIN, size.height * 0.56f, 0.25f, 1.2f)
            textCentered(cs, PDType1Font.HELVETICA, 11f, centerX, size.height * 0.5f, "Subtitle", 0.55f)
            textCentered(cs, PDType1Font.HELVETICA, 10f, centerX, size.height * 0.3f, "Author", 0.4f)
            textCentered(cs, PDType1Font.HELVETICA, 10f, centerX, size.height * 0.26f, "Date", 0.4f)
        }
    }

    private fun certificate(doc: PDDocument) {
        val size = PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width)
        val page = PDPage(size)
        doc.addPage(page)
        val cx = size.width / 2f
        PDPageContentStream(doc, page).use { cs ->
            cs.setStrokingColor(0.6f, 0.5f, 0.2f); cs.setLineWidth(3f)
            cs.addRect(40f, 40f, size.width - 80f, size.height - 80f); cs.stroke()
            textCentered(cs, PDType1Font.HELVETICA_BOLD, 30f, cx, size.height - 120f, "CERTIFICATE", 0.3f)
            textCentered(cs, PDType1Font.HELVETICA, 14f, cx, size.height - 160f, "of Achievement", 0.45f)
            textCentered(cs, PDType1Font.HELVETICA, 12f, cx, size.height - 230f, "This is to certify that", 0.4f)
            rule(cs, size.width * 0.25f, size.height - 260f, size.width * 0.75f, size.height - 260f, 0.4f, 1f)
            textCentered(cs, PDType1Font.HELVETICA_BOLD, 20f, cx, size.height - 300f, "[Name]", 0.2f)
            textCentered(cs, PDType1Font.HELVETICA, 12f, cx, size.height - 340f, "has successfully completed", 0.4f)
            rule(cs, size.width * 0.3f, size.height - 370f, size.width * 0.7f, size.height - 370f, 0.4f, 1f)
            textCentered(cs, PDType1Font.HELVETICA, 11f, cx, size.height - 420f, "Date: __________     Signature: __________", 0.4f)
        }
    }

    private fun resumeSimple(doc: PDDocument) {
        val size = PDRectangle.A4
        val page = PDPage(size)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            var y = size.height - MARGIN
            text(cs, PDType1Font.HELVETICA_BOLD, 22f, MARGIN, y, "Your Name", 0f)
            y -= 18f
            text(cs, PDType1Font.HELVETICA, 10f, MARGIN, y, "City, Country · email · phone · linkedin", 0.4f)
            y -= 24f
            listOf("Summary", "Experience", "Education", "Skills").forEach { sec ->
                text(cs, PDType1Font.HELVETICA_BOLD, 13f, MARGIN, y, sec, 0.15f)
                y -= 6f
                rule(cs, MARGIN, y, size.width - MARGIN, y, 0.3f, 1f)
                y -= 16f
                repeat(3) { rule(cs, MARGIN, y, size.width - MARGIN, y, 0.82f, 0.6f); y -= 16f }
                y -= 8f
            }
        }
    }

    private fun resumeTwo(doc: PDDocument) {
        val size = PDRectangle.A4
        val page = PDPage(size)
        doc.addPage(page)
        PDPageContentStream(doc, page).use { cs ->
            val split = size.width * 0.33f
            cs.setNonStrokingColor(0.92f, 0.92f, 0.92f)
            cs.addRect(0f, 0f, split, size.height); cs.fill()
            var y = size.height - MARGIN
            text(cs, PDType1Font.HELVETICA_BOLD, 16f, 16f, y, "Your Name", 0.1f)
            y -= 20f
            text(cs, PDType1Font.HELVETICA, 9f, 16f, y, "Contact", 0.35f)
            y -= 14f
            text(cs, PDType1Font.HELVETICA, 9f, 16f, y, "email", 0.4f); y -= 12f
            text(cs, PDType1Font.HELVETICA, 9f, 16f, y, "phone", 0.4f); y -= 12f
            text(cs, PDType1Font.HELVETICA, 9f, 16f, y, "city", 0.4f)
            var y2 = size.height - MARGIN
            text(cs, PDType1Font.HELVETICA_BOLD, 20f, split + 16f, y2, "Resume", 0.1f)
            y2 -= 24f
            listOf("Summary", "Experience", "Education").forEach { sec ->
                text(cs, PDType1Font.HELVETICA_BOLD, 12f, split + 16f, y2, sec, 0.2f)
                y2 -= 6f
                rule(cs, split + 16f, y2, size.width - MARGIN, y2, 0.3f, 1f)
                y2 -= 16f
                repeat(3) { rule(cs, split + 16f, y2, size.width - MARGIN, y2, 0.85f, 0.6f); y2 -= 16f }
                y2 -= 6f
            }
        }
    }

    // ---------------------------------------------------------------- drawing helpers

    private fun field(cs: PDPageContentStream, y: Float, left: String, right: String): Float {
        val size = PDRectangle.A4
        text(cs, PDType1Font.HELVETICA_BOLD, 9f, MARGIN, y, left, 0.35f)
        rule(cs, MARGIN + 46f, y - 2f, size.width * 0.5f, y - 2f, 0.45f, 0.6f)
        text(cs, PDType1Font.HELVETICA_BOLD, 9f, size.width * 0.55f, y, right, 0.35f)
        rule(cs, size.width * 0.72f, y - 2f, size.width - MARGIN, y - 2f, 0.45f, 0.6f)
        return y - 24f
    }

    private fun section(cs: PDPageContentStream, y: Float, title: String, pageWidth: Float, lines: Int): Float {
        var cursor = y
        text(cs, PDType1Font.HELVETICA_BOLD, 12f, MARGIN, cursor, title, 0.1f)
        cursor -= 18f
        repeat(lines) {
            rule(cs, MARGIN, cursor, pageWidth - MARGIN, cursor, 0.74f, 0.6f)
            cursor -= 20f
        }
        return cursor - 8f
    }

    private fun checkbox(cs: PDPageContentStream, x: Float, y: Float, side: Float) {
        cs.setStrokingColor(0.35f, 0.35f, 0.35f)
        cs.setLineWidth(0.8f)
        cs.addRect(x, y, side, side)
        cs.stroke()
    }

    private fun rule(
        cs: PDPageContentStream,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        gray: Float,
        width: Float
    ) {
        cs.setStrokingColor(gray, gray, gray)
        cs.setLineWidth(width)
        cs.moveTo(x1, y1)
        cs.lineTo(x2, y2)
        cs.stroke()
    }

    private fun text(
        cs: PDPageContentStream,
        font: PDType1Font,
        size: Float,
        x: Float,
        y: Float,
        value: String,
        gray: Float
    ) {
        val safe = sanitize(value, font)
        if (safe.isEmpty()) return
        cs.beginText()
        cs.setNonStrokingColor(gray, gray, gray)
        cs.setFont(font, size)
        cs.newLineAtOffset(x, y)
        cs.showText(safe)
        cs.endText()
    }

    private fun textCentered(
        cs: PDPageContentStream,
        font: PDType1Font,
        size: Float,
        centerX: Float,
        y: Float,
        value: String,
        gray: Float
    ) {
        val width = runCatching { font.getStringWidth(sanitize(value, font)) / 1000f * size }
            .getOrDefault(value.length * size * 0.5f)
        text(cs, font, size, centerX - width / 2f, y, value, gray)
    }

    private fun sanitize(value: String, font: PDType1Font): String {
        val sb = StringBuilder(value.length)
        value.forEach { ch ->
            sb.append(if (runCatching { font.getStringWidth(ch.toString()) }.isSuccess) ch else '?')
        }
        return sb.toString()
    }
}
