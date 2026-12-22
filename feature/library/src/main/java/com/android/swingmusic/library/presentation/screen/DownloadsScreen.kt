package com.android.swingmusic.library.presentation.screen

import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.android.swingmusic.common.presentation.navigator.CommonNavigator
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.PlaybackState
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.domain.DownloadWait
import com.android.swingmusic.library.presentation.component.LibraryMessage
import com.android.swingmusic.library.presentation.component.LibrarySnackbarHost
import com.android.swingmusic.library.presentation.component.LibraryTopBar
import com.android.swingmusic.library.presentation.component.SectionHeader
import com.android.swingmusic.library.presentation.component.toIndicator
import com.android.swingmusic.library.presentation.event.DownloadsUiEffect
import com.android.swingmusic.library.presentation.event.DownloadsUiEvent
import com.android.swingmusic.library.presentation.state.DownloadedGroup
import com.android.swingmusic.library.presentation.state.DownloadsUiState
import com.android.swingmusic.library.presentation.state.songCountLabel
import com.android.swingmusic.library.presentation.viewmodel.DownloadsViewModel
import com.android.swingmusic.player.presentation.event.PlayerUiEvent
import com.android.swingmusic.player.presentation.event.QueueEvent
import com.android.swingmusic.player.presentation.viewmodel.MediaControllerViewModel
import com.android.swingmusic.uicomponent.presentation.component.DownloadButton
import com.android.swingmusic.uicomponent.presentation.component.DownloadIndicator
import com.android.swingmusic.uicomponent.presentation.component.PlayAndShuffleButtons
import com.android.swingmusic.uicomponent.presentation.component.TrackItem
import com.android.swingmusic.uicomponent.presentation.theme.SwingMusicTheme
import com.android.swingmusic.uicomponent.presentation.util.ObserverAsEvent
import com.ramcosta.composedestinations.annotation.Destination
import kotlinx.coroutines.launch

@Destination
@Composable
fun DownloadsScreen(
    navigator: CommonNavigator,
    mediaControllerViewModel: MediaControllerViewModel,
) {
    Downloads(navigator = navigator, mediaControllerViewModel = mediaControllerViewModel)
}

@Composable
private fun Downloads(
    navigator: CommonNavigator,
    mediaControllerViewModel: MediaControllerViewModel,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerUiState by mediaControllerViewModel.playerUiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    ObserverAsEvent(viewModel.uiEffect) { effect ->
        when (effect) {
            DownloadsUiEffect.NavigateBack -> navigator.navigateBack()
            is DownloadsUiEffect.PlayTracks -> playDownloads(mediaControllerViewModel, effect)
            is DownloadsUiEffect.ShowSnackbar -> scope.launch {
                snackbarHostState.showSnackbar(effect.message, duration = SnackbarDuration.Short)
            }
        }
    }

    BackHandler(enabled = uiState.openGroup != null) {
        viewModel.onEvent(DownloadsUiEvent.OnBackClicked)
    }

    DownloadsScreenContent(
        uiState = uiState,
        nowPlayingTrackHash = playerUiState.nowPlayingTrack?.trackHash,
        playbackState = playerUiState.playbackState,
        onEvent = viewModel::onEvent,
        snackbarHostState = snackbarHostState,
    )
}

private fun playDownloads(mediaControllerViewModel: MediaControllerViewModel, effect: DownloadsUiEffect.PlayTracks) {
    if (effect.shuffle) {
        mediaControllerViewModel.initQueueFromGivenSource(tracks = effect.tracks, source = effect.source)
        mediaControllerViewModel.onPlayerUiEvent(PlayerUiEvent.OnToggleShuffleMode())
    } else {
        mediaControllerViewModel.onQueueEvent(
            QueueEvent.RecreateQueue(
                source = effect.source,
                queue = effect.tracks,
                clickedTrackIndex = effect.startIndex
            )
        )
    }
}

@Composable
private fun DownloadsScreenContent(
    uiState: DownloadsUiState,
    nowPlayingTrackHash: String?,
    playbackState: PlaybackState,
    onEvent: (DownloadsUiEvent) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val listState = rememberLazyListState()
    val openGroup = uiState.openGroup

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { LibrarySnackbarHost(snackbarHostState) },
        topBar = {
            LibraryTopBar(
                title = openGroup?.group?.name ?: "Downloads",
                onBack = { onEvent(DownloadsUiEvent.OnBackClicked) },
                actions = {
                    when {
                        openGroup != null -> {
                            if (openGroup.canResume) {
                                DownloadButton(
                                    state = DownloadIndicator.Partial(
                                        openGroup.tracks.size.toFloat() / openGroup.trackCount.coerceAtLeast(1)
                                    ),
                                    onClick = { onEvent(DownloadsUiEvent.OnResumeGroupClicked(openGroup.group.id)) }
                                )
                            }
                            IconButton(
                                onClick = { onEvent(DownloadsUiEvent.OnRemoveGroupClicked(openGroup.group.id)) }
                            ) {
                                Icon(imageVector = Icons.Rounded.DeleteOutline, contentDescription = "Remove download")
                            }
                        }

                        !uiState.isEmpty -> OverflowMenu(
                            items = listOf("Remove all" to { onEvent(DownloadsUiEvent.OnRemoveAllClicked) })
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        when {
            uiState.isLoading -> Box(
                modifier = Modifier.fillMaxSize().padding(paddingValues),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }

            uiState.isEmpty -> LibraryMessage(
                title = "No downloads",
                message = "Downloaded albums, playlists and songs will appear here for offline playback.",
                actionLabel = null,
                onAction = {},
                modifier = Modifier.padding(paddingValues)
            )

            openGroup != null -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(paddingValues),
                contentPadding = PaddingValues(bottom = 200.dp)
            ) {
                item(key = "header") {
                    Summary(text = openGroup.subtitle)
                    if (openGroup.tracks.isNotEmpty()) {
                        PlayAndShuffleButtons(
                            onShuffle = { onEvent(DownloadsUiEvent.OnGroupShuffleClicked) },
                            onPlay = { onEvent(DownloadsUiEvent.OnGroupPlayClicked) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                items(openGroup.allTracks, key = { it.trackHash }) { track ->
                    val status = uiState.statuses[track.trackHash]
                    TrackItem(
                        track = track,
                        isCurrentTrack = track.trackHash == nowPlayingTrackHash,
                        playbackState = playbackState,
                        baseUrl = uiState.baseUrl,
                        download = status.toIndicator(),
                        onClickTrackItem = {
                            val index = openGroup.tracks.indexOfFirst { it.trackHash == track.trackHash }
                            if (index >= 0) onEvent(DownloadsUiEvent.OnGroupTrackClicked(index))
                        },
                        onClickMoreVert = {}
                    )
                }
            }

            else -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(paddingValues),
                contentPadding = PaddingValues(bottom = 200.dp)
            ) {
                item(key = "header") {
                    Summary(text = uiState.summary)
                    if (uiState.tracks.isNotEmpty()) {
                        PlayAndShuffleButtons(
                            onShuffle = { onEvent(DownloadsUiEvent.OnShuffleAllClicked) },
                            onPlay = { onEvent(DownloadsUiEvent.OnPlayAllClicked) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
                if (uiState.hasUnfinished) {
                    item(key = "inProgress") { InProgressSection(uiState = uiState, onEvent = onEvent) }
                }
                if (uiState.groups.isNotEmpty()) {
                    item(key = "groupsHeader") {
                        SectionHeader(title = "Collections", count = uiState.groups.size, onSeeAll = null)
                    }
                    items(uiState.groups, key = { "group:${it.group.id}" }) { item ->
                        GroupRow(
                            item = item,
                            baseUrl = uiState.baseUrl,
                            onClick = { onEvent(DownloadsUiEvent.OnGroupClicked(item.group.id)) },
                            onResume = { onEvent(DownloadsUiEvent.OnResumeGroupClicked(item.group.id)) },
                            onRemove = { onEvent(DownloadsUiEvent.OnRemoveGroupClicked(item.group.id)) },
                            onSyncChange = { onEvent(DownloadsUiEvent.OnGroupSyncChanged(item.group.id, it)) }
                        )
                    }
                }
                if (uiState.looseTracks.isNotEmpty() || uiState.unfinishedLooseTracks.isNotEmpty()) {
                    item(key = "tracksHeader") {
                        SectionHeader(
                            title = "Tracks",
                            count = uiState.looseTracks.size + uiState.unfinishedLooseTracks.size,
                            onSeeAll = null
                        )
                    }
                    itemsIndexed(uiState.looseTracks, key = { _, track -> "track:${track.trackHash}" }) { index, track ->
                        LooseTrackRow(
                            track = track,
                            uiState = uiState,
                            isCurrentTrack = track.trackHash == nowPlayingTrackHash,
                            playbackState = playbackState,
                            onClick = { onEvent(DownloadsUiEvent.OnLooseTrackClicked(index)) },
                            onRemove = { onEvent(DownloadsUiEvent.OnRemoveTrackClicked(track.trackHash)) }
                        )
                    }
                    items(uiState.unfinishedLooseTracks, key = { "track:${it.trackHash}" }) { track ->
                        LooseTrackRow(
                            track = track,
                            uiState = uiState,
                            isCurrentTrack = false,
                            playbackState = playbackState,
                            onClick = {},
                            onRemove = { onEvent(DownloadsUiEvent.OnRemoveTrackClicked(track.trackHash)) }
                        )
                    }
                }
            }
        }
    }

    uiState.groupPendingRemoval?.let { group ->
        ConfirmDialog(
            title = "Remove download?",
            text = "\"${group.name}\" is removed from this device. Songs that another download " +
                "still contains are kept.",
            confirmLabel = "Remove",
            onConfirm = { onEvent(DownloadsUiEvent.OnRemoveGroupConfirmed) },
            onDismiss = { onEvent(DownloadsUiEvent.OnDialogDismissed) }
        )
    }

    if (uiState.showRemoveAllDialog) {
        ConfirmDialog(
            title = "Remove all downloads?",
            text = "Every downloaded song is deleted from this device. Your library on the server isn't touched.",
            confirmLabel = "Remove all",
            onConfirm = { onEvent(DownloadsUiEvent.OnRemoveAllConfirmed) },
            onDismiss = { onEvent(DownloadsUiEvent.OnDialogDismissed) }
        )
    }
}

@Composable
private fun LooseTrackRow(
    track: Track,
    uiState: DownloadsUiState,
    isCurrentTrack: Boolean,
    playbackState: PlaybackState,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    TrackItem(
        track = track,
        isCurrentTrack = isCurrentTrack,
        playbackState = playbackState,
        baseUrl = uiState.baseUrl,
        download = uiState.statuses[track.trackHash].toIndicator(),
        onClickTrackItem = onClick,
        onClickMoreVert = {},
        trailingContent = {
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.RemoveCircleOutline,
                    contentDescription = "Remove download",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

@Composable
private fun Summary(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
    )
}

@Composable
private fun InProgressSection(uiState: DownloadsUiState, onEvent: (DownloadsUiEvent) -> Unit) {
    val progress = inProgressFraction(uiState)
    val running = uiState.activeCount > 0 && uiState.waitingFor == null
    val barColor = when {
        running -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1F)) {
            Text(
                text = inProgressTitle(uiState),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = barColor,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .12F),
                strokeCap = StrokeCap.Round
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = inProgressLabel(uiState),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (uiState.failedCount > 0) {
            IconButton(onClick = { onEvent(DownloadsUiEvent.OnRetryFailedClicked) }) {
                Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Retry failed")
            }
        }
        when {
            uiState.activeCount > 0 -> FilledTonalIconButton(onClick = { onEvent(DownloadsUiEvent.OnPauseAllClicked) }) {
                Icon(imageVector = Icons.Rounded.Pause, contentDescription = "Pause all")
            }

            uiState.pausedCount > 0 -> FilledTonalIconButton(onClick = { onEvent(DownloadsUiEvent.OnResumeAllClicked) }) {
                Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = "Resume all")
            }
        }
    }
}

/** What is happening right now: the track being fetched, or why nothing is moving. */
private fun inProgressTitle(uiState: DownloadsUiState): String {
    val downloading = uiState.statuses.entries.firstOrNull { it.value.state == DownloadState.DOWNLOADING }?.key
    val title = downloading?.let { hash ->
        (uiState.groups.asSequence().flatMap { it.allTracks } + uiState.unfinishedLooseTracks)
            .firstOrNull { it.trackHash == hash }?.title
    }
    return when {
        uiState.activeCount == 0 && uiState.pausedCount > 0 -> "Paused"
        uiState.activeCount == 0 -> "Some downloads failed"
        uiState.waitingFor == DownloadWait.WIFI -> "Waiting for Wi-Fi"
        uiState.waitingFor == DownloadWait.NETWORK -> "Waiting for network"
        title != null -> "Downloading • $title"
        else -> "Downloading"
    }
}

/** How far the unfinished groups and tracks have come, counting part-way tracks by how much has arrived. */
private fun inProgressFraction(uiState: DownloadsUiState): Float {
    val unfinishedGroups = uiState.groups.filter { it.tracks.size < it.trackCount }
    val members = unfinishedGroups.flatMapTo(HashSet()) { it.group.trackHashes }
    val all = members + uiState.unfinishedLooseTracks.map { it.trackHash }
    if (all.isEmpty()) return 0F
    val done = all.sumOf { hash ->
        val status = uiState.statuses[hash]
        when (status?.state) {
            DownloadState.COMPLETED -> 1.0
            null, DownloadState.FAILED -> 0.0
            else -> (status.progress ?: 0F).toDouble()
        }
    }
    return (done / all.size).toFloat().coerceIn(0F, 1F)
}

private fun inProgressLabel(uiState: DownloadsUiState): String = listOfNotNull(
    "${songCountLabel(uiState.remainingCount)} remaining".takeIf { uiState.remainingCount > 0 },
    "${uiState.failedCount} failed".takeIf { uiState.failedCount > 0 }
).joinToString(" · ")

@Composable
private fun GroupRow(
    item: DownloadedGroup,
    baseUrl: String,
    onClick: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    onSyncChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GroupArtwork(group = item.group, baseUrl = baseUrl)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1F)) {
            Text(
                text = item.group.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        OverflowMenu(
            items = buildList {
                if (item.canResume) add("Resume download" to onResume)
                if (item.canSync) {
                    add((if (item.group.autoSync) "Stop syncing" else "Keep in sync") to { onSyncChange(!item.group.autoSync) })
                }
                add("Remove download" to onRemove)
            }
        )
    }
}

@Composable
private fun GroupArtwork(group: DownloadGroup, baseUrl: String) {
    val shape = if (group.kind == DownloadGroupKind.ARTIST) CircleShape else RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = group.kind.icon(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        if (group.image.isNotEmpty()) {
            AsyncImage(
                model = groupImageUrl(group, baseUrl),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun groupImageUrl(group: DownloadGroup, baseUrl: String): String = when (group.kind) {
    DownloadGroupKind.ARTIST -> "${baseUrl}img/artist/small/${group.image}"
    DownloadGroupKind.MIX -> "${baseUrl}img/mix/medium/${group.image}"
    else -> "${baseUrl}img/thumbnail/small/${group.image}"
}

private fun DownloadGroupKind.icon(): ImageVector = when (this) {
    DownloadGroupKind.ALBUM -> Icons.Rounded.Album
    DownloadGroupKind.PLAYLIST -> Icons.AutoMirrored.Rounded.QueueMusic
    DownloadGroupKind.FAVOURITES -> Icons.Rounded.Favorite
    DownloadGroupKind.FOLDER -> Icons.Rounded.Folder
    DownloadGroupKind.ARTIST -> Icons.Rounded.Person
    DownloadGroupKind.MIX -> Icons.Rounded.AutoAwesome
}

@Composable
private fun OverflowMenu(items: List<Pair<String, () -> Unit>>) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(imageVector = Icons.Rounded.MoreVert, contentDescription = "More")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            items.forEach { (label, onClick) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        expanded = false
                        onClick()
                    }
                )
            }
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun previewTrack(hash: String) = Track(
    album = "Album", albumTrackArtists = emptyList(), albumHash = "album", trackArtists = emptyList(),
    bitrate = 320, duration = 214, filepath = "", folder = "", image = "", isFavorite = false,
    title = "Track $hash", trackHash = hash, disc = 1, trackNumber = 1
)

@Preview(showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
private fun DownloadsScreenContentPreview() {
    val tracks = listOf(previewTrack("a"), previewTrack("b"), previewTrack("c"))
    SwingMusicTheme {
        DownloadsScreenContent(
            uiState = DownloadsUiState(
                isLoading = false,
                tracks = tracks,
                totalBytes = 1_288_490_188L,
                groups = listOf(
                    DownloadedGroup(
                        DownloadGroup("album:x", DownloadGroupKind.ALBUM, "This Is Acting", "", listOf("a", "b")),
                        tracks = tracks.take(1),
                        allTracks = tracks.take(2),
                        canResume = true
                    ),
                    DownloadedGroup(
                        DownloadGroup(DownloadGroup.FAVOURITES_ID, DownloadGroupKind.FAVOURITES, "Favourites", "", listOf("a", "d")),
                        tracks.take(1)
                    )
                ),
                looseTracks = tracks.drop(2),
                statuses = mapOf(
                    "a" to DownloadStatus(DownloadState.COMPLETED),
                    "b" to DownloadStatus(DownloadState.PAUSED, progress = .4F),
                    "c" to DownloadStatus(DownloadState.COMPLETED)
                ),
                activeCount = 4,
                failedCount = 1,
                waitingFor = DownloadWait.WIFI,
            ),
            nowPlayingTrackHash = null,
            playbackState = PlaybackState.PAUSED,
            onEvent = {}
        )
    }
}
