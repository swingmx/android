package com.android.swingmusic.home.presentation.screen

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.android.swingmusic.common.presentation.navigator.TabReselect
import com.android.swingmusic.home.presentation.state.downloadGroupId
import com.android.swingmusic.uicomponent.presentation.component.StopDownloadDialog
import kotlinx.coroutines.flow.filter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.android.swingmusic.common.presentation.navigator.CommonNavigator
import com.android.swingmusic.core.domain.model.Album
import com.android.swingmusic.core.domain.model.Artist
import com.android.swingmusic.core.domain.model.HomeItem
import com.android.swingmusic.core.domain.model.HomeSection
import com.android.swingmusic.core.domain.model.Mix
import com.android.swingmusic.core.domain.model.MixImage
import com.android.swingmusic.core.domain.model.Playlist
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.model.TrackArtist
import com.android.swingmusic.core.domain.util.PlaybackState
import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.android.swingmusic.downloads.domain.GroupDownloadPrompt
import com.android.swingmusic.downloads.presentation.TrackDownloadsViewModel
import com.android.swingmusic.home.presentation.component.HomeCard
import com.android.swingmusic.home.presentation.component.HomeCardWidth
import com.android.swingmusic.home.presentation.event.HomeUiEffect
import com.android.swingmusic.home.presentation.event.HomeUiEvent
import com.android.swingmusic.home.presentation.state.HomeUiState
import com.android.swingmusic.home.presentation.state.key
import com.android.swingmusic.home.presentation.viewmodel.HomeViewModel
import com.android.swingmusic.player.presentation.event.QueueEvent
import com.android.swingmusic.player.presentation.viewmodel.MediaControllerViewModel
import com.android.swingmusic.uicomponent.presentation.component.LargeDownloadDialog
import com.android.swingmusic.uicomponent.presentation.component.LargeTitle
import com.android.swingmusic.uicomponent.presentation.component.LargeTitleTopBar
import com.android.swingmusic.uicomponent.presentation.component.MobileDataDownloadDialog
import com.android.swingmusic.uicomponent.presentation.component.NotEnoughStorageDialog
import com.android.swingmusic.uicomponent.presentation.component.RemoveDownloadDialog
import com.android.swingmusic.uicomponent.presentation.component.largeTitleTopBarHeight
import com.android.swingmusic.uicomponent.presentation.component.rememberDownloadStarter
import com.android.swingmusic.uicomponent.presentation.component.rememberLargeTitleState
import com.android.swingmusic.uicomponent.presentation.theme.SwingMusicTheme
import com.android.swingmusic.uicomponent.presentation.util.ObserverAsEvent
import com.ramcosta.composedestinations.annotation.Destination
import kotlinx.coroutines.launch

@Destination
@Composable
internal fun HomeScreen(
    navigator: CommonNavigator,
    mediaControllerViewModel: MediaControllerViewModel,
    tabReselect: TabReselect,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    trackDownloadsViewModel: TrackDownloadsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val downloadPrompt by trackDownloadsViewModel.groupDownloadPrompt.collectAsState()
    val startDownload = rememberDownloadStarter()
    val listState = rememberLazyListState()
    LaunchedEffect(tabReselect) {
        tabReselect.events.filter { it == TabReselect.Tab.HOME }.collect { listState.animateScrollToItem(0) }
    }
    val playerUiState by mediaControllerViewModel.playerUiState.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        mediaControllerViewModel.refreshBaseUrl()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onEvent(HomeUiEvent.OnScreenResumed)
    }

    ObserverAsEvent(viewModel.uiEffect) { effect ->
        when (effect) {
            is HomeUiEffect.NavigateToAlbum -> navigator.gotoAlbumWithInfo(effect.albumHash)
            is HomeUiEffect.NavigateToArtist -> navigator.gotoArtistInfo(effect.artistHash)
            is HomeUiEffect.NavigateToPlaylist -> navigator.gotoPlaylist(effect.playlistId)
            is HomeUiEffect.NavigateToFolder -> navigator.gotoSourceFolder(effect.name, effect.path)
            is HomeUiEffect.PlayTracks -> mediaControllerViewModel.onQueueEvent(
                QueueEvent.RecreateQueue(
                    source = effect.source,
                    queue = effect.tracks,
                    clickedTrackIndex = 0
                )
            )

            is HomeUiEffect.ShowSnackBar -> scope.launch {
                snackbarHostState.showSnackbar(effect.message)
            }

            HomeUiEffect.NavigateToProfile -> navigator.gotoProfile()
            HomeUiEffect.NavigateToDownloads -> navigator.gotoDownloads()
            is HomeUiEffect.DownloadTracks -> startDownload {
                trackDownloadsViewModel.requestGroupDownload(effect.tracks, effect.group)
            }

            is HomeUiEffect.RemoveDownload -> trackDownloadsViewModel.removeGroup(effect.groupId)
            is HomeUiEffect.StopDownload -> trackDownloadsViewModel.stopGroup(effect.groupId)
            is HomeUiEffect.ResumeDownload -> startDownload { trackDownloadsViewModel.resumeGroup(effect.groupId) }
        }
    }

    when (val prompt = downloadPrompt) {
        is GroupDownloadPrompt.LargeDownload -> LargeDownloadDialog(
            trackCount = prompt.trackCount,
            estimatedBytes = prompt.estimatedBytes,
            onConfirm = trackDownloadsViewModel::confirmGroupDownloadPrompt,
            onDismiss = trackDownloadsViewModel::dismissGroupDownloadPrompt
        )

        GroupDownloadPrompt.MobileData -> MobileDataDownloadDialog(
            onConfirm = trackDownloadsViewModel::confirmGroupDownloadPrompt,
            onDismiss = trackDownloadsViewModel::dismissGroupDownloadPrompt
        )

        is GroupDownloadPrompt.NotEnoughStorage -> NotEnoughStorageDialog(
            estimatedBytes = prompt.estimatedBytes,
            freeBytes = prompt.freeBytes,
            onDismiss = trackDownloadsViewModel::dismissGroupDownloadPrompt
        )

        null -> Unit
    }

    HomeScreenContent(
        uiState = uiState,
        nowPlayingTrackHash = playerUiState.nowPlayingTrack?.trackHash,
        playbackState = playerUiState.playbackState,
        onEvent = viewModel::onEvent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier,
        listState = listState,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreenContent(
    uiState: HomeUiState,
    nowPlayingTrackHash: String?,
    playbackState: PlaybackState,
    onEvent: (HomeUiEvent) -> Unit,
    snackbarHost: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {

    val titleState = rememberLargeTitleState(listState)
    val topBarHeight = largeTitleTopBarHeight()
    val refreshState = rememberPullToRefreshState()

    uiState.mixPendingStop?.let { mix ->
        if (uiState.mixDownloadStatus(mix) is DownloadGroupStatus.InProgress) {
            val (completedCount, totalCount) = uiState.mixDownloadCounts[mix.downloadGroupId] ?: (0 to 0)
            StopDownloadDialog(
                name = mix.title,
                completedCount = completedCount,
                totalCount = totalCount,
                onConfirm = { onEvent(HomeUiEvent.OnStopMixDownloadConfirmed) },
                onDismiss = { onEvent(HomeUiEvent.OnStopMixDownloadDismissed) }
            )
        }
    }

    uiState.mixPendingRemoval?.let { mix ->
        RemoveDownloadDialog(
            name = mix.title,
            onConfirm = { onEvent(HomeUiEvent.OnRemoveMixDownloadConfirmed) },
            onDismiss = { onEvent(HomeUiEvent.OnRemoveMixDownloadDismissed) }
        )
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = snackbarHost,
    ) { paddingValues ->
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { onEvent(HomeUiEvent.OnRefresh) },
            state = refreshState,
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize(),
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = refreshState,
                    isRefreshing = uiState.isRefreshing,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topBarHeight)
                )
            }
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // Content starts below the bar but scrolls up behind it
                contentPadding = PaddingValues(top = topBarHeight, bottom = 200.dp)
            ) {
                item(key = "title") {
                    LargeTitle(text = HOME_TITLE, state = titleState)
                }

                when {
                    uiState.isLoadingSections -> homeSkeleton()

                    uiState.sections.isNotEmpty() -> homeSections(
                        sections = uiState.sections,
                        baseUrl = uiState.baseUrl,
                        loadingItemKey = uiState.loadingItemKey,
                        nowPlayingTrackHash = nowPlayingTrackHash,
                        playbackState = playbackState,
                        onItemClick = { onEvent(HomeUiEvent.OnItemClicked(it)) },
                        onPlayTrack = { onEvent(HomeUiEvent.OnPlayTrackClicked(it)) },
                        mixDownloadStatus = uiState::mixDownloadStatus,
                        onMixDownloadClick = { onEvent(HomeUiEvent.OnMixDownloadClicked(it)) }
                    )

                    uiState.errorLoadingSections != null -> item {
                        HomeMessage(
                            icon = Icons.Rounded.CloudOff,
                            title = "Couldn't load your home",
                            message = uiState.errorLoadingSections,
                            actionLabel = "Retry",
                            onAction = { onEvent(HomeUiEvent.OnRetry) },
                            secondActionLabel = "Open Downloads".takeIf { uiState.hasDownloads },
                            onSecondAction = { onEvent(HomeUiEvent.OnOpenDownloadsClicked) }
                        )
                    }

                    else -> item {
                        HomeMessage(
                            icon = Icons.Rounded.LibraryMusic,
                            title = "Nothing here yet",
                            message = "Play some music and your recent plays, top artists and new additions will show up here.",
                            actionLabel = "Refresh",
                            onAction = { onEvent(HomeUiEvent.OnRetry) }
                        )
                    }
                }
            }

            LargeTitleTopBar(
                title = HOME_TITLE,
                state = titleState,
                avatarModel = uiState.avatarModel,
            avatarInitials = uiState.avatarInitials,
                onProfileClick = { onEvent(HomeUiEvent.OnProfileClicked) }
            )
        }
    }
}

private fun LazyListScope.homeSections(
    sections: List<HomeSection>,
    baseUrl: String,
    loadingItemKey: String?,
    nowPlayingTrackHash: String?,
    playbackState: PlaybackState,
    onItemClick: (HomeItem) -> Unit,
    onPlayTrack: (Track) -> Unit,
    mixDownloadStatus: (Mix) -> DownloadGroupStatus,
    onMixDownloadClick: (Mix) -> Unit,
) {
    items(sections) { section ->
        Column(modifier = Modifier.padding(top = 16.dp, bottom = 12.dp)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(
                    text = section.title,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                if (section.description.isNotBlank()) {
                    Text(
                        text = section.description,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(section.items) { item ->
                    HomeCard(
                        item = item,
                        baseUrl = baseUrl,
                        isLoading = loadingItemKey == item.key,
                        onClick = { onItemClick(item) },
                        onPlayTrack = { (item as? HomeItem.TrackItem)?.let { onPlayTrack(it.track) } },
                        nowPlayingState = playbackState.takeIf {
                            item is HomeItem.TrackItem &&
                                    item.track.trackHash == nowPlayingTrackHash
                        },
                        mixDownload = (item as? HomeItem.MixItem)?.let { mixDownloadStatus(it.mix) }
                            ?: DownloadGroupStatus.NotDownloaded,
                        onMixDownloadClick = { (item as? HomeItem.MixItem)?.let { onMixDownloadClick(it.mix) } }
                    )
                }
            }
        }
    }
}

private fun LazyListScope.homeSkeleton() {
    items(3) {
        val pulse by rememberInfiniteTransition(label = "homeSkeleton").animateFloat(
            initialValue = 0.5F,
            targetValue = 1F,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "homeSkeletonAlpha"
        )
        val block = MaterialTheme.colorScheme.surfaceContainerHigh

        Column(
            modifier = Modifier
                .graphicsLayer { alpha = pulse }
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 170.dp, height = 22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(block)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(3) {
                    Column {
                        Box(
                            modifier = Modifier
                                .size(HomeCardWidth)
                                .clip(RoundedCornerShape(12.dp))
                                .background(block)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .size(width = 110.dp, height = 12.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(block)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeMessage(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    secondActionLabel: String? = null,
    onSecondAction: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(text = title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onAction,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onSurface,
                contentColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Text(text = actionLabel, fontWeight = FontWeight.SemiBold)
        }
        if (secondActionLabel != null) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onSecondAction) {
                Text(
                    text = secondActionLabel,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

private const val HOME_TITLE = "Home"

private val previewArtist = Artist(
    artistHash = "juice",
    colors = emptyList(),
    createdDate = 0.0,
    helpText = "",
    image = "",
    name = "Juice WRLD"
)

private val previewTrack = Track(
    album = "Certified Lover Boy",
    albumTrackArtists = emptyList(),
    albumHash = "clb",
    trackArtists = listOf(TrackArtist(artistHash = "drake", image = "", name = "Drake")),
    bitrate = 320,
    duration = 248,
    filepath = "",
    folder = "",
    image = "",
    isFavorite = false,
    title = "Toosie Slide",
    trackHash = "toosie",
    disc = 1,
    trackNumber = 1
)

private val previewSections = listOf(
    HomeSection(
        key = "recently_played",
        title = "Recently played",
        description = "",
        items = listOf(
            HomeItem.TrackItem(previewTrack),
            HomeItem.ArtistItem(previewArtist),
            HomeItem.MixItem(
                Mix(
                    id = "1",
                    title = "Juice WRLD Radio",
                    description = "",
                    sourceHash = "juice",
                    ogSourceHash = "juice",
                    type = "artist",
                    image = null,
                    color = "rgb(168, 116, 58)",
                    images = listOf(MixImage("a", true), MixImage("b", false), MixImage("c", false)),
                    trackCount = 40
                )
            ),
            HomeItem.AlbumItem(
                Album(
                    albumArtists = listOf(previewArtist),
                    albumHash = "lnd",
                    colors = emptyList(),
                    createdDate = 0.0,
                    date = 2020,
                    helpText = "",
                    image = "",
                    title = "Legends Never Die",
                    versions = emptyList()
                )
            ),
            HomeItem.PlaylistItem(
                Playlist(
                    id = "7",
                    name = "Late Night Drive",
                    customImage = null,
                    images = listOf("a", "b", "c", "d"),
                    trackCount = 32
                )
            )
        )
    ),
    HomeSection(
        key = "top_artists",
        title = "Top artists this week",
        description = "Your most played artists since Monday",
        items = listOf(HomeItem.ArtistItem(previewArtist.copy(artistHash = "sia", name = "Sia")))
    )
)

@Composable
private fun HomeScreenContentPreview(uiState: HomeUiState) {
    SwingMusicTheme {
        HomeScreenContent(
            uiState = uiState,
            nowPlayingTrackHash = previewTrack.trackHash,
            playbackState = PlaybackState.PLAYING,
            onEvent = {},
            snackbarHost = {},
        )
    }
}

@Preview(name = "Loaded", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
private fun HomeScreenLoadedPreview() {
    HomeScreenContentPreview(HomeUiState(isLoadingSections = false, sections = previewSections))
}

@Preview(name = "Loading", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
private fun HomeScreenLoadingPreview() {
    HomeScreenContentPreview(HomeUiState(isLoadingSections = true))
}

@Preview(name = "Empty", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
private fun HomeScreenEmptyPreview() {
    HomeScreenContentPreview(HomeUiState(isLoadingSections = false))
}

@Preview(name = "Error", showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
private fun HomeScreenErrorPreview() {
    HomeScreenContentPreview(
        HomeUiState(
            isLoadingSections = false,
            errorLoadingSections = "Check your connection to the server and try again.",
            hasDownloads = true
        )
    )
}
