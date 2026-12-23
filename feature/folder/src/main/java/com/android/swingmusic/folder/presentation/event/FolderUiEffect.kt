package com.android.swingmusic.folder.presentation.event

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGroup

sealed interface FolderUiEffect {
    data class DownloadTracks(val tracks: List<Track>, val group: DownloadGroup) : FolderUiEffect
    data class ShowMessage(val message: String) : FolderUiEffect
}
