package com.android.swingmusic.home.presentation.event

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.QueueSource
import com.android.swingmusic.downloads.domain.DownloadGroup

internal sealed class HomeUiEffect {
    data class NavigateToAlbum(val albumHash: String) : HomeUiEffect()
    data class NavigateToArtist(val artistHash: String) : HomeUiEffect()
    data class NavigateToPlaylist(val playlistId: String) : HomeUiEffect()
    data class NavigateToFolder(val name: String, val path: String) : HomeUiEffect()
    data class PlayTracks(val tracks: List<Track>, val source: QueueSource) : HomeUiEffect()
    data class ShowSnackBar(val message: String) : HomeUiEffect()
    data object NavigateToProfile : HomeUiEffect()
    data object NavigateToDownloads : HomeUiEffect()
    data class DownloadTracks(val tracks: List<Track>, val group: DownloadGroup) : HomeUiEffect()
    data class RemoveDownload(val groupId: String) : HomeUiEffect()
    data class StopDownload(val groupId: String) : HomeUiEffect()
    data class ResumeDownload(val groupId: String) : HomeUiEffect()
}
