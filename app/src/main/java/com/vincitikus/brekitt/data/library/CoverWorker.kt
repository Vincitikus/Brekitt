package com.vincitikus.brekitt.data.library

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vincitikus.brekitt.BrekittApp

/**
 * Finds and fetches the art that is not on the device yet, on Wi-Fi only, since a large library's comes
 * to gigabytes. Android stops it when the Wi-Fi goes and starts it again later.
 */
class CoverWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as BrekittApp).container
        if (container.settings.current.prefs.autoCovers) container.covers.fill()
        return Result.success()
    }

    companion object {
        private const val WorkName = "covers"

        fun request(): OneTimeWorkRequest = OneTimeWorkRequestBuilder<CoverWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).setRequiresStorageNotLow(true).build())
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
