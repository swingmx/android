package com.android.swingmusic.library.presentation.state

import androidx.compose.runtime.Immutable
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.domain.DownloadWait
import java.text.NumberFormat
import java.util.Locale

/**
 * A downloaded group with its finished [tracks] in display order. [allTracks] also holds the ones
 * that aren't on the device. [canResume] says some are paused, failed or not downloaded,
 * [isRunning] that some are on their way and [hasPending] that there is something to cancel.
 * [freeableBytes] is the space removing the group gives back.
 */
@Immutable
internal data class DownloadedGroup(
    val group: DownloadGroup,
    val tracks: List<Track> = emptyList(),
    val allTracks: List<Track> = tracks,
    val canResume: Boolean = false,
    val isRunning: Boolean = false,
    val hasPending: Boolean = false,
    val freeableBytes: Long = 0L,
) {
    val trackCount: Int = group.trackHashes.distinct().size

    /** Only groups whose track list can change on the server can follow it. */
    val canSync: Boolean
        get() = group.kind == DownloadGroupKind.PLAYLIST || group.kind == DownloadGroupKind.FAVOURITES

    val subtitle: String
        get() {
            val kind = when (group.kind) {
                DownloadGroupKind.ALBUM -> "Album"
                DownloadGroupKind.PLAYLIST -> "Playlist"
                DownloadGroupKind.FAVOURITES -> "Favourites"
                DownloadGroupKind.FOLDER -> "Folder"
                DownloadGroupKind.ARTIST -> "Artist"
                DownloadGroupKind.MIX -> "Mix"
            }
            val songs = if (tracks.size < trackCount) {
                "${tracks.size} of ${songCountLabel(trackCount)}"
            } else {
                songCountLabel(trackCount)
            }
            return if (group.autoSync) "$kind · $songs · Synced" else "$kind · $songs"
        }
}

@Immutable
internal data class DownloadsUiState(
    val baseUrl: String = "",
    val isLoading: Boolean = true,

    /** Finished downloads: the only ones that can play. */
    val tracks: List<Track> = emptyList(),
    val totalBytes: Long = 0L,
    val groups: List<DownloadedGroup> = emptyList(),
    /** Finished tracks downloaded on their own that no group contains. */
    val looseTracks: List<Track> = emptyList(),
    /** Tracks downloaded on their own that are on their way, stopped or failed. */
    val unfinishedLooseTracks: List<Track> = emptyList(),
    /** By track hash, for every track that is downloaded or on its way. */
    val statuses: Map<String, DownloadStatus> = emptyMap(),

    /** Queued or downloading. */
    val activeCount: Int = 0,
    val pausedCount: Int = 0,
    val failedCount: Int = 0,
    val waitingFor: DownloadWait? = null,

    val openGroupId: String? = null,
    val groupPendingRemoval: DownloadGroup? = null,
    val showRemoveAllDialog: Boolean = false,
    val showCancelAllDialog: Boolean = false,
    /** Favourite changes made from this screen, by track hash; the saved track info isn't updated. */
    val favouriteChanges: Map<String, Boolean> = emptyMap(),
) {
    val openGroup: DownloadedGroup?
        get() = openGroupId?.let { id -> groups.firstOrNull { it.group.id == id } }

    val remainingCount: Int get() = activeCount + pausedCount

    val hasUnfinished: Boolean get() = remainingCount + failedCount > 0

    val isEmpty: Boolean get() = tracks.isEmpty() && groups.isEmpty() && !hasUnfinished

    val summary: String get() = downloadsSummary(tracks.size, totalBytes)
}

internal fun songCountLabel(count: Int): String {
    val formatted = NumberFormat.getIntegerInstance().format(count)
    return if (count == 1) "$formatted song" else "$formatted songs"
}

internal fun downloadsSummary(songCount: Int, totalBytes: Long): String =
    "${songCountLabel(songCount)} · ${formatDownloadSize(totalBytes)}"

internal fun formatDownloadSize(bytes: Long): String {
    val value = bytes.coerceAtLeast(0L).toDouble()
    return when {
        value >= 1024 * 1024 * 1024 -> String.format(Locale.US, "%.1f GB", value / (1024 * 1024 * 1024))
        value >= 1024 * 1024 -> String.format(Locale.US, "%.0f MB", value / (1024 * 1024))
        value >= 1024 -> String.format(Locale.US, "%.0f KB", value / 1024)
        else -> "${value.toLong()} B"
    }
}
