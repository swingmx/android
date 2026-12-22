package com.android.swingmusic.profile.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.profile.domain.ProfileRepository
import com.android.swingmusic.profile.presentation.event.StorageUiEffect
import com.android.swingmusic.profile.presentation.event.StorageUiEvent
import com.android.swingmusic.profile.presentation.state.StorageUiState
import com.android.swingmusic.profile.presentation.util.formatBytes
import com.android.swingmusic.settings.domain.repository.AppSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
internal class StorageViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val downloadRepository: DownloadRepository,
    private val appSettingsRepository: AppSettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StorageUiState())
    val uiState = _uiState.asStateFlow()

    private val _uiEffect = Channel<StorageUiEffect>(capacity = Channel.UNLIMITED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        viewModelScope.launch {
            val size = profileRepository.getImageCacheSize()
            _uiState.update { it.copy(imageCacheBytes = size) }
        }
        viewModelScope.launch {
            downloadRepository.observeTracks().collect { tracks ->
                _uiState.update { state ->
                    state.copy(
                        downloadedSongs = tracks.count { it.state == DownloadState.COMPLETED },
                        hasDownloads = tracks.isNotEmpty()
                    )
                }
            }
        }
        viewModelScope.launch {
            downloadRepository.observeTotalBytes().collect { bytes ->
                _uiState.update { it.copy(downloadedBytes = bytes) }
            }
        }
        viewModelScope.launch {
            appSettingsRepository.downloadWifiOnly.collect { wifiOnly ->
                _uiState.update { it.copy(downloadWifiOnly = wifiOnly) }
            }
        }
        viewModelScope.launch {
            appSettingsRepository.downloadQuality.collect { quality ->
                _uiState.update { it.copy(downloadQuality = quality) }
            }
        }
        viewModelScope.launch {
            downloadRepository.observeCanTranscode().collect { canTranscode ->
                _uiState.update { it.copy(canTranscode = canTranscode) }
            }
        }
        viewModelScope.launch {
            appSettingsRepository.streamCacheMb.collect { megabytes ->
                _uiState.update { it.copy(streamCacheMb = megabytes) }
            }
        }
        viewModelScope.launch {
            // The cache grows while music streams, so the figure is kept fresh while the screen is open.
            while (isActive) {
                val size = downloadRepository.streamCacheBytes()
                _uiState.update { it.copy(streamCacheBytes = size) }
                delay(2_000)
            }
        }
    }

    fun onEvent(event: StorageUiEvent) {
        when (event) {
            StorageUiEvent.OnBackClicked -> _uiEffect.trySend(StorageUiEffect.NavigateBack)
            StorageUiEvent.OnClearImageCache -> clearImageCache()
            is StorageUiEvent.OnDownloadWifiOnlyChanged -> viewModelScope.launch {
                appSettingsRepository.setDownloadWifiOnly(event.enabled)
            }

            StorageUiEvent.OnRemoveDownloadsClicked -> _uiState.update { it.copy(showRemoveDownloadsDialog = true) }
            StorageUiEvent.OnRemoveDownloadsDismissed -> _uiState.update { it.copy(showRemoveDownloadsDialog = false) }
            StorageUiEvent.OnRemoveDownloadsConfirmed -> removeDownloads()
            StorageUiEvent.OnDownloadQualityClicked -> _uiState.update { it.copy(showDownloadQualityDialog = true) }
            StorageUiEvent.OnDownloadQualityDismissed -> _uiState.update { it.copy(showDownloadQualityDialog = false) }
            is StorageUiEvent.OnDownloadQualityPicked -> {
                _uiState.update { it.copy(showDownloadQualityDialog = false) }
                viewModelScope.launch { appSettingsRepository.setDownloadQuality(event.quality) }
            }
            StorageUiEvent.OnClearStreamCache -> clearStreamCache()
            StorageUiEvent.OnStreamCacheLimitClicked -> _uiState.update { it.copy(showStreamCacheLimitDialog = true) }
            StorageUiEvent.OnStreamCacheLimitDismissed -> _uiState.update { it.copy(showStreamCacheLimitDialog = false) }
            is StorageUiEvent.OnStreamCacheLimitPicked -> {
                _uiState.update { it.copy(showStreamCacheLimitDialog = false) }
                viewModelScope.launch { appSettingsRepository.setStreamCacheMb(event.megabytes) }
            }
        }
    }

    private fun removeDownloads() {
        if (_uiState.value.isRemovingDownloads) return
        val freed = _uiState.value.downloadedBytes
        _uiState.update { it.copy(showRemoveDownloadsDialog = false, isRemovingDownloads = true) }
        viewModelScope.launch {
            val message = try {
                downloadRepository.removeAll()
                "Downloads removed · ${formatBytes(freed)} freed"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("Storage").e(e, "Removing downloads failed")
                "Couldn't remove downloads"
            }
            _uiState.update { it.copy(isRemovingDownloads = false) }
            _uiEffect.trySend(StorageUiEffect.ShowSnackBar(message))
        }
    }

    private fun clearStreamCache() {
        if (_uiState.value.isClearingStreamCache) return
        val freed = _uiState.value.streamCacheBytes ?: 0L
        _uiState.update { it.copy(isClearingStreamCache = true) }
        viewModelScope.launch {
            downloadRepository.clearStreamCache()
            val size = downloadRepository.streamCacheBytes()
            _uiState.update { it.copy(isClearingStreamCache = false, streamCacheBytes = size) }
            _uiEffect.trySend(
                StorageUiEffect.ShowSnackBar("Streamed songs cleared · ${formatBytes(freed - size)} freed")
            )
        }
    }

    private fun clearImageCache() {
        if (_uiState.value.isClearing) return
        val freed = _uiState.value.imageCacheBytes ?: 0L
        _uiState.update { it.copy(isClearing = true) }
        viewModelScope.launch {
            profileRepository.clearImageCache()
            val size = profileRepository.getImageCacheSize()
            _uiState.update { it.copy(isClearing = false, imageCacheBytes = size) }
            _uiEffect.trySend(
                StorageUiEffect.ShowSnackBar("Image cache cleared · ${formatBytes(freed - size)} freed")
            )
        }
    }
}
