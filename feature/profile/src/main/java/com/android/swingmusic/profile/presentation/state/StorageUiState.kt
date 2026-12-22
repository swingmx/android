package com.android.swingmusic.profile.presentation.state

import androidx.compose.runtime.Immutable

@Immutable
internal data class StorageUiState(
    val imageCacheBytes: Long? = null,
    val isClearing: Boolean = false,

    val downloadedSongs: Int = 0,
    val downloadedBytes: Long = 0L,
    val hasDownloads: Boolean = false,
    val downloadWifiOnly: Boolean = false,
    val canTranscode: Boolean = false,
    val downloadQuality: String = "original",
    val showDownloadQualityDialog: Boolean = false,
    val streamCacheBytes: Long? = null,
    val streamCacheMb: Int = 500,
    val isClearingStreamCache: Boolean = false,
    val showStreamCacheLimitDialog: Boolean = false,
    val showRemoveDownloadsDialog: Boolean = false,
    val isRemovingDownloads: Boolean = false,
)
