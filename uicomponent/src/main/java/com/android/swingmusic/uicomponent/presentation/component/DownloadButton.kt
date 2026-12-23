package com.android.swingmusic.uicomponent.presentation.component

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.swingmusic.uicomponent.R
import com.android.swingmusic.uicomponent.presentation.theme.SwingMusicTheme

/** What a download control or mark shows for a track or a group of tracks. */
sealed interface DownloadIndicator {
    data object NotDownloaded : DownloadIndicator

    /** [progress] is 0..1, or null when it isn't known. */
    data class InProgress(val progress: Float?) : DownloadIndicator

    /** Stopped part way, or only some of the tracks are there: [progress] of it is on the device. */
    data class Partial(val progress: Float) : DownloadIndicator

    data object Downloaded : DownloadIndicator

    data object Failed : DownloadIndicator
}

/**
 * Top bar button for downloading what a screen shows: an arrow in a ring that fills as the download
 * arrives (the arrow pulses while it is running and is still when paused or not started), the
 * downloaded mark when everything is there and a retry arrow after a failure.
 */
@Composable
fun DownloadButton(
    state: DownloadIndicator,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val description = when (state) {
        DownloadIndicator.NotDownloaded -> "Download"
        is DownloadIndicator.InProgress -> "Pause Download"
        is DownloadIndicator.Partial -> "Resume Download"
        DownloadIndicator.Downloaded -> "Downloaded"
        DownloadIndicator.Failed -> "Retry Download"
    }
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics { contentDescription = description }
    ) {
        when (state) {
            DownloadIndicator.NotDownloaded -> RingedArrow(progress = 0F, active = false)
            is DownloadIndicator.InProgress -> RingedArrow(progress = state.progress, active = true)
            is DownloadIndicator.Partial -> RingedArrow(progress = state.progress, active = false)
            DownloadIndicator.Downloaded -> Icon(
                imageVector = Icons.Rounded.ArrowCircleDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )

            DownloadIndicator.Failed -> Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

/**
 * [DownloadButton] for something downloaded as a whole, such as an album or a playlist. Tapping
 * downloads it (resuming where it stopped, retrying what failed), pauses a running download after
 * asking (what has arrived is kept), or, once everything is there, removes it after asking.
 * [name] is what the questions call it; [completedCount] of [totalCount] tracks are on the device.
 */
@Composable
fun GroupDownloadButton(
    state: DownloadIndicator,
    name: String,
    onDownload: () -> Unit,
    onStop: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    completedCount: Int = 0,
    totalCount: Int = 0,
) {
    val startDownload = rememberDownloadStarter()
    var confirmRemoval by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    DownloadButton(
        state = state,
        onClick = {
            when (state) {
                DownloadIndicator.NotDownloaded, DownloadIndicator.Failed,
                is DownloadIndicator.Partial -> startDownload(onDownload)
                is DownloadIndicator.InProgress -> confirmStop = true
                DownloadIndicator.Downloaded -> confirmRemoval = true
            }
        },
        modifier = modifier,
        enabled = enabled
    )

    if (confirmStop && state is DownloadIndicator.InProgress) {
        StopDownloadDialog(
            name = name,
            completedCount = completedCount,
            totalCount = totalCount,
            onConfirm = {
                confirmStop = false
                onStop()
            },
            onDismiss = { confirmStop = false },
            progress = state.progress
        )
    }
    if (confirmRemoval) {
        RemoveDownloadDialog(
            name = name,
            onConfirm = {
                confirmRemoval = false
                onRemove()
            },
            onDismiss = { confirmRemoval = false }
        )
    }
}

/**
 * The download rows for the options sheet of something downloaded as a whole, for its [state].
 * [hasPending] says some of it is on its way, paused or failed, which is what Cancel discards.
 * Removing asks first; [freedBytes], when known, is the space it gives back.
 */
@Composable
fun groupDownloadOptions(
    state: DownloadIndicator,
    name: String,
    hasPending: Boolean,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onCancelPending: () -> Unit,
    onRemove: () -> Unit,
    freedBytes: Long? = null,
): List<ItemOption> {
    val startDownload = rememberDownloadStarter()
    var confirmRemoval by remember { mutableStateOf(false) }
    if (confirmRemoval) {
        RemoveDownloadDialog(
            name = name,
            onConfirm = {
                confirmRemoval = false
                onRemove()
            },
            onDismiss = { confirmRemoval = false },
            freedBytes = freedBytes
        )
    }
    val download = { label: String -> ItemOption(R.drawable.arrow_downward, label) { startDownload(onDownload) } }
    val cancel = ItemOption(R.drawable.download_cancel, "Cancel Download", onCancelPending)
    val remove = ItemOption(R.drawable.download_remove, "Remove Download") { confirmRemoval = true }
    return when (state) {
        DownloadIndicator.NotDownloaded -> listOf(download("Download"))
        is DownloadIndicator.InProgress ->
            listOf(ItemOption(R.drawable.pause_icon, "Pause Download", onPause), cancel)
        is DownloadIndicator.Partial -> listOfNotNull(download("Resume Download"), cancel.takeIf { hasPending }, remove)
        DownloadIndicator.Failed -> listOf(download("Retry Download"), cancel)
        DownloadIndicator.Downloaded -> listOf(remove)
    }
}

/**
 * The small mark a track row shows once the track is downloaded: a ring while it downloads, a still
 * ring when it stopped part way and an error mark when it failed.
 */
@Composable
fun TrackDownloadMark(state: DownloadIndicator, modifier: Modifier = Modifier) {
    when (state) {
        DownloadIndicator.Downloaded -> Icon(
            imageVector = Icons.Rounded.ArrowCircleDown,
            contentDescription = "Downloaded",
            tint = MaterialTheme.colorScheme.primary,
            modifier = modifier.size(14.dp)
        )

        is DownloadIndicator.InProgress -> DownloadRing(
            progress = state.progress,
            size = 12.dp,
            strokeWidth = 1.5.dp,
            color = MaterialTheme.colorScheme.primary,
            modifier = modifier.semantics { contentDescription = "Downloading" }
        )

        is DownloadIndicator.Partial -> DownloadRing(
            progress = state.progress,
            size = 12.dp,
            strokeWidth = 1.5.dp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.semantics { contentDescription = "Download stopped" }
        )

        DownloadIndicator.Failed -> Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = "Download failed",
            tint = MaterialTheme.colorScheme.error,
            modifier = modifier.size(14.dp)
        )

        DownloadIndicator.NotDownloaded -> Unit
    }
}

@Composable
private fun RingedArrow(progress: Float?, active: Boolean) {
    val arrowAlpha = if (active) {
        val pulse by rememberInfiniteTransition(label = "downloading").animateFloat(
            initialValue = 1F,
            targetValue = .3F,
            animationSpec = infiniteRepeatable(tween(durationMillis = 700), RepeatMode.Reverse),
            label = "downloadingArrow"
        )
        pulse
    } else 1F
    Box(contentAlignment = Alignment.Center) {
        DownloadRing(
            progress = progress,
            size = 24.dp,
            strokeWidth = 2.dp,
            color = LocalContentColor.current,
            trackAlpha = .4F
        )
        Icon(
            imageVector = Icons.Rounded.ArrowDownward,
            contentDescription = null,
            modifier = Modifier
                .size(13.dp)
                .alpha(arrowAlpha)
        )
    }
}

@Composable
private fun DownloadRing(
    progress: Float?,
    size: Dp,
    strokeWidth: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    trackAlpha: Float = .25F,
) {
    val trackColor = color.copy(alpha = trackAlpha)
    if (progress == null) {
        CircularProgressIndicator(
            modifier = modifier.size(size),
            color = color,
            strokeWidth = strokeWidth,
            trackColor = trackColor,
            strokeCap = StrokeCap.Round
        )
    } else {
        val animated by animateFloatAsState(targetValue = progress.coerceIn(0F, 1F), label = "downloadProgress")
        CircularProgressIndicator(
            progress = { animated },
            modifier = modifier.size(size),
            color = color,
            strokeWidth = strokeWidth,
            trackColor = trackColor,
            strokeCap = StrokeCap.Round
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
private fun DownloadButtonPreview() {
    SwingMusicTheme {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DownloadButton(state = DownloadIndicator.NotDownloaded, onClick = {})
            DownloadButton(state = DownloadIndicator.InProgress(null), onClick = {})
            DownloadButton(state = DownloadIndicator.InProgress(.6F), onClick = {})
            DownloadButton(state = DownloadIndicator.Partial(.4F), onClick = {})
            DownloadButton(state = DownloadIndicator.Downloaded, onClick = {})
            DownloadButton(state = DownloadIndicator.Failed, onClick = {})
        }
    }
}
