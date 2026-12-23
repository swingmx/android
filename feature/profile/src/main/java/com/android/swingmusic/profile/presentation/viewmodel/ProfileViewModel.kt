package com.android.swingmusic.profile.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.auth.data.avatar.AvatarStore
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.profile.domain.AppVersionProvider
import com.android.swingmusic.profile.domain.ProfileRepository
import com.android.swingmusic.profile.presentation.event.ProfileUiEffect
import com.android.swingmusic.profile.presentation.event.ProfileUiEvent
import com.android.swingmusic.profile.presentation.state.ProfileUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
internal class ProfileViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val avatarStore: AvatarStore,
    private val downloadRepository: DownloadRepository,
    appVersion: AppVersionProvider
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState(appVersion = appVersion.get()))
    val uiState = _uiState.asStateFlow()

    private val _uiEffect = Channel<ProfileUiEffect>(capacity = Channel.UNLIMITED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        viewModelScope.launch {
            avatarStore.avatar.collect { avatar -> updateUiState { copy(avatarModel = avatar.model) } }
        }
        viewModelScope.launch {
            combine(downloadRepository.observeTracks(), downloadRepository.observeGroups()) { tracks, groups ->
                tracks.isNotEmpty() || groups.isNotEmpty()
            }.collect { hasDownloads -> updateUiState { copy(hasDownloads = hasDownloads) } }
        }
        loadUser()
        loadStats()
        loadServerVersion()
    }

    fun onEvent(event: ProfileUiEvent) {
        when (event) {
            ProfileUiEvent.OnBackClicked -> _uiEffect.trySend(ProfileUiEffect.NavigateBack)
            ProfileUiEvent.OnCopyServerClicked -> {
                val url = _uiState.value.baseUrl.trimEnd('/')
                if (url.isNotEmpty()) _uiEffect.trySend(ProfileUiEffect.CopyToClipboard(url))
            }

            ProfileUiEvent.OnAvatarClicked -> {
                // No photo yet: the only useful action is picking one.
                if (_uiState.value.avatarModel == null) _uiEffect.trySend(ProfileUiEffect.OpenPhotoPicker)
                else updateUiState { copy(showPhotoViewer = true) }
            }

            ProfileUiEvent.OnChangePhoto -> {
                updateUiState { copy(showPhotoViewer = false) }
                _uiEffect.trySend(ProfileUiEffect.OpenPhotoPicker)
            }

            ProfileUiEvent.OnRemovePhoto -> {
                updateUiState { copy(showPhotoViewer = false) }
                viewModelScope.launch {
                    avatarStore.remove()
                    _uiEffect.trySend(ProfileUiEffect.ShowPhotoRemoved)
                }
            }

            ProfileUiEvent.OnPhotoViewerDismissed -> updateUiState { copy(showPhotoViewer = false) }
            is ProfileUiEvent.OnPhotoPicked -> _uiEffect.trySend(ProfileUiEffect.NavigateToAvatarCrop(event.uri))
            ProfileUiEvent.OnUndoRemovePhoto -> viewModelScope.launch { avatarStore.undoRemove() }
            ProfileUiEvent.OnPhotoRemovalSettled -> viewModelScope.launch {
                // The undo window has passed: now make the removal real on the server too
                val removeOnServer = avatarStore.hasHiddenServerImage()
                avatarStore.discardRemoved()
                if (removeOnServer) {
                    val result = profileRepository.removeAvatar()
                    if (result !is Resource.Success) {
                        avatarStore.unhideServerImage()
                        _uiEffect.trySend(ProfileUiEffect.ShowMessage(result.message ?: "Couldn't remove your photo."))
                    }
                }
            }

            ProfileUiEvent.OnRetryStats -> loadStats()
            ProfileUiEvent.OnStatsClicked -> _uiEffect.trySend(ProfileUiEffect.NavigateToStats)
            ProfileUiEvent.OnPairDeviceClicked -> _uiEffect.trySend(ProfileUiEffect.NavigateToPairDevice)
            ProfileUiEvent.OnSettingsClicked -> _uiEffect.trySend(ProfileUiEffect.NavigateToSettings)
            ProfileUiEvent.OnLogOutClicked -> updateUiState {
                copy(showLogOutDialog = true, deleteDownloadsOnLogOut = false)
            }

            is ProfileUiEvent.OnDeleteDownloadsChanged -> {
                if (!_uiState.value.isLoggingOut) updateUiState { copy(deleteDownloadsOnLogOut = event.checked) }
            }

            ProfileUiEvent.OnLogOutDismissed -> {
                if (!_uiState.value.isLoggingOut) updateUiState { copy(showLogOutDialog = false) }
            }

            ProfileUiEvent.OnLogOutConfirmed -> logOut()
        }
    }

    private fun loadUser() {
        viewModelScope.launch {
            val baseUrl = profileRepository.getBaseUrl()
            val cached = profileRepository.getCachedUser()
            updateUiState { copy(baseUrl = baseUrl, user = cached) }

            profileRepository.fetchUser().data?.let { user ->
                updateUiState { copy(user = user) }
            }
        }
    }

    private fun loadStats() {
        updateUiState { copy(isLoadingStats = true, errorLoadingStats = null) }
        viewModelScope.launch {
            when (val result = profileRepository.getWeeklyStats()) {
                is Resource.Success -> updateUiState {
                    copy(isLoadingStats = false, stats = result.data.orEmpty())
                }

                is Resource.Error -> updateUiState {
                    copy(isLoadingStats = false, errorLoadingStats = result.message)
                }

                is Resource.Loading -> Unit
            }
        }
    }

    private fun loadServerVersion() {
        viewModelScope.launch {
            val version = profileRepository.getServerVersion()
            updateUiState { copy(serverVersion = version) }
        }
    }

    private fun logOut() {
        if (_uiState.value.isLoggingOut) return
        updateUiState { copy(isLoggingOut = true) }
        val deleteDownloads = _uiState.value.run { hasDownloads && deleteDownloadsOnLogOut }
        viewModelScope.launch {
            if (deleteDownloads && !removeDownloads()) {
                updateUiState { copy(isLoggingOut = false, showLogOutDialog = false) }
                _uiEffect.trySend(
                    ProfileUiEffect.ShowMessage("Couldn't delete your downloads, so you're still logged in.")
                )
                return@launch
            }
            // The app shell reacts to the session ending and returns to the login screen.
            profileRepository.logOut()
        }
    }

    private suspend fun removeDownloads(): Boolean = try {
        downloadRepository.removeAll()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag("Profile").e(e, "Deleting downloads before logout failed")
        false
    }

    private fun updateUiState(block: ProfileUiState.() -> ProfileUiState) {
        _uiState.update(block)
    }
}
