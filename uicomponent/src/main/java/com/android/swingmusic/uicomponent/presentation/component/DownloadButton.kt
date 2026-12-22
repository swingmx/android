package com.android.swingmusic.uicomponent.presentation.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.swingmusic.uicomponent.presentation.theme.SwingMusicTheme

/** What a download control or mark shows for a track or a group of tracks. */
sealed interface DownloadIndicator {
    data object NotDownloaded : DownloadIndicator

    /** [progress] is 0..1, or null when it isn't known. */
    data class InProgress(val progress: Float?) : DownloadIndicator

    data object Downloaded : DownloadIndicator

    data object Failed : DownloadIndicator
}

/**
 * Top bar button for downloading what a screen shows: an arrow to start, a ring with a stop square
 * while downloading, a check when everything is there and a retry arrow after a failure.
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
        is DownloadIndicator.InProgress -> "Cancel Download"
        DownloadIndicator.Downloaded -> "Downloaded"
        DownloadIndicator.Failed -> "Retry Download"
    }
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics { contentDescription = description }
    ) {
        when (state) {
            DownloadIndicator.NotDownloaded ->
                Icon(imageVector = Icons.Rounded.ArrowDownward, contentDescription = null)

            is DownloadIndicator.InProgress -> Box(contentAlignment = Alignment.Center) {
                DownloadRing(
                    progress = state.progress,
                    size = 24.dp,
                    strokeWidth = 2.5.dp,
                    color = LocalContentColor.current
                )
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(LocalContentColor.current, RoundedCornerShape(2.dp))
                )
            }

            DownloadIndicator.Downloaded -> Icon(
                imageVector = Icons.Rounded.Check,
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
 * downloads it (or retries what failed), cancels a download that is running, or, once everything
 * is there, removes it after asking. [name] is what the question calls it.
 */
@Composable
fun GroupDownloadButton(
    state: DownloadIndicator,
    name: String,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val startDownload = rememberDownloadStarter()
    var confirmRemoval by remember { mutableStateOf(false) }

    DownloadButton(
        state = state,
        onClick = {
            when (state) {
                DownloadIndicator.NotDownloaded, DownloadIndicator.Failed -> startDownload(onDownload)
                is DownloadIndicator.InProgress -> onRemove()
                DownloadIndicator.Downloaded -> confirmRemoval = true
            }
        },
        modifier = modifier,
        enabled = enabled
    )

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

/** The small mark a track row shows once the track is downloaded, or a ring while it downloads. */
@Composable
internal fun TrackDownloadMark(state: DownloadIndicator, modifier: Modifier = Modifier) {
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

        DownloadIndicator.NotDownloaded, DownloadIndicator.Failed -> Unit
    }
}

@Composable
private fun DownloadRing(
    progress: Float?,
    size: Dp,
    strokeWidth: Dp,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val trackColor = color.copy(alpha = .25F)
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
            DownloadButton(state = DownloadIndicator.Downloaded, onClick = {})
            DownloadButton(state = DownloadIndicator.Failed, onClick = {})
        }
    }
}
