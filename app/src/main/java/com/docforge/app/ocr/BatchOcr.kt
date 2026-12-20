package com.docforge.app.ocr

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.docforge.app.pdf.PdfIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One file of a batch OCR run. */
data class BatchOcrOutcome(val name: String, val success: Boolean, val message: String)

/**
 * OCRs every PDF in a folder and writes one searchable copy per file into an output folder.
 *
 * The recognition itself is the same bundled English model the OCR screen uses; nothing is
 * uploaded. A file that fails does not stop the batch: the reason is collected and reported.
 */
object BatchOcr {

    /** PDF files directly inside [folder], sorted by name. */
    fun pdfsIn(context: Context, folder: Uri): List<DocumentFile> {
        val dir = DocumentFile.fromTreeUri(context, folder) ?: return emptyList()
        return dir.listFiles()
            .filter { it.isFile && (it.name?.endsWith(".pdf", ignoreCase = true) == true) }
            .sortedBy { it.name.orEmpty().lowercase() }
    }

    suspend fun run(
        context: Context,
        inputFolder: Uri,
        outputFolder: Uri,
        onProgress: (done: Int, total: Int, name: String) -> Unit = { _, _, _ -> }
    ): List<BatchOcrOutcome> = withContext(Dispatchers.IO) {
        val files = pdfsIn(context, inputFolder)
        val output = DocumentFile.fromTreeUri(context, outputFolder)
            ?: return@withContext listOf(BatchOcrOutcome("—", false, "Cannot open the output folder."))
        val store = OcrStore(context.applicationContext)
        val results = ArrayList<BatchOcrOutcome>(files.size)
        files.forEachIndexed { index, file ->
            val name = file.name.orEmpty()
            onProgress(index, files.size, name)
            val outcome = runCatching {
                val target = output.createFile("application/pdf", name)
                    ?: error("Cannot create $name in the output folder")
                val pageCount = PdfIo.open(context, file.uri).use { it.numberOfPages }
                val document = OcrEngine.recognizePdf(context, file.uri, (0 until pageCount).toList())
                store.save(file.uri.toString(), document)
                OcrEngine.makeSearchable(context, file.uri, document, target.uri)
                "OCR text added to $pageCount page(s)"
            }
            results += BatchOcrOutcome(
                name = name,
                success = outcome.isSuccess,
                message = outcome.getOrElse { it.message ?: "Unknown error" }
            )
            onProgress(index + 1, files.size, name)
        }
        results
    }
}
