package com.android.swingmusic.profile.presentation.event

internal sealed interface StorageUiEvent {
    data object OnBackClicked : StorageUiEvent
    data object OnClearImageCache : StorageUiEvent
    data class OnDownloadWifiOnlyChanged(val enabled: Boolean) : StorageUiEvent
    data object OnRemoveDownloadsClicked : StorageUiEvent
    data object OnRemoveDownloadsConfirmed : StorageUiEvent
    data object OnRemoveDownloadsDismissed : StorageUiEvent
}
