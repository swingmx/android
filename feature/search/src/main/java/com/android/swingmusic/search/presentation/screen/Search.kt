package com.android.swingmusic.search.presentation.screen

import com.android.swingmusic.playlist.presentation.screen.AddToPlaylistSheet
import com.android.swingmusic.playlist.domain.toPlaylistTarget
import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.android.swingmusic.common.presentation.navigator.TabReselect
import com.android.swingmusic.uicomponent.presentation.component.UPGRADE_DOWNLOAD_MESSAGE
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.swingmusic.common.presentation.navigator.CommonNavigator
import com.android.swingmusic.core.domain.model.Album
import com.android.swingmusic.core.domain.model.Artist
import com.android.swingmusic.core.domain.model.TopResultItem
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.model.TrackArtist
import com.android.swingmusic.core.domain.util.BottomSheetAction
import com.android.swingmusic.core.domain.util.PlaybackState
import com.android.swingmusic.core.domain.util.QueueSource
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.presentation.TrackDownloadsViewModel
import com.android.swingmusic.downloads.presentation.toMenuOption
import com.android.swingmusic.player.presentation.event.PlayerUiEvent
import com.android.swingmusic.player.presentation.event.QueueEvent
import com.android.swingmusic.player.presentation.viewmodel.MediaControllerViewModel
import com.android.swingmusic.search.presentation.event.SearchUiEvent
import com.android.swingmusic.search.presentation.util.isScrollingUp
import com.android.swingmusic.search.presentation.viewmodel.SearchViewModel
import com.android.swingmusic.uicomponent.R
import com.android.swingmusic.uicomponent.presentation.component.AlbumItem
import com.android.swingmusic.uicomponent.presentation.component.ArtistItem
import com.android.swingmusic.uicomponent.presentation.component.CustomTrackBottomSheet
import com.android.swingmusic.uicomponent.presentation.component.DownloadIndicator
import com.android.swingmusic.uicomponent.presentation.component.rememberDownloadStarter
import com.android.swingmusic.uicomponent.presentation.component.trackMenuItems
import com.android.swingmusic.uicomponent.presentation.component.TopSearchResultItem
import com.android.swingmusic.uicomponent.presentation.component.TrackItem
import com.android.swingmusic.uicomponent.presentation.theme.SwingMusicTheme
import com.android.swingmusic.uicomponent.presentation.util.Screen
import com.ramcosta.composedestinations.annotation.Destination
import kotlinx.coroutines.launch

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
private fun Search(
    isLoading: Boolean,
    isLoadingTopItemTracks: Boolean,
    hasSearched: Boolean,
    isError: Boolean,
    errorMessage: String?,
    baseUrl: String,
    snackbarHostState: SnackbarHostState,
    searchParams: String,
    playingTrackHash: String,
    playbackState: PlaybackState,
    topResultItem: TopResultItem?,
    topSearchTracks: List<Track>,
    albumSearchResults: List<Album>,
    artistsSearchResults: List<Artist>,
    onSearchParamChanged: (params: String) -> Unit,
    onRetrySearch: () -> Unit,
    onViewDownloads: () -> Unit = {},
    onClickTopResultItem: (type: String, hash: String) -> Unit,
    onClickPlayTopResultItem: (type: String, hash: String) -> Unit,
    onClickTrackItem: (queue: List<Track>, index: Int) -> Unit,
    onClickAlbumItem: (hash: String) -> Unit,
    onClickArtist: (hash: String) -> Unit,
    onClickViewAll: (itemType: String) -> Unit,
    onClickMoreVert: (track: Track) -> Unit,
    lazyColumnState: LazyListState = rememberLazyListState(),
    searchFieldFocus: FocusRequester = remember { FocusRequester() },
    downloadStatuses: Map<String, DownloadStatus> = emptyMap(),
    isOfflineResults: Boolean = false,
    isCheckingServer: Boolean = false,
) {
    val clickInteractionSource = remember { MutableInteractionSource() }

    Scaffold {
        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = 170.dp)
                )
            },
            modifier = Modifier.padding(it),
            topBar = {
                Column {
                    Text(
                        modifier = Modifier.padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 16.dp,
                            bottom = 4.dp
                        ),
                        text = "Search",
                        style = MaterialTheme.typography.headlineMedium
                    )

                    AnimatedVisibility(visible = lazyColumnState.isScrollingUp()) {
                        TextField(
                            value = searchParams,
                            onValueChange = { newValue ->
                                onSearchParamChanged(newValue)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                                .focusRequester(searchFieldFocus),
                            placeholder = { Text("search swing music") },
                            singleLine = true,
                            maxLines = 1,
                            shape = RoundedCornerShape(12.dp),
                            colors = TextFieldDefaults.colors(
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            leadingIcon = {
                                Icon(
                                    modifier = Modifier.size(24.dp),
                                    painter = painterResource(id = R.drawable.swing_music_logo_rounded),
                                    contentDescription = "App Icon"
                                )
                            },
                            trailingIcon = {
                                if (searchParams.trim().isNotEmpty()) {
                                    IconButton(onClick = {
                                        onSearchParamChanged("")
                                    }) {
                                        Icon(Icons.Default.Clear, contentDescription = null)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        ) { paddingValues ->
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(paddingValues),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                isError -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(text = errorMessage ?: "An error has occurred!")

                            Spacer(modifier = Modifier.height(24.dp))

                            Button(onClick = onRetrySearch) {
                                Text(text = "Retry")
                            }
                        }
                    }
                }

                (hasSearched &&
                        topResultItem == null &&
                        topSearchTracks.isEmpty() &&
                        albumSearchResults.isEmpty() &&
                        artistsSearchResults.isEmpty() &&
                        searchParams.isNotEmpty()
                        ) -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(paddingValues),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.no_match_found),
                                contentDescription = null
                            )

                            Spacer(modifier = Modifier.height(24.dp))

                            Text(
                                text = if (isOfflineResults) {
                                    "No matches in your downloads"
                                } else {
                                    "No match found!"
                                }
                            )

                            if (isOfflineResults) {
                                Spacer(modifier = Modifier.height(24.dp))
                                OfflineResultsCard(
                                    isChecking = isCheckingServer,
                                    onRetry = onRetrySearch,
                                    onViewDownloads = onViewDownloads
                                )
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        state = lazyColumnState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                    ) {
                        topResultItem?.let { result ->
                            item {
                                Column(
                                    modifier = Modifier.padding(
                                        top = 16.dp,
                                        bottom = 4.dp,
                                        start = 20.dp,
                                        end = 20.dp
                                    )
                                ) {
                                    Text(
                                        text = "Top Result",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp
                                    )

                                    Spacer(modifier = Modifier.height(12.dp))

                                    TopSearchResultItem(
                                        baseUrl = baseUrl,
                                        isLoadingTracks = isLoadingTopItemTracks,
                                        topResultItem = result,
                                        onClickTopResultItem = { type, hash ->
                                            onClickTopResultItem(
                                                type,
                                                hash
                                            )
                                        },
                                        onClickPlayTopResultItem = { type, hash ->
                                            if (type == "track") onClickTopResultItem(
                                                "track",
                                                hash
                                            ) else onClickPlayTopResultItem(
                                                type,
                                                hash
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        if (topSearchTracks.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surface)
                                        .fillParentMaxWidth()
                                        .padding(
                                            top = 24.dp,
                                            bottom = 4.dp,
                                            start = 20.dp,
                                            end = 20.dp
                                        ),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Tracks",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp
                                    )

                                    // server returns a static number (4)
                                    if (topSearchTracks.size > 3) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = .1F)
                                                )
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .clickable(
                                                    interactionSource = clickInteractionSource,
                                                    indication = null
                                                ) {
                                                    onClickViewAll("tracks")
                                                }
                                        ) {
                                            Text(
                                                text = "View All",
                                                fontWeight = FontWeight.SemiBold,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface.copy(
                                                    alpha = .9F
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                            itemsIndexed(topSearchTracks.take(4)) { index, track ->
                                TrackItem(
                                    track = track,
                                    showMenuIcon = true,
                                    playbackState = playbackState,
                                    isCurrentTrack = track.trackHash == playingTrackHash,
                                    download = downloadStatuses[track.trackHash].toIndicator(),
                                    onClickTrackItem = {
                                        onClickTrackItem(
                                            topSearchTracks,
                                            index
                                        )
                                    },
                                    onClickMoreVert = { clicked ->
                                        onClickMoreVert(clicked)
                                    },
                                    baseUrl = baseUrl
                                )
                            }
                        }


                        if (albumSearchResults.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surface)
                                        .fillParentMaxWidth()
                                        .padding(
                                            top = 24.dp,
                                            bottom = 4.dp,
                                            start = 20.dp,
                                            end = 20.dp
                                        ),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Albums",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp
                                    )

                                    if (albumSearchResults.size > 4) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = .1F)
                                                )
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .clickable(
                                                    interactionSource = clickInteractionSource,
                                                    indication = null
                                                ) {
                                                    onClickViewAll("albums")
                                                }
                                        ) {
                                            Text(
                                                text = "View All",
                                                fontWeight = FontWeight.SemiBold,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface.copy(
                                                    alpha = .9F
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                LazyRow(
                                    modifier = Modifier
                                        .fillParentMaxWidth()
                                        .padding(horizontal = 12.dp)
                                ) {
                                    items(albumSearchResults.take(4)) { album ->
                                        Box(modifier = Modifier.width(170.dp)) {
                                            AlbumItem(
                                                modifier = Modifier.fillMaxWidth(),
                                                screen = Screen.SEARCH,
                                                albumArtistHash = album.albumArtists.firstOrNull()?.artistHash
                                                    ?: "hash",
                                                album = album,
                                                baseUrl = baseUrl,
                                                onClick = { albumHash ->
                                                    onClickAlbumItem(albumHash)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (artistsSearchResults.isNotEmpty()) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .background(MaterialTheme.colorScheme.surface)
                                        .fillParentMaxWidth()
                                        .padding(
                                            top = 16.dp,
                                            bottom = 4.dp,
                                            start = 20.dp,
                                            end = 20.dp
                                        ),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Artists",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp
                                    )

                                    if (artistsSearchResults.size > 4) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(
                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = .1F)
                                                )
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                                .clickable(
                                                    interactionSource = clickInteractionSource,
                                                    indication = null
                                                ) {
                                                    onClickViewAll("artists")
                                                }
                                        ) {
                                            Text(
                                                text = "View All",
                                                fontWeight = FontWeight.SemiBold,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface.copy(
                                                    alpha = .9F
                                                )
                                            )
                                        }
                                    }
                                }
                            }

                            item {
                                LazyRow(
                                    modifier = Modifier
                                        .fillParentMaxWidth()
                                        .padding(horizontal = 12.dp)
                                ) {
                                    items(items = artistsSearchResults.take(4)) { artist ->
                                        Box(modifier = Modifier.width(170.dp)) {
                                            ArtistItem(
                                                modifier = Modifier.fillMaxWidth(),
                                                artist = artist,
                                                baseUrl = baseUrl,
                                                onClick = { artistHash ->
                                                    onClickArtist(artistHash)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (isOfflineResults) {
                            item {
                                OfflineResultsCard(
                                    isChecking = isCheckingServer,
                                    onRetry = onRetrySearch,
                                    onViewDownloads = onViewDownloads
                                )
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(250.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Destination
@Composable
fun SearchScreen(
    searchViewModel: SearchViewModel,
    mediaControllerViewModel: MediaControllerViewModel,
    navigator: CommonNavigator,
    tabReselect: TabReselect,
    trackDownloadsViewModel: TrackDownloadsViewModel = hiltViewModel(),
) {
    val baseUrl by mediaControllerViewModel.baseUrl.collectAsState()
    val downloadStatuses by trackDownloadsViewModel.statuses.collectAsState()
    val startDownload = rememberDownloadStarter()
    val listState = rememberLazyListState()
    val searchFieldFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(tabReselect) {
        tabReselect.events.filter { it == TabReselect.Tab.SEARCH }.collect {
            // The field is hidden while the list scrolls down, so bring it back first
            listState.animateScrollToItem(0)
            delay(100)
            runCatching { searchFieldFocus.requestFocus() }
            keyboard?.show()
        }
    }
    val playerState by mediaControllerViewModel.playerUiState.collectAsState()

    val searchUiState by searchViewModel.searchState.collectAsState()

    val topResultItem = searchUiState.topSearchResults.topResultItem
    val tracks = searchUiState.topSearchResults.tracks
    val albums = searchUiState.topSearchResults.albums
    val artists = searchUiState.topSearchResults.artists

    val topItemTracks = searchUiState.topItemTracks

    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showTrackBottomSheet by remember { mutableStateOf(false) }
    var clickedTrack: Track? by remember { mutableStateOf(null) }
    var playlistTrack: Track? by remember { mutableStateOf(null) }

    LaunchedEffect(tracks) {
        clickedTrack?.let { track ->
            val updatedTrack = tracks.find { it.trackHash == track.trackHash }
            clickedTrack = updatedTrack ?: track
        }
    }

    LaunchedEffect(key1 = topItemTracks) {
        if (topItemTracks.isNullOrEmpty().not() && topResultItem != null) {
            val source = when (topResultItem.type) {
                "artist" -> {
                    val artist = topResultItem.artists.firstOrNull()
                    artist?.let {
                        QueueSource.ARTIST(it.artistHash, it.name)
                    }
                }

                "album" -> {
                    val albumHash = topResultItem.albumHash
                    val albumName = topResultItem.album
                    QueueSource.ALBUM(albumHash, albumName)
                }

                else -> null
            }

            if (mediaControllerViewModel.playerUiState.value.source != source) {
                mediaControllerViewModel.onQueueEvent(
                    QueueEvent.RecreateQueue(
                        source = source ?: QueueSource.SEARCH,
                        clickedTrackIndex = 0,
                        queue = topItemTracks!!
                    )
                )
            }
        }
    }


    SwingMusicTheme {
        Surface {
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

            Search(
                downloadStatuses = downloadStatuses,
                lazyColumnState = listState,
                searchFieldFocus = searchFieldFocus,
                isOfflineResults = searchUiState.isOfflineResults,
                isCheckingServer = searchUiState.isCheckingServer,
                isLoading = searchUiState.isLoadingTopResult,
                isError = searchUiState.isError,
                hasSearched = searchUiState.hasSearched,
                isLoadingTopItemTracks = searchUiState.isLoadingTopItemTracks,
                errorMessage = searchUiState.errorMessage,
                baseUrl = baseUrl ?: "https://default",
                snackbarHostState = snackbarHostState,
                searchParams = searchUiState.searchParams,
                playingTrackHash = playerState.nowPlayingTrack?.trackHash ?: "hash",
                playbackState = playerState.playbackState,
                topResultItem = topResultItem,
                topSearchTracks = tracks,
                albumSearchResults = albums,
                artistsSearchResults = artists,
                onSearchParamChanged = {
                    searchViewModel.onSearchUiEvent(
                        SearchUiEvent.OnSearchParamChanged(it)
                    )
                },
                onRetrySearch = {
                    searchViewModel.onSearchUiEvent(
                        SearchUiEvent.OnRetrySearchTopResults
                    )
                },
                onViewDownloads = { navigator.gotoDownloads() },
                onClickPlayTopResultItem = { type, hash ->
                    when (type) {
                        "artist" -> {
                            searchViewModel.onSearchUiEvent(
                                SearchUiEvent.OnGetArtistTracks(hash)
                            )
                        }

                        "album" -> {
                            searchViewModel.onSearchUiEvent(
                                SearchUiEvent.OnGetAlbumTacks(hash)
                            )
                        }
                    }
                },
                onClickTopResultItem = { type, hash ->
                    when (type) {
                        "artist" -> navigator.gotoArtistInfo(hash)
                        "album" -> navigator.gotoAlbumWithInfo(hash)
                        "track" -> if (searchUiState.isOfflineResults) {
                            mediaControllerViewModel.onQueueEvent(
                                QueueEvent.RecreateQueue(
                                    source = QueueSource.SEARCH,
                                    clickedTrackIndex = tracks.indexOfFirst { it.trackHash == hash }
                                        .coerceAtLeast(0),
                                    queue = tracks
                                )
                            )
                        } else {
                            val trackArtists = topResultItem?.artists?.map {
                                TrackArtist(
                                    name = it.name,
                                    artistHash = it.artistHash,
                                    image = it.image
                                )
                            } ?: emptyList()

                            val track = Track(
                                album = topResultItem?.album ?: "",
                                albumTrackArtists = trackArtists,
                                albumHash = topResultItem?.albumHash ?: "",
                                trackArtists = trackArtists,
                                bitrate = topResultItem?.bitrate ?: 0,
                                duration = topResultItem?.duration ?: 0,
                                filepath = topResultItem?.filepath ?: "",
                                folder = topResultItem?.folder ?: "\$home",
                                image = topResultItem?.image ?: "",
                                isFavorite = topResultItem?.isFavorite ?: false,
                                title = topResultItem?.title ?: "",
                                trackHash = hash,
                                disc = 1,
                                trackNumber = 1
                            )

                            mediaControllerViewModel.onQueueEvent(
                                QueueEvent.RecreateQueue(
                                    source = QueueSource.SEARCH,
                                    clickedTrackIndex = 0,
                                    queue = listOf(track)
                                )
                            )
                        }
                    }
                },
                onClickTrackItem = { queue, index ->
                    mediaControllerViewModel.onQueueEvent(
                        QueueEvent.RecreateQueue(
                            source = QueueSource.SEARCH,
                            clickedTrackIndex = index,
                            queue = queue
                        )
                    )
                },
                onClickAlbumItem = {
                    navigator.gotoAlbumWithInfo(it)
                },
                onClickViewAll = { viewAllType ->
                    val searchParams = searchUiState.viewAllSearchParam
                    navigator.gotoViewAllSearchResultsScreen(viewAllType, searchParams)
                },
                onClickArtist = {
                    navigator.gotoArtistInfo(it)
                },
                onClickMoreVert = { track ->
                    clickedTrack = track
                    showTrackBottomSheet = true
                }
            )
        }
    }
}

@Composable
internal fun OfflineResultsCard(
    isChecking: Boolean,
    onRetry: () -> Unit,
    onViewDownloads: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1F)) {
                Text(
                    text = "Results from your downloads",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "The server couldn't be reached",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(onClick = onViewDownloads, modifier = Modifier.weight(1F)) {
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

internal fun DownloadStatus?.toIndicator(): DownloadIndicator = when (this?.state) {
    null, DownloadState.NOT_DOWNLOADED -> DownloadIndicator.NotDownloaded
    DownloadState.COMPLETED -> DownloadIndicator.Downloaded
    DownloadState.FAILED -> DownloadIndicator.Failed
    DownloadState.QUEUED, DownloadState.DOWNLOADING -> DownloadIndicator.InProgress(progress)
    DownloadState.PAUSED -> DownloadIndicator.Partial(progress ?: 0f)
}
