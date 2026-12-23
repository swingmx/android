package com.android.swingmusic.downloads.data

import com.android.swingmusic.downloads.domain.DownloadRepository
import android.content.Context
import android.net.ConnectivityManager
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGuard
import com.android.swingmusic.downloads.domain.GroupDownloadPrompt
import com.android.swingmusic.settings.domain.repository.AppSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/** Reads what [DownloadGuard] needs from the device: free space, the network and the Wi-Fi only setting. */
class DownloadPrecheck @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSettingsRepository: AppSettingsRepository,
    private val downloadRepository: DownloadRepository
) {
    /** What to show before downloading [tracks], which should be only the ones still to fetch. */
    suspend fun prompts(tracks: List<Track>): List<GroupDownloadPrompt> = DownloadGuard.prompts(
        trackCount = tracks.size,
        estimatedBytes = DownloadGuard.estimatedBytes(
            tracks = tracks,
            quality = appSettingsRepository.downloadQuality.first(),
            canTranscode = downloadRepository.observeCanTranscode().first()
        ),
        freeBytes = freeBytes(),
        metered = isMetered(),
        wifiOnly = appSettingsRepository.downloadWifiOnly.first()
    )

    private suspend fun freeBytes(): Long = withContext(Dispatchers.IO) {
        context.noBackupFilesDir.usableSpace
    }

    private fun isMetered(): Boolean = try {
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true
    } catch (e: SecurityException) {
        Timber.tag("DownloadPrecheck").e(e, "Can't read the network state")
        false
    }
}
