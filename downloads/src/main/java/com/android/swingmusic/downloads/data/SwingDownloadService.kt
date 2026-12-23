package com.android.swingmusic.downloads.data

import android.app.Notification
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.presentation.DownloadsScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.media3.exoplayer.scheduler.Scheduler
import com.android.swingmusic.downloads.R
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Keeps the app alive while downloads run and shows their progress. */
@AndroidEntryPoint
@OptIn(UnstableApi::class)
class SwingDownloadService : DownloadService(
    NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    CHANNEL_ID,
    R.string.downloads_channel_name,
    R.string.downloads_channel_description
) {
    @Inject
    lateinit var engine: Lazy<DownloadEngine>

    override fun getDownloadManager(): DownloadManager = engine.get().downloadManager

    // Restarting after the app is closed is done by DownloadResumeWorker, not a Media3 scheduler.
    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        val running = downloads.filter { it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_RESTARTING }
        val remaining = running.size + downloads.count { it.state == Download.STATE_QUEUED }
        val current = running.firstOrNull()?.request?.data?.toString(Charsets.UTF_8).orEmpty()
        val title = when {
            notMetRequirements and Requirements.NETWORK_UNMETERED != 0 -> "Waiting for Wi-Fi"
            notMetRequirements != 0 -> "Waiting for network"
            current.isNotEmpty() -> "Downloading • $current"
            else -> "Downloading"
        }
        val percents = running.map { it.percentDownloaded }.filter { it >= 0f }
        val contentIntent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(
                this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(
                when (remaining) {
                    0 -> null
                    1 -> "1 track remaining"
                    else -> "$remaining tracks remaining"
                }
            )
            .setProgress(100, percents.takeIf { it.isNotEmpty() }?.average()?.toInt() ?: 0, percents.isEmpty())
            .setContentIntent(contentIntent)
            .addAction(0, "Pause", actionIntent(this, DownloadActionReceiver.ACTION_PAUSE))
            .addAction(0, "Cancel", actionIntent(this, DownloadActionReceiver.ACTION_CANCEL))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    // Android 15 limits how long a data sync service may run in a day and expects it to stop when told.
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    companion object {
        private const val NOTIFICATION_ID = 4164
        const val PAUSED_NOTIFICATION_ID = 4165
        private const val CHANNEL_ID = "downloads"

        private fun actionIntent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, DownloadActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        /** Stands in for the progress notification while downloads are paused, so they can be resumed from there. */
        @SuppressLint("MissingPermission")
        fun showPaused(context: Context, remaining: Int) {
            val notifications = NotificationManagerCompat.from(context)
            if (remaining <= 0 || !notifications.areNotificationsEnabled()) return
            val contentIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                PendingIntent.getActivity(
                    context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            }
            notifications.notify(
                PAUSED_NOTIFICATION_ID,
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Downloads paused")
                    .setContentText(if (remaining == 1) "1 track remaining" else "$remaining tracks remaining")
                    .setContentIntent(contentIntent)
                    .addAction(0, "Resume", actionIntent(context, DownloadActionReceiver.ACTION_RESUME))
                    .addAction(0, "Cancel", actionIntent(context, DownloadActionReceiver.ACTION_CANCEL))
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .build()
            )
        }
    }
}

/** The Pause, Resume and Cancel buttons of the download notifications. */
@AndroidEntryPoint
class DownloadActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var repository: DownloadRepository

    @Inject
    lateinit var scope: DownloadsScope

    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_PAUSE -> {
                        repository.pauseAll()
                        val remaining = repository.observeTracks().first().count { it.state == DownloadState.PAUSED }
                        SwingDownloadService.showPaused(context.applicationContext, remaining)
                    }
                    ACTION_RESUME -> repository.resumeAll()
                    ACTION_CANCEL -> repository.cancelPending()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DOWNLOADS").e(e, "Download notification action failed")
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.android.swingmusic.downloads.PAUSE"
        const val ACTION_RESUME = "com.android.swingmusic.downloads.RESUME"
        const val ACTION_CANCEL = "com.android.swingmusic.downloads.CANCEL"
    }
}
