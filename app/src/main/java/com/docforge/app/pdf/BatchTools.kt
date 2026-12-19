package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** State of one file inside a batch run. */
enum class BatchFileState { PENDING, RUNNING, DONE, FAILED }

/** Live progress for one file. */
data class BatchProgress(
    val name: String,
    val state: BatchFileState,
    val message: String = ""
)

/** Final counters of a batch run. */
data class BatchSummary(val done: Int, val failed: Int)

/** Input files and the configuration shared by every worker. */
data class BatchInput(val uri: Uri, val name: String)

/**
 * Everything a worker may need. Unused fields are simply ignored, so adding a new operation only
 * needs one more worker instead of a new UI state class.
 */
data class BatchConfig(
    val compression: CompressionPreset = CompressionTools.presets[1],
    val watermark: WatermarkSpec? = null,
    val password: String = "",
    val permissionSet: PermissionSet = PermissionSet.PRINT_COPY
)

/**
 * One batch operation. A worker turns one input file into one output file; the [BatchRunner]
 * handles the file picker, naming, folder creation, progress and failure counting. New operations
 * register themselves in [BatchRegistry] and appear in the Batch screen without other changes.
 */
abstract class BatchWorker {

    abstract val id: String
    abstract val label: String
    abstract val description: String
    abstract val outputExtension: String
    abstract val mimeType: String

    /** True when the worker uses [BatchConfig.password]. */
    open val needsPassword: Boolean get() = false

    /** True when the worker uses [BatchConfig.watermark]. */
    open val needsWatermark: Boolean get() = false

    /** Runs the operation for one file. Throws on failure; the message is shown to the user. */
    abstract fun run(context: Context, source: Uri, output: Uri, config: BatchConfig)

    /** Output file name, for example "report_compressed.pdf". */
    fun outputName(inputName: String, ordinal: Int): String {
        val base = inputName.substringBeforeLast('.').ifBlank { "document_$ordinal" }
        val suffix = when (id) {
            "compress" -> "compressed"
            "watermark" -> "watermarked"
            "text" -> "text"
            "rotate" -> "rotated"
            "encrypt" -> "protected"
            else -> id
        }
        return "${base}_$suffix.$outputExtension"
    }
}

/** Compresses every page image with one preset. */
object CompressWorker : BatchWorker() {
    override val id = "compress"
    override val label = "Compress"
    override val description = "Re-encode page images with the chosen preset"
    override val outputExtension = "pdf"
    override val mimeType = "application/pdf"

    override fun run(context: Context, source: Uri, output: Uri, config: BatchConfig) {
        CompressionTools.compress(
            context, source, output,
            config.compression.dpi, config.compression.quality
        )
    }
}

/** Adds one saved watermark to all pages of every file. */
object WatermarkWorker : BatchWorker() {
    override val id = "watermark"
    override val label = "Watermark"
    override val description = "Apply the saved watermark configuration to every page"
    override val outputExtension = "pdf"
    override val mimeType = "application/pdf"
    override val needsWatermark = true

    override fun run(context: Context, source: Uri, output: Uri, config: BatchConfig) {
        val spec = config.watermark ?: error("Save a watermark first")
        WatermarkTools.apply(context, source, output, spec.copy(pageMode = WatermarkPageMode.ALL))
    }
}

/** Extracts the plain text of every file. */
object TextWorker : BatchWorker() {
    override val id = "text"
    override val label = "Convert to text"
    override val description = "Save a .txt file with the text of every page"
    override val outputExtension = "txt"
    override val mimeType = "text/plain"

    override fun run(context: Context, source: Uri, output: Uri, config: BatchConfig) {
        ConversionTools.exportPlainText(context, source, output)
    }
}

/** Rotates every page of every file 90 degrees clockwise. */
object RotateWorker : BatchWorker() {
    override val id = "rotate"
    override val label = "Rotate"
    override val description = "Turn every page 90 degrees clockwise"
    override val outputExtension = "pdf"
    override val mimeType = "application/pdf"

    override fun run(context: Context, source: Uri, output: Uri, config: BatchConfig) {
        PDDocument.load(
            context.contentResolver.openInputStream(source) ?: error("Cannot open the PDF")
        ).use { doc ->
            for (index in 0 until doc.numberOfPages) {
                PageTools.rotate(doc.pages.get(index), clockwise = true)
            }
            PdfIo.saveToUri(context, doc, output, "rotated")
        }
    }
}

/** Protects every file with the same password and permission preset. */
object EncryptWorker : BatchWorker() {
    override val id = "encrypt"
    override val label = "Password protect"
    override val description = "Encrypt every file with the same password"
    override val outputExtension = "pdf"
    override val mimeType = "application/pdf"
    override val needsPassword = true

    override fun run(context: Context, source: Uri, output: Uri, config: BatchConfig) {
        if (config.password.isBlank()) error("Enter a password")
        EncryptionTools.encrypt(
            context, source, output, config.password,
            config.permissionSet, EncryptionLevel.AES_256
        )
    }
}

/** All operations the Batch screen can offer, in display order. */
object BatchRegistry {
    val workers: List<BatchWorker> = listOf(
        CompressWorker,
        WatermarkWorker,
        TextWorker,
        RotateWorker,
        EncryptWorker
    )

    fun byId(id: String): BatchWorker? = workers.firstOrNull { it.id == id }
}

/**
 * Runs one worker over many files, one file at a time.
 *
 * Files are processed sequentially on the IO dispatcher: converting in parallel would multiply
 * the memory cost of PdfBox and bitmap handling, which is the usual cause of out-of-memory crashes
 * on large batches. Each output is created in the chosen folder with a suffix, so the inputs are
 * never overwritten. A failure on one file never stops the run; it is counted and shown.
 */
object BatchRunner {

    suspend fun run(
        context: Context,
        inputs: List<BatchInput>,
        folder: Uri,
        worker: BatchWorker,
        config: BatchConfig,
        onProgress: (List<BatchProgress>) -> Unit
    ): BatchSummary = withContext(Dispatchers.IO) {
        if (inputs.isEmpty()) error("Choose at least one file")
        val tree = DocumentFile.fromTreeUri(context, folder) ?: error("Cannot open the output folder")
        val progress = inputs.map { BatchProgress(it.name, BatchFileState.PENDING) }.toMutableList()
        onProgress(progress.toList())

        var done = 0
        var failed = 0
        inputs.forEachIndexed { index, input ->
            progress[index] = progress[index].copy(state = BatchFileState.RUNNING)
            onProgress(progress.toList())
            val fileName = worker.outputName(input.name, index + 1)
            val outcome = runCatching {
                tree.findFile(fileName)?.delete()
                val output = tree.createFile(worker.mimeType, fileName)
                    ?: error("Cannot create $fileName")
                worker.run(context, input.uri, output.uri, config)
            }
            if (outcome.isSuccess) {
                done++
                progress[index] = progress[index].copy(
                    state = BatchFileState.DONE,
                    message = fileName
                )
            } else {
                failed++
                progress[index] = progress[index].copy(
                    state = BatchFileState.FAILED,
                    message = outcome.exceptionOrNull()?.message ?: "Failed"
                )
            }
            onProgress(progress.toList())
        }
        BatchSummary(done, failed)
    }
}
