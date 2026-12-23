package com.android.swingmusic.library.presentation.viewmodel

import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.library.domain.FavouriteType
import com.android.swingmusic.library.domain.FavouritesRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.QueueSource
import com.android.swingmusic.downloads.domain.DownloadBookkeeping
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.library.domain.LibraryRepository
import com.android.swingmusic.library.presentation.event.DownloadsUiEffect
import com.android.swingmusic.library.presentation.event.DownloadsUiEvent
import com.android.swingmusic.library.presentation.state.DownloadedGroup
import com.android.swingmusic.library.presentation.state.DownloadsUiState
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
internal class DownloadsViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val downloadRepository: DownloadRepository,
    private val favouritesRepository: FavouritesRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DownloadsUiState())
    val uiState = _uiState.asStateFlow()

    private val _uiEffect = Channel<DownloadsUiEffect>(capacity = Channel.UNLIMITED)
    val uiEffect = _uiEffect.receiveAsFlow()

    init {
        viewModelScope.launch {
            val url = libraryRepository.getBaseUrl()
            updateUiState { copy(baseUrl = url) }
        }
        observeDownloads()
    }

    fun onEvent(event: DownloadsUiEvent) {
        when (event) {
            DownloadsUiEvent.OnBackClicked -> {
                if (_uiState.value.openGroup != null) updateUiState { copy(openGroupId = null) }
                else _uiEffect.trySend(DownloadsUiEffect.NavigateBack)
            }

            DownloadsUiEvent.OnPlayAllClicked -> play(_uiState.value.tracks, 0, shuffle = false)
            DownloadsUiEvent.OnShuffleAllClicked -> play(_uiState.value.tracks, 0, shuffle = true)
            is DownloadsUiEvent.OnLooseTrackClicked -> play(_uiState.value.looseTracks, event.index, shuffle = false)
            is DownloadsUiEvent.OnToggleTrackFavourite -> toggleFavourite(event.trackHash, event.isFavourite)

            is DownloadsUiEvent.OnGroupClicked -> updateUiState { copy(openGroupId = event.groupId) }
            DownloadsUiEvent.OnGroupPlayClicked -> playOpenGroup(0, shuffle = false)
            DownloadsUiEvent.OnGroupShuffleClicked -> playOpenGroup(0, shuffle = true)
            is DownloadsUiEvent.OnGroupTrackClicked -> playOpenGroup(event.index, shuffle = false)
            is DownloadsUiEvent.OnResumeGroupClicked -> change {
                downloadRepository.resumeGroup(event.groupId)
            }

            is DownloadsUiEvent.OnPauseGroupClicked -> change {
                downloadRepository.stopGroup(event.groupId)
            }

            is DownloadsUiEvent.OnCancelGroupPendingClicked -> change("Pending downloads cancelled") {
                downloadRepository.cancelPending(event.groupId)
            }

            is DownloadsUiEvent.OnRemoveGroupClicked -> updateUiState {
                copy(groupPendingRemoval = groups.firstOrNull { it.group.id == event.groupId }?.group)
            }

            DownloadsUiEvent.OnRemoveGroupConfirmed -> removePendingGroup()
            DownloadsUiEvent.OnRemoveAllClicked -> updateUiState { copy(showRemoveAllDialog = true) }
            DownloadsUiEvent.OnRemoveAllConfirmed -> {
                updateUiState { copy(showRemoveAllDialog = false, openGroupId = null) }
                change("All downloads removed") { downloadRepository.removeAll() }
            }

            DownloadsUiEvent.OnDialogDismissed -> updateUiState {
                copy(groupPendingRemoval = null, showRemoveAllDialog = false, showCancelAllDialog = false)
            }

            DownloadsUiEvent.OnCancelAllClicked -> updateUiState { copy(showCancelAllDialog = true) }
            DownloadsUiEvent.OnCancelAllConfirmed -> {
                updateUiState { copy(showCancelAllDialog = false) }
                change("Pending downloads cancelled") { downloadRepository.cancelPending() }
            }

            is DownloadsUiEvent.OnGroupSyncChanged -> change {
                downloadRepository.setAutoSync(event.groupId, event.enabled)
            }

            DownloadsUiEvent.OnPauseAllClicked -> change { downloadRepository.pauseAll() }
            DownloadsUiEvent.OnResumeAllClicked -> change { downloadRepository.resumeAll() }
            DownloadsUiEvent.OnRetryFailedClicked -> change { downloadRepository.retryFailed() }
        }
    }

    private fun observeDownloads() {
        viewModelScope.launch {
            combine(
                downloadRepository.observeTracks(),
                downloadRepository.observeGroups(),
                downloadRepository.observeTotalBytes(),
                downloadRepository.observeWaitingFor(),
                downloadRepository.observeStatus(),
            ) { downloads, groups, totalBytes, waitingFor, statuses ->
                val (finished, unfinished) = downloads.partition { it.state == DownloadState.COMPLETED }
                val finishedTracks = finished.map { it.track }
                val allTracks = downloads.map { it.track }
                val resumable = unfinished
                    .filter { it.state != DownloadState.QUEUED && it.state != DownloadState.DOWNLOADING }
                    .mapTo(HashSet()) { it.track.trackHash }
                val running = unfinished
                    .filter { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING }
                    .mapTo(HashSet()) { it.track.trackHash }
                val pending = unfinished
                    .filter { DownloadBookkeeping.isPending(it.state) }
                    .mapTo(HashSet()) { it.track.trackHash }
                val grouped = groups.flatMapTo(HashSet()) { it.trackHashes }
                val pinned = downloads.filter { it.pinned }.mapTo(HashSet()) { it.track.trackHash }
                val finishedBytes = finished.associate { it.track.trackHash to it.bytes }
                val observed: DownloadsUiState.() -> DownloadsUiState = {
                    copy(
                        isLoading = false,
                        tracks = finishedTracks,
                        totalBytes = totalBytes,
                        groups = groups.map { group ->
                            DownloadedGroup(
                                group = group,
                                tracks = DownloadBookkeeping.ordered(finishedTracks, group),
                                allTracks = DownloadBookkeeping.ordered(allTracks, group),
                                canResume = group.trackHashes.any { it in resumable },
                                isRunning = group.trackHashes.any { it in running },
                                hasPending = group.trackHashes.any { it in pending },
                                freeableBytes = DownloadBookkeeping.tracksToDelete(
                                    group.trackHashes,
                                    groups.filter { it.id != group.id }.map { it.trackHashes },
                                    pinned
                                ).sumOf { finishedBytes[it] ?: 0L }
                            )
                        },
                        looseTracks = finished
                            .filter { it.pinned && it.track.trackHash !in grouped }
                            .map { it.track },
                        unfinishedLooseTracks = unfinished
                            .filter { it.pinned && it.track.trackHash !in grouped }
                            .map { it.track },
                        statuses = statuses,
                        activeCount = downloads.count {
                            it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING
                        },
                        pausedCount = downloads.count { it.state == DownloadState.PAUSED },
                        failedCount = downloads.count { it.state == DownloadState.FAILED },
                        waitingFor = waitingFor,
                    )
                }
                observed
            }.collect { observed -> updateUiState(observed) }
        }
    }

    private fun playOpenGroup(startIndex: Int, shuffle: Boolean) {
        val open = _uiState.value.openGroup ?: return
        play(open.tracks, startIndex, shuffle, open.group.queueSource())
    }

    private fun play(tracks: List<Track>, startIndex: Int, shuffle: Boolean, source: QueueSource = QueueSource.UNKNOWN) {
        if (tracks.isEmpty()) return
        _uiEffect.trySend(
            DownloadsUiEffect.PlayTracks(tracks, startIndex.coerceIn(0, tracks.lastIndex), shuffle, source)
        )
    }

    private fun toggleFavourite(trackHash: String, isFavourite: Boolean) {
        viewModelScope.launch {
            val result = favouritesRepository.setFavourite(trackHash, FavouriteType.TRACK, !isFavourite)
            if (result is Resource.Success) {
                updateUiState { copy(favouriteChanges = favouriteChanges + (trackHash to !isFavourite)) }
            } else {
                _uiEffect.trySend(DownloadsUiEffect.ShowSnackbar(result.message ?: "Couldn't update favourites"))
            }
        }
    }

    private fun removePendingGroup() {
        val group = _uiState.value.groupPendingRemoval ?: return
        updateUiState {
            copy(groupPendingRemoval = null, openGroupId = openGroupId.takeIf { it != group.id })
        }
        change("Removed ${group.name}") { downloadRepository.removeGroup(group.id) }
    }

    private fun change(doneMessage: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                doneMessage?.let { _uiEffect.trySend(DownloadsUiEffect.ShowSnackbar(it)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("Downloads").e(e, "Download change failed")
                _uiEffect.trySend(DownloadsUiEffect.ShowSnackbar("Couldn't update downloads"))
            }
        }
    }

    private fun updateUiState(block: DownloadsUiState.() -> DownloadsUiState) {
        _uiState.update(block)
    }
}

internal fun DownloadGroup.queueSource(): QueueSource {
    val key = id.substringAfter(':')
    return when (kind) {
        DownloadGroupKind.ALBUM -> QueueSource.ALBUM(albumHash = key, name = name)
        DownloadGroupKind.PLAYLIST -> QueueSource.PLAYLIST(id = key, name = name)
        DownloadGroupKind.FOLDER -> QueueSource.FOLDER(path = key, name = name)
        DownloadGroupKind.ARTIST -> QueueSource.ARTIST(artistHash = key, name = name)
        DownloadGroupKind.MIX -> QueueSource.MIX(id = key, name = name)
        DownloadGroupKind.FAVOURITES -> QueueSource.FAVORITE
    }
}
