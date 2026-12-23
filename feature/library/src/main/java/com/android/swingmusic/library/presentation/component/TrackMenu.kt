package com.android.swingmusic.library.presentation.component

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.BottomSheetAction
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.domain.GroupDownloadPrompt
import com.android.swingmusic.downloads.domain.asGroupStatus
import com.android.swingmusic.downloads.presentation.TrackDownloadsViewModel
import com.android.swingmusic.downloads.presentation.groupDownloadCounts
import com.android.swingmusic.downloads.presentation.groupDownloadStatus
import com.android.swingmusic.downloads.presentation.toMenuOption
import com.android.swingmusic.playlist.domain.toPlaylistTarget
import com.android.swingmusic.playlist.presentation.screen.AddToPlaylistSheet
import com.android.swingmusic.uicomponent.presentation.component.CustomTrackBottomSheet
import com.android.swingmusic.uicomponent.presentation.component.DownloadIndicator
import com.android.swingmusic.uicomponent.presentation.component.GroupDownloadButton
import com.android.swingmusic.uicomponent.presentation.component.LargeDownloadDialog
import com.android.swingmusic.uicomponent.presentation.component.MobileDataDownloadDialog
import com.android.swingmusic.uicomponent.presentation.component.NotEnoughStorageDialog
import com.android.swingmusic.uicomponent.presentation.component.UPGRADE_DOWNLOAD_MESSAGE
import com.android.swingmusic.uicomponent.presentation.component.rememberDownloadStarter
import com.android.swingmusic.uicomponent.presentation.component.trackMenuItems

/**
 * The track menu for Library screens, with Add to Playlist and downloading built in.
 * [onRemoveFromPlaylist] adds a Remove from Playlist item.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackMenu(
    track: Track,
    isFavourite: Boolean,
    baseUrl: String,
    onDismiss: () -> Unit,
    onToggleFavourite: (trackHash: String, isFavourite: Boolean) -> Unit,
    onGotoAlbum: (albumHash: String) -> Unit,
    onGotoArtist: (artistHash: String) -> Unit,
    onGotoFolder: (name: String, path: String) -> Unit,
    onQueue: (track: Track, playNext: Boolean) -> Unit,
    onMessage: (String) -> Unit,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    trackDownloadsViewModel: TrackDownloadsViewModel = hiltViewModel(),
) {
    val sheetState = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    val downloadStatuses by trackDownloadsViewModel.statuses.collectAsStateWithLifecycle()
    val startDownload = rememberDownloadStarter()
    var showMenu by remember { mutableStateOf(true) }
    var showAddToPlaylist by remember { mutableStateOf(false) }

    if (showMenu) {
        CustomTrackBottomSheet(
            scope = scope,
            sheetState = sheetState,
            clickedTrack = track,
            isFavorite = isFavourite,
            baseUrl = baseUrl,
            bottomSheetItems = trackMenuItems(
                track,
                removeFromPlaylist = onRemoveFromPlaylist != null,
                download = downloadStatuses[track.trackHash].toMenuOption(),
                upgradeTo = downloadStatuses[track.trackHash]?.upgradeTo
            ),
            onHideBottomSheet = { visible ->
                if (!visible) {
                    showMenu = false
                    if (!showAddToPlaylist) onDismiss()
                }
            },
            onClickSheetItem = { sheetTrack, action ->
                when (action) {
                    BottomSheetAction.GotoAlbum -> onGotoAlbum(sheetTrack.albumHash)
                    is BottomSheetAction.GotoFolder -> onGotoFolder(action.name, action.path)
                    BottomSheetAction.PlayNext -> onQueue(sheetTrack, true)
                    BottomSheetAction.AddToQueue -> onQueue(sheetTrack, false)
                    BottomSheetAction.AddToPlaylist -> showAddToPlaylist = true
                    BottomSheetAction.RemoveFromPlaylist -> onRemoveFromPlaylist?.invoke()
                    BottomSheetAction.Download -> startDownload { trackDownloadsViewModel.download(sheetTrack) }
                    BottomSheetAction.RemoveDownload -> trackDownloadsViewModel.remove(sheetTrack.trackHash)
                    BottomSheetAction.UpgradeDownload -> {
                        trackDownloadsViewModel.upgradeQuality(sheetTrack.trackHash)
                        onMessage(UPGRADE_DOWNLOAD_MESSAGE)
                    }
                    else -> Unit
                }
            },
            onChooseArtist = { hash ->
                onDismiss()
                onGotoArtist(hash)
            },
            onToggleTrackFavorite = onToggleFavourite
        )
    }

    if (showAddToPlaylist) {
        AddToPlaylistSheet(
            target = track.toPlaylistTarget(),
            baseUrl = baseUrl,
            onBack = { showMenu = true },
            onDismiss = {
                showAddToPlaylist = false
                if (!showMenu) onDismiss()
            },
            onDone = onMessage
        )
    }
}

/**
 * The top bar download button of a screen whose tracks download together as [group], with the
 * questions a download can raise. [onDownload] starts it, and [preparing] shows it as under way
 * while the screen is still fetching the tracks to hand over.
 */
@Composable
internal fun GroupDownloadControl(
    group: DownloadGroup,
    onDownload: () -> Unit,
    preparing: Boolean = false,
    viewModel: TrackDownloadsViewModel = hiltViewModel(),
) {
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val prompt by viewModel.groupDownloadPrompt.collectAsStateWithLifecycle()
    val (completedCount, totalCount) = groupDownloadCounts(group.id, groups, statuses)

    GroupDownloadButton(
        state = if (preparing) {
            DownloadIndicator.InProgress(null)
        } else {
            groupDownloadStatus(group.id, groups, statuses).toIndicator()
        },
        name = group.name,
        onDownload = onDownload,
        onStop = { viewModel.stopGroup(group.id) },
        onRemove = { viewModel.removeGroup(group.id) },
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

internal fun DownloadStatus?.toIndicator(): DownloadIndicator = asGroupStatus().toIndicator()

internal fun DownloadGroupStatus.toIndicator(): DownloadIndicator = when (this) {
    DownloadGroupStatus.NotDownloaded -> DownloadIndicator.NotDownloaded
    is DownloadGroupStatus.InProgress -> DownloadIndicator.InProgress(progress)
    is DownloadGroupStatus.Partial -> DownloadIndicator.Partial(progress)
    DownloadGroupStatus.Downloaded -> DownloadIndicator.Downloaded
    is DownloadGroupStatus.Failed -> DownloadIndicator.Failed
}
