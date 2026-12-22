package com.android.swingmusic.home.presentation.event

import com.android.swingmusic.core.domain.model.HomeItem
import com.android.swingmusic.core.domain.model.Mix
import com.android.swingmusic.core.domain.model.Track

internal sealed interface HomeUiEvent {
    data object OnRefresh : HomeUiEvent
    data object OnRetry : HomeUiEvent
    data object OnScreenResumed : HomeUiEvent
    data object OnProfileClicked : HomeUiEvent
    data class OnItemClicked(val item: HomeItem) : HomeUiEvent
    data class OnPlayTrackClicked(val track: Track) : HomeUiEvent
    data object OnOpenDownloadsClicked : HomeUiEvent
    data class OnMixDownloadClicked(val mix: Mix) : HomeUiEvent
    data object OnRemoveMixDownloadConfirmed : HomeUiEvent
    data object OnRemoveMixDownloadDismissed : HomeUiEvent
    data object OnStopMixDownloadConfirmed : HomeUiEvent
    data object OnStopMixDownloadDismissed : HomeUiEvent
}
