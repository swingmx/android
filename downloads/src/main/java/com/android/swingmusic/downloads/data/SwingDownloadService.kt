package com.android.swingmusic.downloads.data

import android.app.Notification
import android.app.PendingIntent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadService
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

    // Nothing restarts downloads in the background; they continue when the app is next opened.
    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        val remaining = downloads.count {
            it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_QUEUED ||
                it.state == Download.STATE_RESTARTING
        }
        val message = when (remaining) {
            0 -> null
            1 -> "1 track left"
            else -> "$remaining tracks left"
        }
        val contentIntent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(
                this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
        return DownloadNotificationHelper(this, CHANNEL_ID).buildProgressNotification(
            this,
            android.R.drawable.stat_sys_download,
            contentIntent,
            message,
            downloads,
            notMetRequirements
        )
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
