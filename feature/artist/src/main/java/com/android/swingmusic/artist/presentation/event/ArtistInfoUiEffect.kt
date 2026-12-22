package com.android.swingmusic.artist.presentation.event

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGroup

sealed interface ArtistInfoUiEffect {
    data class DownloadTracks(val tracks: List<Track>, val group: DownloadGroup) : ArtistInfoUiEffect
    data class ShowSnackbar(val message: String) : ArtistInfoUiEffect
    data object NavigateBack : ArtistInfoUiEffect
}
