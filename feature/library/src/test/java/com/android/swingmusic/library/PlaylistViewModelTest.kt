package com.android.swingmusic.library

import androidx.lifecycle.SavedStateHandle
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.library.presentation.event.PlaylistUiEffect
import com.android.swingmusic.library.presentation.event.PlaylistUiEvent
import com.android.swingmusic.library.presentation.viewmodel.PlaylistViewModel
import com.android.swingmusic.playlist.domain.PlaylistPage
import com.android.swingmusic.playlist.domain.PlaylistRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class PlaylistViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private class PagedPlaylistRepository(
        trackCount: Int,
        private val failAfterFirstPage: Boolean = false,
        private val delegate: PlaylistRepository = FakePlaylistRepository(),
    ) : PlaylistRepository by delegate {
        private val tracks = List(trackCount) { track("t$it") }
        private var calls = 0

        override suspend fun getPlaylist(playlistId: String, start: Int, limit: Int): Resource<PlaylistPage> {
            if (calls++ > 0 && failAfterFirstPage) return Resource.Error(message = "offline")
            val end = minOf(tracks.size, start + limit)
            return Resource.Success(
                PlaylistPage(playlist(playlistId).copy(trackCount = tracks.size), tracks.subList(start, end))
            )
        }
    }

    private fun viewModel(repository: PlaylistRepository) =
        PlaylistViewModel(repository, FakeFavouritesRepository(), SavedStateHandle(mapOf("playlistId" to "1")))

    @Test
    fun `downloading hands over the loaded tracks when that is the whole playlist`() = runTest {
        val viewModel = viewModel(PagedPlaylistRepository(trackCount = 3))

        viewModel.onEvent(PlaylistUiEvent.OnDownloadClicked)

        val effect = viewModel.uiEffect.first() as PlaylistUiEffect.DownloadTracks
        assertEquals(listOf("t0", "t1", "t2"), effect.tracks.map { it.trackHash })
    }

    @Test
    fun `downloading fetches the tracks that aren't loaded yet`() = runTest {
        val viewModel = viewModel(PagedPlaylistRepository(trackCount = 120))
        assertEquals(50, viewModel.uiState.value.tracks.size)

        viewModel.onEvent(PlaylistUiEvent.OnDownloadClicked)

        val effect = viewModel.uiEffect.first() as PlaylistUiEffect.DownloadTracks
        assertEquals(120, effect.tracks.size)
        assertEquals(120, viewModel.uiState.value.tracks.size)
        assertFalse(viewModel.uiState.value.isPreparingDownload)
    }

    @Test
    fun `a failed fetch downloads nothing rather than part of the playlist`() = runTest {
        val viewModel = viewModel(PagedPlaylistRepository(trackCount = 120, failAfterFirstPage = true))

        viewModel.onEvent(PlaylistUiEvent.OnDownloadClicked)

        assertEquals(PlaylistUiEffect.ShowSnackbar("offline"), viewModel.uiEffect.first())
        assertEquals(50, viewModel.uiState.value.tracks.size)
        assertFalse(viewModel.uiState.value.isPreparingDownload)
    }
}
