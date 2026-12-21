package com.docforge.app.workflow

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.docforge.app.MainActivity
import com.docforge.app.ocr.OcrEngine
import com.docforge.app.pdf.CompressionTools
import com.docforge.app.pdf.ConversionTools
import com.docforge.app.pdf.PdfIo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Long operations that keep running when the user leaves the screen. */
enum class OperationKind(val key: String, val label: String) {
    COMPRESS("compress", "Compress"),
    OCR("ocr", "OCR"),
    CONVERT("convert", "Convert"),
    RECIPE("recipe", "Recipe"),
    BUNDLE("bundle", "Bundle export");

    companion object {
        fun fromKey(key: String?): OperationKind? = entries.firstOrNull { it.key == key }
    }
}

/** One background operation, as shown in the operation history. */
data class OperationRecord(
    val id: String,
    val kindKey: String,
    val title: String,
    val sourceUri: String,
    val sourceName: String,
    val status: String,
    val progress: Int = 0,
    val message: String = "",
    val startedAt: Long = System.currentTimeMillis(),
    val finishedAt: Long = 0L,
    val outputPath: String = "",
    val payload: Map<String, String> = emptyMap()
) {
    val kind: OperationKind? get() = OperationKind.fromKey(kindKey)
    val running: Boolean get() = status == STATUS_QUEUED || status == STATUS_RUNNING
    val outputFile: File? get() = outputPath.takeIf { it.isNotBlank() }?.let { File(it) }

    fun toJson(): JSONObject {
        val p = JSONObject()
        payload.forEach { (key, value) -> p.put(key, value) }
        return JSONObject()
            .put("id", id)
            .put("kind", kindKey)
            .put("title", title)
            .put("sourceUri", sourceUri)
            .put("sourceName", sourceName)
            .put("status", status)
            .put("progress", progress)
            .put("message", message)
            .put("startedAt", startedAt)
            .put("finishedAt", finishedAt)
            .put("outputPath", outputPath)
            .put("payload", p)
    }

    companion object {
        const val STATUS_QUEUED = "queued"
        const val STATUS_RUNNING = "running"
        const val STATUS_DONE = "completed"
        const val STATUS_FAILED = "failed"
        const val STATUS_CANCELLED = "cancelled"

        fun fromJson(o: JSONObject): OperationRecord {
            val payload = HashMap<String, String>()
            o.optJSONObject("payload")?.let { p ->
                for (key in p.keys()) payload[key] = p.optString(key)
            }
            return OperationRecord(
                id = o.optString("id"),
                kindKey = o.optString("kind"),
                title = o.optString("title"),
                sourceUri = o.optString("sourceUri"),
                sourceName = o.optString("sourceName"),
                status = o.optString("status"),
                progress = o.optInt("progress"),
                message = o.optString("message"),
                startedAt = o.optLong("startedAt"),
                finishedAt = o.optLong("finishedAt"),
                outputPath = o.optString("outputPath"),
                payload = payload
            )
        }
    }
}

/** Operation history and pending queue: files/operations.json. */
class OperationStore(context: Context) {

    private val appContext = context.applicationContext

    private val file: File
        get() = File(appContext.filesDir, "operations.json")

    fun load(): List<OperationRecord> {
        val raw = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { OperationRecord.fromJson(it) }
            }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<OperationRecord>) {
        val array = JSONArray()
        list.take(MAX_RECORDS).forEach { array.put(it.toJson()) }
        runCatching { file.writeText(array.toString()) }
    }

    fun upsert(record: OperationRecord) {
        save(load().filterNot { it.id == record.id } + record)
    }

    fun byId(id: String): OperationRecord? = load().firstOrNull { it.id == id }

    fun clearFinished() {
        save(load().filter { it.running })
    }

    fun clearAll() {
        save(emptyList())
    }

    private companion object {
        const val MAX_RECORDS = 100
    }
}

/**
 * Queues long operations on WorkManager, so they outlive the screen and the process.
 *
 * Results are written to app storage: files/operations/<id>.<ext>. The history screen lets the
 * user save or share them later. Progress and a Cancel button are shown in a notification.
 */
object OperationQueue {

    const val CHANNEL_ID = "docforge_operations"

    fun enqueue(
        context: Context,
        kind: OperationKind,
        title: String,
        sourceUri: String,
        sourceName: String,
        payload: Map<String, String> = emptyMap()
    ): String {
        val id = UUID.randomUUID().toString()
        val record = OperationRecord(
            id = id,
            kindKey = kind.key,
            title = title,
            sourceUri = sourceUri,
            sourceName = sourceName,
            status = OperationRecord.STATUS_QUEUED,
            payload = payload
        )
        OperationStore(context).upsert(record)
        schedule(context, record)
        return id
    }

    fun schedule(context: Context, record: OperationRecord) {
        val payloadJson = JSONObject()
        record.payload.forEach { (key, value) -> payloadJson.put(key, value) }
        val data = Data.Builder()
            .putString("id", record.id)
            .putString("kind", record.kindKey)
            .putString("title", record.title)
            .putString("sourceUri", record.sourceUri)
            .putString("sourceName", record.sourceName)
            .putString("payload", payloadJson.toString())
            .build()
        val request = OneTimeWorkRequestBuilder<OperationWorker>()
            .setInputData(data)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueue(request)
    }

    fun cancel(context: Context, id: String) {
        context.applicationContext.let { app ->
            WorkManager.getInstance(app).cancelAllWorkByTag(TAG)
        }
        val store = OperationStore(context)
        store.byId(id)?.let {
            store.upsert(it.copy(status = OperationRecord.STATUS_CANCELLED, finishedAt = System.currentTimeMillis()))
        }
    }

    /**
     * Called at app start: work that was running when the process died is queued again. WorkManager
     * normally resumes on its own; this also repairs records that were left in the running state.
     */
    fun resumePending(context: Context) {
        val store = OperationStore(context)
        val pending = store.load().filter { it.status == OperationRecord.STATUS_QUEUED }
        pending.forEach { record ->
            val result = WorkManager.getInstance(context).getWorkInfosByTag(TAG).get()
            val alive = result.any { it.state == androidx.work.WorkInfo.State.RUNNING || it.state == androidx.work.WorkInfo.State.ENQUEUED }
            if (!alive) schedule(context, record)
        }
        store.save(
            store.load().map {
                if (it.status == OperationRecord.STATUS_RUNNING &&
                    System.currentTimeMillis() - it.startedAt > STALE_MS
                ) {
                    it.copy(status = OperationRecord.STATUS_QUEUED)
                } else {
                    it
                }
            }
        )
    }

    const val TAG = "docforge_operation"
    private const val STALE_MS = 60_000L

    fun notification(context: Context, record: OperationRecord): Notification {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancel = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, OperationCancelReceiver::class.java).putExtra("id", record.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle("DocForge · ${record.title}")
            .setContentText(record.message.ifBlank { record.kind?.label ?: "Working" })
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(record.running)
            .setProgress(100, record.progress.coerceIn(0, 100), record.progress == 0)
            .addAction(0, "Cancel", cancel)
            .setContentIntent(open)
            .build()
    }
}

/** Cancels the operation whose notification button was pressed. */
class OperationCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        OperationQueue.cancel(context, id)
    }
}

/**
 * Runs one queued operation. The result goes to files/operations, and the record is updated on
 * every step so the history is accurate even when the app was killed.
 */
class OperationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString("id") ?: return@withContext Result.failure()
        val kind = OperationKind.fromKey(inputData.getString("kind")) ?: return@withContext Result.failure()
        val title = inputData.getString("title").orEmpty()
        val sourceUri = inputData.getString("sourceUri").orEmpty()
        val sourceName = inputData.getString("sourceName").orEmpty()
        val payload = runCatching {
            JSONObject(inputData.getString("payload") ?: "{}")
        }.getOrDefault(JSONObject())
        val payloadMap = HashMap<String, String>()
        payload.keys().forEach { key -> payloadMap[key] = payload.optString(key) }

        val store = OperationStore(applicationContext)
        val record = store.byId(id) ?: OperationRecord(
            id = id,
            kindKey = kind.key,
            title = title,
            sourceUri = sourceUri,
            sourceName = sourceName,
            status = OperationRecord.STATUS_QUEUED,
            payload = payloadMap
        )
        var current = record.copy(status = OperationRecord.STATUS_RUNNING, startedAt = System.currentTimeMillis())
        store.upsert(current)
        setForeground(foreground(current))

        val outputDir = File(applicationContext.filesDir, "operations").apply { if (!exists()) mkdirs() }

        fun update(progress: Int, message: String) {
            current = current.copy(progress = progress, message = message)
            store.upsert(current)
            runCatching {
                val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, OperationQueue.notification(applicationContext, current))
            }
        }

        try {
            val result = when (kind) {
                OperationKind.COMPRESS -> {
                    val source = Uri.parse(sourceUri)
                    val preset = CompressionTools.presets.firstOrNull { it.key == payloadMap["preset"] }
                        ?: CompressionTools.presets[1]
                    val out = File(outputDir, "$id.pdf")
                    update(15, "Compressing")
                    val result = CompressionTools.compress(applicationContext, source, Uri.fromFile(out), preset.dpi, preset.quality)
                    update(95, com.docforge.app.pdf.formatBytes(result.afterBytes))
                    Triple(out.absolutePath, "Compressed to " + com.docforge.app.pdf.formatBytes(result.afterBytes), true)
                }
                OperationKind.OCR -> {
                    val source = Uri.parse(sourceUri)
                    update(10, "Reading pages")
                    val count = PdfIo.open(applicationContext, source).use { it.numberOfPages }
                    if (count == 0) error("The document has no pages")
                    val ocr = OcrEngine.recognizePdf(applicationContext, source, (0 until count).toList()) { done, total ->
                        val percent = 10 + (done * 80 / total.coerceAtLeast(1))
                        update(percent, "Page $done of $total")
                    }
                    val out = File(outputDir, "$id.pdf")
                    val written = OcrEngine.makeSearchable(applicationContext, source, ocr, Uri.fromFile(out))
                    Triple(out.absolutePath, "$written page(s) with a text layer", true)
                }
                OperationKind.CONVERT -> {
                    val source = Uri.parse(sourceUri)
                    val format = payloadMap["format"] ?: "text"
                    val extension = when (format) {
                        "markdown" -> "md"
                        "html" -> "html"
                        else -> "txt"
                    }
                    val out = File(outputDir, "$id.$extension")
                    val base = sourceName.removeSuffix(".pdf")
                    update(20, "Extracting text")
                    val pages = when (format) {
                        "markdown" -> ConversionTools.exportMarkup(applicationContext, source, Uri.fromFile(out), true, base)
                        "html" -> ConversionTools.exportMarkup(applicationContext, source, Uri.fromFile(out), false, base)
                        else -> ConversionTools.exportPlainText(applicationContext, source, Uri.fromFile(out))
                    }
                    Triple(out.absolutePath, "$pages page(s) converted", true)
                }
                OperationKind.RECIPE -> {
                    val recipeId = payloadMap["recipeId"].orEmpty()
                    val recipe = RecipeStore(applicationContext).byId(recipeId)
                        ?: error("The recipe was deleted")
                    update(5, "Running ${recipe.name}")
                    val result = RecipeRunner(applicationContext).run(
                        recipe = recipe,
                        source = Uri.parse(sourceUri),
                        sourceName = sourceName,
                        onStep = { index, total, label ->
                            update(
                                (5 + index * 90 / total.coerceAtLeast(1)).coerceIn(0, 99),
                                "Step $index: $label"
                            )
                        }
                    )
                    val file = result.outputFile ?: error(result.message)
                    val target = File(outputDir, "$id." + file.extension.ifBlank { "pdf" })
                    file.copyTo(target, overwrite = true)
                    RecipeStore(applicationContext).recordRun(recipe)
                    Triple(target.absolutePath, result.message, result.success)
                }
                OperationKind.BUNDLE -> {
                    val bundleId = payloadMap["bundleId"].orEmpty()
                    val bundle = BundleStore(applicationContext).byId(bundleId)
                        ?: error("The bundle was deleted")
                    update(20, "Building ${bundle.name}")
                    val out = File(outputDir, "$id.pdf")
                    BundleBuilder.build(applicationContext, bundle, Uri.fromFile(out))
                    Triple(out.absolutePath, "${bundle.docs.size} document(s)", true)
                }
            }
            current = current.copy(
                status = if (result.third) OperationRecord.STATUS_DONE else OperationRecord.STATUS_FAILED,
                progress = 100,
                message = result.second,
                outputPath = result.first,
                finishedAt = System.currentTimeMillis()
            )
            store.upsert(current)
            if (result.third) Result.success() else Result.failure()
        } catch (e: Exception) {
            current = current.copy(
                status = OperationRecord.STATUS_FAILED,
                message = e.message ?: "The operation failed",
                finishedAt = System.currentTimeMillis()
            )
            store.upsert(current)
            Result.failure()
        } finally {
            runCatching {
                val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, OperationQueue.notification(applicationContext, current))
            }
        }
    }

    private fun foreground(record: OperationRecord): ForegroundInfo {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(OperationQueue.CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        OperationQueue.CHANNEL_ID,
                        "Background operations",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply { description = "Progress for long document operations" }
                )
            }
        }
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(
                NOTIFICATION_ID,
                OperationQueue.notification(context, record),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, OperationQueue.notification(context, record))
        }
    }

    private companion object {
        const val NOTIFICATION_ID = 4711
    }
}
