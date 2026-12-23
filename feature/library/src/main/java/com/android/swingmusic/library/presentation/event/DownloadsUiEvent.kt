package com.android.swingmusic.library.presentation.event

internal sealed interface DownloadsUiEvent {
    data object OnBackClicked : DownloadsUiEvent
    data object OnPlayAllClicked : DownloadsUiEvent
    data object OnShuffleAllClicked : DownloadsUiEvent
    data class OnLooseTrackClicked(val index: Int) : DownloadsUiEvent
    data class OnToggleTrackFavourite(val trackHash: String, val isFavourite: Boolean) : DownloadsUiEvent

    data class OnGroupClicked(val groupId: String) : DownloadsUiEvent
    data object OnGroupPlayClicked : DownloadsUiEvent
    data object OnGroupShuffleClicked : DownloadsUiEvent
    data class OnGroupTrackClicked(val index: Int) : DownloadsUiEvent
    data class OnResumeGroupClicked(val groupId: String) : DownloadsUiEvent
    data class OnPauseGroupClicked(val groupId: String) : DownloadsUiEvent
    data class OnCancelGroupPendingClicked(val groupId: String) : DownloadsUiEvent
    data class OnRemoveGroupClicked(val groupId: String) : DownloadsUiEvent
    data object OnRemoveGroupConfirmed : DownloadsUiEvent
    data class OnGroupSyncChanged(val groupId: String, val enabled: Boolean) : DownloadsUiEvent

    data object OnRemoveAllClicked : DownloadsUiEvent
    data object OnRemoveAllConfirmed : DownloadsUiEvent
    data object OnDialogDismissed : DownloadsUiEvent

    data object OnPauseAllClicked : DownloadsUiEvent
    data object OnResumeAllClicked : DownloadsUiEvent
    data object OnRetryFailedClicked : DownloadsUiEvent
    data object OnCancelAllClicked : DownloadsUiEvent
    data object OnCancelAllConfirmed : DownloadsUiEvent
}
