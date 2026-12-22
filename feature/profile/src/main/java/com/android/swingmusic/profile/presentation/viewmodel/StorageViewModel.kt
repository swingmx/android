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
