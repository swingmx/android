package com.android.swingmusic.downloads.domain

/** The download state of several tracks taken together, as one download control shows it. */
sealed interface DownloadGroupStatus {
    data object NotDownloaded : DownloadGroupStatus

    /** Something is downloading or waiting its turn. [progress] is 0..1 over all the tracks, or null while nothing has been measured yet. */
    data class InProgress(val progress: Float?) : DownloadGroupStatus

    /**
     * Part of it is on the device and nothing is on its way: it was stopped, or a track was removed
     * or failed. Downloading again fetches the rest. [progress] is 0..1 over all the tracks.
     */
    data class Partial(val progress: Float, val completedCount: Int, val totalCount: Int, val failedCount: Int) :
        DownloadGroupStatus

    data object Downloaded : DownloadGroupStatus

    /** Nothing is on the device or on its way and [failedCount] tracks failed, so downloading again retries them. */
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
    var running = 0
    var paused = 0
    var partProgress = 0f
    var measured = false
    for (hash in trackHashes) {
        val status = statuses[hash] ?: continue
        when (status.state) {
            DownloadState.COMPLETED -> completed++
            DownloadState.FAILED -> failed++
            DownloadState.NOT_DOWNLOADED -> Unit
            DownloadState.QUEUED, DownloadState.DOWNLOADING, DownloadState.PAUSED -> {
                if (status.state == DownloadState.PAUSED) paused++ else running++
                status.progress?.let {
                    partProgress += it.coerceIn(0f, 1f)
                    measured = true
                }
            }
        }
    }
    val progress = ((completed + partProgress) / trackHashes.size).coerceIn(0f, 1f)
    return when {
        completed == trackHashes.size -> DownloadGroupStatus.Downloaded
        running > 0 -> DownloadGroupStatus.InProgress(progress.takeIf { completed > 0 || measured })
        completed > 0 || paused > 0 ->
            DownloadGroupStatus.Partial(progress, completed, trackHashes.size, failed)
        failed > 0 -> DownloadGroupStatus.Failed(failed)
        else -> DownloadGroupStatus.NotDownloaded
    }
}

/** The status of a single track, in the same terms as a group's. */
fun DownloadStatus?.asGroupStatus(): DownloadGroupStatus = when (this?.state) {
    null, DownloadState.NOT_DOWNLOADED -> DownloadGroupStatus.NotDownloaded
    DownloadState.COMPLETED -> DownloadGroupStatus.Downloaded
    DownloadState.FAILED -> DownloadGroupStatus.Failed(1)
    DownloadState.QUEUED, DownloadState.DOWNLOADING ->
        DownloadGroupStatus.InProgress(progress?.coerceIn(0f, 1f))
    DownloadState.PAUSED -> DownloadGroupStatus.Partial(progress?.coerceIn(0f, 1f) ?: 0f, 0, 1, 0)
}
