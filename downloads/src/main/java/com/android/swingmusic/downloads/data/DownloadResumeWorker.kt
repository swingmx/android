package com.android.swingmusic.downloads.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.android.swingmusic.downloads.domain.DownloadRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * Carries downloads on after the app is closed. The system runs it when the network the user
 * allows is there; it wakes the app's download engine, which picks up whatever is unfinished,
 * and stays until that is done or its time is up, in which case it asks to be run again.
 */
class DownloadResumeWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun downloadRepository(): DownloadRepository
    }

    override suspend fun doWork(): Result {
        val repository = EntryPointAccessors
            .fromApplication(applicationContext, Dependencies::class.java)
            .downloadRepository()
        val finished = withTimeoutOrNull(MAX_RUN_MS) { repository.awaitDownloadsFinished() } != null
        return if (finished) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "downloads-resume"

        // Background work may run for ten minutes at a time; stop a little short of that.
        private const val MAX_RUN_MS = 9 * 60 * 1000L

        /** [replace] swaps work already waiting, for when the network it should wait for changed. */
        fun schedule(context: Context, wifiOnly: Boolean, replace: Boolean) {
            val request = OneTimeWorkRequestBuilder<DownloadResumeWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
