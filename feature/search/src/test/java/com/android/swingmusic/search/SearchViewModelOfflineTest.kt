package com.android.swingmusic.search

import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.AlbumsSearchResult
import com.android.swingmusic.core.domain.model.ArtistsSearchResult
import com.android.swingmusic.core.domain.model.TopSearchResults
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.model.TrackArtist
import com.android.swingmusic.core.domain.model.TracksSearchResult
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.DownloadedTrack
import com.android.swingmusic.player.domain.repository.PlayerRepository
import com.android.swingmusic.search.data.NetworkStatus
import com.android.swingmusic.search.domain.repository.SearchRepository
import com.android.swingmusic.search.presentation.event.SearchUiEvent
import com.android.swingmusic.search.presentation.viewmodel.SearchViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelOfflineTest {

    private val dispatcher = StandardTestDispatcher()

    private var connected = true
    private var serverUp = true
    private var serverGate: CompletableDeferred<Unit>? = null
    private var downloads = emptyList<DownloadedTrack>()
    private val serverQueries = mutableListOf<String>()
    private val serverViewAllQueries = mutableListOf<String>()

    private val serverTrack = track("Server Song", "Online Artist", "Online Album")

    private val searchRepository = object : SearchRepository {
        override suspend fun getTopSearchResults(searchParams: String): Flow<Resource<TopSearchResults>> =
            flow {
                serverQueries += searchParams
                emit(Resource.Loading())
                serverGate?.await()
                if (serverUp) {
                    emit(
                        Resource.Success(
                            TopSearchResults(
                                topResultItem = null,
                                tracks = listOf(serverTrack),
                                albums = emptyList(),
                                artists = emptyList()
                            )
                        )
                    )
                } else {
                    emit(Resource.Error(message = "Error Searching Top Result"))
                }
            }

        override suspend fun getArtistTracks(artistHash: String): Flow<Resource<List<Track>>> =
            flowOf(Resource.Error(message = "unused"))

        override suspend fun getAlbumTracks(albumHash: String): Flow<Resource<List<Track>>> =
            flowOf(Resource.Error(message = "unused"))

        override suspend fun searchAllTracks(searchParams: String): Flow<Resource<TracksSearchResult>> {
            serverViewAllQueries += searchParams
            return flowOf(Resource.Error(message = "Error loading Tracks"))
        }

        override suspend fun searchAllAlbums(searchParams: String): Flow<Resource<AlbumsSearchResult>> {
            serverViewAllQueries += searchParams
            return flowOf(Resource.Error(message = "Error loading Albums"))
        }

        override suspend fun searchAllArtists(searchParams: String): Flow<Resource<ArtistsSearchResult>> {
            serverViewAllQueries += searchParams
            return flowOf(Resource.Error(message = "Error loading Artists"))
        }
    }

    private val downloadRepository = Proxy.newProxyInstance(
        DownloadRepository::class.java.classLoader,
        arrayOf(DownloadRepository::class.java)
    ) { _, method, _ ->
        if (method.name == "observeTracks") flowOf(downloads) else error("unexpected ${method.name}")
    } as DownloadRepository

    private val playerRepository = Proxy.newProxyInstance(
        PlayerRepository::class.java.classLoader,
        arrayOf(PlayerRepository::class.java)
    ) { _, method, _ -> error("unexpected ${method.name}") } as PlayerRepository

    private fun viewModel() = SearchViewModel(
        searchRepository = searchRepository,
        playerRepository = playerRepository,
        downloadRepository = downloadRepository,
        networkStatus = object : NetworkStatus {
            override fun isConnected() = connected
        }
    )

    private fun track(title: String, artist: String, album: String) = Track(
        album = album,
        albumTrackArtists = listOf(TrackArtist("artist-$artist", "$artist.webp", artist)),
        albumHash = "album-$album",
        trackArtists = listOf(TrackArtist("artist-$artist", "$artist.webp", artist)),
        bitrate = 320,
        duration = 200,
        filepath = "/music/$title.mp3",
        folder = "/music",
        image = "$album.webp",
        isFavorite = false,
        title = title,
        trackHash = "track-$title",
        disc = 1,
        trackNumber = 1
    )

    private fun downloaded(track: Track, state: DownloadState = DownloadState.COMPLETED) =
        DownloadedTrack(track, state, bytes = 1, pinned = false, quality = "original", failure = null)

    private val alive = track("Alive", "Sia", "This Is Acting")
    private val thrills = track("Cheap Thrills", "Sia", "This Is Acting")
    private val unfinished = track("Alive Unfinished", "Sia", "This Is Acting")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        downloads = listOf(
            downloaded(thrills),
            downloaded(alive),
            downloaded(unfinished, DownloadState.DOWNLOADING)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun SearchViewModel.type(query: String) =
        onSearchUiEvent(SearchUiEvent.OnSearchParamChanged(query))

    @Test
    fun `without a network connection downloads are searched and the server is not asked`() = runTest(dispatcher) {
        connected = false
        val viewModel = viewModel()

        viewModel.type("sia alive")
        advanceUntilIdle()

        val state = viewModel.searchState.value
        assertTrue(state.isOfflineResults)
        assertFalse(state.isError)
        assertFalse(state.isLoadingTopResult)
        assertFalse(state.isCheckingServer)
        assertEquals(listOf(alive), state.topSearchResults.tracks)
        assertEquals("track", state.topSearchResults.topResultItem?.type)
        assertEquals(alive.trackHash, state.topSearchResults.topResultItem?.trackHash)
        assertEquals(listOf("album-This Is Acting"), state.topSearchResults.albums.map { it.albumHash })
        assertEquals(listOf("Sia"), state.topSearchResults.artists.map { it.name })
        assertTrue(serverQueries.isEmpty())
    }

    @Test
    fun `a failed server search falls back to downloads`() = runTest(dispatcher) {
        serverUp = false
        val viewModel = viewModel()

        viewModel.type("sia")
        advanceUntilIdle()

        val state = viewModel.searchState.value
        assertTrue(state.isOfflineResults)
        assertFalse(state.isError)
        assertFalse(state.isLoadingTopResult)
        assertEquals(listOf(thrills, alive), state.topSearchResults.tracks)
        assertEquals(listOf("sia"), serverQueries)
    }

    @Test
    fun `a failed server search with no finished downloads keeps the error`() = runTest(dispatcher) {
        serverUp = false
        downloads = listOf(downloaded(unfinished, DownloadState.DOWNLOADING))
        val viewModel = viewModel()

        viewModel.type("alive")
        advanceUntilIdle()

        val state = viewModel.searchState.value
        assertTrue(state.isError)
        assertFalse(state.isOfflineResults)
        assertEquals("Error Searching Top Result", state.errorMessage)
    }

    @Test
    fun `no connection and no downloads keeps the error`() = runTest(dispatcher) {
        connected = false
        serverUp = false
        downloads = emptyList()
        val viewModel = viewModel()

        viewModel.type("alive")
        advanceUntilIdle()

        assertTrue(viewModel.searchState.value.isError)
        assertFalse(viewModel.searchState.value.isOfflineResults)
    }

    @Test
    fun `downloads that do not match give empty offline results instead of an error`() = runTest(dispatcher) {
        serverUp = false
        val viewModel = viewModel()

        viewModel.type("zzz")
        advanceUntilIdle()

        val state = viewModel.searchState.value
        assertTrue(state.isOfflineResults)
        assertFalse(state.isError)
        assertTrue(state.hasSearched)
        assertNull(state.topSearchResults.topResultItem)
        assertTrue(state.topSearchResults.tracks.isEmpty())
    }

    @Test
    fun `retry that reaches the server leaves offline results`() = runTest(dispatcher) {
        serverUp = false
        val viewModel = viewModel()
        viewModel.type("sia")
        advanceUntilIdle()
        assertTrue(viewModel.searchState.value.isOfflineResults)

        serverUp = true
        serverGate = CompletableDeferred()
        viewModel.onSearchUiEvent(SearchUiEvent.OnRetrySearchTopResults)
        advanceUntilIdle()

        val retrying = viewModel.searchState.value
        assertTrue(retrying.isCheckingServer)
        assertTrue(retrying.isOfflineResults)
        assertFalse(retrying.isLoadingTopResult)
        assertEquals(listOf(thrills, alive), retrying.topSearchResults.tracks)

        serverGate?.complete(Unit)
        advanceUntilIdle()

        val state = viewModel.searchState.value
        assertFalse(state.isOfflineResults)
        assertFalse(state.isCheckingServer)
        assertEquals(listOf(serverTrack), state.topSearchResults.tracks)
    }

    @Test
    fun `retry that fails keeps offline results`() = runTest(dispatcher) {
        connected = false
        serverUp = false
        val viewModel = viewModel()
        viewModel.type("sia")
        advanceUntilIdle()

        viewModel.onSearchUiEvent(SearchUiEvent.OnRetrySearchTopResults)
        advanceUntilIdle()

        val state = viewModel.searchState.value
        assertTrue(state.isOfflineResults)
        assertFalse(state.isCheckingServer)
        assertFalse(state.isError)
        assertEquals(listOf(thrills, alive), state.topSearchResults.tracks)
        assertEquals(listOf("sia"), serverQueries)
    }

    @Test
    fun `a later query that reaches the server returns to normal`() = runTest(dispatcher) {
        serverUp = false
        val viewModel = viewModel()
        viewModel.type("sia")
        advanceUntilIdle()

        serverUp = true
        viewModel.type("alive")
        advanceUntilIdle()

        val state = viewModel.searchState.value
        assertFalse(state.isOfflineResults)
        assertEquals(listOf(serverTrack), state.topSearchResults.tracks)
    }

    @Test
    fun `while the server stays down a new query shows downloads without a loading state`() = runTest(dispatcher) {
        serverUp = false
        val viewModel = viewModel()
        viewModel.type("sia")
        advanceUntilIdle()

        serverGate = CompletableDeferred()
        viewModel.type("alive")
        advanceUntilIdle()

        val waiting = viewModel.searchState.value
        assertTrue(waiting.isOfflineResults)
        assertTrue(waiting.isCheckingServer)
        assertFalse(waiting.isLoadingTopResult)
        assertEquals(listOf(alive), waiting.topSearchResults.tracks)

        serverGate?.complete(Unit)
        advanceUntilIdle()

        assertTrue(viewModel.searchState.value.isOfflineResults)
        assertFalse(viewModel.searchState.value.isCheckingServer)
        assertEquals(listOf(alive), viewModel.searchState.value.topSearchResults.tracks)
    }

    @Test
    fun `view all lists come from downloads while offline`() = runTest(dispatcher) {
        connected = false
        val viewModel = viewModel()
        viewModel.type("sia")
        advanceUntilIdle()

        viewModel.onSearchUiEvent(SearchUiEvent.OnSearchAllTacks("sia"))
        viewModel.onSearchUiEvent(SearchUiEvent.OnSearchAllAlbums("sia"))
        viewModel.onSearchUiEvent(SearchUiEvent.OnSearchAllArtists("sia"))
        advanceUntilIdle()

        val state = viewModel.searchState.value
        assertEquals(listOf(thrills, alive), state.viewAllTracks?.data)
        assertEquals(listOf("This Is Acting"), state.viewAllAlbums?.data?.map { it.title })
        assertEquals(listOf("Sia"), state.viewAllArtists?.data?.map { it.name })
        assertTrue(serverViewAllQueries.isEmpty())
    }

    @Test
    fun `view all asks the server when results are not offline`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.type("sia")
        advanceUntilIdle()

        viewModel.onSearchUiEvent(SearchUiEvent.OnSearchAllTacks("sia"))
        advanceUntilIdle()

        assertEquals(listOf("sia"), serverViewAllQueries)
    }
}
