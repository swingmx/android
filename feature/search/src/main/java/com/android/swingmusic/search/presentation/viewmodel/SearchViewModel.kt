package com.android.swingmusic.search.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.Artist
import com.android.swingmusic.core.domain.model.TopResultItem
import com.android.swingmusic.core.domain.model.TopSearchResults
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadSearch
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.player.domain.repository.PlayerRepository
import com.android.swingmusic.search.data.NetworkStatus
import com.android.swingmusic.search.domain.repository.SearchRepository
import com.android.swingmusic.search.presentation.event.SearchUiEvent
import com.android.swingmusic.search.presentation.state.SearchState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val playerRepository: PlayerRepository,
    private val downloadRepository: DownloadRepository,
    private val networkStatus: NetworkStatus
) : ViewModel() {

    private val _searchState = MutableStateFlow(SearchState())
    val searchState: StateFlow<SearchState> = _searchState.asStateFlow()

    private val _searchParams = MutableStateFlow("")

    private var topResultsJob: Job? = null

    private fun updateSearchState(update: SearchState.() -> SearchState) {
        _searchState.update { it.update() }
    }

    init {
        viewModelScope.launch {
            _searchParams
                .debounce(500)
                .distinctUntilChanged()
                .collectLatest { query ->
                    if (query.isNotBlank()) {
                        searchTopResults(query)
                    }
                }
        }
    }

    private fun searchTopResults(params: String, isRetry: Boolean = false) {
        topResultsJob?.cancel()
        topResultsJob = viewModelScope.launch {
            val keepsDownloads = isRetry && _searchState.value.isOfflineResults
            if (keepsDownloads) {
                updateSearchState { copy(isCheckingServer = true) }
            } else if (!networkStatus.isConnected() && showDownloadedMatches(params)) {
                return@launch
            }

            searchRepository.getTopSearchResults(params).collectLatest { result ->
                when (result) {
                    is Resource.Loading -> {
                        if (!keepsDownloads) {
                            updateSearchState {
                                copy(
                                    isLoadingTopResult = true,
                                    hasSearched = true,
                                    isOfflineResults = false,
                                    topItemTracks = null
                                )
                            }
                        }
                    }

                    is Resource.Error -> {
                        if (keepsDownloads) {
                            updateSearchState { copy(isCheckingServer = false) }
                        } else if (!showDownloadedMatches(params)) {
                            updateSearchState {
                                copy(
                                    isError = true,
                                    isLoadingTopResult = false,
                                    isOfflineResults = false,
                                    isCheckingServer = false,
                                    errorMessage = result.message
                                )
                            }
                        }
                    }

                    is Resource.Success -> {
                        val topResultItem = result.data?.topResultItem
                        val tracks = result.data?.tracks ?: emptyList()
                        val albums = result.data?.albums ?: emptyList()
                        val artists = result.data?.artists ?: emptyList()

                        updateSearchState {
                            copy(
                                viewAllSearchParam = searchParams,
                                isError = false,
                                isLoadingTopResult = false,
                                isOfflineResults = false,
                                isCheckingServer = false,
                                topSearchResults = TopSearchResults(
                                    topResultItem = topResultItem,
                                    tracks = tracks,
                                    albums = albums,
                                    artists = artists
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun downloadedTracks(): List<Track> =
        downloadRepository.observeTracks().first()
            .filter { it.state == DownloadState.COMPLETED }
            .map { it.track }

    /** Returns false, changing nothing, when there are no finished downloads to search. */
    private suspend fun showDownloadedMatches(params: String): Boolean {
        val downloads = downloadedTracks()
        if (downloads.isEmpty()) return false
        val matches = DownloadSearch.match(params, downloads)

        updateSearchState {
            copy(
                viewAllSearchParam = params,
                isError = false,
                isLoadingTopResult = false,
                hasSearched = true,
                isOfflineResults = true,
                isCheckingServer = false,
                topItemTracks = null,
                topSearchResults = TopSearchResults(
                    topResultItem = matches.firstOrNull()?.toTopResultItem(),
                    tracks = matches,
                    albums = DownloadSearch.albums(matches),
                    artists = DownloadSearch.artists(matches)
                )
            )
        }
        return true
    }

    private fun Track.toTopResultItem(): TopResultItem {
        val artists = trackArtists.map {
            Artist(
                artistHash = it.artistHash,
                colors = emptyList(),
                createdDate = 0.0,
                helpText = "",
                image = it.image,
                name = it.name
            )
        }
        return TopResultItem(
            id = 0,
            type = "track",
            albumCount = 0,
            artistHash = artists.firstOrNull()?.artistHash ?: "",
            albumHash = albumHash,
            trackHash = trackHash,
            genres = emptyList(),
            trackCount = 0,
            albumcount = 0,
            color = "",
            createdDate = 0,
            date = 0,
            duration = duration,
            favUserIds = emptyList(),
            genreHashes = "",
            image = image,
            lastPlayed = 0,
            name = title,
            playCount = 0,
            playDuration = 0,
            trackcount = 0,
            album = album,
            albumArtists = DownloadSearch.albums(listOf(this)).first().albumArtists,
            artistHashes = artists.map { it.artistHash },
            artists = artists,
            bitrate = bitrate,
            explicit = false,
            filepath = filepath,
            folder = folder,
            isFavorite = isFavorite,
            title = title
        )
    }

    private fun getTopItemTracks(event: SearchUiEvent) {
        viewModelScope.launch {
            val request = when (event) {
                is SearchUiEvent.OnGetArtistTracks -> {
                    searchRepository.getArtistTracks(event.artistHash)
                }

                is SearchUiEvent.OnGetAlbumTacks -> {
                    searchRepository.getAlbumTracks(event.albumHash)
                }

                else -> null
            }

            request?.let { flow ->
                flow.collectLatest { resource ->
                    when (resource) {
                        is Resource.Loading -> {
                            updateSearchState { copy(isLoadingTopItemTracks = true) }
                        }

                        is Resource.Success -> {
                            val tracks = resource.data

                            updateSearchState {
                                copy(
                                    isLoadingTopItemTracks = false,
                                    topItemTracks = tracks
                                )
                            }
                        }

                        is Resource.Error -> {
                            updateSearchState {
                                copy(isLoadingTopItemTracks = false)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun searchAllTracks(searchParams: String) {
        viewModelScope.launch {
            if (_searchState.value.isOfflineResults) {
                val matches = DownloadSearch.match(searchParams, downloadedTracks()).let { it }
                updateSearchState { copy(viewAllTracks = Resource.Success(matches)) }
                return@launch
            }

            searchRepository.searchAllTracks(searchParams).collectLatest { response ->
                val resource = when (response) {
                    is Resource.Loading -> Resource.Loading()
                    is Resource.Error -> Resource.Error(message = response.message!!)
                    is Resource.Success -> Resource.Success(data = response.data!!.result)
                }

                updateSearchState {
                    copy(viewAllTracks = resource)
                }
            }
        }
    }

    private fun searchAllAlbums(searchParams: String) {
        viewModelScope.launch {
            if (_searchState.value.isOfflineResults) {
                val matches = DownloadSearch.match(searchParams, downloadedTracks()).let { DownloadSearch.albums(it) }
                updateSearchState { copy(viewAllAlbums = Resource.Success(matches)) }
                return@launch
            }

            searchRepository.searchAllAlbums(searchParams).collectLatest { response ->
                val resource = when (response) {
                    is Resource.Loading -> Resource.Loading()
                    is Resource.Error -> Resource.Error(message = response.message!!)
                    is Resource.Success -> Resource.Success(data = response.data!!.result)
                }

                updateSearchState {
                    copy(viewAllAlbums = resource)
                }
            }
        }
    }

    private fun searchAllArtists(searchParams: String) {
        viewModelScope.launch {
            if (_searchState.value.isOfflineResults) {
                val matches = DownloadSearch.match(searchParams, downloadedTracks()).let { DownloadSearch.artists(it) }
                updateSearchState { copy(viewAllArtists = Resource.Success(matches)) }
                return@launch
            }

            searchRepository.searchAllArtists(searchParams).collectLatest { response ->
                val resource = when (response) {
                    is Resource.Loading -> Resource.Loading()
                    is Resource.Error -> Resource.Error(message = response.message!!)
                    is Resource.Success -> Resource.Success(data = response.data!!.result)
                }

                updateSearchState {
                    copy(viewAllArtists = resource)
                }
            }
        }
    }

    private fun clearSearchAllResources() {
        updateSearchState {
            copy(
                viewAllTracks = null,
                viewAllAlbums = null,
                viewAllArtists = null
            )
        }
    }

    private fun clearSearchStates() {
        updateSearchState {
            SearchState()
        }
    }

    private fun toggleSearchTrackFavorite(trackHash: String, isFavorite: Boolean) {
        viewModelScope.launch {
            // Optimistically update the UI
            _searchState.update { currentState ->
                val updatedAllTracks = currentState.viewAllTracks?.data.orEmpty().map { track ->
                    if (track.trackHash == trackHash) {
                        track.copy(isFavorite = !isFavorite)
                    } else {
                        track
                    }
                }

                val updatedTopSearchTracks = currentState.topSearchResults.tracks.map { track ->
                    if (track.trackHash == trackHash) {
                        track.copy(isFavorite = !isFavorite)
                    } else {
                        track
                    }
                }

                currentState.copy(
                    viewAllTracks = Resource.Success(updatedAllTracks),
                    topSearchResults = currentState.topSearchResults.copy(
                        tracks = updatedTopSearchTracks
                    )
                )
            }

            val request = if (isFavorite) {
                playerRepository.removeTrackFromFavorite(trackHash)
            } else {
                playerRepository.addTrackToFavorite(trackHash)
            }

            request.collectLatest { result ->
                when (result) {
                    is Resource.Loading -> {
                        // No-op
                    }

                    is Resource.Success -> {
                        _searchState.update { currentState ->
                            val updatedAllTracks =
                                currentState.viewAllTracks?.data.orEmpty().map { track ->
                                    if (track.trackHash == trackHash) {
                                        track.copy(isFavorite = result.data ?: false)
                                    } else {
                                        track
                                    }
                                }

                            val updatedTopSearchTracks =
                                currentState.topSearchResults.tracks.map { track ->
                                    if (track.trackHash == trackHash) {
                                        track.copy(isFavorite = result.data ?: false)
                                    } else {
                                        track
                                    }
                                }

                            currentState.copy(
                                viewAllTracks = Resource.Success(updatedAllTracks),
                                topSearchResults = currentState.topSearchResults.copy(
                                    tracks = updatedTopSearchTracks
                                )
                            )
                        }
                    }

                    is Resource.Error -> {
                        _searchState.update { currentState ->
                            val revertedAllTracks =
                                currentState.viewAllTracks?.data.orEmpty().map { track ->
                                    if (track.trackHash == trackHash) {
                                        track.copy(isFavorite = isFavorite) // revert
                                    } else {
                                        track
                                    }
                                }

                            val updatedTopSearchTracks =
                                currentState.topSearchResults.tracks.map { track ->
                                    if (track.trackHash == trackHash) {
                                        track.copy(isFavorite = isFavorite)
                                    } else {
                                        track
                                    }
                                }

                            currentState.copy(
                                viewAllTracks = Resource.Success(revertedAllTracks),
                                topSearchResults = currentState.topSearchResults.copy(
                                    tracks = updatedTopSearchTracks
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    fun onSearchUiEvent(event: SearchUiEvent) {
        when (event) {
            is SearchUiEvent.OnSearchParamChanged -> {
                _searchParams.value = event.searchParams.trim()
                updateSearchState { copy(searchParams = event.searchParams) }
            }

            is SearchUiEvent.OnRetrySearchTopResults -> {
                _searchState.value.searchParams.trim().let {
                    if (it.isNotBlank()) {
                        searchTopResults(it, isRetry = true)
                    }
                }
            }

            is SearchUiEvent.OnGetArtistTracks -> {
                getTopItemTracks(event)
            }

            is SearchUiEvent.OnGetAlbumTacks -> {
                getTopItemTracks(event)
            }

            is SearchUiEvent.OnSearchAllTacks -> {
                searchAllTracks(event.searchParams)
            }

            is SearchUiEvent.OnSearchAllAlbums -> {
                searchAllAlbums(event.searchParams)
            }

            is SearchUiEvent.OnSearchAllArtists -> {
                searchAllArtists(event.searchParams)
            }

            is SearchUiEvent.OnClearSearchAllResources -> {
                clearSearchAllResources()
            }

            is SearchUiEvent.OnClearSearchStates -> {
                topResultsJob?.cancel()
                clearSearchStates()
                onSearchUiEvent(
                    SearchUiEvent.OnSearchParamChanged("")
                )
            }

            is SearchUiEvent.OnToggleTrackFavorite -> {
                toggleSearchTrackFavorite(
                    trackHash = event.trackHash,
                    isFavorite = event.isFavorite
                )
            }
        }
    }
}
