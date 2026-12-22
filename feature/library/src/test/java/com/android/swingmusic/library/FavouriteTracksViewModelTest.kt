package com.android.swingmusic.library

import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.library.domain.FavouritesPage
import com.android.swingmusic.library.domain.FavouritesRepository
import com.android.swingmusic.library.presentation.event.FavouriteTracksUiEffect
import com.android.swingmusic.library.presentation.event.FavouriteTracksUiEvent
import com.android.swingmusic.library.presentation.viewmodel.FavouriteTracksViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FavouriteTracksViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private fun viewModel(
        favourites: FavouritesRepository,
        downloads: FakeDownloadRepository = FakeDownloadRepository(),
    ) = FavouriteTracksViewModel(FakeLibraryRepository(), favourites, downloads)

    private fun downloadedFavourites() = FakeDownloadRepository(
        tracks = listOf(
            downloadedTrack("a"),
            downloadedTrack("b", state = DownloadState.DOWNLOADING),
            downloadedTrack("c"),
            downloadedTrack("other"),
        ),
        groups = listOf(
            DownloadGroup(
                id = DownloadGroup.FAVOURITES_ID, kind = DownloadGroupKind.FAVOURITES, name = "Favourites",
                image = "", trackHashes = listOf("c", "b", "a"), autoSync = true
            )
        )
    )

    private class Unreachable(
        private val delegate: FavouritesRepository = FakeFavouritesRepository(),
        var unreachable: Boolean = true,
    ) : FavouritesRepository by delegate {
        override suspend fun getTracks(start: Int, limit: Int): Resource<FavouritesPage<Track>> =
            if (unreachable) Resource.Error(message = "unreachable") else delegate.getTracks(start, limit)
    }

    @Test
    fun `a failed load shows the downloaded favourites in their saved order`() {
        val viewModel = viewModel(Unreachable(), downloadedFavourites())

        val state = viewModel.uiState.value
        assertTrue(state.isOfflineCopy)
        assertNull(state.errorLoadingTracks)
        assertFalse(state.isLoadingTracks)
        assertEquals(listOf("c", "a"), state.tracks.map { it.trackHash })
        assertEquals(2, state.total)
        assertTrue(state.endReached)
    }

    @Test
    fun `a failed load shows the error when favourites aren't downloaded`() {
        val downloads = FakeDownloadRepository(tracks = listOf(downloadedTrack("a")))
        val viewModel = viewModel(Unreachable(), downloads)

        val state = viewModel.uiState.value
        assertFalse(state.isOfflineCopy)
        assertTrue(state.tracks.isEmpty())
        assertEquals("unreachable", state.errorLoadingTracks)
    }

    @Test
    fun `an online load syncs the downloaded favourites`() {
        val downloads = downloadedFavourites()
        val viewModel = viewModel(FakeFavouritesRepository(), downloads)

        assertFalse(viewModel.uiState.value.isOfflineCopy)
        assertEquals(listOf("syncGroups:${DownloadGroup.FAVOURITES_ID}"), downloads.calls)
    }

    @Test
    fun `retrying from the offline copy asks the server first`() {
        val favourites = Unreachable()
        val viewModel = viewModel(favourites, downloadedFavourites())
        assertTrue(viewModel.uiState.value.isOfflineCopy)

        favourites.unreachable = false
        viewModel.onEvent(FavouriteTracksUiEvent.OnRetry)

        assertFalse(viewModel.uiState.value.isOfflineCopy)
        assertEquals(listOf("a", "b", "c"), viewModel.uiState.value.tracks.map { it.trackHash })
    }

    @Test
    fun `the offline copy can't unfavourite and keeps the download whole`() = runTest {
        val favourites = FakeFavouritesRepository()
        val viewModel = viewModel(Unreachable(favourites), downloadedFavourites())

        viewModel.onEvent(FavouriteTracksUiEvent.OnUnfavouriteTrack(track("c")))
        assertEquals(listOf("c", "a"), viewModel.uiState.value.tracks.map { it.trackHash })
        assertTrue(favourites.setFavouriteCalls.isEmpty())
        assertEquals(
            FavouriteTracksUiEffect.ShowSnackbar("Favourites can't be changed offline"),
            viewModel.uiEffect.first()
        )

        viewModel.onEvent(FavouriteTracksUiEvent.OnDownloadClicked)
        val effect = viewModel.uiEffect.first() as FavouriteTracksUiEffect.DownloadTracks
        assertEquals(listOf("c", "b", "a"), effect.tracks.map { it.trackHash })
    }

    @Test
    fun `loads the first page with its total`() {
        val viewModel = viewModel(FakeFavouritesRepository())

        val state = viewModel.uiState.value
        assertEquals(listOf("a", "b", "c"), state.tracks.map { it.trackHash })
        assertEquals(3, state.total)
        assertTrue(state.endReached)
    }

    @Test
    fun `unfavouriting removes the track and offers undo`() = runTest {
        val favourites = FakeFavouritesRepository()
        val viewModel = viewModel(favourites)

        viewModel.onEvent(FavouriteTracksUiEvent.OnUnfavouriteTrack(track("b")))

        assertEquals(listOf("a", "c"), viewModel.uiState.value.tracks.map { it.trackHash })
        assertEquals(2, viewModel.uiState.value.total)
        assertEquals(listOf("b" to false), favourites.setFavouriteCalls)
        assertEquals(
            FavouriteTracksUiEffect.ShowSnackbar("Removed from favourites", undoable = true),
            viewModel.uiEffect.first()
        )
    }

    @Test
    fun `undo puts the track back where it was and favourites it again`() {
        val favourites = FakeFavouritesRepository()
        val viewModel = viewModel(favourites)

        viewModel.onEvent(FavouriteTracksUiEvent.OnUnfavouriteTrack(track("b")))
        viewModel.onEvent(FavouriteTracksUiEvent.OnUndoUnfavourite)

        assertEquals(listOf("a", "b", "c"), viewModel.uiState.value.tracks.map { it.trackHash })
        assertEquals(3, viewModel.uiState.value.total)
        assertEquals(listOf("b" to false, "b" to true), favourites.setFavouriteCalls)
    }

    @Test
    fun `a failed unfavourite restores the track`() = runTest {
        val favourites = FakeFavouritesRepository(setFavouriteResult = Resource.Error(message = "offline"))
        val viewModel = viewModel(favourites)

        viewModel.onEvent(FavouriteTracksUiEvent.OnUnfavouriteTrack(track("b")))

        assertEquals(listOf("a", "b", "c"), viewModel.uiState.value.tracks.map { it.trackHash })
        assertEquals(FavouriteTracksUiEffect.ShowSnackbar("offline"), viewModel.uiEffect.first())
    }

    @Test
    fun `playing from a track queues every favourite from that index`() = runTest {
        val viewModel = viewModel(FakeFavouritesRepository())

        viewModel.onEvent(FavouriteTracksUiEvent.OnTrackClicked(index = 1))

        val effect = viewModel.uiEffect.first() as FavouriteTracksUiEffect.PlayTracks
        assertEquals(listOf("a", "b", "c"), effect.tracks.map { it.trackHash })
        assertEquals(1, effect.startIndex)
    }

    @Test
    fun `downloading hands over the loaded favourites when that is all of them`() = runTest {
        val viewModel = viewModel(FakeFavouritesRepository())

        viewModel.onEvent(FavouriteTracksUiEvent.OnDownloadClicked)

        val effect = viewModel.uiEffect.first() as FavouriteTracksUiEffect.DownloadTracks
        assertEquals(listOf("a", "b", "c"), effect.tracks.map { it.trackHash })
    }

    @Test
    fun `downloading fetches the favourites that aren't loaded yet`() = runTest {
        val all = MutableList(120) { track("t$it") }
        val viewModel = viewModel(FakeFavouritesRepository(tracks = all))
        assertEquals(50, viewModel.uiState.value.tracks.size)

        viewModel.onEvent(FavouriteTracksUiEvent.OnDownloadClicked)

        val effect = viewModel.uiEffect.first() as FavouriteTracksUiEffect.DownloadTracks
        assertEquals(all.map { it.trackHash }, effect.tracks.map { it.trackHash })
        assertEquals(120, viewModel.uiState.value.tracks.size)
        assertTrue(viewModel.uiState.value.endReached)
        assertFalse(viewModel.uiState.value.isPreparingDownload)
    }

    @Test
    fun `a failed fetch downloads nothing rather than part of the favourites`() = runTest {
        val favourites = FailingAfterFirstPage(FakeFavouritesRepository(tracks = MutableList(120) { track("t$it") }))
        val viewModel = viewModel(favourites)

        viewModel.onEvent(FavouriteTracksUiEvent.OnDownloadClicked)

        assertEquals(FavouriteTracksUiEffect.ShowSnackbar("offline"), viewModel.uiEffect.first())
        assertEquals(50, viewModel.uiState.value.tracks.size)
        assertFalse(viewModel.uiState.value.isPreparingDownload)
    }

    private class FailingAfterFirstPage(private val delegate: FavouritesRepository) : FavouritesRepository by delegate {
        private var calls = 0

        override suspend fun getTracks(start: Int, limit: Int): Resource<FavouritesPage<Track>> =
            if (calls++ == 0) delegate.getTracks(start, limit) else Resource.Error(message = "offline")
    }
}
