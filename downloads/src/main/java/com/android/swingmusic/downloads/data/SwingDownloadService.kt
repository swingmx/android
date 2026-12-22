package com.android.swingmusic.downloads.data

import android.app.Notification
import android.app.PendingIntent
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
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    // Android 15 limits how long a data sync service may run in a day and expects it to stop when told.
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    private companion object {
        const val NOTIFICATION_ID = 4164
        const val CHANNEL_ID = "downloads"
    }
}
