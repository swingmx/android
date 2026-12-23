package com.android.swingmusic.home.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.auth.data.avatar.AvatarStore
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.HomeItem
import com.android.swingmusic.core.domain.model.Mix
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.QueueSource
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.downloadGroupStatus
import com.android.swingmusic.home.domain.HomeRepository
import com.android.swingmusic.home.presentation.event.HomeUiEffect
import com.android.swingmusic.home.presentation.event.HomeUiEvent
import com.android.swingmusic.home.presentation.state.HomeUiState
import com.android.swingmusic.home.presentation.state.downloadGroupId
import com.android.swingmusic.home.presentation.state.key
import com.android.swingmusic.home.presentation.state.toDownloadGroup
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class HomeViewModel @Inject constructor(
    private val homeRepository: HomeRepository,
    private val avatarStore: AvatarStore,
    private val downloadRepository: DownloadRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState = _uiState.asStateFlow()

    private val _uiEffect = Channel<HomeUiEffect>(capacity = Channel.UNLIMITED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var loadJob: Job? = null
    private var playJob: Job? = null
    private var lastLoadedAtMs = 0L

    init {
        getSections()
        viewModelScope.launch {
            avatarStore.avatar.collect { avatar ->
                _uiState.update { it.copy(avatarModel = avatar.model, avatarInitials = avatar.initials) }
            }
        }
        viewModelScope.launch {
            downloadRepository.observeTracks()
                .map { it.isNotEmpty() }
                .distinctUntilChanged()
                .collect { hasDownloads -> updateUiState { copy(hasDownloads = hasDownloads) } }
        }
        viewModelScope.launch {
            combine(downloadRepository.observeGroups(), downloadRepository.observeStatus()) { groups, statuses ->
                val mixes = groups.filter { it.kind == DownloadGroupKind.MIX }
                val downloads = mixes.associate { it.id to downloadGroupStatus(it.trackHashes, statuses) }
                val counts = mixes.associate { mix ->
                    val completed = mix.trackHashes.count { statuses[it]?.state == DownloadState.COMPLETED }
                    mix.id to (completed to mix.trackHashes.size)
                }
                downloads to counts
            }
                .distinctUntilChanged()
                .collect { (mixDownloads, counts) ->
                    updateUiState { copy(mixDownloads = mixDownloads, mixDownloadCounts = counts) }
                }
        }
    }

    fun onEvent(event: HomeUiEvent) {
        when (event) {
            HomeUiEvent.OnRefresh -> refresh()
            HomeUiEvent.OnRetry -> getSections()
            HomeUiEvent.OnScreenResumed -> refreshIfStale()
            HomeUiEvent.OnProfileClicked -> _uiEffect.trySend(HomeUiEffect.NavigateToProfile)
            is HomeUiEvent.OnItemClicked -> onItemClicked(event.item)
            is HomeUiEvent.OnPlayTrackClicked ->
                _uiEffect.trySend(HomeUiEffect.PlayTracks(listOf(event.track), QueueSource.UNKNOWN))

            HomeUiEvent.OnOpenDownloadsClicked -> _uiEffect.trySend(HomeUiEffect.NavigateToDownloads)
            is HomeUiEvent.OnMixDownloadClicked -> onMixDownloadClicked(event.mix)
            HomeUiEvent.OnRemoveMixDownloadConfirmed -> {
                _uiState.value.mixPendingRemoval?.let {
                    _uiEffect.trySend(HomeUiEffect.RemoveDownload(it.downloadGroupId))
                }
                updateUiState { copy(mixPendingRemoval = null) }
            }

            HomeUiEvent.OnRemoveMixDownloadDismissed -> updateUiState { copy(mixPendingRemoval = null) }
            HomeUiEvent.OnStopMixDownloadConfirmed -> {
                _uiState.value.mixPendingStop?.let {
                    _uiEffect.trySend(HomeUiEffect.StopDownload(it.downloadGroupId))
                }
                updateUiState { copy(mixPendingStop = null) }
            }

            HomeUiEvent.OnStopMixDownloadDismissed -> updateUiState { copy(mixPendingStop = null) }
        }
    }

    fun refresh() {
        getSections(isRefreshing = true)
    }

    private fun refreshIfStale() {
        if (loadJob?.isActive == true) return
        if (System.currentTimeMillis() - lastLoadedAtMs < STALE_AFTER_MS) return
        getSections(isSilent = true)
    }

    private fun getSections(isRefreshing: Boolean = false, isSilent: Boolean = false) {
        updateUiState {
            copy(
                isRefreshing = isRefreshing,
                isLoadingSections = !isRefreshing && !isSilent && sections.isEmpty(),
                errorLoadingSections = if (isSilent) errorLoadingSections else null,
            )
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (_uiState.value.baseUrl.isEmpty()) {
                val baseUrl = homeRepository.getBaseUrl()
                updateUiState { copy(baseUrl = baseUrl) }
            }

            when (val result = homeRepository.getHomeSections()) {
                is Resource.Success -> {
                    lastLoadedAtMs = System.currentTimeMillis()
                    updateUiState {
                        copy(
                            isRefreshing = false,
                            isLoadingSections = false,
                            errorLoadingSections = null,
                            sections = result.data.orEmpty(),
                        )
                    }
                }

                is Resource.Error -> {
                    val hasSections = _uiState.value.sections.isNotEmpty()
                    updateUiState {
                        copy(
                            isRefreshing = false,
                            isLoadingSections = false,
                            errorLoadingSections = if (hasSections) null else result.message,
                        )
                    }
                    if (hasSections && !isSilent) {
                        _uiEffect.trySend(HomeUiEffect.ShowSnackBar(result.message ?: "Couldn't refresh"))
                    }
                }

                is Resource.Loading -> Unit
            }
        }
    }

    private fun onItemClicked(item: HomeItem) {
        when (item) {
            is HomeItem.AlbumItem ->
                _uiEffect.trySend(HomeUiEffect.NavigateToAlbum(item.album.albumHash))

            is HomeItem.ArtistItem ->
                _uiEffect.trySend(HomeUiEffect.NavigateToArtist(item.artist.artistHash))

            is HomeItem.TrackItem ->
                _uiEffect.trySend(HomeUiEffect.NavigateToAlbum(item.track.albumHash))

            is HomeItem.PlaylistItem ->
                _uiEffect.trySend(HomeUiEffect.NavigateToPlaylist(item.playlist.id))

            is HomeItem.FolderItem ->
                _uiEffect.trySend(HomeUiEffect.NavigateToFolder(item.folder.name, item.folder.path))

            is HomeItem.MixItem -> playFetchedTracks(
                itemKey = item.key,
                source = QueueSource.MIX(
                    id = item.mix.id,
                    name = item.mix.title,
                    sourceHash = item.mix.sourceHash
                ),
                fetch = { homeRepository.getMixTracks(item.mix) }
            )
        }
    }

    private fun playFetchedTracks(
        itemKey: String,
        source: QueueSource,
        fetch: suspend () -> Resource<List<Track>>,
    ) {
        if (_uiState.value.loadingItemKey == itemKey) return

        playJob?.cancel()
        playJob = viewModelScope.launch {
            updateUiState { copy(loadingItemKey = itemKey) }
            when (val result = fetch()) {
                is Resource.Success -> _uiEffect.trySend(
                    HomeUiEffect.PlayTracks(result.data.orEmpty(), source)
                )

                is Resource.Error -> _uiEffect.trySend(
                    HomeUiEffect.ShowSnackBar(result.message ?: "Couldn't play this")
                )

                is Resource.Loading -> Unit
            }
            updateUiState { copy(loadingItemKey = null) }
        }
    }

    private fun onMixDownloadClicked(mix: Mix) {
        val state = _uiState.value
        if (state.preparingMixDownloadId != null) return
        when (state.mixDownloadStatus(mix)) {
            DownloadGroupStatus.NotDownloaded, is DownloadGroupStatus.Failed -> downloadMix(mix)
            is DownloadGroupStatus.Partial -> downloadMix(mix, resume = true)
            is DownloadGroupStatus.InProgress -> updateUiState { copy(mixPendingStop = mix) }
            DownloadGroupStatus.Downloaded -> updateUiState { copy(mixPendingRemoval = mix) }
        }
    }

    /** With [resume] a mix whose tracks can't be loaded still carries on with what it was downloaded with. */
    private fun downloadMix(mix: Mix, resume: Boolean = false) {
        updateUiState { copy(preparingMixDownloadId = mix.id) }
        viewModelScope.launch {
            val tracks = (homeRepository.getMixTracks(mix) as? Resource.Success)?.data
            updateUiState { copy(preparingMixDownloadId = null) }
            _uiEffect.trySend(
                when {
                    !tracks.isNullOrEmpty() -> HomeUiEffect.DownloadTracks(tracks, mix.toDownloadGroup())
                    resume -> HomeUiEffect.ResumeDownload(mix.downloadGroupId)
                    else -> HomeUiEffect.ShowSnackBar("Couldn't load this mix's tracks")
                }
            )
        }
    }

    private fun updateUiState(block: HomeUiState.() -> HomeUiState) {
        _uiState.update(block)
    }

    private companion object {
        const val STALE_AFTER_MS = 60_000L
    }
}
