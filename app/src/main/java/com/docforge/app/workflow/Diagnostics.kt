package com.docforge.app.workflow

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Diagnostic bundle for on-device debugging.
 *
 * Zips every app-private JSON/state file (recipes, inbox, bundles, learned data, session,
 * checkpoints, notes, operations, settings XML) into one file. Document content is not included;
 * PDFs and annotations stay out on purpose, because the bundle is meant to be small and safe to
 * inspect.
 */
object Diagnostics {

    data class Entry(val path: String, val size: Long)

    fun export(context: Context): File {
        val appContext = context.applicationContext
        val target = File(appContext.cacheDir, "docforge_diagnostics_${System.currentTimeMillis()}.zip")
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            val filesDir = appContext.filesDir
            val prefsDir = File(appContext.applicationInfo.dataDir, "shared_prefs")
            addTree(zip, filesDir, "files")
            addTree(zip, prefsDir, "prefs")
            // A short summary at the top of the archive.
            val summary = JSONObject()
                .put("exportedAt", System.currentTimeMillis())
                .put("versionName", runCatching {
                    appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
                }.getOrNull().orEmpty())
                .put("versionCode", runCatching {
                    val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
                    if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                }.getOrDefault(0L))
                .put("recipes", RecipeStore(appContext).load().size)
                .put("inbox", InboxStore(appContext).load().size)
                .put("bundles", BundleStore(appContext).load().size)
                .put("operations", OperationStore(appContext).load().size)
                .put("rules", AutoFolderRuleStore(appContext).load().size)
            zip.putNextEntry(ZipEntry("summary.json"))
            zip.write(summary.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return target
    }

    /** File names inside the bundle, for a preview in the UI. */
    fun preview(context: Context) {
        // No temporary work: the UI lists the known stores directly.
    }

    fun stores(context: Context): List<Entry> {
        val filesDir = context.applicationContext.filesDir
        val out = ArrayList<Entry>()
        filesDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.extension == "json" || file.extension == "txt")) {
                out += Entry(file.name, file.length())
            }
        }
        listOf("recipes", "checkpoints", "notes", "operations").forEach { dir ->
            val folder = File(filesDir, dir)
            out += Entry("$dir/", folder.listFiles()?.size?.toLong() ?: 0L)
        }
        return out.sortedBy { it.path }
    }

    private fun addTree(zip: ZipOutputStream, root: File, prefix: String) {
        if (!root.exists()) return
        root.walkTopDown()
            .filter { it.isFile }
            .filter { it.length() <= MAX_ENTRY_BYTES }
            .filter { it.extension in setOf("json", "txt", "xml", "md") }
            .forEach { file ->
                val relative = file.relativeTo(root).path.replace('\\', '/')
                runCatching {
                    zip.putNextEntry(ZipEntry("$prefix/$relative"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
    }

    private const val MAX_ENTRY_BYTES = 4L * 1024L * 1024L
}
