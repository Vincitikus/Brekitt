package com.vincitikus.brekitt.data.library

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vincitikus.brekitt.BrekittApp
import com.vincitikus.brekitt.data.util.AppLog
import java.util.concurrent.TimeUnit

/**
 * Finds and fetches the art that is not on the device yet, on Wi-Fi only, since a large library's comes
 * to gigabytes. Android stops it when the Wi-Fi goes and starts it again later.
 */
class CoverWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as BrekittApp).container
        if (!container.settings.current.prefs.autoCovers) return Result.success()
        AppLog.info("Art", "Looking for art ahead of time, attempt ${runAttemptCount + 1}")
        try {
            container.covers.fill()
        } finally {
            container.covers.progress.value.let { AppLog.info("Art", "${if (isStopped) "Stopped by Android" else "Done"}: ${it.done} of ${it.total} there, ${it.failed} not found") }
        }
        return Result.success()
    }

    companion object {
        private const val WorkName = "art"

        fun request(): OneTimeWorkRequest = OneTimeWorkRequestBuilder<CoverWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresStorageNotLow(true).build())
            // When Android stops it, for heat or a lost network, it goes on soon and not hours later.
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
            .build()

        /** Safe to call at any time: one that waits or runs is kept, and takes in new games by itself. */
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(WorkName, ExistingWorkPolicy.KEEP, request())
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WorkName)
        }
    }
}
