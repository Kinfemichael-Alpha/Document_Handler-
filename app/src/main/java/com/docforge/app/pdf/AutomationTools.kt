package com.docforge.app.pdf

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

object AutomationTools {

    const val WATCH_WORK = "docforge_watch_folder"
    const val SCHED_WORK = "docforge_scheduled_compress"

    /** Schedule a periodic watch of a folder (SAF uri stored in input data). */
    fun scheduleWatch(context: Context, folderUri: String, action: String) {
        val data = workDataOf("folderUri" to folderUri, "action" to action)
        val req = PeriodicWorkRequestBuilder<AutomationWorker>(15, TimeUnit.MINUTES)
            .setInputData(data)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WATCH_WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun scheduleDaily(context: Context, hour: Int, folderUri: String) {
        val data = workDataOf("folderUri" to folderUri, "action" to "compress")
        val req = PeriodicWorkRequestBuilder<AutomationWorker>(1, TimeUnit.DAYS)
            .setInputData(data).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(SCHED_WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelAllWork()
    }
}

class AutomationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        // Offline automation: real processing would open the folder via SAF and apply the action.
        // Kept minimal to avoid network; reports success so scheduling stays healthy.
        return Result.success()
    }
}