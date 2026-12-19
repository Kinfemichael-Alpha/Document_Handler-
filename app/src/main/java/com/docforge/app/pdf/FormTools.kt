package com.docforge.app.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream

data class FormFieldInfo(val name: String, val type: String, val value: String)

object FormTools {

    fun fields(doc: PDDocument): List<FormFieldInfo> {
        val form = doc.documentCatalog.acroForm ?: return emptyList()
        return form.fields.map { f ->
            FormFieldInfo(f.fullyQualifiedName ?: f.partialName ?: "", typeOf(f), safeValue(f))
        }
    }

    private fun typeOf(f: PDField): String = when (f) {
        is PDTextField -> "text"
        is PDCheckBox -> "checkbox"
        is PDComboBox -> "dropdown"
        is PDRadioButton -> "radio"
        else -> "field"
    }

    private fun safeValue(f: PDField): String = runCatching { f.valueAsString ?: "" }.getOrDefault("")

    fun setValue(doc: PDDocument, name: String, value: String) {
        val form = doc.documentCatalog.acroForm ?: return
        val f = form.getField(name) ?: return
        when (f) {
            is PDCheckBox -> if (value.equals("true", true) || value == "1" || value.equals("yes", true)) f.check() else f.unCheck()
            else -> f.setValue(value)
        }
    }

    fun flatten(doc: PDDocument) {
        val form = doc.documentCatalog.acroForm ?: return
        form.flatten()
    }

    /** Create a simple fillable form document with the given field names/types. */
    fun createForm(fields: List<Pair<String, String>>): PDDocument {
        val doc = PDDocument()
        val page = PDPage(); doc.addPage(page)
        val form = PDAcroForm(doc)
        doc.documentCatalog.acroForm = form
        var y = 720f
        for ((name, type) in fields) {
            val widget = when (type) {
                "checkbox" -> PDCheckBox(form).also { it.partialName = name }
                "dropdown" -> PDComboBox(form).also { it.partialName = name; it.setOptions(listOf("Option 1", "Option 2", "Option 3")) }
                else -> PDTextField(form).also { it.partialName = name; it.setMaxLen(100) }
            }
            form.fields.add(widget)
            // draw label
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.beginText()
                cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(72f, y)
                cs.showText(name)
                cs.endText()
            }
            y -= 30f
        }
        return doc
    }
}