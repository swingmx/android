package com.android.swingmusic.library.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.Playlist
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadBookkeeping
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.library.domain.FavouriteType
import com.android.swingmusic.library.domain.FavouritesRepository
import com.android.swingmusic.library.presentation.event.PlaylistUiEffect
import com.android.swingmusic.library.presentation.event.PlaylistUiEvent
import com.android.swingmusic.library.presentation.state.PlaylistUiState
import com.android.swingmusic.playlist.domain.PlaylistRepository
import com.google.gson.Gson
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
internal class PlaylistViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val favouritesRepository: FavouritesRepository,
    private val downloadRepository: DownloadRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val playlistId: String = savedStateHandle.get<String>("playlistId") ?: ""
    private val groupId = DownloadGroup.playlistId(playlistId)
    private val gson = Gson()

    /** Every track of the downloaded playlist, finished or not, while the offline copy shows. */
    private var offlineGroupTracks: List<Track> = emptyList()

    private val _uiState = MutableStateFlow(PlaylistUiState())
    val uiState = _uiState.asStateFlow()

    private val _uiEffect = Channel<PlaylistUiEffect>(capacity = Channel.UNLIMITED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        viewModelScope.launch { val url = playlistRepository.getBaseUrl()
            updateUiState { copy(baseUrl = url) } }
        getPlaylist()
    }

    fun onEvent(event: PlaylistUiEvent) {
        when (event) {
            PlaylistUiEvent.OnBackClicked -> _uiEffect.trySend(PlaylistUiEffect.NavigateBack)
            PlaylistUiEvent.OnRetry -> getPlaylist()
            PlaylistUiEvent.OnLoadMoreTracks -> loadMoreTracks()
            PlaylistUiEvent.OnPlayClicked -> play(startIndex = 0, shuffle = false)
            PlaylistUiEvent.OnShuffleClicked -> play(startIndex = 0, shuffle = true)
            is PlaylistUiEvent.OnTrackClicked -> play(startIndex = event.index, shuffle = false)
            is PlaylistUiEvent.OnToggleTrackFavourite -> if (_uiState.value.isOfflineCopy) {
                _uiEffect.trySend(PlaylistUiEffect.ShowSnackbar("Favourites can't be changed offline"))
            } else {
                toggleTrackFavourite(event.trackHash, event.isFavourite)
            }

            is PlaylistUiEvent.OnRemoveTrack -> if (!_uiState.value.isOfflineCopy) removeTrack(event.track, event.index)
            PlaylistUiEvent.OnDownloadClicked -> download()

            PlaylistUiEvent.OnMoreClicked -> updateUiState { copy(showOptionsSheet = !isOfflineCopy) }
            PlaylistUiEvent.OnOptionsDismissed -> updateUiState { copy(showOptionsSheet = false) }
            PlaylistUiEvent.OnRenameClicked -> updateUiState {
                copy(
                    showOptionsSheet = false,
                    showRenameDialog = true,
                    renameText = playlist?.name.orEmpty(),
                    renameError = null
                )
            }

            is PlaylistUiEvent.OnRenameTextChanged -> updateUiState { copy(renameText = event.text, renameError = null) }
            PlaylistUiEvent.OnRenameConfirmed -> rename()
            PlaylistUiEvent.OnRenameDismissed -> updateUiState { copy(showRenameDialog = false) }
            PlaylistUiEvent.OnChangeImageClicked -> {
                updateUiState { copy(showOptionsSheet = false) }
                _uiEffect.trySend(PlaylistUiEffect.LaunchImagePicker)
            }

            is PlaylistUiEvent.OnImagePicked -> setImage(event.uri)
            PlaylistUiEvent.OnRemoveImageClicked -> edit("Image removed") {
                playlistRepository.removePlaylistImage(playlistId)
            }

            PlaylistUiEvent.OnTogglePinClicked -> {
                val pinned = _uiState.value.playlist?.pinned == true
                edit(if (pinned) "Unpinned" else "Pinned") { playlistRepository.togglePin(playlistId) }
            }

            PlaylistUiEvent.OnDeleteClicked -> updateUiState { copy(showOptionsSheet = false, showDeleteDialog = true) }
            PlaylistUiEvent.OnDeleteConfirmed -> delete()
            PlaylistUiEvent.OnDeleteDismissed -> updateUiState { copy(showDeleteDialog = false) }
        }
    }

    private fun getPlaylist(quiet: Boolean = false) {
        if (!quiet) updateUiState { copy(isLoadingPlaylist = true, errorLoadingPlaylist = null) }
        viewModelScope.launch {
            when (val result = playlistRepository.getPlaylist(playlistId, start = 0, limit = PAGE_SIZE)) {
                is Resource.Success -> {
                    val playlist = result.data?.playlist
                    val tracks = result.data?.tracks.orEmpty()
                    val snapshot = playlist?.let { gson.toJson(it) }
                    offlineGroupTracks = emptyList()
                    updateUiState {
                        copy(
                            isLoadingPlaylist = false,
                            errorLoadingPlaylist = null,
                            playlist = playlist,
                            tracks = tracks,
                            isOfflineCopy = false,
                            snapshot = snapshot
                        )
                    }
                    if (playlist != null) refreshDownload(playlist, tracks, snapshot)
                }

                else -> if (!quiet && !showOfflineCopy()) updateUiState {
                    copy(
                        isLoadingPlaylist = false,
                        errorLoadingPlaylist = result.message,
                        playlist = if (isOfflineCopy) null else playlist,
                        tracks = if (isOfflineCopy) emptyList() else tracks,
                        isOfflineCopy = false
                    )
                }
            }
        }
    }

    /** Shows the downloaded playlist, if there is one, in place of a failed load. */
    private suspend fun showOfflineCopy(): Boolean {
        val group = downloadRepository.observeGroups().first().firstOrNull { it.id == groupId } ?: return false
        val downloads = downloadRepository.observeTracks().first()
        val tracks = DownloadBookkeeping.ordered(
            downloads.filter { it.state == DownloadState.COMPLETED }.map { it.track },
            group
        )
        if (tracks.isEmpty()) return false

        val saved = group.snapshot?.let { snapshot ->
            runCatching { gson.fromJson(snapshot, Playlist::class.java).takeIf { it.id == playlistId } }.getOrNull()
        } ?: Playlist(
            id = playlistId,
            name = group.name,
            customImage = null,
            images = listOfNotNull(group.image.takeIf { it.isNotEmpty() }),
            trackCount = tracks.size
        )
        offlineGroupTracks = DownloadBookkeeping.ordered(downloads.map { it.track }, group)
        updateUiState {
            copy(
                isLoadingPlaylist = false,
                errorLoadingPlaylist = null,
                playlist = saved.copy(trackCount = tracks.size, duration = tracks.sumOf { it.duration }),
                tracks = tracks,
                isOfflineCopy = true,
                snapshot = group.snapshot
            )
        }
        return true
    }

    /** Keeps a downloaded copy of the playlist current; does nothing when it isn't downloaded. */
    private suspend fun refreshDownload(playlist: Playlist, tracks: List<Track>, snapshot: String?) {
        try {
            downloadRepository.updateGroupInfo(
                DownloadGroup(
                    id = groupId,
                    kind = DownloadGroupKind.PLAYLIST,
                    name = playlist.name,
                    image = playlist.images.firstOrNull() ?: tracks.firstOrNull()?.image.orEmpty(),
                    snapshot = snapshot
                )
            )
            downloadRepository.syncGroups(groupId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("PlaylistViewModel").e(e)
        }
    }

    private fun loadMoreTracks() {
        val state = _uiState.value
        if (!state.hasMoreTracks || state.isLoadingMoreTracks) return
        updateUiState { copy(isLoadingMoreTracks = true) }
        viewModelScope.launch {
            val result = playlistRepository.getPlaylist(playlistId, start = state.tracks.size, limit = PAGE_SIZE)
            updateUiState {
                copy(
                    isLoadingMoreTracks = false,
                    tracks = if (result is Resource.Success) tracks + result.data?.tracks.orEmpty() else tracks
                )
            }
        }
    }

    /** The whole playlist is queued, so any tracks not loaded yet are fetched first. */
    private fun play(startIndex: Int, shuffle: Boolean) {
        val state = _uiState.value
        val playlist = state.playlist ?: return
        viewModelScope.launch {
            val tracks = if (state.hasMoreTracks) {
                val result = playlistRepository.getPlaylist(playlistId, start = 0, limit = playlist.trackCount)
                (result as? Resource.Success)?.data?.tracks?.also { all ->
                    updateUiState { copy(tracks = all) }
                } ?: state.tracks
            } else {
                state.tracks
            }
            if (tracks.isNotEmpty()) {
                _uiEffect.trySend(
                    PlaylistUiEffect.PlayTracks(tracks, startIndex.coerceIn(0, tracks.lastIndex), shuffle)
                )
            }
        }
    }

    /**
     * A download covers the whole playlist, so tracks not loaded yet are fetched first. Unlike
     * playing, it doesn't settle for the loaded part when that fails: the download would look
     * complete with tracks missing.
     */
    private fun download() {
        val state = _uiState.value
        val playlist = state.playlist ?: return
        if (state.isPreparingDownload) return
        if (state.isOfflineCopy) {
            if (offlineGroupTracks.isNotEmpty()) _uiEffect.trySend(PlaylistUiEffect.DownloadTracks(offlineGroupTracks))
            return
        }
        if (!state.hasMoreTracks) {
            if (state.tracks.isNotEmpty()) _uiEffect.trySend(PlaylistUiEffect.DownloadTracks(state.tracks))
            return
        }
        updateUiState { copy(isPreparingDownload = true) }
        viewModelScope.launch {
            val result = playlistRepository.getPlaylist(playlistId, start = 0, limit = playlist.trackCount)
            val tracks = (result as? Resource.Success)?.data?.tracks
            updateUiState { copy(isPreparingDownload = false, tracks = tracks ?: this.tracks) }
            if (tracks == null) {
                _uiEffect.trySend(
                    PlaylistUiEffect.ShowSnackbar(result.message ?: "Couldn't load the playlist's tracks")
                )
            } else if (tracks.isNotEmpty()) {
                _uiEffect.trySend(PlaylistUiEffect.DownloadTracks(tracks))
            }
        }
    }

    private fun toggleTrackFavourite(trackHash: String, isFavourite: Boolean) {
        setTrackFavourite(trackHash, !isFavourite)
        viewModelScope.launch {
            val result = favouritesRepository.setFavourite(trackHash, FavouriteType.TRACK, !isFavourite)
            if (result !is Resource.Success) {
                setTrackFavourite(trackHash, isFavourite)
                _uiEffect.trySend(PlaylistUiEffect.ShowSnackbar(result.message ?: "Couldn't update favourites"))
            }
        }
    }

    private fun setTrackFavourite(trackHash: String, isFavourite: Boolean) {
        updateUiState {
            copy(tracks = tracks.map { if (it.trackHash == trackHash) it.copy(isFavorite = isFavourite) else it })
        }
    }

    private fun removeTrack(track: Track, index: Int) {
        val before = _uiState.value
        updateUiState {
            copy(
                tracks = tracks.filterIndexed { i, _ -> i != index },
                playlist = playlist?.copy(trackCount = (playlist.trackCount - 1).coerceAtLeast(0))
            )
        }
        viewModelScope.launch {
            val result = playlistRepository.removeTrack(playlistId, track.trackHash, index)
            if (result is Resource.Success) {
                _uiEffect.trySend(PlaylistUiEffect.ShowSnackbar("Removed ${track.title}"))
            } else {
                updateUiState { copy(tracks = before.tracks, playlist = before.playlist) }
                _uiEffect.trySend(PlaylistUiEffect.ShowSnackbar(result.message ?: "Couldn't remove the track"))
            }
        }
    }

    private fun rename() {
        val playlist = _uiState.value.playlist ?: return
        val name = _uiState.value.renameText.trim()
        if (name.isEmpty() || _uiState.value.isSaving) return
        if (name == playlist.name) {
            updateUiState { copy(showRenameDialog = false) }
            return
        }
        updateUiState { copy(isSaving = true) }
        viewModelScope.launch {
            val result = playlistRepository.renamePlaylist(playlist, name)
            if (result is Resource.Success) {
                updateUiState { copy(isSaving = false, showRenameDialog = false, playlist = playlist.copy(name = name)) }
                _uiEffect.trySend(PlaylistUiEffect.ShowSnackbar("Renamed to $name"))
            } else {
                updateUiState { copy(isSaving = false, renameError = result.message) }
            }
        }
    }

    private fun setImage(uri: String) {
        val playlist = _uiState.value.playlist ?: return
        edit("Image updated") { playlistRepository.setPlaylistImage(playlist, uri) }
    }

    /** Runs an edit, then reloads the playlist so its info shows the change. */
    private fun edit(successMessage: String, block: suspend () -> Resource<Unit>) {
        if (_uiState.value.isSaving) return
        updateUiState { copy(isSaving = true, showOptionsSheet = false) }
        viewModelScope.launch {
            val result = block()
            updateUiState { copy(isSaving = false) }
            if (result is Resource.Success) {
                getPlaylist(quiet = true)
                _uiEffect.trySend(PlaylistUiEffect.ShowSnackbar(successMessage))
            } else {
                _uiEffect.trySend(PlaylistUiEffect.ShowSnackbar(result.message ?: "Something went wrong"))
            }
        }
    }

    private fun delete() {
        if (_uiState.value.isSaving) return
        updateUiState { copy(isSaving = true) }
        viewModelScope.launch {
            val result = playlistRepository.deletePlaylist(playlistId)
            updateUiState { copy(isSaving = false, showDeleteDialog = false) }
            if (result is Resource.Success) {
                _uiEffect.trySend(PlaylistUiEffect.NavigateBack)
            } else {
                _uiEffect.trySend(PlaylistUiEffect.ShowSnackbar(result.message ?: "Couldn't delete playlist"))
            }
        }
    }

    private fun updateUiState(block: PlaylistUiState.() -> PlaylistUiState) {
        _uiState.update(block)
    }

    private companion object {
        const val PAGE_SIZE = 50
    }
}
