package com.android.swingmusic.downloads.domain

/** The download state of several tracks taken together, as one download control shows it. */
sealed interface DownloadGroupStatus {
    data object NotDownloaded : DownloadGroupStatus

    /** [progress] is 0..1 over all the tracks, or null while nothing has been measured yet. */
    data class InProgress(val progress: Float?) : DownloadGroupStatus

    data object Downloaded : DownloadGroupStatus

    /** Nothing is on its way and [failedCount] tracks failed, so downloading again retries them. */
    data class Failed(val failedCount: Int) : DownloadGroupStatus
}

/** The status of [trackHashes] taken together. No tracks at all count as not downloaded. */
fun downloadGroupStatus(
    trackHashes: Collection<String>,
    statuses: Map<String, DownloadStatus>
): DownloadGroupStatus {
    if (trackHashes.isEmpty()) return DownloadGroupStatus.NotDownloaded

    var completed = 0
    var failed = 0
    var active = 0
    var runningProgress = 0f
    var measured = false
    for (hash in trackHashes) {
        val status = statuses[hash] ?: continue
        when (status.state) {
            DownloadState.COMPLETED -> completed++
            DownloadState.FAILED -> failed++
            DownloadState.QUEUED, DownloadState.DOWNLOADING, DownloadState.PAUSED -> {
                active++
                status.progress?.let {
                    runningProgress += it.coerceIn(0f, 1f)
                    measured = true
                }
            }
        }
    }

    return when {
        completed == trackHashes.size -> DownloadGroupStatus.Downloaded
        active > 0 -> DownloadGroupStatus.InProgress(
            if (completed > 0 || measured) {
                ((completed + runningProgress) / trackHashes.size).coerceIn(0f, 1f)
            } else {
                null
            }
        )
        failed > 0 -> DownloadGroupStatus.Failed(failed)
        else -> DownloadGroupStatus.NotDownloaded
    }
}

/** The status of a single track, in the same terms as a group's. */
fun DownloadStatus?.asGroupStatus(): DownloadGroupStatus = when (this?.state) {
    null -> DownloadGroupStatus.NotDownloaded
    DownloadState.COMPLETED -> DownloadGroupStatus.Downloaded
    DownloadState.FAILED -> DownloadGroupStatus.Failed(1)
    DownloadState.QUEUED, DownloadState.DOWNLOADING, DownloadState.PAUSED ->
        DownloadGroupStatus.InProgress(progress?.coerceIn(0f, 1f))
}
