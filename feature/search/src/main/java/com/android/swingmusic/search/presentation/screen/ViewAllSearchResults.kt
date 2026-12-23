package com.android.swingmusic.search.presentation.screen

import com.android.swingmusic.playlist.presentation.screen.AddToPlaylistSheet
import com.android.swingmusic.playlist.domain.toPlaylistTarget
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.swingmusic.common.presentation.navigator.CommonNavigator
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.BottomSheetAction
import com.android.swingmusic.core.domain.util.QueueSource
import com.android.swingmusic.downloads.presentation.TrackDownloadsViewModel
import com.android.swingmusic.downloads.presentation.toMenuOption
import com.android.swingmusic.player.presentation.event.QueueEvent
import com.android.swingmusic.player.presentation.viewmodel.MediaControllerViewModel
import com.android.swingmusic.search.presentation.event.SearchUiEvent
import com.android.swingmusic.search.presentation.viewmodel.SearchViewModel
import com.android.swingmusic.uicomponent.R
import com.android.swingmusic.uicomponent.presentation.component.AlbumItem
import com.android.swingmusic.uicomponent.presentation.component.ArtistItem
import com.android.swingmusic.uicomponent.presentation.component.CustomTrackBottomSheet
import com.android.swingmusic.uicomponent.presentation.component.UPGRADE_DOWNLOAD_MESSAGE
import com.android.swingmusic.uicomponent.presentation.component.rememberDownloadStarter
import com.android.swingmusic.uicomponent.presentation.component.trackMenuItems
import com.android.swingmusic.uicomponent.presentation.component.TrackItem
import com.ramcosta.composedestinations.annotation.Destination
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Destination
@Composable
fun ViewAllSearchResults(
    searchParams: String,
    viewAllType: String,
    navigator: CommonNavigator,
    mediaControllerViewModel: MediaControllerViewModel,
    searchViewModel: SearchViewModel,
    trackDownloadsViewModel: TrackDownloadsViewModel = hiltViewModel(),
) {
    val searchState by searchViewModel.searchState.collectAsState()
    val downloadStatuses by trackDownloadsViewModel.statuses.collectAsState()
    val startDownload = rememberDownloadStarter()
    val playerUiState by mediaControllerViewModel.playerUiState.collectAsState()
    val baseUrl by mediaControllerViewModel.baseUrl.collectAsState()

    val allTracks = searchState.viewAllTracks
    val allAlbums = searchState.viewAllAlbums
    val allArtists = searchState.viewAllArtists

    val isLoading = listOf(allTracks, allAlbums, allArtists).any { it is Resource.Loading }
    val isError = listOf(allTracks, allAlbums, allArtists).any { it is Resource.Error }

    val gridState = rememberLazyGridState()

    val sheetState = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showTrackBottomSheet by remember { mutableStateOf(false) }
    var clickedTrack: Track? by remember { mutableStateOf(null) }
    var playlistTrack: Track? by remember { mutableStateOf(null) }

    LaunchedEffect(allTracks) {
        clickedTrack?.let { track ->
            val updatedTrack = allTracks?.data?.find { it.trackHash == track.trackHash }
            clickedTrack = updatedTrack ?: track
        }
    }

    val errorMessage = when {
        isError -> when (viewAllType) {
            "tracks" -> allTracks?.message ?: "Error loading Tracks"

            "albums" -> allAlbums?.message ?: "Error loading Albums"

            "artists" -> allArtists?.message ?: "Error loading Artits"

            else -> "Unknown Error"
        }

        else -> ""
    }

    LaunchedEffect(searchState.isOfflineResults) {
        searchViewModel.onSearchUiEvent(
            SearchUiEvent.OnClearSearchAllResources
        )

        when (viewAllType) {
            "tracks" -> {
                searchViewModel.onSearchUiEvent(
                    SearchUiEvent.OnSearchAllTacks(searchParams)
                )
            }

            "albums" -> {
                searchViewModel.onSearchUiEvent(
                    SearchUiEvent.OnSearchAllAlbums(searchParams)
                )
            }

            "artists" -> {
                searchViewModel.onSearchUiEvent(
                    SearchUiEvent.OnSearchAllArtists(searchParams)
                )
            }
        }
    }

    Scaffold { outerPadding ->
        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = 170.dp)
                )
            },
            modifier = Modifier.padding(outerPadding),
            topBar = {
                Column {
                    Column(
                        modifier = Modifier.padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 16.dp,
                            bottom = 4.dp
                        )
                    ) {
                        Text(
                            text = "Search",
                            style = MaterialTheme.typography.headlineMedium
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = viewAllType.replaceFirstChar { it.uppercase() },
                                style = TextStyle(
                                    fontSize = 11.sp
                                ),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .80F)
                            )

                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .36F))
                            )

                            Text(
                                text = "\"${searchParams}\"",
                                style = TextStyle(
                                    fontSize = 11.sp
                                ),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .80F)
                            )
                        }
                    }
                }
            }
        ) { pdValues ->
            playlistTrack?.let { track ->
                AddToPlaylistSheet(
                    target = track.toPlaylistTarget(),
                    baseUrl = baseUrl ?: "",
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
                        isFavorite = track.isFavorite,
                        clickedTrack = track,
                        baseUrl = baseUrl ?: "",
                        currentArtisthash = null,
                        bottomSheetItems = trackMenuItems(
                            track,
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
                            when (sheetAction) {
                                is BottomSheetAction.Download ->
                                    startDownload { trackDownloadsViewModel.download(sheetTrack) }

                                is BottomSheetAction.RemoveDownload ->
                                    trackDownloadsViewModel.remove(sheetTrack.trackHash)

                                is BottomSheetAction.UpgradeDownload -> {
                                    trackDownloadsViewModel.upgradeQuality(sheetTrack.trackHash)
                                    scope.launch { snackbarHostState.showSnackbar(UPGRADE_DOWNLOAD_MESSAGE) }
                                }

                                is BottomSheetAction.GotoAlbum -> {
                                    navigator.gotoAlbumWithInfo(sheetTrack.albumHash)
                                }

                                is BottomSheetAction.GotoFolder -> {
                                    navigator.gotoSourceFolder(
                                        sheetAction.name,
                                        sheetAction.path
                                    )
                                }

                                is BottomSheetAction.PlayNext -> {
                                    mediaControllerViewModel.onQueueEvent(
                                        QueueEvent.PlayNext(
                                            track = sheetTrack,
                                            source = QueueSource.SEARCH
                                        )
                                    )

                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            message = "Track added to play next",
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                }

                                is BottomSheetAction.AddToQueue -> {
                                    mediaControllerViewModel.onQueueEvent(
                                        QueueEvent.AddToQueue(
                                            track = sheetTrack,
                                            source = QueueSource.SEARCH
                                        )
                                    )

                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            message = "Track added to queue",
                                            duration = SnackbarDuration.Short
                                        )
                                    }
                                }

                                else -> {}
                            }
                        },
                        onChooseArtist = { hash ->
                            navigator.gotoArtistInfo(hash)
                        },
                        onToggleTrackFavorite = { trackHash, isFavorite ->
                            searchViewModel.onSearchUiEvent(
                                SearchUiEvent.OnToggleTrackFavorite(
                                    trackHash = trackHash,
                                    isFavorite = isFavorite
                                )
                            )
                        }
                    )
                }
            }

            when {
                isError -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(pdValues),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodyMedium
                            )

                            Spacer(modifier = Modifier.height(16.dp))

                            Button(
                                onClick = {
                                    when (viewAllType) {
                                        "tracks" -> {
                                            searchViewModel.onSearchUiEvent(
                                                SearchUiEvent.OnSearchAllTacks(searchParams)
                                            )
                                        }

                                        "albums" -> {
                                            searchViewModel.onSearchUiEvent(
                                                SearchUiEvent.OnSearchAllAlbums(searchParams)
                                            )
                                        }

                                        "artists" -> {
                                            searchViewModel.onSearchUiEvent(
                                                SearchUiEvent.OnSearchAllArtists(searchParams)
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }

                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(pdValues),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator()

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = "Loading, please wait...",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                else -> {
                    when (viewAllType) {
                        "tracks" -> {
                            allTracks?.let { tracks ->
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(pdValues)
                                ) {
                                    itemsIndexed(
                                        items = tracks.data ?: emptyList(),
                                        key = { _: Int, item: Track -> item.filepath }
                                    ) { index, track ->
                                        TrackItem(
                                            track = track,
                                            showMenuIcon = true,
                                            isCurrentTrack = track.trackHash ==
                                                    (playerUiState.nowPlayingTrack?.trackHash
                                                        ?: ""),
                                            playbackState = playerUiState.playbackState,
                                            baseUrl = baseUrl ?: "",
                                            download = downloadStatuses[track.trackHash].toIndicator(),
                                            onClickTrackItem = {
                                                mediaControllerViewModel.onQueueEvent(
                                                    QueueEvent.RecreateQueue(
                                                        source = QueueSource.SEARCH,
                                                        clickedTrackIndex = index,
                                                        queue = tracks.data ?: emptyList()
                                                    )
                                                )
                                            },
                                            onClickMoreVert = { trackClicked ->
                                                clickedTrack = trackClicked
                                                showTrackBottomSheet = true
                                            }
                                        )
                                    }

                                    if (searchState.isOfflineResults) {
                                        item {
                                            OfflineResultsCard(
                                                isChecking = searchState.isCheckingServer,
                                                onRetry = {
                                                    searchViewModel.onSearchUiEvent(
                                                        SearchUiEvent.OnRetrySearchTopResults
                                                    )
                                                },
                                                onViewDownloads = { navigator.gotoDownloads() }
                                            )
                                        }
                                    }

                                    item {
                                        Spacer(modifier = Modifier.height(250.dp))
                                    }
                                }
                            }
                        }

                        "albums" -> {
                            allAlbums?.let { albums ->
                                LazyVerticalGrid(
                                    modifier = Modifier
                                        .padding(pdValues)
                                        .fillMaxSize()
                                        .padding(horizontal = 8.dp),
                                    columns = GridCells.Fixed(2),
                                    state = gridState,
                                ) {
                                    items(
                                        items = albums.data ?: emptyList(),
                                        key = { item -> item.albumHash }
                                    ) { album ->
                                        AlbumItem(
                                            modifier = Modifier.fillMaxSize(),
                                            album = album,
                                            baseUrl = baseUrl ?: "",
                                            onClick = {
                                                navigator.gotoAlbumWithInfo(it)
                                            }
                                        )
                                    }

                                    if (searchState.isOfflineResults) {
                                        item(span = { GridItemSpan(2) }) {
                                            OfflineResultsCard(
                                                isChecking = searchState.isCheckingServer,
                                                onRetry = {
                                                    searchViewModel.onSearchUiEvent(
                                                        SearchUiEvent.OnRetrySearchTopResults
                                                    )
                                                },
                                                onViewDownloads = { navigator.gotoDownloads() }
                                            )
                                        }
                                    }

                                    item(span = { GridItemSpan(2) }) {
                                        Spacer(modifier = Modifier.height(250.dp))
                                    }
                                }
                            }
                        }

                        "artists" -> {
                            allArtists?.let { artists ->
                                LazyVerticalGrid(
                                    modifier = Modifier
                                        .padding(pdValues)
                                        .fillMaxSize()
                                        .padding(horizontal = 8.dp),
                                    columns = GridCells.Fixed(2),
                                    state = gridState,
                                ) {
                                    items(
                                        items = artists.data ?: emptyList(),
                                        key = { item -> item.artistHash }
                                    ) { artist ->
                                        ArtistItem(
                                            modifier = Modifier.fillMaxSize(),
                                            artist = artist,
                                            baseUrl = baseUrl ?: "",
                                            onClick = { artistHash ->
                                                navigator.gotoArtistInfo(artistHash)
                                            }
                                        )
                                    }

                                    if (searchState.isOfflineResults) {
                                        item(span = { GridItemSpan(2) }) {
                                            OfflineResultsCard(
                                                isChecking = searchState.isCheckingServer,
                                                onRetry = {
                                                    searchViewModel.onSearchUiEvent(
                                                        SearchUiEvent.OnRetrySearchTopResults
                                                    )
                                                },
                                                onViewDownloads = { navigator.gotoDownloads() }
                                            )
                                        }
                                    }

                                    item(span = { GridItemSpan(2) }) {
                                        Spacer(modifier = Modifier.height(250.dp))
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

internal fun String.getFolderName(): String {
    val sanitizedPath = this.trimEnd('/')
    return sanitizedPath.substringAfterLast('/')
}
