package com.android.swingmusic.library.presentation.event

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.QueueSource

internal sealed class DownloadsUiEffect {
    data object NavigateBack : DownloadsUiEffect()
    data class PlayTracks(
        val tracks: List<Track>,
        val startIndex: Int,
        val shuffle: Boolean,
        val source: QueueSource,
    ) : DownloadsUiEffect()

    data class ShowSnackbar(val message: String) : DownloadsUiEffect()
}
