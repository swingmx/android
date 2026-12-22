package com.android.swingmusic.profile.presentation.state

import androidx.compose.runtime.Immutable

@Immutable
internal data class StorageUiState(
    val imageCacheBytes: Long? = null,
    val isClearing: Boolean = false,

    val downloadedSongs: Int = 0,
    val downloadedBytes: Long = 0L,
    val hasDownloads: Boolean = false,
    val downloadWifiOnly: Boolean = true,
    val showRemoveDownloadsDialog: Boolean = false,
    val isRemovingDownloads: Boolean = false,
)
