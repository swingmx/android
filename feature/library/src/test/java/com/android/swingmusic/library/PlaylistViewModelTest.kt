package com.android.swingmusic.library

import androidx.lifecycle.SavedStateHandle
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.library.presentation.event.PlaylistUiEffect
import com.android.swingmusic.library.presentation.event.PlaylistUiEvent
import com.android.swingmusic.library.presentation.viewmodel.PlaylistViewModel
import com.android.swingmusic.playlist.domain.PlaylistPage
import com.android.swingmusic.playlist.domain.PlaylistRepository
import com.google.gson.Gson
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlaylistViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private class PagedPlaylistRepository(
        trackCount: Int,
        private val failAfterFirstPage: Boolean = false,
        var unreachable: Boolean = false,
        private val delegate: PlaylistRepository = FakePlaylistRepository(),
    ) : PlaylistRepository by delegate {
        private val tracks = List(trackCount) { track("t$it") }
        private var calls = 0

        override suspend fun getPlaylist(playlistId: String, start: Int, limit: Int): Resource<PlaylistPage> {
            if (unreachable) return Resource.Error(message = "unreachable")
            if (calls++ > 0 && failAfterFirstPage) return Resource.Error(message = "offline")
            val end = minOf(tracks.size, start + limit)
            return Resource.Success(
                PlaylistPage(playlist(playlistId).copy(trackCount = tracks.size), tracks.subList(start, end))
            )
        }
    }

    private fun viewModel(
        repository: PlaylistRepository,
        downloads: FakeDownloadRepository = FakeDownloadRepository(),
    ) = PlaylistViewModel(
        repository, FakeFavouritesRepository(), downloads, SavedStateHandle(mapOf("playlistId" to "1"))
    )

    private fun downloadedPlaylist(snapshot: String? = Gson().toJson(playlist("1").copy(name = "Road trip"))) =
        FakeDownloadRepository(
            tracks = listOf(
                downloadedTrack("a"),
                downloadedTrack("d"),
                downloadedTrack("x", state = DownloadState.FAILED),
                downloadedTrack("other"),
            ),
            groups = listOf(
                DownloadGroup(
                    id = DownloadGroup.playlistId("1"), kind = DownloadGroupKind.PLAYLIST, name = "Saved name",
                    image = "cover.webp", trackHashes = listOf("d", "x", "a"), snapshot = snapshot
                )
            )
        )

    @Test
    fun `a failed load shows the downloaded playlist in its saved order`() {
        val viewModel = viewModel(PagedPlaylistRepository(trackCount = 3, unreachable = true), downloadedPlaylist())

        val state = viewModel.uiState.value
        assertTrue(state.isOfflineCopy)
        assertNull(state.errorLoadingPlaylist)
        assertFalse(state.isLoadingPlaylist)
        assertEquals(listOf("d", "a"), state.tracks.map { it.trackHash })
        assertEquals("Road trip", state.playlist?.name)
        assertEquals(2, state.playlist?.trackCount)
        assertFalse(state.hasMoreTracks)
    }

    @Test
    fun `an offline copy without a snapshot takes its header from the download`() {
        val viewModel = viewModel(
            PagedPlaylistRepository(trackCount = 3, unreachable = true),
            downloadedPlaylist(snapshot = null)
        )

        val playlist = viewModel.uiState.value.playlist
        assertTrue(viewModel.uiState.value.isOfflineCopy)
        assertEquals("Saved name", playlist?.name)
        assertEquals(listOf("cover.webp"), playlist?.images)
    }

    @Test
    fun `a failed load shows the error when the playlist isn't downloaded`() {
        val viewModel = viewModel(PagedPlaylistRepository(trackCount = 3, unreachable = true))

        val state = viewModel.uiState.value
        assertFalse(state.isOfflineCopy)
        assertNull(state.playlist)
        assertEquals("unreachable", state.errorLoadingPlaylist)
    }

    @Test
    fun `a failed load shows the error when no track of the download has finished`() {
        val downloads = downloadedPlaylist().apply {
            tracks.value = listOf(downloadedTrack("a", state = DownloadState.QUEUED))
        }
        val viewModel = viewModel(PagedPlaylistRepository(trackCount = 3, unreachable = true), downloads)

        assertFalse(viewModel.uiState.value.isOfflineCopy)
        assertEquals("unreachable", viewModel.uiState.value.errorLoadingPlaylist)
    }

    @Test
    fun `an online load refreshes and syncs the downloaded playlist`() {
        val downloads = downloadedPlaylist()
        val viewModel = viewModel(PagedPlaylistRepository(trackCount = 3), downloads)

        assertFalse(viewModel.uiState.value.isOfflineCopy)
        assertNotNull(viewModel.uiState.value.snapshot)
        assertEquals(listOf("updateGroupInfo:playlist:1", "syncGroups:playlist:1"), downloads.calls)
    }

    @Test
    fun `retrying from the offline copy asks the server first`() {
        val repository = PagedPlaylistRepository(trackCount = 3, unreachable = true)
        val viewModel = viewModel(repository, downloadedPlaylist())
        assertTrue(viewModel.uiState.value.isOfflineCopy)

        repository.unreachable = false
        viewModel.onEvent(PlaylistUiEvent.OnRetry)

        assertFalse(viewModel.uiState.value.isOfflineCopy)
        assertEquals(listOf("t0", "t1", "t2"), viewModel.uiState.value.tracks.map { it.trackHash })
    }

    @Test
    fun `the offline copy leaves edits out and keeps the download whole`() = runTest {
        val downloads = downloadedPlaylist()
        val viewModel = viewModel(PagedPlaylistRepository(trackCount = 3, unreachable = true), downloads)

        viewModel.onEvent(PlaylistUiEvent.OnMoreClicked)
        assertFalse(viewModel.uiState.value.showOptionsSheet)

        viewModel.onEvent(PlaylistUiEvent.OnRemoveTrack(track("d"), index = 0))
        assertEquals(listOf("d", "a"), viewModel.uiState.value.tracks.map { it.trackHash })

        viewModel.onEvent(PlaylistUiEvent.OnDownloadClicked)
        val effect = viewModel.uiEffect.first() as PlaylistUiEffect.DownloadTracks
        assertEquals(listOf("d", "x", "a"), effect.tracks.map { it.trackHash })
        assertTrue(downloads.calls.isEmpty())
    }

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
