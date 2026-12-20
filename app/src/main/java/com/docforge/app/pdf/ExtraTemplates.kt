package com.docforge.app.pdf

import android.content.Context
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File

/**
 * Additional templates added in v8b: resume styles, design layouts, note paper and certificates.
 *
 * Each one is drawn with the PdfBox standard fonts and written to `files/templates/extra_*.pdf`.
 * They are only generated once, and they open in the normal viewer like every other template.
 */
object ExtraTemplates {

    private const val VERSION = 2

    private data class Spec(val id: String, val name: String, val build: (PDDocument) -> Unit)

    private val specs = listOf(
        Spec("extra_resume_modern", "Resume – Modern") { doc ->
            val page = page(doc)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            fillRect(doc, page, 0f, h - 150f, w, 150f, 0.12f, 0.16f, 0.24f)
            text(doc, page, 40f, h - 80f, "NAME SURNAME", 26f, bold = true, gray = 1f)
            text(doc, page, 40f, h - 108f, "Job title · city · email · phone", 11f, gray = 1f)
            var y = h - 190f
            y = heading(doc, page, "PROFILE", y)
            y = lines(doc, page, y, 3)
            y = heading(doc, page, "EXPERIENCE", y)
            repeat(2) {
                text(doc, page, 40f, y, "Role – Company", 11f, bold = true)
                text(doc, page, w - 130f, y, "2020 – 2024", 10f)
                y -= 15f
                y = lines(doc, page, y, 3)
                y -= 8f
            }
            y = heading(doc, page, "EDUCATION", y)
            lines(doc, page, y, 2)
        },
        Spec("extra_resume_classic", "Resume – Classic") { doc ->
            val page = page(doc)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            text(doc, page, 0f, h - 70f, "NAME SURNAME", 22f, bold = true, center = w)
            text(doc, page, 0f, h - 92f, "Job title, city, email, phone", 10f, center = w)
            line(doc, page, 40f, h - 106f, w - 40f, h - 106f)
            var y = h - 140f
            listOf("SUMMARY", "EXPERIENCE", "EDUCATION", "SKILLS").forEach { section ->
                y = heading(doc, page, section, y)
                y = lines(doc, page, y, if (section == "SKILLS") 2 else 4)
            }
        },
        Spec("extra_resume_creative", "Resume – Creative") { doc ->
            val page = page(doc)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            fillRect(doc, page, 0f, 0f, 170f, h, 0.93f, 0.94f, 0.97f, )
            fillRect(doc, page, 170f, h - 12f, w - 170f, 12f, 0.85f, 0.35f, 0.25f)
            text(doc, page, 24f, h - 70f, "YOUR", 18f, bold = true)
            text(doc, page, 24f, h - 92f, "NAME", 18f, bold = true)
            var y = h - 140f
            listOf("CONTACT", "SKILLS", "LANGUAGES").forEach {
                text(doc, page, 24f, y, it, 10f, bold = true)
                y -= 14f
                repeat(4) {
                    line(doc, page, 24f, y, 150f, y, 0.75f)
                    y -= 14f
                }
                y -= 10f
            }
            var ry = h - 70f
            listOf("PROFILE", "EXPERIENCE", "EDUCATION", "PROJECTS").forEach { section ->
                text(doc, page, 195f, ry, section, 12f, bold = true)
                ry -= 20f
                repeat(3) {
                    line(doc, page, 195f, ry, w - 40f, ry, 0.85f)
                    ry -= 14f
                }
                ry -= 14f
            }
        },
        Spec("extra_flyer", "Flyer") { doc ->
            val page = page(doc)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            fillRect(doc, page, 0f, h - 260f, w, 260f, 0.10f, 0.45f, 0.55f)
            text(doc, page, 0f, h - 130f, "HEADLINE", 40f, bold = true, gray = 1f, center = w)
            text(doc, page, 0f, h - 165f, "Short supporting line goes here", 14f, gray = 1f, center = w)
            var y = h - 310f
            y = lines(doc, page, y, 4)
            y -= 20f
            repeat(3) {
                text(doc, page, 50f, y, "• Point one with a short detail", 12f)
                y -= 20f
            }
            fillRect(doc, page, w / 2 - 90f, 90f, 180f, 44f, 0.95f, 0.55f, 0.15f)
            text(doc, page, 0f, 106f, "CALL TO ACTION", 14f, bold = true, gray = 1f, center = w)
        },
        Spec("extra_business_card", "Business card") { doc ->
            val page = PDPage(PDRectangle(252f, 144f))
            doc.addPage(page)
            fillRect(doc, page, 0f, 100f, 252f, 44f, 0.12f, 0.16f, 0.24f)
            text(doc, page, 16f, 114f, "NAME SURNAME", 12f, bold = true, gray = 1f)
            text(doc, page, 16f, 82f, "Job title", 9f)
            text(doc, page, 16f, 62f, "name@example.com", 8f)
            text(doc, page, 16f, 50f, "+1 555 0100", 8f)
            text(doc, page, 16f, 38f, "example.com", 8f)
        },
        Spec("extra_letterhead", "Letterhead") { doc ->
            val page = page(doc)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            fillRect(doc, page, 0f, h - 90f, w, 90f, 0.13f, 0.18f, 0.28f)
            text(doc, page, 40f, h - 50f, "COMPANY NAME", 16f, bold = true, gray = 1f)
            text(doc, page, 40f, h - 70f, "Street, city · phone · email", 9f, gray = 1f)
            text(doc, page, 40f, h - 130f, "Date", 10f)
            var y = h - 175f
            y = lines(doc, page, y, 12)
            text(doc, page, 40f, y - 30f, "Sincerely,", 10f)
            text(doc, page, 40f, y - 70f, "Name", 10f, bold = true)
            line(doc, page, 40f, 60f, w - 40f, 60f, 0.8f)
            text(doc, page, 0f, 44f, "Company name · example.com", 8f, center = w)
        },
        Spec("extra_cornell_notes", "Cornell notes") { doc ->
            val page = page(doc)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            text(doc, page, 40f, h - 60f, "Topic:", 12f, bold = true)
            line(doc, page, 40f, h - 74f, w - 40f, h - 74f)
            line(doc, page, 170f, 90f, 170f, h - 90f)
            line(doc, page, 40f, 90f, w - 40f, 90f)
            text(doc, page, 46f, h - 96f, "Cues / questions", 9f, gray = 0.45f)
            text(doc, page, 180f, h - 96f, "Notes", 9f, gray = 0.45f)
            text(doc, page, 46f, 72f, "Summary", 9f, gray = 0.45f)
            var y = h - 120f
            while (y > 100f) {
                line(doc, page, 180f, y, w - 40f, y, 0.88f)
                y -= 22f
            }
        },
        Spec("extra_sketch_grid", "Sketch grid") { doc ->
            val page = page(doc)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            val step = 18f
            var x = 40f
            while (x < w - 40f) {
                line(doc, page, x, 50f, x, h - 50f, 0.9f)
                x += step
            }
            var y = 50f
            while (y < h - 50f) {
                line(doc, page, 40f, y, w - 40f, y, 0.9f)
                y += step
            }
            text(doc, page, 0f, 28f, "Sketch / grid page", 9f, gray = 0.5f, center = w)
        },
        Spec("extra_daily_planner", "Daily planner") { doc ->
            val page = page(doc)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            text(doc, page, 40f, h - 60f, "Date:", 14f, bold = true)
            line(doc, page, 90f, h - 64f, 320f, h - 64f)
            text(doc, page, 40f, h - 92f, "Top three priorities", 11f, bold = true)
            var y = h - 112f
            repeat(3) {
                text(doc, page, 44f, y, "${it + 1}.", 11f)
                line(doc, page, 62f, y - 3f, w - 40f, y - 3f, 0.85f)
                y -= 24f
            }
            text(doc, page, 40f, y - 10f, "Schedule", 11f, bold = true)
            var sy = y - 32f
            var hour = 8
            while (sy > 180f && hour <= 18) {
                text(doc, page, 40f, sy, "%02d:00".format(hour), 9f, gray = 0.4f)
                line(doc, page, 80f, sy - 3f, w - 40f, sy - 3f, 0.88f)
                sy -= 26f
                hour++
            }
            text(doc, page, 40f, 150f, "Notes", 11f, bold = true)
            line(doc, page, 40f, 130f, w - 40f, 130f)
            line(doc, page, 40f, 100f, w - 40f, 100f)
            line(doc, page, 40f, 70f, w - 40f, 70f)
        },
        Spec("extra_certificate_dark", "Certificate – Dark band") { doc ->
            val page = PDPage(PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width))
            doc.addPage(page)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            fillRect(doc, page, 0f, 0f, w, 26f, 0.13f, 0.18f, 0.28f)
            fillRect(doc, page, 0f, h - 26f, w, 26f, 0.13f, 0.18f, 0.28f)
            text(doc, page, 0f, h - 100f, "CERTIFICATE OF ACHIEVEMENT", 22f, bold = true, center = w)
            text(doc, page, 0f, h - 145f, "This certifies that", 11f, center = w, gray = 0.4f)
            text(doc, page, 0f, h - 190f, "Recipient name", 26f, bold = true, center = w)
            line(doc, page, w / 2 - 150f, h - 205f, w / 2 + 150f, h - 205f)
            text(doc, page, 0f, h - 240f, "completed the requirements of the programme.", 11f, center = w)
            text(doc, page, 90f, 110f, "Date", 10f, center = 120f)
            line(doc, page, 60f, 100f, 180f, 100f)
            text(doc, page, w - 190f, 110f, "Signature", 10f, center = 120f)
            line(doc, page, w - 190f, 100f, w - 60f, 100f)
        },
        Spec("extra_certificate_minimal", "Certificate – Minimal frame") { doc ->
            val page = PDPage(PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width))
            doc.addPage(page)
            val w = page.mediaBox.width
            val h = page.mediaBox.height
            line(doc, page, 30f, 30f, w - 30f, 30f, 0.6f)
            line(doc, page, 30f, h - 30f, w - 30f, h - 30f, 0.6f)
            line(doc, page, 30f, 30f, 30f, h - 30f, 0.6f)
            line(doc, page, w - 30f, 30f, w - 30f, h - 30f, 0.6f)
            text(doc, page, 0f, h - 110f, "Certificate", 16f, center = w, gray = 0.35f)
            text(doc, page, 0f, h - 165f, "Recipient name", 28f, bold = true, center = w)
            text(doc, page, 0f, h - 205f, "has completed the course with distinction", 11f, center = w)
            text(doc, page, 0f, 120f, "Issued: date", 10f, center = w, gray = 0.45f)
            text(doc, page, 0f, 100f, "Instructor name", 10f, center = w, gray = 0.45f)
        }
    )

    /** Ids of every extra template, used by the gallery when naming the files. */
    fun names(context: Context): Map<String, String> = specs.associate { it.id to it.name }

    /** Writes any extra template that is missing. Existing files are left alone. */
    fun ensure(context: Context) {
        val dir = File(context.filesDir, "templates").apply { if (!exists()) mkdirs() }
        val marker = File(dir, "extra_version.txt")
        val current = marker.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
        if (current >= VERSION) return
        specs.forEach { spec ->
            val target = File(dir, "${spec.id}.pdf")
            runCatching {
                PDDocument().use { doc ->
                    spec.build(doc)
                    doc.save(target)
                }
            }
        }
        runCatching { marker.writeText(VERSION.toString()) }
    }

    private fun page(doc: PDDocument): PDPage = PDPage(PDRectangle.A4).also { doc.addPage(it) }

    private fun text(
        doc: PDDocument,
        page: PDPage,
        x: Float,
        y: Float,
        value: String,
        size: Float,
        bold: Boolean = false,
        gray: Float = 0f,
        center: Float = 0f
    ) {
        if (value.isBlank()) return
        val font = if (bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            cs.beginText()
            cs.setNonStrokingColor(gray, gray, gray)
            cs.setFont(font, size)
            val width = runCatching { font.getStringWidth(value) / 1000f * size }.getOrDefault(0f)
            val startX = if (center > 0f) (center - width) / 2f else x
            cs.newLineAtOffset(startX, y)
            cs.showText(value)
            cs.endText()
        }
    }

    private fun line(doc: PDDocument, page: PDPage, x1: Float, y1: Float, x2: Float, y2: Float, gray: Float = 0.7f) {
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            cs.setStrokingColor(gray, gray, gray)
            cs.setLineWidth(0.7f)
            cs.moveTo(x1, y1)
            cs.lineTo(x2, y2)
            cs.stroke()
        }
    }

    private fun fillRect(
        doc: PDDocument,
        page: PDPage,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        r: Float,
        g: Float,
        b: Float,
    ) {
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            cs.setNonStrokingColor(r, g, b)
            cs.addRect(x, y, width, height)
            cs.fill()
        }
    }

    private fun heading(doc: PDDocument, page: PDPage, title: String, y: Float): Float {
        text(doc, page, 40f, y, title, 12f, bold = true)
        line(doc, page, 40f, y - 6f, page.mediaBox.width - 40f, y - 6f, 0.7f)
        return y - 26f
    }

    private fun lines(doc: PDDocument, page: PDPage, y: Float, count: Int): Float {
        var current = y
        repeat(count) {
            line(doc, page, 40f, current, page.mediaBox.width - 40f, current, 0.88f)
            current -= 14f
        }
        return current - 8f
    }
}
