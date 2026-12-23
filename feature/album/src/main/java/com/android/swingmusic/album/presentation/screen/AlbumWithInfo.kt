package com.android.swingmusic.album.presentation.screen

import com.android.swingmusic.album.presentation.state.AlbumWithInfoState
import com.android.swingmusic.playlist.domain.toPlaylistTarget
import android.annotation.SuppressLint
import android.content.res.Configuration
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.android.swingmusic.album.presentation.event.AlbumWithInfoUiEvent
import com.android.swingmusic.album.presentation.viewmodel.AlbumWithInfoViewModel
import com.android.swingmusic.common.presentation.navigator.CommonNavigator
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.AlbumInfo
import com.android.swingmusic.core.domain.model.Artist
import com.android.swingmusic.core.domain.model.Genre
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.model.TrackArtist
import com.android.swingmusic.core.domain.util.BottomSheetAction
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.domain.GroupDownloadPrompt
import com.android.swingmusic.downloads.domain.asGroupStatus
import com.android.swingmusic.downloads.presentation.groupDownloadStatus
import com.android.swingmusic.downloads.presentation.TrackDownloadsViewModel
import com.android.swingmusic.downloads.presentation.groupDownloadCounts
import com.android.swingmusic.downloads.presentation.toMenuOption
import com.android.swingmusic.core.domain.util.PlaybackState
import com.android.swingmusic.core.domain.util.QueueSource
import com.android.swingmusic.player.presentation.event.PlayerUiEvent
import com.android.swingmusic.playlist.domain.PlaylistTarget
import com.android.swingmusic.playlist.presentation.screen.AddToPlaylistSheet
import com.android.swingmusic.playlist.presentation.screen.AddToCollectionSheet
import com.android.swingmusic.playlist.domain.CollectionTarget
import com.android.swingmusic.player.presentation.event.QueueEvent
import com.android.swingmusic.player.presentation.viewmodel.MediaControllerViewModel
import com.android.swingmusic.uicomponent.presentation.component.DownloadIndicator
import com.android.swingmusic.uicomponent.presentation.component.FavoriteAndMoreActions
import com.android.swingmusic.uicomponent.presentation.component.GroupDownloadButton
import com.android.swingmusic.uicomponent.presentation.component.LargeDownloadDialog
import com.android.swingmusic.uicomponent.presentation.component.MobileDataDownloadDialog
import com.android.swingmusic.uicomponent.presentation.component.NotEnoughStorageDialog
import com.android.swingmusic.uicomponent.presentation.component.rememberDownloadStarter
import com.android.swingmusic.uicomponent.presentation.component.ItemOptionsSheet
import com.android.swingmusic.uicomponent.presentation.component.OptionsItemType
import com.android.swingmusic.uicomponent.presentation.component.ScrimTopBar
import com.android.swingmusic.uicomponent.R
import com.android.swingmusic.uicomponent.presentation.component.CustomTrackBottomSheet
import com.android.swingmusic.uicomponent.presentation.component.ItemOption
import com.android.swingmusic.uicomponent.presentation.component.groupDownloadOptions
import com.android.swingmusic.downloads.presentation.groupHasPending
import com.android.swingmusic.uicomponent.presentation.component.UPGRADE_DOWNLOAD_MESSAGE
import com.android.swingmusic.uicomponent.presentation.component.trackMenuItems
import com.android.swingmusic.uicomponent.presentation.component.TrackMenuOption
import com.android.swingmusic.uicomponent.presentation.component.PlayAndShuffleButtons
import com.android.swingmusic.uicomponent.presentation.component.TrackItem
import com.android.swingmusic.uicomponent.presentation.theme.SwingMusicTheme
import com.android.swingmusic.uicomponent.presentation.util.BlurTransformation
import com.android.swingmusic.uicomponent.presentation.util.formatDate
import com.android.swingmusic.uicomponent.presentation.util.formattedAlbumDuration
import com.ramcosta.composedestinations.annotation.Destination
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun AlbumWithInfo(
    currentTrack: Track?,
    sortedTracks: List<Track>,
    playbackState: PlaybackState,
    albumInfo: AlbumInfo,
    copyright: String,
    albumTracksMap: Map<Int, List<Track>>,
    baseUrl: String,
    onClickBack: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onSearchOn: (url: String) -> Unit,
    onPlaylistMessage: (message: String) -> Unit,
    searchOnBrandColours: Boolean = false,
    onToggleSearchOnBrandColours: () -> Unit = {},
    onClickArtist: (artistHsh: String) -> Unit,
    onClickAlbumTrack: (index: Int, queue: List<Track>) -> Unit,
    onPlay: (queue: List<Track>) -> Unit,
    onShuffle: () -> Unit,
    onToggleAlbumFavorite: (Boolean, String) -> Unit,
    onToggleTrackFavorite: (trackHash: String, isFavorite: Boolean) -> Unit,
    onGetSheetAction: (track: Track, sheetAction: BottomSheetAction) -> Unit,
    onGotoArtist: (hash: String) -> Unit,
    downloadStatuses: Map<String, DownloadStatus> = emptyMap(),
    downloadButton: @Composable () -> Unit = {},
    downloadOptions: @Composable () -> List<ItemOption> = { emptyList() },
    isOfflineCopy: Boolean = false,
) {
    val extraOptions = downloadOptions()
    val versionContainerColor = Color(0x26DACC32)
    val versionTextColor = Color(0xFFDACC32)

    val interaction = remember { MutableInteractionSource() }
    val listState = rememberLazyListState()

    val sheetState = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    var showTrackBottomSheet by remember { mutableStateOf(false) }
    var clickedTrack: Track? by remember { mutableStateOf(null) }
    var playlistTrack: Track? by remember { mutableStateOf(null) }
    var showOptionsSheet by remember { mutableStateOf(false) }
    var showAddToPlaylistSheet by remember { mutableStateOf(false) }
    var showAddToCollectionSheet by remember { mutableStateOf(false) }

    LaunchedEffect(albumTracksMap) {
        albumTracksMap.forEach { entry ->
            clickedTrack = entry.value.find { track ->
                track.trackHash == clickedTrack?.trackHash
            } ?: clickedTrack
        }
    }

    Scaffold {
        if (showOptionsSheet && !isOfflineCopy) {
            val artistNames = albumInfo.albumArtists.joinToString(", ") { it.name }
            ItemOptionsSheet(
                type = OptionsItemType.ALBUM,
                title = albumInfo.title,
                subtitle = artistNames,
                imageUrl = "${baseUrl}img/thumbnail/small/${albumInfo.image}",
                searchTerm = "${albumInfo.title} - $artistNames",
                onDismiss = { showOptionsSheet = false },
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onSearchOn = onSearchOn,
                onAddToPlaylist = { showAddToPlaylistSheet = true },
                onAddToCollection = { showAddToCollectionSheet = true },
                brandColours = searchOnBrandColours,
                onToggleBrandColours = onToggleSearchOnBrandColours,
                extraOptions = extraOptions
            )
        }

        if (showAddToCollectionSheet && !isOfflineCopy) {
            AddToCollectionSheet(
                target = CollectionTarget(
                    type = CollectionTarget.Type.ALBUM,
                    hash = albumInfo.albumHash,
                    suggestedName = albumInfo.title
                ),
                onBack = { showOptionsSheet = true },
                onDismiss = { showAddToCollectionSheet = false },
                onDone = onPlaylistMessage
            )
        }

        if (showAddToPlaylistSheet && !isOfflineCopy) {
            AddToPlaylistSheet(
                target = PlaylistTarget(
                    type = PlaylistTarget.Type.ALBUM,
                    hash = albumInfo.albumHash,
                    suggestedName = albumInfo.title
                ),
                baseUrl = baseUrl,
                onBack = { showOptionsSheet = true },
                onDismiss = { showAddToPlaylistSheet = false },
                onDone = onPlaylistMessage
            )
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

                onDone = { message -> onPlaylistMessage(message) }

            )

        }


        if (showTrackBottomSheet) {
            clickedTrack?.let { track ->
                CustomTrackBottomSheet(
                    scope = scope,
                    sheetState = sheetState,
                    isFavorite = track.isFavorite,
                    clickedTrack = track,
                    baseUrl = baseUrl,
                    bottomSheetItems = trackMenuItems(
                        track,
                        hide = if (isOfflineCopy) {
                            setOf(TrackMenuOption.GotoAlbum, TrackMenuOption.AddToPlaylist)
                        } else {
                            setOf(TrackMenuOption.GotoAlbum)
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
                        onToggleTrackFavorite(trackHash, isFavorite)
                    }
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface),
                state = listState,
            ) {
                item {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        AsyncImage(
                            modifier = Modifier
                                .fillParentMaxWidth()
                                .fillParentMaxHeight(.5F),
                            model = ImageRequest.Builder(LocalContext.current)
                                .data("${baseUrl}img/thumbnail/${albumInfo.image}")
                                .crossfade(true)
                                .transformations(
                                    listOf(
                                        BlurTransformation(
                                            scale = 0.25f,
                                            radius = 25
                                        )
                                    )
                                )
                                .build(),
                            contentDescription = "Artist Image",
                            contentScale = ContentScale.Crop,
                        )

                        Box(
                            modifier = Modifier
                                .fillParentMaxWidth()
                                .fillParentMaxHeight(.5F)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.surface.copy(alpha = .25F),
                                            MaterialTheme.colorScheme.surface.copy(alpha = .35F),
                                            MaterialTheme.colorScheme.surface.copy(alpha = .45F),
                                            MaterialTheme.colorScheme.surface.copy(alpha = .65F),
                                            MaterialTheme.colorScheme.surface.copy(alpha = .8F),
                                            MaterialTheme.colorScheme.surface.copy(alpha = .9F),
                                            MaterialTheme.colorScheme.surface.copy(alpha = .95F),
                                            MaterialTheme.colorScheme.surface.copy(alpha = 1F)
                                        )
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier.fillParentMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            // Room for the back button, which lives in the overlay top bar
                            Spacer(modifier = Modifier.height(96.dp))

                            AsyncImage(
                                modifier = Modifier
                                    .padding(top = 10.dp)
                                    .size(220.dp)
                                    .clip(RoundedCornerShape(8))
                                    .shadow(elevation = 12.dp)
                                    .border(
                                        width = (.5).dp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .1F),
                                        shape = RoundedCornerShape(8)
                                    ),
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data("${baseUrl}img/thumbnail/${albumInfo.image}")
                                    .crossfade(true)
                                    .build(),
                                placeholder = painterResource(R.drawable.audio_fallback),
                                fallback = painterResource(R.drawable.audio_fallback),
                                error = painterResource(R.drawable.audio_fallback),
                                contentDescription = "Artist Image",
                                contentScale = ContentScale.Crop,
                            )

                            Text(
                                modifier = Modifier
                                    .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 2.dp),
                                text = albumInfo.title,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            LazyRow(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                item {
                                    Text(
                                        text = albumInfo.type.replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75F),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Box(
                                        modifier = Modifier
                                            .padding(8.dp)
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = .75F)
                                            )
                                    )
                                }

                                itemsIndexed(albumInfo.albumArtists) { index, artist ->
                                    Text(
                                        modifier = Modifier.clickable(
                                            interactionSource = interaction,
                                            indication = null
                                        ) {
                                            onClickArtist(artist.artistHash)
                                        },
                                        text = artist.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75F),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (index != albumInfo.albumArtists.lastIndex) {
                                        Text(text = ", ")
                                    }

                                    Spacer(modifier = Modifier.width(4.dp))
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            LazyRow(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isOfflineCopy) {
                                    item {
                                        OfflineCopyHint(modifier = Modifier.padding(end = 12.dp))
                                    }
                                }

                                if (albumInfo.date > 0) {
                                    item {
                                        Text(
                                            text = albumInfo.date.formatDate("yyyy"),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Normal,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75F),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    item {
                                        Spacer(modifier = Modifier.width(12.dp))
                                    }
                                }

                                items(albumInfo.versions) { version ->
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 8.dp)
                                            .clip(RoundedCornerShape(14))
                                            .background(versionContainerColor)
                                            .padding(horizontal = 5.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = version.uppercase(),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(
                                                fontSize = 10.sp,
                                                color = versionTextColor
                                            )
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            PlayAndShuffleButtons(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp),
                                onShuffle = { onShuffle() },
                                onPlay = { onPlay(sortedTracks) }
                            )
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(12.dp))
                }

                albumTracksMap.forEach { (discNumber, tracks) ->
                    item {
                        // Disc Number Header
                        Text(
                            text = "Disc $discNumber",
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .85F),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
                        )
                    }

                    items(
                        items = tracks,
                        key = { item: Track -> item.filepath }
                    ) { track ->
                        // Numbered Track Item
                        TrackItem(
                            track = track,
                            baseUrl = baseUrl,
                            isAlbumTrack = true,
                            showMenuIcon = true,
                            isCurrentTrack = track.trackHash == currentTrack?.trackHash,
                            playbackState = playbackState,
                            download = downloadStatuses[track.trackHash].asGroupStatus().toIndicator(),
                            onClickTrackItem = {
                                val trackIndex = sortedTracks.indexOf(track)
                                if (trackIndex != -1) {
                                    onClickAlbumTrack(trackIndex, sortedTracks)
                                }
                            },
                            onClickMoreVert = {
                                clickedTrack = it
                                showTrackBottomSheet = true
                            }
                        )

                        if (track.filepath == sortedTracks.last().filepath) {
                            LazyRow(
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {

                                item {
                                    Box(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.surface)
                                            .padding(end = 12.dp)
                                            .clip(CircleShape)
                                            .background(
                                                MaterialTheme.colorScheme.onSurface
                                            )
                                            .padding(
                                                horizontal = 12.dp,
                                                vertical = 8.dp
                                            )
                                    ) {
                                        Text(
                                            text = when {
                                                albumInfo.genres.size > 1 -> "Genres"
                                                albumInfo.genres.size == 1 -> "Genre"
                                                else -> "No Genres"
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.surface
                                        )
                                    }
                                }

                                items(albumInfo.genres) { genre ->
                                    Box(
                                        modifier = Modifier
                                            .padding(end = 12.dp)
                                            .clip(CircleShape)
                                            .background(
                                                MaterialTheme.colorScheme.tertiary
                                            )
                                            .padding(
                                                horizontal = 12.dp,
                                                vertical = 8.dp
                                            )

                                    ) {
                                        Text(
                                            text = genre.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onTertiary,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Column {
                                Row(
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (albumInfo.date > 0) {
                                        Text(
                                            text = albumInfo.date.formatDate("MMMM d, yyyy")
                                                .uppercase(),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Normal,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Box(
                                            modifier = Modifier
                                                .padding(horizontal = 12.dp)
                                                .size(4.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = .75F)
                                                )
                                        )
                                    }
                                    Text(
                                        text = albumInfo.trackCount.formattedTrackCount()
                                            .uppercase(),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Normal,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 12.dp)
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = .75F)
                                            )
                                    )
                                    Text(
                                        text = albumInfo.duration.formattedAlbumDuration()
                                            .uppercase(),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Normal,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))

                                Text(
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                    text = copyright.uppercase(),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75f),
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.height(200.dp))
                        }
                    }
                }
            }

            ScrimTopBar(
                listState = listState,
                onBack = onClickBack,
                actions = {
                    downloadButton()
                    if (!isOfflineCopy) {
                        FavoriteAndMoreActions(
                            isFavorite = albumInfo.isFavorite,
                            onToggleFavorite = {
                                onToggleAlbumFavorite(albumInfo.isFavorite, albumInfo.albumHash)
                            },
                            onClickMore = { showOptionsSheet = true }
                        )
                    }
                }
            )
        }
    }
}

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@OptIn(ExperimentalMaterial3Api::class)
@Destination
@Composable
fun AlbumWithInfoScreen(
    albumWithInfoViewModel: AlbumWithInfoViewModel = hiltViewModel(),
    trackDownloadsViewModel: TrackDownloadsViewModel = hiltViewModel(),
    mediaControllerViewModel: MediaControllerViewModel,
    navigator: CommonNavigator,
    albumHash: String,
) {
    val albumWithInfoState by albumWithInfoViewModel.albumWithInfoState.collectAsState()

    val playerUiState by mediaControllerViewModel.playerUiState.collectAsState()
    val baseUrl by mediaControllerViewModel.baseUrl.collectAsState()

    var showOnRefreshIndicator by remember { mutableStateOf(false) }
    val refreshState = rememberPullToRefreshState()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val searchOnBrandColours by albumWithInfoViewModel.searchOnBrandColours.collectAsState()
    val downloadStatuses by trackDownloadsViewModel.statuses.collectAsState()
    val startDownload = rememberDownloadStarter()

    fun albumSource() = QueueSource.ALBUM(
        albumHash = albumHash,
        name = albumWithInfoState.infoResource.data?.albumInfo?.title ?: "Album"
    )

    fun showQueueSnackbar(message: String) {
        scope.launch {
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    LaunchedEffect(
        key1 = albumWithInfoState.albumHash,
        key2 = albumWithInfoState.reloadRequired
    ) {
        if (albumWithInfoState.reloadRequired) {
            albumWithInfoViewModel.onAlbumWithInfoUiEvent(
                AlbumWithInfoUiEvent.OnLoadAlbumWithInfo(albumHash)
            )
        }
    }

    SwingMusicTheme {
        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = 170.dp)
                )
            }
        ) {
            PullToRefreshBox(
                modifier = Modifier.fillMaxSize(),
                isRefreshing = showOnRefreshIndicator,
                state = refreshState,
                onRefresh = {
                    showOnRefreshIndicator = true

                    albumWithInfoViewModel.onAlbumWithInfoUiEvent(
                        event = AlbumWithInfoUiEvent.OnRefreshAlbumInfo
                    )
                },
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        modifier = Modifier
                            .padding(top = 76.dp)
                            .align(Alignment.TopCenter),
                        isRefreshing = showOnRefreshIndicator,
                        state = refreshState
                    )
                }
            ) {
                when (albumWithInfoState.infoResource) {
                    is Resource.Loading -> {
                        if (!showOnRefreshIndicator) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                // TODO: Read this from settings
                                val shimmer = false
                                if (shimmer) {
                                    ShimmerLoadingAlbumScreen()
                                } else {
                                    CircularProgressIndicator()
                                }
                            }
                        }
                    }

                    is Resource.Error -> {
                        showOnRefreshIndicator = false

                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = albumWithInfoState.infoResource.message
                                    ?: "Failed to load Album"
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    albumWithInfoViewModel.onAlbumWithInfoUiEvent(
                                        event = AlbumWithInfoUiEvent.OnRefreshAlbumInfo
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.onSurface,
                                    contentColor = MaterialTheme.colorScheme.surface
                                )
                            ) {
                                Text(text = "RETRY")
                            }
                        }
                    }

                    is Resource.Success -> {
                        showOnRefreshIndicator = false

                        AlbumWithInfo(
                            currentTrack = playerUiState.nowPlayingTrack,
                            sortedTracks = albumWithInfoState.orderedTracks,
                            playbackState = playerUiState.playbackState,
                            albumInfo = albumWithInfoState.infoResource.data?.albumInfo!!,
                            copyright = albumWithInfoState.infoResource.data?.copyright!!,
                            albumTracksMap = albumWithInfoState.infoResource.data!!.groupedTracks,
                            baseUrl = baseUrl ?: "https://default",
                            onClickBack = { navigator.navigateBack() },
                            onPlayNext = {
                                val tracks = albumWithInfoState.orderedTracks
                                mediaControllerViewModel.onQueueEvent(
                                    QueueEvent.PlayNext(tracks = tracks, source = albumSource())
                                )
                                showQueueSnackbar("${tracks.size.trackCountLabel()} added to play next")
                            },
                            onAddToQueue = {
                                val tracks = albumWithInfoState.orderedTracks
                                mediaControllerViewModel.onQueueEvent(
                                    QueueEvent.AddToQueue(tracks = tracks, source = albumSource())
                                )
                                showQueueSnackbar("${tracks.size.trackCountLabel()} added to queue")
                            },
                            onSearchOn = { url -> uriHandler.openUri(url) },
                            searchOnBrandColours = searchOnBrandColours,
                            onToggleSearchOnBrandColours = albumWithInfoViewModel::toggleSearchOnBrandColours,
                            onPlaylistMessage = { message ->
                                scope.launch { snackbarHostState.showSnackbar(message) }
                            },
                            onClickArtist = { artistHash ->
                                navigator.gotoArtistInfo(artistHash)
                            },
                            onPlay = { queue ->
                                if (queue.isNotEmpty()) {
                                    mediaControllerViewModel.onQueueEvent(
                                        QueueEvent.RecreateQueue(
                                            source = QueueSource.ALBUM(
                                                albumHash = albumHash,
                                                name = albumWithInfoState.infoResource.data?.albumInfo?.title
                                                    ?: ""
                                            ),
                                            clickedTrackIndex = 0,
                                            queue = queue
                                        )
                                    )
                                }
                            },
                            onShuffle = {
                                if (albumWithInfoState.orderedTracks.isNotEmpty()) {
                                    mediaControllerViewModel.initQueueFromGivenSource(
                                        tracks = albumWithInfoState.orderedTracks,
                                        source = QueueSource.ALBUM(
                                            albumHash = albumHash,
                                            name = albumWithInfoState.infoResource.data?.albumInfo?.title
                                                ?: ""
                                        )
                                    )

                                    mediaControllerViewModel.onPlayerUiEvent(
                                        PlayerUiEvent.OnToggleShuffleMode()
                                    )
                                }
                            },
                            onClickAlbumTrack = { index, queue ->
                                mediaControllerViewModel.onQueueEvent(
                                    QueueEvent.RecreateQueue(
                                        source = QueueSource.ALBUM(
                                            albumHash = albumHash,
                                            name = albumWithInfoState.infoResource.data?.albumInfo?.title
                                                ?: ""
                                        ),
                                        clickedTrackIndex = index,
                                        queue = queue
                                    )
                                )
                            },
                            onToggleAlbumFavorite = { isFavorite, albumHash ->
                                albumWithInfoViewModel.onAlbumWithInfoUiEvent(
                                    AlbumWithInfoUiEvent.OnToggleAlbumFavorite(
                                        isFavorite,
                                        albumHash
                                    )
                                )
                            },
                            isOfflineCopy = albumWithInfoState.isOfflineCopy,
                            downloadStatuses = downloadStatuses,
                            downloadButton = {
                                albumWithInfoState.downloadGroup(albumHash)?.let { (group, tracks) ->
                                    AlbumDownloadButton(
                                        group = group,
                                        statuses = downloadStatuses,
                                        viewModel = trackDownloadsViewModel,
                                        onDownload = { trackDownloadsViewModel.requestGroupDownload(tracks, group) }
                                    )
                                }
                            },
                            downloadOptions = {
                                albumWithInfoState.downloadGroup(albumHash)?.let { (group, tracks) ->
                                    val groups by trackDownloadsViewModel.groups.collectAsState()
                                    groupDownloadOptions(
                                        state = groupDownloadStatus(group.id, groups, downloadStatuses).toIndicator(),
                                        name = group.name,
                                        hasPending = groupHasPending(group.id, groups, downloadStatuses),
                                        onDownload = { trackDownloadsViewModel.requestGroupDownload(tracks, group) },
                                        onPause = { trackDownloadsViewModel.stopGroup(group.id) },
                                        onCancelPending = { trackDownloadsViewModel.cancelPending(group.id) },
                                        onRemove = { trackDownloadsViewModel.removeGroup(group.id) }
                                    )
                                }.orEmpty()
                            },
                            onGetSheetAction = { track, sheetAction ->
                                when (sheetAction) {
                                    is BottomSheetAction.Download ->
                                        startDownload { trackDownloadsViewModel.download(track) }

                                    is BottomSheetAction.RemoveDownload ->
                                        trackDownloadsViewModel.remove(track.trackHash)

                                    is BottomSheetAction.UpgradeDownload -> {
                                        trackDownloadsViewModel.upgradeQuality(track.trackHash)
                                        showQueueSnackbar(UPGRADE_DOWNLOAD_MESSAGE)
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
                                                track = track,
                                                source = QueueSource.ALBUM(
                                                    albumHash = albumHash,
                                                    name = albumWithInfoState.infoResource.data?.albumInfo?.title
                                                        ?: "Album"
                                                )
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
                                                track = track,
                                                source = QueueSource.ALBUM(
                                                    albumHash = albumHash,
                                                    name = albumWithInfoState.infoResource.data?.albumInfo?.title
                                                        ?: "Album"
                                                )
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
                            onGotoArtist = { hash ->
                                navigator.gotoArtistInfo(artistHash = hash)
                            },
                            onToggleTrackFavorite = { trackHash, isFavorite ->
                                if (albumWithInfoState.isOfflineCopy) {
                                    showQueueSnackbar("Favourites can't be changed offline")
                                } else {
                                    albumWithInfoViewModel.onAlbumWithInfoUiEvent(
                                        AlbumWithInfoUiEvent.OnToggleAlbumTrackFavorite(
                                            trackHash, isFavorite,
                                        )
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineCopyHint(modifier: Modifier = Modifier) {
    Text(
        modifier = modifier
            .clip(RoundedCornerShape(14))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = .12F))
            .padding(horizontal = 5.dp, vertical = 4.dp),
        text = "OFFLINE COPY",
        maxLines = 1,
        fontWeight = FontWeight.SemiBold,
        style = TextStyle(
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .85F)
        )
    )
}

/**
 * The album as a download group with the tracks to hand over. Offline only the tracks already
 * saved with the album are known, so an album never downloaded gives null.
 */
private fun AlbumWithInfoState.downloadGroup(albumHash: String): Pair<DownloadGroup, List<Track>>? {
    val albumInfo = infoResource.data?.albumInfo ?: return null
    val tracks = if (isOfflineCopy) offlineGroupTracks else orderedTracks
    if (tracks.isEmpty()) return null
    return DownloadGroup(
        id = DownloadGroup.albumId(albumHash),
        kind = DownloadGroupKind.ALBUM,
        name = albumInfo.title,
        image = albumInfo.image,
        snapshot = snapshot
    ) to tracks
}

@Composable
private fun AlbumDownloadButton(
    group: DownloadGroup,
    statuses: Map<String, DownloadStatus>,
    viewModel: TrackDownloadsViewModel,
    onDownload: () -> Unit,
) {
    val groups by viewModel.groups.collectAsState()
    val prompt by viewModel.groupDownloadPrompt.collectAsState()

    val (completedCount, totalCount) = groupDownloadCounts(group.id, groups, statuses)

    GroupDownloadButton(
        state = groupDownloadStatus(group.id, groups, statuses).toIndicator(),
        name = group.name,
        onDownload = onDownload,
        onStop = { viewModel.stopGroup(group.id) },
        onRemove = { viewModel.removeGroup(group.id) },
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

private fun Int.trackCountLabel(): String = if (this == 1) "1 track" else "$this tracks"

private fun Int.formattedTrackCount(): String {
    return when {
        this == 1 -> "$this Track"
        else -> "$this Tracks"
    }
}


@Preview(
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun AlbumWithInfoScreenPreview() {
    val trackArtist = TrackArtist(artistHash = "hash-2", name = "Khalid", image = "")
    val albumArtist = Artist(
        name = "Khalid",
        artistHash = "hash",
        colors = emptyList(),
        createdDate = 1.0,
        helpText = "2 days ago",
        image = ""
    )

    val albumInfo = AlbumInfo(
        albumArtists = listOf(albumArtist),
        albumHash = "sincere-album-hash",
        artistHashes = listOf("khalid-hash"),
        baseTitle = "Sincere",
        color = "#FFD700",
        createdDate = 1_693_750_000,
        date = 1699008919,
        duration = 2716,
        favUserIds = listOf(),
        genreHashes = "rnb-soul-hash",
        genres = listOf(
            Genre(genreHash = "rnb-hash", name = "R&B"),
            Genre(genreHash = "soul-hash", name = "Soul")
        ),
        id = 1,
        image = "https://example.com/sincere-cover.jpg",
        isFavorite = false,
        lastPlayed = 0,
        ogTitle = "Sincere",
        playCount = 0,
        playDuration = 2700,
        title = "Sincere",
        trackCount = 12,
        type = "album",
        versions = listOf("Deluxe", "Standard")
    )

    val tracks = listOf(
        Track(
            album = "Sincere",
            albumTrackArtists = listOf(trackArtist),
            albumHash = "sincere-album-hash",
            trackArtists = listOf(trackArtist),
            bitrate = 320,
            duration = 210,
            filepath = "/music/Khalid/Sincere/track1.mp3",
            folder = "/music/Khalid/Sincere",
            image = "https://example.com/sincere-track1.jpg",
            isFavorite = true,
            title = "Intro",
            trackHash = "track1-hash",
            disc = 1,
            trackNumber = 1
        ),
        Track(
            album = "Sincere",
            albumTrackArtists = listOf(trackArtist),
            albumHash = "sincere-album-hash",
            trackArtists = listOf(trackArtist),
            bitrate = 320,
            duration = 180,
            filepath = "/music/Khalid/Sincere/track2.mp3",
            folder = "/music/Khalid/Sincere",
            image = "https://example.com/sincere-track2.jpg",
            isFavorite = false,
            title = "Sincere Love",
            trackHash = "track2-hash",
            disc = 1,
            trackNumber = 2
        ),
        Track(
            album = "Sincere",
            albumTrackArtists = listOf(trackArtist),
            albumHash = "sincere-album-hash",
            trackArtists = listOf(trackArtist),
            bitrate = 320,
            duration = 320,
            filepath = "/music/Khalid/Sincere/track2-1.mp3",
            folder = "/music/Khalid/Sincere",
            image = "https://example.com/sincere-track2.jpg",
            isFavorite = false,
            title = "No Kugeria Maani",
            trackHash = "track2-hash2",
            disc = 1,
            trackNumber = 3
        ),
        Track(
            album = "Sincere",
            albumTrackArtists = listOf(trackArtist),
            albumHash = "sincere-album-hash",
            trackArtists = listOf(trackArtist),
            bitrate = 320,
            duration = 240,
            filepath = "/music/Khalid/Sincere/track3.mp3",
            folder = "/music/Khalid/Sincere",
            image = "https://example.com/sincere-track3.jpg",
            isFavorite = true,
            title = "The Journey",
            trackHash = "track3-hash",
            disc = 1,
            trackNumber = 4
        ),
        Track(
            album = "Sincere",
            albumTrackArtists = listOf(),
            albumHash = "sincere-album-hash",
            trackArtists = listOf(trackArtist),
            bitrate = 320,
            duration = 195,
            filepath = "/music/Khalid/Sincere/track4.mp3",
            folder = "/music/Khalid/Sincere",
            image = "https://example.com/sincere-track4.jpg",
            isFavorite = false,
            title = "Echoes",
            trackHash = "track4-hash",
            disc = 1,
            trackNumber = 5
        ),
        Track(
            album = "Sincere",
            albumTrackArtists = listOf(trackArtist),
            albumHash = "sincere-album-hash",
            trackArtists = listOf(trackArtist),
            bitrate = 320,
            duration = 225,
            filepath = "/music/Khalid/Sincere/track5.mp3",
            folder = "/music/Khalid/Sincere",
            image = "https://example.com/sincere-track5.jpg",
            isFavorite = true,
            title = "Goodbye",
            trackHash = "track5-hash",
            disc = 1,
            trackNumber = 6
        )
    )

    SwingMusicTheme {
        AlbumWithInfo(
            currentTrack = tracks[5],
            sortedTracks = tracks,
            playbackState = PlaybackState.PLAYING,
            albumInfo = albumInfo,
            copyright = "© 2018 Republic Records",
            albumTracksMap = mapOf(
                1 to listOf(tracks[1], tracks[5])
            ),
            baseUrl = "",
            onClickBack = {},
            onPlayNext = {},
            onAddToQueue = {},
            onSearchOn = {},
            onPlaylistMessage = {},
            onClickArtist = { artistHash -> },
            onClickAlbumTrack = { index, queue -> },
            onPlay = { queue -> },
            onShuffle = {},
            onToggleAlbumFavorite = { isFavorite, albumHash -> },
            onGetSheetAction = { _, _ -> },
            onGotoArtist = {},
            onToggleTrackFavorite = { _, _ -> }
        )
    }

}

@Composable
fun ShimmerLoadingAlbumScreen() {
    val shimmerColors = listOf(
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05F),
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.11F),
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07F),
    )

    val transition = rememberInfiniteTransition(label = "album art shimmer")
    val translateAnim = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ), label = "album art anim"
    )

    val brush = Brush.linearGradient(
        colors = shimmerColors,
        start = Offset.Zero,
        end = Offset(x = translateAnim.value, y = translateAnim.value)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .padding(top = 72.dp)
                .size(220.dp)
                .clip(RoundedCornerShape(8))
                .background(brush)
        )

        Spacer(modifier = Modifier.height(24.dp))

        Box(
            modifier = Modifier
                .height(24.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(2))
                .background(brush)
        )

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .height(12.dp)
                .fillMaxWidth(.75F)
                .clip(RoundedCornerShape(2))
                .background(brush)
        )

        Spacer(modifier = Modifier.height(50.dp))

        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .fillMaxWidth(.25F)
                    .clip(RoundedCornerShape(2))
                    .background(brush)
            )
        }

        repeat(3) {
            Spacer(modifier = Modifier.height(24.dp))

            Box(
                modifier = Modifier
                    .height(48.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(2))
                    .background(brush)
            )
        }

        Spacer(modifier = Modifier.height(48.dp))

        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .height(12.dp)
                    .fillMaxWidth(1F)
                    .clip(RoundedCornerShape(2))
                    .background(brush)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .height(12.dp)
                    .fillMaxWidth(1F)
                    .clip(RoundedCornerShape(2))
                    .background(brush)
            )
        }
    }
}

@Preview(
    uiMode = Configuration.UI_MODE_NIGHT_YES
)
@Composable
fun ShimmerPreview() {
    SwingMusicTheme {
        //  ShimmerLoadingAlbumScreen()
    }
}

internal fun String.getFolderName(): String {
    val sanitizedPath = this.trimEnd('/')
    return sanitizedPath.substringAfterLast('/')
}
