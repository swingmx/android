package com.android.swingmusic.uicomponent.presentation.component

import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.Modifier
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.content.ContextCompat
import com.android.swingmusic.uicomponent.presentation.theme.SwingMusicTheme

/** Asked before a download of many tracks or of a lot of data is queued. */
@Composable
fun LargeDownloadDialog(
    trackCount: Int,
    estimatedBytes: Long,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val size = Formatter.formatShortFileSize(LocalContext.current, estimatedBytes)
    val tracks = if (trackCount == 1) "1 track" else "$trackCount tracks"
    DownloadDialog(
        title = "Download $tracks?",
        text = "This will use about $size of storage.",
        confirmLabel = "Download",
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}

/** Asked before downloading over a metered network while downloads aren't limited to Wi-Fi. */
@Composable
fun MobileDataDownloadDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    DownloadDialog(
        title = "Download using mobile data?",
        text = "You're not on Wi-Fi. To always wait for Wi-Fi, turn on Wi-Fi only in Settings.",
        confirmLabel = "Download",
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}

@Composable
fun NotEnoughStorageDialog(
    estimatedBytes: Long,
    freeBytes: Long,
    onDismiss: () -> Unit,
    reserveBytes: Long = 500L * 1024 * 1024,
) {
    val context = LocalContext.current
    val needed = Formatter.formatShortFileSize(context, estimatedBytes)
    val free = Formatter.formatShortFileSize(context, freeBytes)
    val reserve = Formatter.formatShortFileSize(context, reserveBytes)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Not enough storage") },
        text = {
            Text(
                text = "This download needs about $needed. Your phone has $free free, and downloads " +
                    "always leave $reserve spare so the phone keeps working.\n\nFree up some space and try again."
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(text = "OK") } }
    )
}

/**
 * Asks before pausing a running download, showing how far it got. [progress] (0..1) fills the
 * bar; without it the bar shows [completedCount] of [totalCount].
 */
@Composable
fun StopDownloadDialog(
    name: String,
    completedCount: Int,
    totalCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    progress: Float? = null
) {
    val fraction = (progress ?: if (totalCount > 0) completedCount.toFloat() / totalCount else 0F).coerceIn(0F, 1F)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pause download?") },
        text = {
            Column {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    strokeCap = StrokeCap.Round
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (totalCount > 1) "$completedCount of $totalCount songs" else "${(fraction * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1F)
                    )
                    Text(
                        text = if (totalCount > 1) "Downloaded songs are kept" else "Resume anytime",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Pause") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep downloading") } }
    )
}

/** Asked before the downloaded copy of [name] is deleted. [freedBytes], when known, is the space that gives back. */
@Composable
fun RemoveDownloadDialog(
    name: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    freedBytes: Long? = null,
) {
    DownloadDialog(
        title = "Remove download?",
        text = "$name will no longer be available offline." +
            (freedBytes?.takeIf { it > 0 }?.let { " This frees ${Formatter.formatShortFileSize(LocalContext.current, it)}." } ?: ""),
        confirmLabel = "Remove",
        confirmColor = MaterialTheme.colorScheme.error,
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}

@Composable
private fun DownloadDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmColor: Color = Color.Unspecified,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(text = confirmLabel, color = confirmColor) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(text = "Cancel") } }
    )
}

/**
 * Wraps the start of a download: `startDownload { ... }`. The first download on Android 13+ also
 * asks for the notification permission, which download progress is shown with.
 *
 * The block runs before the question is shown rather than after it is answered: the download
 * starts whatever the answer, and this way it isn't lost when the caller leaves the composition
 * (a menu that closes on tap) or the activity is recreated while the question is up.
 */
@Composable
fun rememberDownloadStarter(): (start: () -> Unit) -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return remember(context, launcher) {
        { start ->
            start()
            if (shouldAskForNotifications(context)) {
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

private fun shouldAskForNotifications(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    if (granted) return false
    val prefs = context.getSharedPreferences(DOWNLOAD_PROMPTS_PREFS, Context.MODE_PRIVATE)
    if (prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)) return false
    prefs.edit().putBoolean(KEY_NOTIFICATIONS_ASKED, true).apply()
    return true
}

private const val DOWNLOAD_PROMPTS_PREFS = "download_prompts"
private const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"

@Preview
@Composable
private fun LargeDownloadDialogPreview() {
    SwingMusicTheme {
        LargeDownloadDialog(trackCount = 412, estimatedBytes = 3_400_000_000, onConfirm = {}, onDismiss = {})
    }
}
