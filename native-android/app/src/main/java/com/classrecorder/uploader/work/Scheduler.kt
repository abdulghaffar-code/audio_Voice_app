package com.classrecorder.uploader.work

import android.content.Context
import androidx.work.*
import com.classrecorder.uploader.app
import com.classrecorder.uploader.data.UploadRecord
import java.util.concurrent.TimeUnit

object Scheduler {
    fun periodic(context: Context) {
        val work = PeriodicWorkRequestBuilder<ScanWorker>(15, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("periodic-folder-scan", ExistingPeriodicWorkPolicy.KEEP, work)
    }
    fun scan(context: Context, delayed: Boolean = false) {
        val work = OneTimeWorkRequestBuilder<ScanWorker>().setInitialDelay(if (delayed) 45 else 0, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork(if (delayed) "settle-folder-scan" else "manual-folder-scan", ExistingWorkPolicy.KEEP, work)
    }
    fun upload(context: Context, record: UploadRecord, replace: Boolean = false) {
        val config = context.app.settings.value
        if (!config.connected) return
        val work = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf("id" to record.id)).addTag("uploads")
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (config.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(context).enqueueUniqueWork("upload-${record.id}", if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, work)
    }
    suspend fun pending(context: Context, replace: Boolean = false) { context.app.dao.active().forEach { upload(context, it, replace) } }
}
