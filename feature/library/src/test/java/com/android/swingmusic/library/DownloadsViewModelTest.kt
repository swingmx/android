package com.android.swingmusic.library

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.QueueSource
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.domain.DownloadWait
import com.android.swingmusic.downloads.domain.DownloadedTrack
import com.android.swingmusic.library.presentation.event.DownloadsUiEffect
import com.android.swingmusic.library.presentation.event.DownloadsUiEvent
import com.android.swingmusic.library.presentation.viewmodel.DownloadsViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private fun downloaded(
    hash: String,
    state: DownloadState = DownloadState.COMPLETED,
    pinned: Boolean = false,
    trackNumber: Int = 1,
) = DownloadedTrack(
    track = track(hash).copy(trackNumber = trackNumber),
    state = state,
    bytes = 100,
    pinned = pinned,
    quality = "original",
    failure = null
)

private val album = DownloadGroup(
    id = DownloadGroup.albumId("x"), kind = DownloadGroupKind.ALBUM, name = "Album x", image = "x.webp",
    trackHashes = listOf("a", "b", "c")
)

private val playlist = DownloadGroup(
    id = DownloadGroup.playlistId("7"), kind = DownloadGroupKind.PLAYLIST, name = "Road trip", image = "",
    trackHashes = listOf("d", "a")
)

class FakeDownloadRepository(
    tracks: List<DownloadedTrack> = emptyList(),
    groups: List<DownloadGroup> = emptyList(),
    waitingFor: DownloadWait? = null,
) : DownloadRepository {
    val tracks = MutableStateFlow(tracks)
    val groups = MutableStateFlow(groups)
    val waitingFor = MutableStateFlow(waitingFor)
    val calls = mutableListOf<String>()
    var failWith: Exception? = null

    private fun record(call: String) {
        failWith?.let { throw it }
        calls += call
    }

    override fun observeStatus(): Flow<Map<String, DownloadStatus>> =
        tracks.map { list -> list.associate { it.track.trackHash to DownloadStatus(it.state) } }

    override fun observeTracks(): Flow<List<DownloadedTrack>> = tracks
    override fun observeGroups(): Flow<List<DownloadGroup>> = groups
    override fun observeWaitingFor(): Flow<DownloadWait?> = waitingFor
    override fun observeTotalBytes(): Flow<Long> =
        tracks.map { list -> list.filter { it.state == DownloadState.COMPLETED }.sumOf { it.bytes } }

    override suspend fun download(tracks: List<Track>, group: DownloadGroup?) = record("download")
    override suspend fun remove(trackHash: String) = record("remove:$trackHash")
    override suspend fun removeGroup(groupId: String) = record("removeGroup:$groupId")
    override suspend fun stopGroup(groupId: String) = record("stopGroup:$groupId")
    override suspend fun resumeGroup(groupId: String) = record("resumeGroup:$groupId")
    override suspend fun cancelPending(groupId: String?) = record("cancelPending:$groupId")
    override suspend fun upgradeQuality(trackHashes: List<String>) = record("upgradeQuality")
    override suspend fun awaitDownloadsFinished() = Unit
    override suspend fun removeAll() = record("removeAll")
    override suspend fun pauseAll() = record("pauseAll")
    override suspend fun resumeAll() = record("resumeAll")
    override suspend fun retryFailed() = record("retryFailed")
    override suspend fun updateGroupInfo(group: DownloadGroup) = record("updateGroupInfo:${group.id}")
    override suspend fun streamCacheBytes(): Long = 0L
    override suspend fun clearStreamCache() = record("clearStreamCache")
    override fun observeCanTranscode(): Flow<Boolean> = MutableStateFlow(false)
    override suspend fun setAutoSync(groupId: String, enabled: Boolean) = record("setAutoSync:$groupId:$enabled")
    override suspend fun syncGroups(groupId: String?) = record("syncGroups:$groupId")
}

class DownloadsViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private fun viewModel(repository: FakeDownloadRepository) =
        DownloadsViewModel(FakeLibraryRepository(), repository, FakeFavouritesRepository())

    private fun library() = FakeDownloadRepository(
        tracks = listOf(
            downloaded("c", trackNumber = 3),
            downloaded("a", trackNumber = 1, pinned = true),
            downloaded("b", trackNumber = 2, state = DownloadState.DOWNLOADING),
            downloaded("d"),
            downloaded("e", pinned = true),
            downloaded("f", pinned = true, state = DownloadState.FAILED),
            downloaded("g", state = DownloadState.PAUSED),
        ),
        groups = listOf(album, playlist)
    )

    @Test
    fun `nothing downloaded is the empty state`() {
        val state = viewModel(FakeDownloadRepository()).uiState.value

        assertFalse(state.isLoading)
        assertTrue(state.isEmpty)
        assertEquals("https://server/", state.baseUrl)
    }

    @Test
    fun `totals count only finished downloads`() {
        val state = viewModel(library()).uiState.value

        assertEquals(listOf("c", "a", "d", "e"), state.tracks.map { it.trackHash })
        assertEquals(400L, state.totalBytes)
        assertEquals("4 songs · 400 B", state.summary)
        assertFalse(state.isEmpty)
    }

    @Test
    fun `groups hold their finished tracks in display order`() {
        val state = viewModel(library()).uiState.value

        assertEquals(listOf(album.id, playlist.id), state.groups.map { it.group.id })
        assertEquals(listOf("a", "c"), state.groups[0].tracks.map { it.trackHash })
        assertEquals("Album · 2 of 3 songs", state.groups[0].subtitle)
        assertEquals(listOf("d", "a"), state.groups[1].tracks.map { it.trackHash })
        assertEquals("Playlist · 2 songs", state.groups[1].subtitle)
    }

    @Test
    fun `loose tracks are finished pinned tracks that no group contains`() {
        val state = viewModel(library()).uiState.value

        assertEquals(listOf("e"), state.looseTracks.map { it.trackHash })
    }

    @Test
    fun `a group also lists its unfinished tracks, which don't play`() {
        val state = viewModel(library()).uiState.value

        assertEquals(listOf("a", "b", "c"), state.groups[0].allTracks.map { it.trackHash })
        assertEquals(listOf("a", "c"), state.groups[0].tracks.map { it.trackHash })
        assertEquals(DownloadState.DOWNLOADING, state.statuses["b"]?.state)
    }

    @Test
    fun `a group can be resumed while one of its tracks is stopped or failed`() {
        val repository = library()
        val viewModel = viewModel(repository)
        assertFalse(viewModel.uiState.value.groups[0].canResume)

        repository.tracks.value = listOf(
            downloaded("a"),
            downloaded("b", trackNumber = 2, state = DownloadState.PAUSED),
            downloaded("d", state = DownloadState.FAILED),
        )

        val state = viewModel.uiState.value
        assertTrue(state.groups[0].canResume)
        assertTrue(state.groups[1].canResume)

        viewModel.onEvent(DownloadsUiEvent.OnResumeGroupClicked(album.id))
        assertEquals(listOf("resumeGroup:${album.id}"), repository.calls)
    }

    @Test
    fun `unfinished tracks downloaded on their own are listed apart from the finished ones`() {
        val repository = library()
        repository.tracks.value += downloaded("h", pinned = true, state = DownloadState.PAUSED)
        val state = viewModel(repository).uiState.value

        assertEquals(listOf("e"), state.looseTracks.map { it.trackHash })
        assertEquals(listOf("f", "h"), state.unfinishedLooseTracks.map { it.trackHash })
        assertEquals(DownloadState.PAUSED, state.statuses["h"]?.state)
    }

    @Test
    fun `unfinished downloads are counted by what they need`() {
        val repository = library().apply { waitingFor.value = DownloadWait.WIFI }
        val state = viewModel(repository).uiState.value

        assertEquals(1, state.activeCount)
        assertEquals(1, state.pausedCount)
        assertEquals(1, state.failedCount)
        assertEquals(2, state.remainingCount)
        assertTrue(state.hasUnfinished)
        assertEquals(DownloadWait.WIFI, state.waitingFor)
    }

    @Test
    fun `state follows the repository`() {
        val repository = library()
        val viewModel = viewModel(repository)

        repository.tracks.value = listOf(downloaded("e", pinned = true))
        repository.groups.value = emptyList()

        val state = viewModel.uiState.value
        assertEquals(listOf("e"), state.looseTracks.map { it.trackHash })
        assertTrue(state.groups.isEmpty())
        assertFalse(state.hasUnfinished)
    }

    @Test
    fun `play all queues every finished download`() = runTest {
        val viewModel = viewModel(library())

        viewModel.onEvent(DownloadsUiEvent.OnShuffleAllClicked)

        val effect = viewModel.uiEffect.first() as DownloadsUiEffect.PlayTracks
        assertEquals(listOf("c", "a", "d", "e"), effect.tracks.map { it.trackHash })
        assertTrue(effect.shuffle)
        assertEquals(QueueSource.UNKNOWN, effect.source)
    }

    @Test
    fun `a track in an open group plays that group from the track`() = runTest {
        val viewModel = viewModel(library())

        viewModel.onEvent(DownloadsUiEvent.OnGroupClicked(album.id))
        viewModel.onEvent(DownloadsUiEvent.OnGroupTrackClicked(index = 1))

        assertEquals(album.id, viewModel.uiState.value.openGroup?.group?.id)
        val effect = viewModel.uiEffect.first() as DownloadsUiEffect.PlayTracks
        assertEquals(listOf("a", "c"), effect.tracks.map { it.trackHash })
        assertEquals(1, effect.startIndex)
        assertEquals(QueueSource.ALBUM(albumHash = "x", name = "Album x"), effect.source)
    }

    @Test
    fun `back closes an open group before leaving the screen`() = runTest {
        val viewModel = viewModel(library())
        viewModel.onEvent(DownloadsUiEvent.OnGroupClicked(playlist.id))

        viewModel.onEvent(DownloadsUiEvent.OnBackClicked)
        assertNull(viewModel.uiState.value.openGroup)

        viewModel.onEvent(DownloadsUiEvent.OnBackClicked)
        assertEquals(DownloadsUiEffect.NavigateBack, viewModel.uiEffect.first())
    }

    @Test
    fun `removing a group asks first and closes it once confirmed`() = runTest {
        val repository = library()
        val viewModel = viewModel(repository)
        viewModel.onEvent(DownloadsUiEvent.OnGroupClicked(album.id))

        viewModel.onEvent(DownloadsUiEvent.OnRemoveGroupClicked(album.id))
        assertEquals(album, viewModel.uiState.value.groupPendingRemoval)
        assertTrue(repository.calls.isEmpty())

        viewModel.onEvent(DownloadsUiEvent.OnRemoveGroupConfirmed)
        assertEquals(listOf("removeGroup:${album.id}"), repository.calls)
        assertNull(viewModel.uiState.value.groupPendingRemoval)
        assertNull(viewModel.uiState.value.openGroupId)
        assertEquals(DownloadsUiEffect.ShowSnackbar("Removed Album x"), viewModel.uiEffect.first())
    }

    @Test
    fun `dismissing a removal leaves downloads alone`() {
        val repository = library()
        val viewModel = viewModel(repository)

        viewModel.onEvent(DownloadsUiEvent.OnRemoveAllClicked)
        assertTrue(viewModel.uiState.value.showRemoveAllDialog)
        viewModel.onEvent(DownloadsUiEvent.OnDialogDismissed)

        assertFalse(viewModel.uiState.value.showRemoveAllDialog)
        assertTrue(repository.calls.isEmpty())
    }

    @Test
    fun `events reach the repository`() {
        val repository = library()
        val viewModel = viewModel(repository)

        viewModel.onEvent(DownloadsUiEvent.OnPauseGroupClicked(album.id))
        viewModel.onEvent(DownloadsUiEvent.OnCancelGroupPendingClicked(album.id))
        viewModel.onEvent(DownloadsUiEvent.OnCancelAllClicked)
        viewModel.onEvent(DownloadsUiEvent.OnCancelAllConfirmed)
        viewModel.onEvent(DownloadsUiEvent.OnPauseAllClicked)
        viewModel.onEvent(DownloadsUiEvent.OnResumeAllClicked)
        viewModel.onEvent(DownloadsUiEvent.OnRetryFailedClicked)
        viewModel.onEvent(DownloadsUiEvent.OnRemoveAllClicked)
        viewModel.onEvent(DownloadsUiEvent.OnRemoveAllConfirmed)

        assertEquals(
            listOf(
                "stopGroup:${album.id}", "cancelPending:${album.id}", "cancelPending:null",
                "pauseAll", "resumeAll", "retryFailed", "removeAll"
            ),
            repository.calls
        )
    }

    @Test
    fun `a failed change is reported`() = runTest {
        val repository = library().apply { failWith = IllegalStateException("disk") }
        val viewModel = viewModel(repository)

        viewModel.onEvent(DownloadsUiEvent.OnPauseAllClicked)

        assertEquals(DownloadsUiEffect.ShowSnackbar("Couldn't update downloads"), viewModel.uiEffect.first())
    }

    @Test
    fun `a member that isn't downloaded can be resumed but leaves nothing to cancel`() {
        val repository = FakeDownloadRepository(
            tracks = listOf(
                downloaded("a", trackNumber = 1),
                downloaded("b", trackNumber = 2, state = DownloadState.NOT_DOWNLOADED),
                downloaded("c", trackNumber = 3),
            ),
            groups = listOf(album)
        )
        val group = viewModel(repository).uiState.value.groups.single()

        assertTrue(group.canResume)
        assertFalse(group.isRunning)
        assertFalse(group.hasPending)
        assertEquals(listOf("a", "b", "c"), group.allTracks.map { it.trackHash })
        assertEquals(listOf("a", "c"), group.tracks.map { it.trackHash })
    }

    @Test
    fun `removing a group frees only the tracks nothing else keeps`() {
        val repository = FakeDownloadRepository(
            tracks = listOf(
                downloaded("a", pinned = true),
                downloaded("b"),
                downloaded("c"),
                downloaded("d"),
            ),
            groups = listOf(album, playlist)
        )
        val groups = viewModel(repository).uiState.value.groups

        val bytes = repository.tracks.value.associate { it.track.trackHash to it.bytes }
        assertEquals(bytes.getValue("b") + bytes.getValue("c"), groups[0].freeableBytes)
        assertEquals(bytes.getValue("d"), groups[1].freeableBytes)
    }

    @Test
    fun `a favourite change from the track menu is remembered for the heart`() {
        val favourites = FakeFavouritesRepository()
        val viewModel = DownloadsViewModel(FakeLibraryRepository(), library(), favourites)

        viewModel.onEvent(DownloadsUiEvent.OnToggleTrackFavourite("a", isFavourite = false))

        assertEquals(listOf("a" to true), favourites.setFavouriteCalls)
        assertEquals(mapOf("a" to true), viewModel.uiState.value.favouriteChanges)
    }
}
