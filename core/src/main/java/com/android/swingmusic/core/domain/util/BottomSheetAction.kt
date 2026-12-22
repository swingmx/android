package com.android.swingmusic.core.domain.util

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.model.TrackArtist

sealed class BottomSheetAction {
    data object GotoAlbum : BottomSheetAction()
    data class OpenArtistsDialog(val artists: List<TrackArtist>) : BottomSheetAction()
    data object PlayNext : BottomSheetAction()
    data object AddToQueue : BottomSheetAction()
    data object AddToPlaylist : BottomSheetAction()
    data object RemoveFromPlaylist : BottomSheetAction()
    data object RemoveFromQueue : BottomSheetAction()
    data class GotoFolder(val name: String, val path: String) : BottomSheetAction()
    data object Download : BottomSheetAction()
    /** Also cancels a download that hasn't finished. */
    data object RemoveDownload : BottomSheetAction()
    /** Replaces the downloaded copy with a better one. */
    data object UpgradeDownload : BottomSheetAction()
}

/** What a track's menu offers for downloading, given where its download stands. */
enum class TrackDownloadOption { Download, ResumeDownload, CancelDownload, RemoveDownload }
