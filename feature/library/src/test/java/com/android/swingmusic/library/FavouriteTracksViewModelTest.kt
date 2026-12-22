package com.android.swingmusic.library

import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.library.domain.FavouritesPage
import com.android.swingmusic.library.domain.FavouritesRepository
import com.android.swingmusic.library.presentation.event.FavouriteTracksUiEffect
import com.android.swingmusic.library.presentation.event.FavouriteTracksUiEvent
import com.android.swingmusic.library.presentation.viewmodel.FavouriteTracksViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FavouriteTracksViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private fun viewModel(favourites: FakeFavouritesRepository) =
        FavouriteTracksViewModel(FakeLibraryRepository(), favourites)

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
        val viewModel = FavouriteTracksViewModel(FakeLibraryRepository(), favourites)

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
