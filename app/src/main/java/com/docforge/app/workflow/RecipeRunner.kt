package com.docforge.app.workflow

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.docforge.app.data.RedactionPatternStore
import com.docforge.app.data.SearchIndex
import com.docforge.app.data.WatermarkTemplateStore
import com.docforge.app.ocr.OcrEngine
import com.docforge.app.pdf.BlankPageSize
import com.docforge.app.pdf.CompressionTools
import com.docforge.app.pdf.ConversionTools
import com.docforge.app.pdf.EncryptionLevel
import com.docforge.app.pdf.EncryptionTools
import com.docforge.app.pdf.HeaderFooterSlot
import com.docforge.app.pdf.HeaderFooterSpec
import com.docforge.app.pdf.HeaderFooterTools
import com.docforge.app.pdf.NumberSpec
import com.docforge.app.pdf.NumberStyle
import com.docforge.app.pdf.PageNumberTools
import com.docforge.app.pdf.PageTools
import com.docforge.app.pdf.PdfIo
import com.docforge.app.pdf.PermissionSet
import com.docforge.app.pdf.SmartRedaction
import com.docforge.app.pdf.WatermarkSpec
import com.docforge.app.pdf.WatermarkTools
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Runs a recipe on one document.
 *
 * PDF steps read and write *cache files* passed around as `file://` Uris, so the user is not
 * asked for a save location for every step. The finished file stays in the app cache and the
 * caller asks for one save location (or shares it) at the end. Tag, folder and rename steps act
 * on the local library index instead of the file.
 *
 * The source document is never modified.
 */
class RecipeRunner(private val context: Context) {

    data class StepResult(
        val step: RecipeStep,
        val status: String,
        val message: String = ""
    ) {
        val ok: Boolean get() = status == STATUS_DONE || status == STATUS_SKIPPED
    }

    data class RunResult(
        val success: Boolean,
        val steps: List<StepResult>,
        val outputFile: File?,
        val outputName: String,
        val isPdf: Boolean,
        val shareRequested: Boolean,
        val message: String
    )

    /**
     * Runs [recipe] on [source].
     *
     * @param params values for steps that need one (password, preset, folder …), keyed by
     *   "<stepId>:<paramName>" or just "<paramName>" as a fallback.
     * @param onStep called before each step with the step index, count and label.
     */
    suspend fun run(
        recipe: Recipe,
        source: Uri,
        sourceName: String,
        params: Map<String, String> = emptyMap(),
        onStep: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): RunResult = withContext(Dispatchers.IO) {
        if (recipe.steps.isEmpty()) {
            return@withContext RunResult(false, emptyList(), null, sourceName, true, false, "The recipe has no steps.")
        }
        val steps = ArrayList<StepResult>()
        var working: File? = null
        var textOutput: File? = null
        var isPdf = true
        var shareRequested = false
        var outputName = sourceName
        var failure = ""

        fun currentUri(): Uri = Uri.fromFile(working)
        fun replaceWith(target: File) {
            val old = working
            working = target
            if (old != null && old.exists() && old.absolutePath != target.absolutePath) old.delete()
        }

        fun newTemp(): File = File(context.cacheDir, "recipe_${System.nanoTime()}.pdf")

        try {
            val start = File(context.cacheDir, "recipe_src_${System.nanoTime()}.pdf")
            val input = context.contentResolver.openInputStream(source) ?: error("Cannot open the document")
            input.use { src -> start.outputStream().use { dst -> src.copyTo(dst) } }
            working = start

            recipe.steps.forEachIndexed { index, step ->
                coroutineContext.ensureActive()
                onStep(index + 1, recipe.steps.size, step.type.label)
                val value = { key: String, fallback: String ->
                    params[step.id + ":" + key]?.takeIf { it.isNotBlank() }
                        ?: params[key]?.takeIf { it.isNotBlank() }
                        ?: step.param(key, fallback)
                }
                try {
                    when (step.type) {
                        RecipeStepType.COMPRESS -> {
                            val preset = CompressionTools.presets.firstOrNull { it.key == value("preset", "balanced") }
                                ?: CompressionTools.presets[1]
                            val out = newTemp()
                            val result = CompressionTools.compress(context, currentUri(), Uri.fromFile(out), preset.dpi, preset.quality)
                            replaceWith(out)
                            steps += StepResult(
                                step,
                                STATUS_DONE,
                                "${com.docforge.app.pdf.formatBytes(result.beforeBytes)} to " +
                                    com.docforge.app.pdf.formatBytes(result.afterBytes)
                            )
                        }
                        RecipeStepType.WATERMARK -> {
                            val store = WatermarkTemplateStore(context)
                            val templateId = step.param("templateId")
                            val template = store.load().firstOrNull { it.id == templateId }
                            val spec = template?.spec
                                ?: WatermarkSpec(text = step.param("text", "CONFIDENTIAL"))
                            val out = newTemp()
                            val pages = WatermarkTools.apply(context, currentUri(), Uri.fromFile(out), spec)
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE, "$pages page(s)")
                        }
                        RecipeStepType.OCR -> {
                            val count = PdfIo.open(context, currentUri()).use { it.numberOfPages }
                            if (count == 0) error("The document has no pages")
                            val ocr = OcrEngine.recognizePdf(context, currentUri(), (0 until count).toList())
                            val out = newTemp()
                            val written = OcrEngine.makeSearchable(context, currentUri(), ocr, Uri.fromFile(out))
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE, "$written page(s) with text")
                        }
                        RecipeStepType.CONVERT -> {
                            val format = value("format", "text")
                            val base = sourceName.removeSuffix(".pdf")
                            val extension = when (format) {
                                "markdown" -> "md"
                                "html" -> "html"
                                else -> "txt"
                            }
                            val out = File(context.cacheDir, "recipe_${System.nanoTime()}.$extension")
                            val count = when (format) {
                                "markdown" -> ConversionTools.exportMarkup(context, currentUri(), Uri.fromFile(out), true, base)
                                "html" -> ConversionTools.exportMarkup(context, currentUri(), Uri.fromFile(out), false, base)
                                else -> ConversionTools.exportPlainText(context, currentUri(), Uri.fromFile(out))
                            }
                            textOutput = out
                            isPdf = false
                            outputName = "$base.$extension"
                            steps += StepResult(step, STATUS_DONE, "$count page(s)")
                        }
                        RecipeStepType.ENCRYPT -> {
                            val password = value("password", "")
                            if (password.isBlank()) error("A password is needed")
                            val out = newTemp()
                            EncryptionTools.encrypt(
                                context, currentUri(), Uri.fromFile(out), password,
                                PermissionSet.PRINT_COPY, EncryptionLevel.AES_256
                            )
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE, "AES-256")
                        }
                        RecipeStepType.DECRYPT -> {
                            val password = value("password", "")
                            if (password.isBlank()) error("A password is needed")
                            val out = newTemp()
                            EncryptionTools.decrypt(context, currentUri(), password, Uri.fromFile(out))
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE)
                        }
                        RecipeStepType.REDACT -> {
                            val patternStore = RedactionPatternStore(context)
                            val patterns = SmartRedaction.bundledPatterns(context) + patternStore.custom()
                            val enabled = patternStore.enabled().ifEmpty { patterns.map { it.id }.toSet() }
                            val findings = SmartRedaction.detect(context, currentUri(), patterns, enabled)
                            if (findings.isEmpty()) {
                                steps += StepResult(step, STATUS_SKIPPED, "No sensitive data found")
                            } else {
                                val out = newTemp()
                                SmartRedaction.redact(context, currentUri(), findings, Uri.fromFile(out))
                                replaceWith(out)
                                steps += StepResult(step, STATUS_DONE, SmartRedaction.summary(findings))
                            }
                        }
                        RecipeStepType.ROTATE -> {
                            val degrees = value("degrees", "90").toIntOrNull() ?: 90
                            val out = newTemp()
                            PdfIo.open(context, currentUri()).use { doc ->
                                for (index in 0 until doc.numberOfPages) {
                                    val page = doc.getPage(index)
                                    page.rotation = ((page.rotation + degrees) % 360 + 360) % 360
                                }
                                PdfIo.saveToUri(context, doc, Uri.fromFile(out), "rotated")
                            }
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE, "$degrees degrees")
                        }
                        RecipeStepType.REORDER -> {
                            val spec = value("order", "reverse")
                            val out = newTemp()
                            PdfIo.open(context, currentUri()).use { doc ->
                                val count = doc.numberOfPages
                                val order = if (spec.equals("reverse", ignoreCase = true)) {
                                    (count - 1 downTo 0).toList()
                                } else {
                                    PageNumberTools.parseRange(spec, count)
                                }
                                if (order.size < count) {
                                    val rest = (0 until count).filter { it !in order }
                                    val full = order + rest
                                    applyOrder(doc, full)
                                } else {
                                    applyOrder(doc, order)
                                }
                                PdfIo.saveToUri(context, doc, Uri.fromFile(out), "reordered")
                            }
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE)
                        }
                        RecipeStepType.INSERT_BLANK -> {
                            val after = value("after", "1").toIntOrNull() ?: 1
                            val out = newTemp()
                            PdfIo.open(context, currentUri()).use { doc ->
                                PageTools.insertBlank(doc, after - 1, BlankPageSize.MATCH)
                                PdfIo.saveToUri(context, doc, Uri.fromFile(out), "blank")
                            }
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE, "after page $after")
                        }
                        RecipeStepType.DELETE_PAGES -> {
                            val range = value("range", "")
                            if (range.isBlank()) error("A page range is needed")
                            val out = newTemp()
                            PdfIo.open(context, currentUri()).use { doc ->
                                val indices = PageNumberTools.parseRange(range, doc.numberOfPages)
                                if (indices.isEmpty()) error("The range matches no page")
                                if (indices.size >= doc.numberOfPages) error("A PDF needs at least one page")
                                PageTools.delete(doc, indices)
                                PdfIo.saveToUri(context, doc, Uri.fromFile(out), "deleted")
                            }
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE, "range $range")
                        }
                        RecipeStepType.HEADER_FOOTER -> {
                            val out = newTemp()
                            val spec = HeaderFooterSpec(
                                header = HeaderFooterSlot(center = step.param("header")),
                                footer = HeaderFooterSlot(center = value("footer", "{page} / {total}"))
                            )
                            HeaderFooterTools.apply(context, currentUri(), Uri.fromFile(out), spec)
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE)
                        }
                        RecipeStepType.PAGE_NUMBER -> {
                            val out = newTemp()
                            val spec = NumberSpec(
                                style = NumberStyle.fromKey(value("style", "arabic")),
                                format = step.param("format")
                            )
                            PageNumberTools.add(context, currentUri(), Uri.fromFile(out), spec)
                            replaceWith(out)
                            steps += StepResult(step, STATUS_DONE)
                        }
                        RecipeStepType.TAG -> {
                            val tags = value("tags", "")
                            if (tags.isBlank()) error("A tag list is needed")
                            val dao = SearchIndex.get(context).dao()
                            val existing = dao.get(source.toString())
                            val merged = ((existing?.tags.orEmpty().split(',') + tags.split(','))
                                .map { it.trim() }
                                .filter { it.isNotBlank() }
                                .distinct())
                                .joinToString(",")
                            if (existing != null) {
                                dao.upsert(existing.copy(tags = merged))
                            } else {
                                dao.upsert(
                                    com.docforge.app.data.IndexedDoc(
                                        uri = source.toString(),
                                        name = sourceName,
                                        tags = merged,
                                        indexedAt = System.currentTimeMillis()
                                    )
                                )
                            }
                            steps += StepResult(step, STATUS_DONE, merged)
                        }
                        RecipeStepType.MOVE_TO_FOLDER -> {
                            val folder = value("folder", "")
                            if (folder.isBlank()) error("A folder name is needed")
                            val dao = SearchIndex.get(context).dao()
                            val existing = dao.get(source.toString())
                            dao.upsert(
                                (existing ?: com.docforge.app.data.IndexedDoc(
                                    uri = source.toString(),
                                    name = sourceName,
                                    indexedAt = System.currentTimeMillis()
                                )).copy(folder = folder)
                            )
                            steps += StepResult(step, STATUS_DONE, folder)
                        }
                        RecipeStepType.RENAME -> {
                            val pattern = value("pattern", "{type}_{date}_{entity}")
                            val target = NamePatterns.expand(
                                pattern,
                                original = sourceName.removeSuffix(".pdf"),
                                type = "Document",
                                date = NamePatterns.today(),
                                entity = sourceName.removeSuffix(".pdf").take(24),
                                pages = 0,
                                counter = ""
                            )
                            val checked = NamePatterns.validate(target)
                            if (checked == null) {
                                steps += StepResult(step, STATUS_FAILED, "The pattern gives an empty name")
                            } else {
                                val newName = if (checked.endsWith(".pdf")) checked else "$checked.pdf"
                                val renamed = runCatching {
                                    DocumentsContract.renameDocument(
                                        context.contentResolver, source, newName
                                    )
                                }.isSuccess
                                if (renamed) {
                                    outputName = newName
                                    steps += StepResult(step, STATUS_DONE, newName)
                                } else {
                                    steps += StepResult(
                                        step, STATUS_FAILED,
                                        "This provider does not allow renaming"
                                    )
                                }
                            }
                        }
                        RecipeStepType.SHARE -> {
                            shareRequested = true
                            steps += StepResult(step, STATUS_DONE, "at the end of the run")
                        }
                        RecipeStepType.SAVE_COPY -> {
                            steps += StepResult(step, STATUS_DONE, "at the end of the run")
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    steps += StepResult(step, STATUS_FAILED, e.message ?: "Failed")
                    failure = e.message ?: "Step failed"
                }
                if (steps.lastOrNull()?.ok == false) return@forEachIndexed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e.message ?: "The run failed"
        }

        val failed = steps.any { !it.ok }
        val output = textOutput ?: working
        if (output != null && !output.exists()) {
            return@withContext RunResult(false, steps, null, outputName, isPdf, shareRequested, failure.ifBlank { "No output" })
        }
        RunResult(
            success = !failed && output != null,
            steps = steps,
            outputFile = output,
            outputName = outputName,
            isPdf = isPdf,
            shareRequested = shareRequested,
            message = when {
                failed -> failure.ifBlank { "A step failed" }
                output == null -> "No output was produced"
                else -> "All steps finished"
            }
        )
    }

    /** Writes pages in [order] into [doc] (both zero-based, order covers every page). */
    private fun applyOrder(doc: com.tom_roush.pdfbox.pdmodel.PDDocument, order: List<Int>) {
        val count = doc.numberOfPages
        val pages = order.filter { it in 0 until count }.map { doc.pages.get(it) }
        if (pages.size != count) return
        for (i in count - 1 downTo 0) doc.pages.remove(i)
        pages.forEach { doc.pages.add(it) }
    }

    companion object {
        const val STATUS_DONE = "done"
        const val STATUS_SKIPPED = "skipped"
        const val STATUS_FAILED = "failed"
    }
}
