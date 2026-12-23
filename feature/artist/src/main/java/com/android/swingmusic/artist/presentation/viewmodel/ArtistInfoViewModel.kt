package com.android.swingmusic.artist.presentation.viewmodel

import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import com.android.swingmusic.settings.domain.repository.AppSettingsRepository
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.artist.domain.repository.ArtistRepository
import com.android.swingmusic.artist.presentation.event.ArtistInfoUiEffect
import com.android.swingmusic.artist.presentation.event.ArtistInfoUiEvent
import com.android.swingmusic.artist.presentation.state.ArtistInfoState
import com.android.swingmusic.artist.presentation.state.ArtistSnapshot
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.AlbumsAndAppearances
import com.android.swingmusic.core.domain.model.ArtistExpanded
import com.android.swingmusic.core.domain.model.ArtistInfo
import com.android.swingmusic.downloads.domain.DownloadBookkeeping
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.player.domain.repository.PlayerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ArtistInfoViewModel @Inject constructor(
    private val artistRepository: ArtistRepository,
    private val playerRepository: PlayerRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val downloadRepository: DownloadRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    /** Search On logos in brand colours instead of monochrome; switched by a hidden long press. */
    val searchOnBrandColours: StateFlow<Boolean> = appSettingsRepository.searchOnBrandColours
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun toggleSearchOnBrandColours() {
        viewModelScope.launch { appSettingsRepository.setSearchOnBrandColours(!searchOnBrandColours.value) }
    }
    private val _artistInfoState: MutableStateFlow<ArtistInfoState> =
        MutableStateFlow(ArtistInfoState())
    val artistInfoState: StateFlow<ArtistInfoState> = _artistInfoState

    private val _uiEffect = Channel<ArtistInfoUiEffect>(capacity = Channel.UNLIMITED)
    val uiEffect = _uiEffect.receiveAsFlow()

    private var offlineCopyWatch: Job? = null

    init {
        savedStateHandle.get<String>("artistHash")?.let { hash ->
            getArtistInfo(hash)
            getSimilarArtists(hash)
        }
    }

    private fun getArtistInfo(artistHash: String) {
        viewModelScope.launch {
            artistRepository.getArtistInfo(artistHash).collectLatest { res ->
                val offlineCopy = if (res is Resource.Error) offlineCopy(artistHash) else null
                _artistInfoState.update {
                    it.copy(
                        infoResource = offlineCopy?.let { copy -> Resource.Success(copy) } ?: res,
                        isOfflineCopy = if (res is Resource.Loading) it.isOfflineCopy else offlineCopy != null
                    )
                }

                if (res is Resource.Success) {
                    _artistInfoState.value = _artistInfoState.value.copy(
                        requiresReload = false
                    )
                    res.data?.let { downloadRepository.updateGroupInfo(ArtistSnapshot.group(it)) }
                }
                if (res !is Resource.Loading) watchOfflineCopy(artistHash, enabled = offlineCopy != null)
            }
        }
    }

    /** The page as it was saved with the artist's download, listing the tracks that finished downloading. */
    private suspend fun offlineCopy(artistHash: String): ArtistInfo? {
        val group = downloadRepository.observeGroups().first()
            .firstOrNull { it.id == DownloadGroup.artistId(artistHash) } ?: return null
        val saved = group.snapshot?.let(ArtistSnapshot::decode) ?: return null
        val finished = downloadRepository.observeTracks().first()
            .filter { it.state == DownloadState.COMPLETED }
            .map { it.track }
        return saved.copy(tracks = DownloadBookkeeping.ordered(finished, group))
    }

    /** A page shown from its download has nothing left to show once that download is removed. */
    private fun watchOfflineCopy(artistHash: String, enabled: Boolean) {
        offlineCopyWatch?.cancel()
        if (!enabled) return
        offlineCopyWatch = viewModelScope.launch {
            downloadRepository.observeGroups().first { groups ->
                groups.none { it.id == DownloadGroup.artistId(artistHash) }
            }
            _uiEffect.trySend(ArtistInfoUiEffect.NavigateBack)
        }
    }

    private fun download() {
        val state = _artistInfoState.value
        val info = state.infoResource.data ?: return
        if (state.isPreparingDownload) return
        _artistInfoState.update { it.copy(isPreparingDownload = true) }
        viewModelScope.launch {
            val result = artistRepository.getArtistTracks(info.artist.artistHash)
            _artistInfoState.update { it.copy(isPreparingDownload = false) }
            val tracks = (result as? Resource.Success)?.data
            _uiEffect.trySend(
                when {
                    tracks == null -> ArtistInfoUiEffect.ShowSnackbar(
                        result.message ?: "Couldn't load this artist's tracks"
                    )

                    tracks.isEmpty() -> ArtistInfoUiEffect.ShowSnackbar("This artist has no tracks to download")
                    else -> ArtistInfoUiEffect.DownloadTracks(tracks, ArtistSnapshot.group(info))
                }
            )
        }
    }

    private fun getSimilarArtists(artistHash: String) {
        viewModelScope.launch {
            artistRepository.getSimilarArtists(artistHash).collectLatest { res ->
                _artistInfoState.value = _artistInfoState.value.copy(
                    similarArtistsResource = res
                )
            }
        }
    }

    private fun toggleArtistFavorite(artistHash: String, isFavorite: Boolean) {
        viewModelScope.launch {
            val emptyAlbumsAndAppearances = AlbumsAndAppearances(
                albums = emptyList(),
                appearances = emptyList(),
                artistName = "",
                compilations = emptyList(),
                singlesAndEps = emptyList()
            )
            val emptyArtistExpanded = ArtistExpanded(
                albumCount = 0,
                artistHash = "",
                color = "",
                duration = 0,
                genres = emptyList(),
                image = "",
                isFavorite = false,
                name = "",
                trackCount = 0
            )

            // Optimistically update the UI
            _artistInfoState.value = _artistInfoState.value.copy(
                infoResource = Resource.Success(
                    ArtistInfo(
                        albumsAndAppearances = _artistInfoState.value.infoResource.data?.albumsAndAppearances
                            ?: emptyAlbumsAndAppearances,
                        artist = _artistInfoState.value.infoResource.data?.artist?.copy(
                            isFavorite = !isFavorite
                        ) ?: emptyArtistExpanded,
                        tracks = _artistInfoState.value.infoResource.data?.tracks ?: emptyList()
                    )
                )
            )

            val request = if (isFavorite) {
                artistRepository.removeArtistFromFavorite(artistHash)
            } else {
                artistRepository.addArtistToFavorite(artistHash)
            }

            request.collectLatest {
                when (it) {
                    is Resource.Loading -> {}

                    is Resource.Success -> {
                        _artistInfoState.value = _artistInfoState.value.copy(
                            infoResource = Resource.Success(
                                ArtistInfo(
                                    albumsAndAppearances = _artistInfoState.value.infoResource.data?.albumsAndAppearances
                                        ?: emptyAlbumsAndAppearances,
                                    artist = _artistInfoState.value.infoResource.data?.artist?.copy(
                                        isFavorite = it.data ?: false
                                    ) ?: emptyArtistExpanded,
                                    tracks = _artistInfoState.value.infoResource.data?.tracks
                                        ?: emptyList()
                                )
                            )
                        )
                    }

                    is Resource.Error -> {
                        _artistInfoState.value = _artistInfoState.value.copy(
                            infoResource = Resource.Success(
                                ArtistInfo(
                                    albumsAndAppearances = _artistInfoState.value.infoResource.data?.albumsAndAppearances
                                        ?: emptyAlbumsAndAppearances,
                                    artist = _artistInfoState.value.infoResource.data?.artist?.copy(
                                        isFavorite = isFavorite
                                    ) ?: emptyArtistExpanded,
                                    tracks = _artistInfoState.value.infoResource.data?.tracks
                                        ?: emptyList()
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    private fun toggleArtistTrackFavorite(trackHash: String, isFavorite: Boolean) {
        viewModelScope.launch {
            val emptyAlbumsAndAppearances = AlbumsAndAppearances(
                albums = emptyList(),
                appearances = emptyList(),
                artistName = "",
                compilations = emptyList(),
                singlesAndEps = emptyList()
            )
            val emptyArtistExpanded = ArtistExpanded(
                albumCount = 0,
                artistHash = "",
                color = "",
                duration = 0,
                genres = emptyList(),
                image = "",
                isFavorite = false,
                name = "",
                trackCount = 0
            )

            // Optimistically update the UI
            _artistInfoState.value = _artistInfoState.value.copy(
                infoResource = Resource.Success(
                    ArtistInfo(
                        albumsAndAppearances = _artistInfoState.value.infoResource.data?.albumsAndAppearances
                            ?: emptyAlbumsAndAppearances,
                        artist = _artistInfoState.value.infoResource.data?.artist
                            ?: emptyArtistExpanded,
                        tracks = _artistInfoState.value.infoResource.data?.tracks?.map { track ->
                            if (track.trackHash == trackHash) {
                                track.copy(isFavorite = !isFavorite)
                            } else {
                                track
                            }
                        } ?: emptyList()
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
                        _artistInfoState.value = _artistInfoState.value.copy(
                            infoResource = Resource.Success(
                                ArtistInfo(
                                    albumsAndAppearances = _artistInfoState.value.infoResource.data?.albumsAndAppearances
                                        ?: emptyAlbumsAndAppearances,
                                    artist = _artistInfoState.value.infoResource.data?.artist
                                        ?: emptyArtistExpanded,
                                    tracks = _artistInfoState.value.infoResource.data?.tracks?.map { track ->
                                        if (track.trackHash == trackHash) {
                                            track.copy(isFavorite = it.data ?: false)
                                        } else {
                                            track
                                        }
                                    } ?: emptyList()
                                )
                            )
                        )
                    }

                    is Resource.Error -> {
                        _artistInfoState.value = _artistInfoState.value.copy(
                            infoResource = Resource.Success(
                                ArtistInfo(
                                    albumsAndAppearances = _artistInfoState.value.infoResource.data?.albumsAndAppearances
                                        ?: emptyAlbumsAndAppearances,
                                    artist = _artistInfoState.value.infoResource.data?.artist
                                        ?: emptyArtistExpanded,
                                    tracks = _artistInfoState.value.infoResource.data?.tracks?.map { track ->
                                        if (track.trackHash == trackHash) {
                                            track.copy(isFavorite = isFavorite)
                                        } else {
                                            track
                                        }
                                    } ?: emptyList()
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    fun onArtistInfoUiEvent(event: ArtistInfoUiEvent) {
        when (event) {
            is ArtistInfoUiEvent.OnLoadArtistInfo -> {
                getArtistInfo(event.artistHash)
                getSimilarArtists(event.artistHash)
            }

            is ArtistInfoUiEvent.OnRefresh -> {
                onArtistInfoUiEvent(ArtistInfoUiEvent.OnLoadArtistInfo(event.artistHash))
            }

            is ArtistInfoUiEvent.OnToggleArtistFavorite -> {
                toggleArtistFavorite(event.artistHash, event.isFavorite)
            }

            is ArtistInfoUiEvent.ToggleArtistTrackFavorite -> {
                toggleArtistTrackFavorite(event.trackHash, event.isFavorite)
            }

            ArtistInfoUiEvent.OnDownloadClicked -> download()

            else -> {

            }
        }
    }
}
