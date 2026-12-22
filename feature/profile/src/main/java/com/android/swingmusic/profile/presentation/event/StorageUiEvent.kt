package com.android.swingmusic.profile.presentation.event

internal sealed interface StorageUiEvent {
    data object OnBackClicked : StorageUiEvent
    data object OnClearImageCache : StorageUiEvent
    data class OnDownloadWifiOnlyChanged(val enabled: Boolean) : StorageUiEvent
    data object OnRemoveDownloadsClicked : StorageUiEvent
    data object OnRemoveDownloadsConfirmed : StorageUiEvent
    data object OnRemoveDownloadsDismissed : StorageUiEvent
    data object OnDownloadQualityClicked : StorageUiEvent
    data class OnDownloadQualityPicked(val quality: String) : StorageUiEvent
    data object OnDownloadQualityDismissed : StorageUiEvent
    data object OnClearStreamCache : StorageUiEvent
    data object OnStreamCacheLimitClicked : StorageUiEvent
    data class OnStreamCacheLimitPicked(val megabytes: Int) : StorageUiEvent
    data object OnStreamCacheLimitDismissed : StorageUiEvent
}
