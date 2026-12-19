package com.docforge.app.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDChoice
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDSignatureField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.cos.COSName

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
        is PDSignatureField -> "signature"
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

    /** Create a fillable form document with real widget annotations. */
    fun createForm(fields: List<Pair<String, String>>): PDDocument {
        val doc = PDDocument()
        val page = PDPage(); doc.addPage(page)
        val form = PDAcroForm(doc)
        doc.documentCatalog.acroForm = form

        // Default resources for field appearances.
        val resources = PDResources()
        resources.put(COSName.getPDFName("Helv"), PDType1Font.HELVETICA)
        form.defaultResources = resources

        var y = 720f
        for ((name, type) in fields) {
            val rect = PDRectangle(200f, y - 4f, 200f, 16f)
            val widget = PDAnnotationWidget()
            widget.rectangle = rect
            widget.page = page

            val field: PDField = when (type.lowercase()) {
                "checkbox" -> PDCheckBox(form).also {
                    it.partialName = name
                }
                "dropdown" -> PDComboBox(form).also {
                    it.partialName = name
                    it.setOptions(listOf("Option 1", "Option 2", "Option 3"))
                    it.setDefaultAppearance("/Helv 10 Tf 0 g")
                }
                "radio" -> PDRadioButton(form).also {
                    it.partialName = name
                }
                "signature" -> PDSignatureField(form).also {
                    it.partialName = name
                }
                else -> PDTextField(form).also {
                    it.partialName = name
                    it.setMaxLen(100)
                    it.setDefaultAppearance("/Helv 10 Tf 0 g")
                }
            }

            if (type.lowercase() == "date") {
                (field as? PDTextField)?.setAlternateFieldName("Date (YYYY-MM-DD)")
            }

            field.getWidgets().add(widget)
            page.annotations.add(widget)
            form.fields.add(field)

            // draw label
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(72f, y)
                cs.showText(name)
                cs.endText()
            }
            y -= 30f
        }
        form.needAppearances = true
        runCatching { form.refreshAppearances() }
        return doc
    }
}