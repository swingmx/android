package com.android.swingmusic.library.presentation.screen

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
import com.android.swingmusic.downloads.domain.DownloadWait
import com.android.swingmusic.library.presentation.component.LibraryMessage
import com.android.swingmusic.library.presentation.component.LibrarySnackbarHost
import com.android.swingmusic.library.presentation.component.LibraryTopBar
import com.android.swingmusic.library.presentation.component.SectionHeader
import com.android.swingmusic.library.presentation.event.DownloadsUiEffect
import com.android.swingmusic.library.presentation.event.DownloadsUiEvent
import com.android.swingmusic.library.presentation.state.DownloadedGroup
import com.android.swingmusic.library.presentation.state.DownloadsUiState
import com.android.swingmusic.library.presentation.state.songCountLabel
import com.android.swingmusic.library.presentation.viewmodel.DownloadsViewModel
import com.android.swingmusic.player.presentation.event.PlayerUiEvent
import com.android.swingmusic.player.presentation.event.QueueEvent
import com.android.swingmusic.player.presentation.viewmodel.MediaControllerViewModel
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
                        openGroup != null -> IconButton(
                            onClick = { onEvent(DownloadsUiEvent.OnRemoveGroupClicked(openGroup.group.id)) }
                        ) {
                            Icon(imageVector = Icons.Rounded.DeleteOutline, contentDescription = "Remove download")
                        }

                        !uiState.isEmpty -> OverflowMenu(
                            label = "Remove all",
                            onClick = { onEvent(DownloadsUiEvent.OnRemoveAllClicked) }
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
                itemsIndexed(openGroup.tracks, key = { _, track -> track.trackHash }) { index, track ->
                    TrackItem(
                        track = track,
                        isCurrentTrack = track.trackHash == nowPlayingTrackHash,
                        playbackState = playbackState,
                        baseUrl = uiState.baseUrl,
                        onClickTrackItem = { onEvent(DownloadsUiEvent.OnGroupTrackClicked(index)) },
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
                            onRemove = { onEvent(DownloadsUiEvent.OnRemoveGroupClicked(item.group.id)) },
                            onSyncChange = { onEvent(DownloadsUiEvent.OnGroupSyncChanged(item.group.id, it)) }
                        )
                    }
                }
                if (uiState.looseTracks.isNotEmpty()) {
                    item(key = "tracksHeader") {
                        SectionHeader(title = "Tracks", count = uiState.looseTracks.size, onSeeAll = null)
                    }
                    itemsIndexed(uiState.looseTracks, key = { _, track -> "track:${track.trackHash}" }) { index, track ->
                        TrackItem(
                            track = track,
                            isCurrentTrack = track.trackHash == nowPlayingTrackHash,
                            playbackState = playbackState,
                            baseUrl = uiState.baseUrl,
                            onClickTrackItem = { onEvent(DownloadsUiEvent.OnLooseTrackClicked(index)) },
                            onClickMoreVert = {},
                            trailingContent = {
                                IconButton(
                                    onClick = { onEvent(DownloadsUiEvent.OnRemoveTrackClicked(track.trackHash)) }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.RemoveCircleOutline,
                                        contentDescription = "Remove download",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp)
    ) {
        Text(text = "In progress", style = MaterialTheme.typography.titleSmall)
        Text(
            text = inProgressLabel(uiState),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (uiState.failedCount > 0) {
                TextButton(onClick = { onEvent(DownloadsUiEvent.OnRetryFailedClicked) }) { Text("Retry failed") }
            }
            when {
                uiState.activeCount > 0 ->
                    TextButton(onClick = { onEvent(DownloadsUiEvent.OnPauseAllClicked) }) { Text("Pause all") }

                uiState.pausedCount > 0 ->
                    TextButton(onClick = { onEvent(DownloadsUiEvent.OnResumeAllClicked) }) { Text("Resume all") }
            }
        }
    }
}

private fun inProgressLabel(uiState: DownloadsUiState): String {
    val status = when {
        uiState.activeCount == 0 && uiState.pausedCount > 0 -> "Paused"
        uiState.activeCount == 0 -> null
        uiState.waitingFor == DownloadWait.WIFI -> "Waiting for Wi-Fi"
        uiState.waitingFor == DownloadWait.NETWORK -> "Waiting for network"
        else -> null
    }
    return listOfNotNull(
        "${songCountLabel(uiState.remainingCount)} remaining".takeIf { uiState.remainingCount > 0 },
        "${uiState.failedCount} failed".takeIf { uiState.failedCount > 0 },
        status
    ).joinToString(" · ")
}

@Composable
private fun GroupRow(
    item: DownloadedGroup,
    baseUrl: String,
    onClick: () -> Unit,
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
            label = "Remove download",
            onClick = onRemove,
            secondLabel = when {
                !item.canSync -> null
                item.group.autoSync -> "Stop syncing"
                else -> "Keep in sync"
            },
            onSecondClick = { onSyncChange(!item.group.autoSync) }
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
private fun OverflowMenu(
    label: String,
    onClick: () -> Unit,
    secondLabel: String? = null,
    onSecondClick: () -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(imageVector = Icons.Rounded.MoreVert, contentDescription = "More")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (secondLabel != null) {
                DropdownMenuItem(
                    text = { Text(secondLabel) },
                    onClick = {
                        expanded = false
                        onSecondClick()
                    }
                )
            }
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
                        tracks.take(2)
                    ),
                    DownloadedGroup(
                        DownloadGroup(DownloadGroup.FAVOURITES_ID, DownloadGroupKind.FAVOURITES, "Favourites", "", listOf("a", "d")),
                        tracks.take(1)
                    )
                ),
                looseTracks = tracks.drop(2),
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
