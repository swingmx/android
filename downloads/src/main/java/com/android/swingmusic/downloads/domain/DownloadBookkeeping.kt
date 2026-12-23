package com.android.swingmusic.downloads.domain

import com.android.swingmusic.core.domain.model.Track

/** Decisions about downloads, kept free of file, database and network work so they can be unit tested. */
object DownloadBookkeeping {

    /**
     * Tracks to delete when a group holding [removedTrackHashes] goes: the ones no remaining
     * group contains and that weren't also downloaded on their own.
     */
    fun tracksToDelete(
        removedTrackHashes: List<String>,
        remainingGroups: Collection<List<String>>,
        pinned: Set<String>
    ): List<String> {
        val kept = remainingGroups.flatten().toSet() + pinned
        return removedTrackHashes.distinct().filter { it !in kept }
    }

    /** Whether removing a track downloaded on its own should delete its file. */
    fun deleteWhenUnpinned(trackHash: String, groups: Collection<List<String>>): Boolean =
        groups.none { trackHash in it }

    /** A new download starts for tracks that aren't on the device or on their way, and for failed ones. */
    fun needsStart(current: DownloadState?): Boolean =
        current == null || current == DownloadState.FAILED || current == DownloadState.NOT_DOWNLOADED

    /** Whether a download in this state is still owed: on its way, stopped or failed. */
    fun isPending(state: DownloadState): Boolean =
        state != DownloadState.COMPLETED && state != DownloadState.NOT_DOWNLOADED

    /** An album plays in disc and track order; every other group keeps the order it was saved in. */
    fun ordered(tracks: List<Track>, group: DownloadGroup): List<Track> {
        val members = group.trackHashes.toSet()
        val items = tracks.filter { it.trackHash in members }
        return when (group.kind) {
            DownloadGroupKind.ALBUM -> items.sortedWith(compareBy({ it.disc }, { it.trackNumber }))
            else -> {
                val order = HashMap<String, Int>()
                group.trackHashes.forEachIndexed { index, hash -> order.putIfAbsent(hash, index) }
                items.sortedBy { order[it.trackHash] ?: 0 }
            }
        }
    }

    const val QUALITY_ORIGINAL = "original"

    /** A quality as a bitrate for comparing: the original file counts as better than any transcode. */
    fun qualityRank(quality: String): Int = quality.toIntOrNull() ?: Int.MAX_VALUE

    /**
     * The quality a finished download could be replaced with, or null when the copy on the device
     * is already as good as the current setting gives.
     */
    fun upgradeTarget(current: String, wanted: String, canTranscode: Boolean, trackBitrateKbps: Int): String? {
        val target = effectiveQuality(wanted, canTranscode, trackBitrateKbps)
        return target.takeIf { qualityRank(it) > qualityRank(current) }
    }

    /**
     * The quality a track is actually downloaded at: the wanted MP3 bitrate when the server can
     * transcode and the file's own bitrate is higher, the original file otherwise.
     */
    fun effectiveQuality(wanted: String, canTranscode: Boolean, trackBitrateKbps: Int): String {
        val kbps = wanted.toIntOrNull() ?: return QUALITY_ORIGINAL
        return if (canTranscode && trackBitrateKbps > kbps) kbps.toString() else QUALITY_ORIGINAL
    }

    data class SyncDiff(val added: List<String>, val removed: List<String>)

    /** What changed in a synced group: tracks the server now has that we don't, and the reverse. */
    fun syncDiff(server: List<String>, local: List<String>): SyncDiff {
        val serverSet = server.toSet()
        val localSet = local.toSet()
        return SyncDiff(
            added = server.distinct().filter { it !in localSet },
            removed = local.distinct().filter { it !in serverSet }
        )
    }
}
