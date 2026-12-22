package com.android.swingmusic.downloads.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.TrackDownloadOption
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.DownloadStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Outlives screens: a download or removal asked for on a screen finishes after leaving it. */
@Singleton
class DownloadsScope @Inject constructor() :
    CoroutineScope by CoroutineScope(SupervisorJob() + Dispatchers.Default)

/**
 * Download state and actions for any screen that lists tracks, so each screen doesn't have to
 * carry them in its own ViewModel.
 */
@HiltViewModel
class TrackDownloadsViewModel @Inject constructor(
    private val downloadRepository: DownloadRepository,
    private val downloadsScope: DownloadsScope
) : ViewModel() {

    /** Status by track hash. */
    val statuses: StateFlow<Map<String, DownloadStatus>> = downloadRepository.observeStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun download(track: Track) {
        downloadsScope.launch { downloadRepository.download(listOf(track)) }
    }

    fun download(tracks: List<Track>, group: DownloadGroup) {
        downloadsScope.launch { downloadRepository.download(tracks, group) }
    }

    fun remove(trackHash: String) {
        downloadsScope.launch { downloadRepository.remove(trackHash) }
    }

    fun removeGroup(groupId: String) {
        downloadsScope.launch { downloadRepository.removeGroup(groupId) }
    }
}

/** The menu item to offer for a track in this download state. */
fun DownloadStatus?.toMenuOption(): TrackDownloadOption = when (this?.state) {
    null, DownloadState.FAILED -> TrackDownloadOption.Download
    DownloadState.COMPLETED -> TrackDownloadOption.RemoveDownload
    DownloadState.QUEUED, DownloadState.DOWNLOADING, DownloadState.PAUSED -> TrackDownloadOption.CancelDownload
}
