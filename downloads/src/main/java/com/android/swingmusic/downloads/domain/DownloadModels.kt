package com.android.swingmusic.downloads.domain

import com.android.swingmusic.core.domain.model.Track

enum class DownloadState { QUEUED, DOWNLOADING, COMPLETED, FAILED, PAUSED }

enum class DownloadFailure { NOT_FOUND, NO_SPACE, UNAUTHORIZED, UNKNOWN }

/** [progress] is 0..1 while downloading, or null when the size isn't known. */
data class DownloadStatus(
    val state: DownloadState,
    val progress: Float? = null,
    val failure: DownloadFailure? = null
)

enum class DownloadWait { NETWORK, WIFI }

enum class DownloadGroupKind { ALBUM, PLAYLIST, FAVOURITES, FOLDER, ARTIST, MIX }

/** Something downloaded as a whole. [trackHashes] are in the order the group shows them. */
data class DownloadGroup(
    val id: String,
    val kind: DownloadGroupKind,
    val name: String,
    val image: String,
    val trackHashes: List<String> = emptyList(),
    val autoSync: Boolean = false,
    val snapshot: String? = null
) {
    companion object {
        const val FAVOURITES_ID = "favourites"
        fun albumId(albumHash: String) = "album:$albumHash"
        fun playlistId(playlistId: String) = "playlist:$playlistId"
        fun folderId(path: String) = "folder:$path"
        fun artistId(artistHash: String) = "artist:$artistHash"
        fun mixId(mixId: String) = "mix:$mixId"
    }
}

data class DownloadedTrack(
    val track: Track,
    val state: DownloadState,
    val bytes: Long,
    val pinned: Boolean,
    val quality: String,
    val failure: DownloadFailure?
)
