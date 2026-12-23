package com.android.swingmusic.downloads.domain

import com.android.swingmusic.core.domain.model.Track

/** Something the user has to see before a group download is queued. */
sealed interface GroupDownloadPrompt {
    data class LargeDownload(val trackCount: Int, val estimatedBytes: Long) : GroupDownloadPrompt

    data object MobileData : GroupDownloadPrompt

    /** Not a question: the download can't start. */
    data class NotEnoughStorage(val estimatedBytes: Long, val freeBytes: Long) : GroupDownloadPrompt
}

/** Checks made before a group download is queued, free of Android so they can be unit tested. */
object DownloadGuard {
    const val LARGE_TRACK_COUNT = 200
    const val LARGE_BYTES = 2L * 1024 * 1024 * 1024
    const val MIN_FREE_BYTES = 500L * 1024 * 1024

    /**
     * Size from each track's bitrate (kbps) and duration (s), since the server gives no file size.
     * [quality] and [canTranscode] are the download quality setting and whether the server honours
     * it: a track that will be transcoded counts at the transcoded bitrate.
     */
    fun estimatedBytes(
        tracks: List<Track>,
        quality: String = DownloadBookkeeping.QUALITY_ORIGINAL,
        canTranscode: Boolean = false
    ): Long = tracks.sumOf { track ->
        val kbps = DownloadBookkeeping.effectiveQuality(quality, canTranscode, track.bitrate).toIntOrNull()
            ?: track.bitrate
        kbps.coerceAtLeast(0).toLong() * 1000 / 8 * track.duration.coerceAtLeast(0)
    }

    /**
     * What to show before downloading, in the order to show it. Too little storage comes alone,
     * since nothing else matters then. Mobile data is only asked about when the Wi-Fi only setting
     * is off: with it on the download simply waits for Wi-Fi.
     */
    fun prompts(
        trackCount: Int,
        estimatedBytes: Long,
        freeBytes: Long,
        metered: Boolean,
        wifiOnly: Boolean
    ): List<GroupDownloadPrompt> {
        if (trackCount == 0) return emptyList()
        if (freeBytes - estimatedBytes < MIN_FREE_BYTES) {
            return listOf(GroupDownloadPrompt.NotEnoughStorage(estimatedBytes, freeBytes))
        }
        return buildList {
            if (trackCount > LARGE_TRACK_COUNT || estimatedBytes > LARGE_BYTES) {
                add(GroupDownloadPrompt.LargeDownload(trackCount, estimatedBytes))
            }
            if (metered && !wifiOnly) add(GroupDownloadPrompt.MobileData)
        }
    }
}
