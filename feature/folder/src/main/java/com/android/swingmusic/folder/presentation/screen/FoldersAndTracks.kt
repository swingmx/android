package com.android.swingmusic.folder.presentation.screen

import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.animation.animateContentSize
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import com.android.swingmusic.playlist.presentation.screen.AddToPlaylistSheet
import com.android.swingmusic.playlist.domain.toPlaylistTarget
import android.annotation.SuppressLint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.android.swingmusic.album.presentation.event.AlbumWithInfoUiEvent
import com.android.swingmusic.album.presentation.viewmodel.AlbumWithInfoViewModel
import com.android.swingmusic.common.presentation.navigator.CommonNavigator
import com.android.swingmusic.core.domain.model.Folder
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.BottomSheetAction
import com.android.swingmusic.core.domain.util.PlaybackState
import com.android.swingmusic.core.domain.util.QueueSource
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.GroupDownloadPrompt
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.presentation.TrackDownloadsViewModel
import com.android.swingmusic.downloads.presentation.groupDownloadCounts
import com.android.swingmusic.downloads.presentation.groupDownloadStatus
import com.android.swingmusic.downloads.presentation.toMenuOption
import com.android.swingmusic.folder.presentation.event.FolderUiEffect
import com.android.swingmusic.folder.presentation.event.FolderUiEvent
import com.android.swingmusic.folder.presentation.model.FolderContentItem
import com.android.swingmusic.folder.presentation.state.FoldersContentPagingState
import com.android.swingmusic.folder.presentation.viewmodel.FoldersViewModel
import com.android.swingmusic.folder.presentation.viewmodel.OfflineFolderContent
import com.android.swingmusic.folder.presentation.viewmodel.folderDownloadGroupId
import com.android.swingmusic.player.presentation.event.QueueEvent
import com.android.swingmusic.player.presentation.viewmodel.MediaControllerViewModel
import com.android.swingmusic.uicomponent.R
import com.android.swingmusic.uicomponent.presentation.component.CustomTrackBottomSheet
import com.android.swingmusic.uicomponent.presentation.component.DownloadIndicator
import com.android.swingmusic.uicomponent.presentation.component.GroupDownloadButton
import com.android.swingmusic.uicomponent.presentation.component.LargeDownloadDialog
import com.android.swingmusic.uicomponent.presentation.component.MobileDataDownloadDialog
import com.android.swingmusic.uicomponent.presentation.component.NotEnoughStorageDialog
import com.android.swingmusic.uicomponent.presentation.component.rememberDownloadStarter
import com.android.swingmusic.uicomponent.presentation.component.trackMenuItems
import com.android.swingmusic.uicomponent.presentation.component.UPGRADE_DOWNLOAD_MESSAGE
import com.android.swingmusic.uicomponent.presentation.component.TrackMenuOption
import com.android.swingmusic.uicomponent.presentation.component.FolderItem
import com.android.swingmusic.uicomponent.presentation.component.PathIndicatorItem
import com.android.swingmusic.uicomponent.presentation.component.TrackItem
import com.android.swingmusic.uicomponent.presentation.theme.SwingMusicTheme
import com.android.swingmusic.uicomponent.presentation.util.ObserverAsEvent
import com.ramcosta.composedestinations.annotation.Destination
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun FoldersAndTracks(
    currentFolder: Folder,
    homeDir: Folder,
    foldersContentPagingState: FoldersContentPagingState,
    offlineContent: OfflineFolderContent?,
    onLoadResult: (FolderUiEvent) -> Unit,
    currentTrackHash: String,
    playbackState: PlaybackState,
    navPaths: List<Folder>,
    onClickNavPath: (Folder) -> Unit,
    onRetry: (FolderUiEvent) -> Unit,
    onPullToRefresh: (FolderUiEvent) -> Unit,
    onClickFolder: (Folder) -> Unit,
    onClickTrackItem: (index: Int, queue: List<Track>) -> Unit,
    onToggleTrackFavorite: (trackHash: String, isFavorite: Boolean) -> Unit,
    onGetSheetAction: (track: Track, sheetAction: BottomSheetAction) -> Unit,
    onGotoArtist: (hash: String) -> Unit,
    baseUrl: String,
    isManualRefreshing: Boolean,
    onManualRefreshingChange: (Boolean) -> Unit,
    getSavedScroll: (path: String) -> Pair<Int, Int>?,
    onSaveScroll: (path: String, index: Int, offset: Int) -> Unit,
    downloadStatuses: Map<String, DownloadStatus> = emptyMap(),
    downloadButton: @Composable RowScope.(hasTracks: Boolean) -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onViewDownloads: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    var showTrackBottomSheet by remember { mutableStateOf(false) }
    var clickedTrack: Track? by remember { mutableStateOf(null) }
    var playlistTrack: Track? by remember { mutableStateOf(null) }

    val pagingContent = foldersContentPagingState.pagingContent.collectAsLazyPagingItems()

    val refreshState = pagingContent.loadState.refresh
    val pagingPath = foldersContentPagingState.path
    val isPagingCurrentFolder = pagingPath == currentFolder.path.trimEnd('/')
    LaunchedEffect(pagingContent, refreshState) {
        when (refreshState) {
            is LoadState.Error -> onLoadResult(FolderUiEvent.OnLoadFailed(pagingPath, refreshState.error))
            is LoadState.NotLoading -> onLoadResult(FolderUiEvent.OnLoadSucceeded(pagingPath))
            is LoadState.Loading -> Unit
        }
    }

    val pathsEverShown = remember { mutableStateOf(setOf<String>()) }
    val isKnownPath = currentFolder.path.trimEnd('/') in pathsEverShown.value
    LaunchedEffect(pagingContent.itemCount, currentFolder.path) {
        if (pagingContent.itemCount > 0) {
            pathsEverShown.value = pathsEverShown.value + currentFolder.path.trimEnd('/')
        }
    }

    // Track state updates and reset manual refreshing
    LaunchedEffect(pagingContent.loadState, pagingContent.itemCount) {
        // Reset manual refreshing when content loads successfully
        if (isManualRefreshing) {
            when (pagingContent.loadState.refresh) {
                is LoadState.NotLoading -> {
                    if (pagingContent.itemCount > 0) {
                        // Data has loaded successfully
                        onManualRefreshingChange(false)
                    }
                }

                is LoadState.Error -> {
                    // Error occurred, stop refreshing
                    onManualRefreshingChange(false)
                }

                else -> { /* Keep refreshing */
                }
            }
        }

        // Reset bottom sheet if content is refreshed
        if (pagingContent.loadState.refresh is LoadState.NotLoading) {
            if (clickedTrack != null) {
                showTrackBottomSheet = false
                clickedTrack = null
            }
        }
    }

    val pullToRefreshState = rememberPullToRefreshState()

    val lazyColumnState = rememberLazyListState()
    val pathsLazyRowState = rememberLazyListState()

    LaunchedEffect(currentFolder.path) {
        val effectPath = currentFolder.path
        val saved = getSavedScroll(effectPath)
        if (saved != null) {
            snapshotFlow { lazyColumnState.layoutInfo.totalItemsCount }
                .filter { it > saved.first }
                .first()
            lazyColumnState.scrollToItem(saved.first, saved.second)
        }

        snapshotFlow {
            lazyColumnState.firstVisibleItemIndex to lazyColumnState.firstVisibleItemScrollOffset
        }
            .drop(1)
            .collect { (index, offset) ->
                onSaveScroll(effectPath, index, offset)
            }
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(bottom = 170.dp))
        }
    ) { it ->
        PullToRefreshBox(
            modifier = Modifier.fillMaxSize(),
            isRefreshing = isManualRefreshing,
            state = pullToRefreshState,
            onRefresh = {
                onManualRefreshingChange(true)
                onPullToRefresh(FolderUiEvent.OnPullToRefresh(currentFolder))
            },
            indicator = {
                PullToRefreshDefaults.Indicator(
                    modifier = Modifier
                        .padding(top = 76.dp)
                        .align(Alignment.TopCenter),
                    isRefreshing = isManualRefreshing,
                    state = pullToRefreshState
                )
            }
        ) {
            Scaffold(
                modifier = Modifier.padding(it),
                topBar = {
                    // Same as system back: up a folder, or off the screen at the top
                    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, start = 4.dp, end = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { backDispatcher?.onBackPressed() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                        Text(
                            text = "Folders",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Spacer(modifier = Modifier.weight(1F))
                        downloadButton(
                            offlineContent == null &&
                                    pagingContent.itemSnapshotList.items.any { it is FolderContentItem.TrackItem }
                        )
                    }
                }
            ) { paddingValues ->
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues)
                ) {
                    LaunchedEffect(key1 = currentFolder) {
                        val index = navPaths.indexOf(currentFolder)
                        pathsLazyRowState.animateScrollToItem(if (index >= 0) index else 0)
                    }


                    playlistTrack?.let { track ->

                        AddToPlaylistSheet(

                            target = track.toPlaylistTarget(),

                            baseUrl = baseUrl,

                            onBack = {

                                clickedTrack = track

                                showTrackBottomSheet = true

                            },

                            onDismiss = { playlistTrack = null },

                            onDone = { message -> scope.launch { snackbarHostState.showSnackbar(message) } }

                        )

                    }


                    if (showTrackBottomSheet) {
                        clickedTrack?.let { track ->
                            CustomTrackBottomSheet(
                                scope = scope,
                                sheetState = sheetState,
                                clickedTrack = track,
                                baseUrl = baseUrl,
                                isFavorite = track.isFavorite,
                                bottomSheetItems = trackMenuItems(
                                    track,
                                    hide = if (offlineContent != null) {
                                        setOf(TrackMenuOption.GotoFolder, TrackMenuOption.AddToPlaylist)
                                    } else {
                                        setOf(TrackMenuOption.GotoFolder)
                                    },
                                    download = downloadStatuses[track.trackHash].toMenuOption(),
                                    upgradeTo = downloadStatuses[track.trackHash]?.upgradeTo
                                ),
                                onHideBottomSheet = {
                                    showTrackBottomSheet = it
                                },
                                onClickSheetItem = { sheetTrack, sheetAction ->
                                    if (sheetAction is BottomSheetAction.AddToPlaylist) {
                                        playlistTrack = sheetTrack
                                        return@CustomTrackBottomSheet
                                    }
                                    onGetSheetAction(sheetTrack, sheetAction)
                                },
                                onChooseArtist = { hash ->
                                    onGotoArtist(hash)
                                },
                                onToggleTrackFavorite = { trackHash, isFavorite ->
                                    clickedTrack = clickedTrack?.copy(isFavorite = !isFavorite)
                                    onToggleTrackFavorite(trackHash, isFavorite)
                                }
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = lazyColumnState
                    ) {
                        // Navigation Paths
                        stickyHeader {
                            Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                                LazyRow(
                                    state = pathsLazyRowState,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 9.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Always display a root dir item
                                    item {
                                        PathIndicatorItem(
                                            folder = homeDir,
                                            isRootPath = true,
                                            isCurrentPath = homeDir.path == currentFolder.path,
                                            onClick = { navFolder ->
                                                onClickNavPath(navFolder)
                                            }
                                        )
                                    }

                                    itemsIndexed(navPaths) { index, folder ->
                                        // Ignore home dir because it is already displayed
                                        if (folder.path != "\$home") {
                                            PathIndicatorItem(
                                                folder = folder,
                                                isCurrentPath = folder.path == currentFolder.path,
                                                onClick = { navFolder ->
                                                    onClickNavPath(navFolder)
                                                }
                                            )
                                        }
                                        if (navPaths.size != 1 &&
                                            index != navPaths.lastIndex
                                        ) {
                                            val tint =
                                                if (navPaths[index + 1].path == currentFolder.path)
                                                    MaterialTheme.colorScheme.onSurface else
                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = .30F)
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                tint = tint,
                                                contentDescription = "Arrow Right"
                                            )
                                        }
                                    }
                                }
                                if (offlineContent != null) {
                                    OfflineBanner(
                                        isChecking = isPagingCurrentFolder && refreshState is LoadState.Loading,
                                        onRetry = { onRetry(FolderUiEvent.OnRetry(FolderUiEvent.OnClickFolder(currentFolder))) },
                                        onViewDownloads = onViewDownloads
                                    )
                                }
                            }
                        }

                        if (offlineContent != null) {
                            items(
                                items = offlineContent.folders,
                                key = { folder -> "folder:${folder.path}" }
                            ) { folder ->
                                FolderItem(
                                    folder = folder,
                                    onClickFolderItem = { clickedFolder ->
                                        onClickFolder(clickedFolder)
                                    },
                                    onClickMoreVert = {}
                                )
                            }

                            itemsIndexed(
                                items = offlineContent.tracks,
                                key = { _, track -> "track:${track.trackHash}" }
                            ) { index, track ->
                                TrackItem(
                                    track = track,
                                    showMenuIcon = true,
                                    isCurrentTrack = track.trackHash == currentTrackHash,
                                    playbackState = playbackState,
                                    baseUrl = baseUrl,
                                    download = downloadStatuses[track.trackHash].toIndicator(),
                                    onClickTrackItem = {
                                        onClickTrackItem(index, offlineContent.tracks)
                                    },
                                    onClickMoreVert = { clickTrack ->
                                        clickedTrack = clickTrack
                                        showTrackBottomSheet = true
                                    }
                                )
                            }

                            if (offlineContent.isEmpty) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 48.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "No downloaded music in this folder",
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                    }
                                }
                            }

                            item {
                                Spacer(modifier = Modifier.height(200.dp))
                            }

                            return@LazyColumn
                        }

                        if (pagingContent.loadState.refresh is LoadState.NotLoading) {
                            items(
                                count = pagingContent.itemCount,
                                key = { index -> index }
                            ) { index ->
                                val contentItem = pagingContent[index] ?: return@items

                                when (contentItem) {
                                    is FolderContentItem.FolderItem -> {
                                        FolderItem(
                                            folder = contentItem.folder,
                                            onClickFolderItem = { clickedFolder ->
                                                onClickFolder(clickedFolder)
                                            },
                                            onClickMoreVert = {}
                                        )
                                    }

                                    is FolderContentItem.TrackItem -> {
                                        val track = contentItem.track
                                        TrackItem(
                                            track = track,
                                            showMenuIcon = true,
                                            isCurrentTrack = track.trackHash == currentTrackHash,
                                            playbackState = playbackState,
                                            baseUrl = baseUrl,
                                            download = downloadStatuses[track.trackHash].toIndicator(),
                                            onClickTrackItem = {
                                                // Get all tracks for queue creation
                                                val allTracks = (0 until pagingContent.itemCount)
                                                    .mapNotNull { i ->
                                                        (pagingContent[i] as? FolderContentItem.TrackItem)?.track
                                                    }
                                                val trackIndex = allTracks.indexOf(track)
                                                onClickTrackItem(trackIndex, allTracks)
                                            },
                                            onClickMoreVert = { clickTrack ->
                                                clickedTrack = clickTrack
                                                showTrackBottomSheet = true
                                            }
                                        )
                                    }
                                }
                            }

                            // Add bottom spacing
                            item {
                                Spacer(modifier = Modifier.height(200.dp))
                            }
                        }

                        when (val appendState = pagingContent.loadState.append) {
                            is LoadState.Loading -> {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(strokeCap = StrokeCap.Round)
                                    }
                                }
                            }

                            is LoadState.Error -> {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = appendState.error.message
                                                    ?: "Error loading more content",
                                                textAlign = TextAlign.Center,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Button(onClick = { pagingContent.retry() }) {
                                                Text("RETRY")
                                            }
                                        }
                                    }
                                }
                            }

                            else -> {}
                        }

                        when (val refresh = pagingContent.loadState.refresh) {
                            is LoadState.Loading -> {
                                if (pagingContent.itemCount == 0 && !isManualRefreshing && !isKnownPath) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(24.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(strokeCap = StrokeCap.Round)
                                        }
                                    }
                                }
                            }

                            is LoadState.Error -> {
                                if (isManualRefreshing) {
                                    onManualRefreshingChange(false)
                                }
                                if (pagingContent.itemCount == 0) {
                                    item {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .fillParentMaxHeight()
                                                .padding(bottom = 48.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .padding(16.dp)
                                                    .fillMaxWidth(),
                                                verticalArrangement = Arrangement.Center,
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(
                                                    text = refresh.error.message?.replaceFirstChar {
                                                        it.titlecase(Locale.ROOT)
                                                    } ?: "Error loading content",
                                                    modifier = Modifier.fillMaxWidth(),
                                                    textAlign = TextAlign.Center,
                                                    style = MaterialTheme.typography.bodyLarge
                                                )

                                                Spacer(modifier = Modifier.height(12.dp))

                                                Button(onClick = { pagingContent.retry() }) {
                                                    Text("RETRY")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            is LoadState.NotLoading -> {
                                if (isManualRefreshing) {
                                    onManualRefreshingChange(false)
                                }
                            }

                            else -> {}
                        }

                        if (pagingContent.itemCount == 0 &&
                            pagingContent.loadState.refresh !is LoadState.Loading &&
                            pagingContent.loadState.refresh !is LoadState.Error &&
                            !isManualRefreshing
                        ) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .padding(16.dp)
                                        .fillParentMaxSize()
                                        .padding(bottom = 48.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "This directory is empty!",
                                        style = MaterialTheme.typography.bodyLarge
                                    )

                                    Spacer(modifier = Modifier.height(24.dp))

                                    if (currentFolder.path == "\$home") {
                                        Button(onClick = {
                                        }) {
                                            Text("Configure Root Directory")
                                        }
                                    } else {
                                        OutlinedButton(onClick = {
                                            val event = FolderUiEvent.OnClickFolder(currentFolder)
                                            onRetry(event)
                                        }) {
                                            Text("RETRY")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Destination
@Composable
fun FoldersAndTracksScreen(
    mediaControllerViewModel: MediaControllerViewModel,
    navigator: CommonNavigator,
    gotoFolderName: String? = null,
    gotoFolderPath: String? = null,
    foldersViewModel: FoldersViewModel = hiltViewModel(),
    albumWithInfoViewModel: AlbumWithInfoViewModel = hiltViewModel(),
    trackDownloadsViewModel: TrackDownloadsViewModel = hiltViewModel(),
) {
    val currentFolder by remember { foldersViewModel.currentFolder }
    val downloadStatuses by trackDownloadsViewModel.statuses.collectAsState()
    val startDownload = rememberDownloadStarter()
    val downloadGroups by trackDownloadsViewModel.groups.collectAsState()
    val preparingDownloadPath by remember { foldersViewModel.preparingDownloadPath }
    val offlineContent by remember { foldersViewModel.offlineContent }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    ObserverAsEvent(foldersViewModel.uiEffect) { effect ->
        when (effect) {
            is FolderUiEffect.DownloadTracks ->
                trackDownloadsViewModel.requestGroupDownload(effect.tracks, effect.group)

            is FolderUiEffect.ShowMessage ->
                scope.launch { snackbarHostState.showSnackbar(effect.message) }
        }
    }

    val navPaths by remember { foldersViewModel.navPaths }
    val homeDir = remember { foldersViewModel.homeDir }

    val playerUiState by mediaControllerViewModel.playerUiState.collectAsState()
    val baseUrl by mediaControllerViewModel.baseUrl.collectAsState()

    val currentTrackHash = playerUiState.nowPlayingTrack?.trackHash ?: ""
    val playbackState = playerUiState.playbackState

    var isManualRefreshing by remember { mutableStateOf(false) }
    var routeByGotoFolder by remember { mutableStateOf(false) }
    var hasInitializedWithBaseUrl by remember { mutableStateOf(false) }

    // Refresh base URL and reload content when it changes
    LaunchedEffect(Unit) {
        mediaControllerViewModel.refreshBaseUrl()
    }

    LaunchedEffect(baseUrl) {
        if (baseUrl != null && !hasInitializedWithBaseUrl) {
            // Trigger root directories fetch now that base URL is available
            foldersViewModel.fetchRootDirectoriesWhenReady()

            // Only reload content if we're at home directory AND not in a "go to folder" scenario
            if (currentFolder.path == "\$home" && gotoFolderName == null && gotoFolderPath == null) {
                foldersViewModel.onFolderUiEvent(FolderUiEvent.OnClickFolder(currentFolder))
            }

            hasInitializedWithBaseUrl = true
        }
    }

    // Fallback timeout to reset refresh state
    LaunchedEffect(isManualRefreshing) {
        if (isManualRefreshing) {
            // Auto-reset after 8 seconds as fallback
            kotlinx.coroutines.delay(8000)
            if (isManualRefreshing) {
                isManualRefreshing = false
            }
        }
    }

    // override the default back nav behavior
    val overrideSystemBackNav = currentFolder.path != "\$home"
    BackHandler(enabled = overrideSystemBackNav && routeByGotoFolder.not()) {
        foldersViewModel.onFolderUiEvent(FolderUiEvent.OnBackNav(currentFolder))
    }

    LaunchedEffect(gotoFolderName, gotoFolderPath) {
        if (gotoFolderName != null && gotoFolderPath != null) {
            routeByGotoFolder = true
            foldersViewModel.resetNavPathsForGotoFolder(gotoFolderPath)

            val folder = Folder(
                name = gotoFolderName,
                path = gotoFolderPath,
                trackCount = 0,
                folderCount = 0,
                isSym = false
            )

            foldersViewModel.onFolderUiEvent(FolderUiEvent.OnClickFolder(folder))
        }
    }

    SwingMusicTheme {
        FoldersAndTracks(
            currentFolder = currentFolder,
            homeDir = homeDir,
            foldersContentPagingState = foldersViewModel.foldersContentPaging.value,
            offlineContent = offlineContent,
            snackbarHostState = snackbarHostState,
            onViewDownloads = { navigator.gotoDownloads() },
            onLoadResult = { event -> foldersViewModel.onFolderUiEvent(event) },
            currentTrackHash = currentTrackHash,
            playbackState = playbackState,
            navPaths = navPaths,
            onClickNavPath = { folder ->
                routeByGotoFolder = false
                foldersViewModel.onFolderUiEvent(FolderUiEvent.OnClickNavPath(folder))
            },
            onRetry = { event ->
                foldersViewModel.onFolderUiEvent(event)
            },
            onPullToRefresh = { event ->
                isManualRefreshing = true
                foldersViewModel.onFolderUiEvent(event)
            },
            isManualRefreshing = isManualRefreshing,
            onManualRefreshingChange = { isRefreshing ->
                isManualRefreshing = isRefreshing
            },
            onClickFolder = { folder ->
                routeByGotoFolder = false
                foldersViewModel.onFolderUiEvent(FolderUiEvent.OnClickFolder(folder))
            },
            onClickTrackItem = { index, queue ->
                mediaControllerViewModel.onQueueEvent(
                    QueueEvent.RecreateQueue(
                        source = QueueSource.FOLDER(
                            path = currentFolder.path,
                            name = currentFolder.name
                        ),
                        queue = queue,
                        clickedTrackIndex = index
                        // Remove isPartialQueue - let ViewModel decide
                    )
                )
            },
            onToggleTrackFavorite = { trackHash, isFavorite ->
                foldersViewModel.onFolderUiEvent(
                    FolderUiEvent.ToggleTrackFavorite(
                        trackHash,
                        isFavorite
                    )
                )
            },
            downloadStatuses = downloadStatuses,
            downloadButton = { hasTracks ->
                val groupId = folderDownloadGroupId(currentFolder.path)
                if (hasTracks || groupId in downloadGroups) {
                    FolderDownloadButton(
                        groupId = groupId,
                        name = currentFolder.name,
                        preparing = preparingDownloadPath == currentFolder.path,
                        groups = downloadGroups,
                        statuses = downloadStatuses,
                        viewModel = trackDownloadsViewModel,
                        onDownload = {
                            foldersViewModel.onFolderUiEvent(FolderUiEvent.OnDownloadClicked(currentFolder))
                        }
                    )
                }
            },
            onGetSheetAction = { track, sheetAction ->
                when (sheetAction) {
                    is BottomSheetAction.Download ->
                        startDownload { trackDownloadsViewModel.download(track) }

                    is BottomSheetAction.RemoveDownload ->
                        trackDownloadsViewModel.remove(track.trackHash)

                    is BottomSheetAction.UpgradeDownload -> {
                        trackDownloadsViewModel.upgradeQuality(track.trackHash)
                        scope.launch { snackbarHostState.showSnackbar(UPGRADE_DOWNLOAD_MESSAGE) }
                    }

                    is BottomSheetAction.GotoAlbum -> {
                        albumWithInfoViewModel.onAlbumWithInfoUiEvent(
                            AlbumWithInfoUiEvent.OnLoadAlbumWithInfo(
                                track.albumHash
                            )
                        )
                        navigator.gotoAlbumWithInfo(track.albumHash)
                    }

                    is BottomSheetAction.AddToQueue -> {
                        mediaControllerViewModel.onQueueEvent(
                            QueueEvent.AddToQueue(
                                track = track,
                                source = QueueSource.FOLDER(
                                    path = currentFolder.path,
                                    name = currentFolder.name
                                )
                            )
                        )
                    }

                    is BottomSheetAction.PlayNext -> {
                        mediaControllerViewModel.onQueueEvent(
                            QueueEvent.PlayNext(
                                track = track,
                                source = QueueSource.FOLDER(
                                    path = currentFolder.path,
                                    name = currentFolder.name
                                )
                            )
                        )
                    }

                    else -> {}
                }
            },
            onGotoArtist = { hash ->
                navigator.gotoArtistInfo(hash)
            },
            baseUrl = baseUrl ?: "",
            getSavedScroll = { path -> foldersViewModel.getScrollPosition(path) },
            onSaveScroll = { path, index, offset ->
                foldersViewModel.saveScrollPosition(path, index, offset)
            }
        )
    }
}

private fun DownloadStatus?.toIndicator(): DownloadIndicator = when (this?.state) {
    null, DownloadState.NOT_DOWNLOADED -> DownloadIndicator.NotDownloaded
    DownloadState.COMPLETED -> DownloadIndicator.Downloaded
    DownloadState.FAILED -> DownloadIndicator.Failed
    DownloadState.QUEUED, DownloadState.DOWNLOADING -> DownloadIndicator.InProgress(progress)
    DownloadState.PAUSED -> DownloadIndicator.Partial(progress ?: 0f)
}

/**
 * Tells the user the list is built from downloads. Expanded it offers Retry and a way to the
 * Downloads screen; collapsed it is a thin strip that still says "Offline" and can retry.
 */
@Composable
private fun OfflineBanner(isChecking: Boolean, onRetry: () -> Unit, onViewDownloads: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(if (expanded) 20.dp else 50.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .animateContentSize()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(start = 14.dp, end = 4.dp, top = if (expanded) 10.dp else 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(if (expanded) 22.dp else 18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1F)) {
                Text(
                    text = if (expanded) "You're offline" else "Offline · downloaded music",
                    style = if (expanded) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (expanded) {
                    Text(
                        text = "Showing the music downloaded to this device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!expanded) {
                if (isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        strokeCap = StrokeCap.Round
                    )
                } else {
                    IconButton(onClick = onRetry) {
                        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Retry")
                    }
                }
            }
            IconButton(onClick = { expanded = !expanded }) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand"
                )
            }
        }
        if (expanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onViewDownloads,
                    modifier = Modifier.weight(1F)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowCircleDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("View downloads")
                }
                OutlinedButton(
                    onClick = onRetry,
                    enabled = !isChecking,
                    modifier = Modifier.weight(1F)
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            strokeCap = StrokeCap.Round
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Retry")
                }
            }
        }
    }
}

@Composable
private fun FolderDownloadButton(
    groupId: String,
    name: String,
    preparing: Boolean,
    groups: Map<String, DownloadGroup>,
    statuses: Map<String, DownloadStatus>,
    viewModel: TrackDownloadsViewModel,
    onDownload: () -> Unit,
) {
    val prompt by viewModel.groupDownloadPrompt.collectAsState()
    val (completedCount, totalCount) = groupDownloadCounts(groupId, groups, statuses)

    GroupDownloadButton(
        state = if (preparing) {
            DownloadIndicator.InProgress(null)
        } else {
            groupDownloadStatus(groupId, groups, statuses).toIndicator()
        },
        name = name,
        onDownload = onDownload,
        onStop = { viewModel.stopGroup(groupId) },
        onRemove = { viewModel.removeGroup(groupId) },
        enabled = !preparing,
        completedCount = completedCount,
        totalCount = totalCount
    )

    when (val current = prompt) {
        is GroupDownloadPrompt.LargeDownload -> LargeDownloadDialog(
            trackCount = current.trackCount,
            estimatedBytes = current.estimatedBytes,
            onConfirm = viewModel::confirmGroupDownloadPrompt,
            onDismiss = viewModel::dismissGroupDownloadPrompt
        )

        GroupDownloadPrompt.MobileData -> MobileDataDownloadDialog(
            onConfirm = viewModel::confirmGroupDownloadPrompt,
            onDismiss = viewModel::dismissGroupDownloadPrompt
        )

        is GroupDownloadPrompt.NotEnoughStorage -> NotEnoughStorageDialog(
            estimatedBytes = current.estimatedBytes,
            freeBytes = current.freeBytes,
            onDismiss = viewModel::dismissGroupDownloadPrompt
        )

        null -> Unit
    }
}

private fun DownloadGroupStatus.toIndicator(): DownloadIndicator = when (this) {
    DownloadGroupStatus.NotDownloaded -> DownloadIndicator.NotDownloaded
    is DownloadGroupStatus.InProgress -> DownloadIndicator.InProgress(progress)
    is DownloadGroupStatus.Partial -> DownloadIndicator.Partial(progress)
    DownloadGroupStatus.Downloaded -> DownloadIndicator.Downloaded
    is DownloadGroupStatus.Failed -> DownloadIndicator.Failed
}
