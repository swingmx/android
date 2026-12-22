package com.android.swingmusic.album.presentation.viewmodel

import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import com.android.swingmusic.settings.domain.repository.AppSettingsRepository
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.album.domain.AlbumRepository
import com.android.swingmusic.album.presentation.event.AlbumWithInfoUiEvent
import com.android.swingmusic.album.presentation.state.AlbumInfoWithGroupedTracks
import com.android.swingmusic.album.presentation.state.AlbumWithInfoState
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.AlbumInfo
import com.android.swingmusic.core.domain.model.AlbumWithInfo
import com.android.swingmusic.core.domain.model.Artist
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber
import com.android.swingmusic.player.domain.repository.PlayerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AlbumWithInfoViewModel @Inject constructor(
    private val albumRepository: AlbumRepository,
    private val playerRepository: PlayerRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val downloadRepository: DownloadRepository,
) : ViewModel() {

    private val gson = Gson()

    /** Search On logos in brand colours instead of monochrome; switched by a hidden long press. */
    val searchOnBrandColours: StateFlow<Boolean> = appSettingsRepository.searchOnBrandColours
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleSearchOnBrandColours() {
        viewModelScope.launch { appSettingsRepository.setSearchOnBrandColours(!searchOnBrandColours.value) }
    }

    private val _albumWithInfoState: MutableStateFlow<AlbumWithInfoState> =
        MutableStateFlow(AlbumWithInfoState())
    val albumWithInfoState: StateFlow<AlbumWithInfoState> get() = _albumWithInfoState

    private suspend fun updateAlbumInfoState(albumHash: String, resource: Resource<AlbumWithInfo>) {
        when (resource) {
            is Resource.Success -> {
                val album = resource.data
                val snapshot = album?.let { gson.toJson(it.copy(tracks = emptyList())) }
                showAlbum(
                    albumInfo = album?.albumInfo,
                    tracks = album?.tracks.orEmpty(),
                    copyright = album?.copyright ?: "",
                    snapshot = snapshot
                )
                if (album != null) refreshDownloadedInfo(album.albumInfo, snapshot)
            }

            is Resource.Loading -> {
                _albumWithInfoState.value =
                    _albumWithInfoState.value.copy(infoResource = Resource.Loading())
            }

            else -> {
                val shownOffline = resource.message != AlbumRepository.ALBUM_NOT_FOUND && showOfflineCopy(albumHash)
                if (!shownOffline) {
                    _albumWithInfoState.value = _albumWithInfoState.value.copy(
                        isOfflineCopy = false,
                        infoResource = Resource.Error(message = resource.message ?: "Error loading album details")
                    )
                }
            }
        }
    }

    private fun showAlbum(
        albumInfo: AlbumInfo?,
        tracks: List<Track>,
        copyright: String,
        snapshot: String?,
        offlineGroupTracks: List<Track>? = null,
    ) {
        val groupedTracks = tracks
            .sortedBy { track -> track.trackNumber }
            .groupBy { track -> track.disc }
            .toSortedMap()

        _albumWithInfoState.value = _albumWithInfoState.value.copy(
            reloadRequired = offlineGroupTracks != null && _albumWithInfoState.value.reloadRequired,
            orderedTracks = groupedTracks.values.flatten(),
            isOfflineCopy = offlineGroupTracks != null,
            snapshot = snapshot,
            offlineGroupTracks = offlineGroupTracks.orEmpty(),
            infoResource = Resource.Success(
                data = AlbumInfoWithGroupedTracks(
                    albumInfo = albumInfo,
                    groupedTracks = groupedTracks,
                    copyright = copyright
                )
            )
        )
    }

    /** Shows the downloaded tracks of the album, if there are any, in place of a failed load. */
    private suspend fun showOfflineCopy(albumHash: String): Boolean {
        val group = downloadRepository.observeGroups().first()
            .firstOrNull { it.id == DownloadGroup.albumId(albumHash) }
        val members = group?.trackHashes.orEmpty().toSet()
        val downloads = downloadRepository.observeTracks().first()
        val tracks = downloads
            .filter { it.state == DownloadState.COMPLETED }
            .map { it.track }
            .filter { it.albumHash == albumHash || it.trackHash in members }
        if (tracks.isEmpty()) return false

        val saved = group?.snapshot?.let { snapshot ->
            runCatching {
                gson.fromJson(snapshot, AlbumWithInfo::class.java).takeIf { it.albumInfo.albumHash == albumHash }
            }.getOrNull()
        }
        showAlbum(
            albumInfo = saved?.albumInfo ?: tracks.minimalAlbumInfo(albumHash),
            tracks = tracks,
            copyright = saved?.copyright ?: "",
            snapshot = group?.snapshot,
            offlineGroupTracks = downloads.map { it.track }.filter { it.trackHash in members }
        )
        return true
    }

    private fun List<Track>.minimalAlbumInfo(albumHash: String): AlbumInfo {
        val first = first()
        return AlbumInfo(
            albumArtists = first.albumTrackArtists.map { artist ->
                Artist(
                    artistHash = artist.artistHash, colors = emptyList(), createdDate = 0.0,
                    helpText = "", image = artist.image, name = artist.name
                )
            },
            albumHash = albumHash,
            artistHashes = first.albumTrackArtists.map { it.artistHash },
            baseTitle = first.album,
            color = "",
            createdDate = 0,
            date = 0,
            duration = sumOf { it.duration },
            favUserIds = emptyList(),
            genreHashes = "",
            genres = emptyList(),
            id = 0,
            image = first.image,
            isFavorite = false,
            lastPlayed = 0,
            ogTitle = first.album,
            playCount = 0,
            playDuration = 0,
            title = first.album,
            trackCount = size,
            type = "album",
            versions = emptyList()
        )
    }

    private suspend fun refreshDownloadedInfo(albumInfo: AlbumInfo, snapshot: String?) {
        try {
            downloadRepository.updateGroupInfo(
                DownloadGroup(
                    id = DownloadGroup.albumId(albumInfo.albumHash),
                    kind = DownloadGroupKind.ALBUM,
                    name = albumInfo.title,
                    image = albumInfo.image,
                    snapshot = snapshot
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("AlbumWithInfoViewModel").e(e)
        }
    }

    private fun toggleAlbumFavorite(albumHash: String, isFavorite: Boolean) {
        viewModelScope.launch {
            // Optimistically update the UI
            _albumWithInfoState.value = _albumWithInfoState.value.copy(
                infoResource = Resource.Success(
                    AlbumInfoWithGroupedTracks(
                        albumInfo = _albumWithInfoState.value.infoResource.data?.albumInfo?.copy(
                            isFavorite = !isFavorite
                        ),
                        groupedTracks = _albumWithInfoState.value.infoResource.data?.groupedTracks
                            ?: emptyMap(),
                        copyright = _albumWithInfoState.value.infoResource.data?.copyright
                    )
                )
            )

            val request = if (isFavorite) {
                albumRepository.removeAlbumFromFavorite(albumHash)
            } else {
                albumRepository.addAlbumToFavorite(albumHash)
            }

            request.collectLatest {
                when (it) {
                    is Resource.Loading -> {}

                    is Resource.Success -> {
                        _albumWithInfoState.value = _albumWithInfoState.value.copy(
                            infoResource = Resource.Success(
                                AlbumInfoWithGroupedTracks(
                                    albumInfo = _albumWithInfoState.value.infoResource.data?.albumInfo?.copy(
                                        isFavorite = it.data ?: false
                                    ),
                                    groupedTracks = _albumWithInfoState.value.infoResource.data?.groupedTracks
                                        ?: emptyMap(),
                                    copyright = _albumWithInfoState.value.infoResource.data?.copyright
                                )
                            )
                        )
                    }

                    is Resource.Error -> {
                        _albumWithInfoState.value = _albumWithInfoState.value.copy(
                            infoResource = Resource.Success(
                                AlbumInfoWithGroupedTracks(
                                    albumInfo = _albumWithInfoState.value.infoResource.data?.albumInfo?.copy(
                                        isFavorite = isFavorite
                                    ),
                                    groupedTracks = _albumWithInfoState.value.infoResource.data?.groupedTracks
                                        ?: emptyMap(),
                                    copyright = _albumWithInfoState.value.infoResource.data?.copyright
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    private fun toggleAlbumTrackFavorite(trackHash: String, isFavorite: Boolean) {
        viewModelScope.launch {
            // Optimistically update the Ui
            _albumWithInfoState.value = _albumWithInfoState.value.copy(
                orderedTracks = _albumWithInfoState.value.orderedTracks.map { track ->
                    if (track.trackHash == trackHash) {
                        track.copy(isFavorite = !isFavorite)
                    } else {
                        track
                    }
                }
            )

            _albumWithInfoState.value = _albumWithInfoState.value.copy(
                infoResource = Resource.Success(
                    AlbumInfoWithGroupedTracks(
                        albumInfo = _albumWithInfoState.value.infoResource.data?.albumInfo,
                        groupedTracks = _albumWithInfoState.value.infoResource.data?.groupedTracks?.mapValues { entry ->
                            entry.value.map { track ->
                                if (track.trackHash == trackHash) {
                                    track.copy(isFavorite = !isFavorite)
                                } else {
                                    track
                                }
                            }
                        } ?: emptyMap(),
                        copyright = _albumWithInfoState.value.infoResource.data?.copyright
                    )
                )
            )


            val request = if (isFavorite) {
                playerRepository.removeTrackFromFavorite(trackHash)
            } else {
                playerRepository.addTrackToFavorite(trackHash)
            }

            request.collectLatest {
                when (it) {
                    is Resource.Loading -> {}

                    is Resource.Success -> {
                        _albumWithInfoState.value = _albumWithInfoState.value.copy(
                            orderedTracks = _albumWithInfoState.value.orderedTracks.map { track ->
                                if (track.trackHash == trackHash) {
                                    track.copy(isFavorite = it.data ?: false)
                                } else {
                                    track
                                }
                            }
                        )

                        _albumWithInfoState.value = _albumWithInfoState.value.copy(
                            infoResource = Resource.Success(
                                AlbumInfoWithGroupedTracks(
                                    albumInfo = _albumWithInfoState.value.infoResource.data?.albumInfo,
                                    groupedTracks = _albumWithInfoState.value.infoResource.data?.groupedTracks?.mapValues { entry ->
                                        entry.value.map { track ->
                                            if (track.trackHash == trackHash) {
                                                track.copy(isFavorite = it.data ?: false)
                                            } else {
                                                track
                                            }
                                        }
                                    } ?: emptyMap(),
                                    copyright = _albumWithInfoState.value.infoResource.data?.copyright
                                )
                            )
                        )
                    }

                    is Resource.Error -> {
                        // Revert the optimistic updates in case of an error
                        _albumWithInfoState.value = _albumWithInfoState.value.copy(
                            orderedTracks = _albumWithInfoState.value.orderedTracks.map { track ->
                                if (track.trackHash == trackHash) {
                                    track.copy(isFavorite = isFavorite)
                                } else {
                                    track
                                }
                            }
                        )

                        _albumWithInfoState.value = _albumWithInfoState.value.copy(
                            infoResource = Resource.Success(
                                AlbumInfoWithGroupedTracks(
                                    albumInfo = _albumWithInfoState.value.infoResource.data?.albumInfo,
                                    groupedTracks = _albumWithInfoState.value.infoResource.data?.groupedTracks?.mapValues { entry ->
                                        entry.value.map { track ->
                                            if (track.trackHash == trackHash) {
                                                track.copy(isFavorite = isFavorite)
                                            } else {
                                                track
                                            }
                                        }
                                    } ?: emptyMap(),
                                    copyright = _albumWithInfoState.value.infoResource.data?.copyright
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    fun onAlbumWithInfoUiEvent(event: AlbumWithInfoUiEvent) {
        when (event) {
            is AlbumWithInfoUiEvent.ResetState -> {
                _albumWithInfoState.value = AlbumWithInfoState()
            }

            is AlbumWithInfoUiEvent.OnUpdateAlbumHash -> {
                _albumWithInfoState.value =
                    _albumWithInfoState.value.copy(
                        albumHash = event.albumHash,
                        reloadRequired = true
                    )
            }

            is AlbumWithInfoUiEvent.OnLoadAlbumWithInfo -> {
                viewModelScope.launch {
                    _albumWithInfoState.value =
                        _albumWithInfoState.value.copy(albumHash = event.albumHash)

                    val result = albumRepository.getAlbumWithInfo(event.albumHash)
                    result.collectLatest {
                        updateAlbumInfoState(event.albumHash, it)
                    }
                }
            }

            is AlbumWithInfoUiEvent.OnRefreshAlbumInfo -> {
                viewModelScope.launch {
                    val albumHash = _albumWithInfoState.value.albumHash ?: ""
                    val result = albumRepository.getAlbumWithInfo(albumHash)
                    result.collectLatest {
                        updateAlbumInfoState(albumHash, it)
                    }
                }
            }

            is AlbumWithInfoUiEvent.OnToggleAlbumFavorite -> {
                toggleAlbumFavorite(event.albumHash, event.isFavorite)
            }

            is AlbumWithInfoUiEvent.OnToggleAlbumTrackFavorite -> {
                toggleAlbumTrackFavorite(event.trackHash, event.favorite)
            }

            else -> {}
        }
    }
}
