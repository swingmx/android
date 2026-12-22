package com.android.swingmusic.uicomponent.presentation.component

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
) {
    val context = LocalContext.current
    val needed = Formatter.formatShortFileSize(context, estimatedBytes)
    val free = Formatter.formatShortFileSize(context, freeBytes)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Not enough storage") },
        text = { Text(text = "This download needs about $needed and $free is free. Free up some space and try again.") },
        confirmButton = { TextButton(onClick = onDismiss) { Text(text = "OK") } }
    )
}

/** Asked before the downloaded copy of [name] is deleted. */
@Composable
fun RemoveDownloadDialog(
    name: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    DownloadDialog(
        title = "Remove download?",
        text = "$name will no longer be available offline.",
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
