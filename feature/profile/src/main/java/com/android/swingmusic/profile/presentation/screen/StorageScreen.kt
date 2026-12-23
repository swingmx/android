package com.android.swingmusic.profile.presentation.screen

import androidx.compose.material3.RadioButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.swingmusic.common.presentation.navigator.CommonNavigator
import com.android.swingmusic.profile.presentation.component.ProfileSnackbarHost
import com.android.swingmusic.profile.presentation.component.ProfileTopBar
import com.android.swingmusic.profile.presentation.component.SettingsGroup
import com.android.swingmusic.profile.presentation.component.SettingsGroupDivider
import com.android.swingmusic.profile.presentation.component.SwitchRow
import com.android.swingmusic.profile.presentation.event.StorageUiEffect
import com.android.swingmusic.profile.presentation.event.StorageUiEvent
import com.android.swingmusic.profile.presentation.state.StorageUiState
import com.android.swingmusic.profile.presentation.util.formatBytes
import com.android.swingmusic.profile.presentation.viewmodel.StorageViewModel
import com.android.swingmusic.uicomponent.presentation.theme.SwingMusicTheme
import com.android.swingmusic.uicomponent.presentation.util.ObserverAsEvent
import com.ramcosta.composedestinations.annotation.Destination
import kotlinx.coroutines.launch

@Destination
@Composable
internal fun StorageScreen(
    navigator: CommonNavigator,
    viewModel: StorageViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    ObserverAsEvent(viewModel.uiEffect) { effect ->
        when (effect) {
            StorageUiEffect.NavigateBack -> navigator.navigateBack()
            is StorageUiEffect.ShowSnackBar -> scope.launch {
                snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    StorageScreenContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onEvent = viewModel::onEvent
    )
}

@Composable
private fun StorageScreenContent(
    uiState: StorageUiState,
    onEvent: (StorageUiEvent) -> Unit,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() }
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { ProfileSnackbarHost(snackbarHostState) },
        topBar = { ProfileTopBar(title = "Storage", onBack = { onEvent(StorageUiEvent.OnBackClicked) }) }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 200.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionLabel("Downloads")
            SettingsGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 80.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1F)) {
                        Text(text = "Downloaded music", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = downloadsLabel(uiState),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    OutlinedButton(
                        onClick = { onEvent(StorageUiEvent.OnRemoveDownloadsClicked) },
                        enabled = !uiState.isRemovingDownloads && uiState.hasDownloads,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .3F))
                    ) {
                        if (uiState.isRemovingDownloads) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Remove all")
                        }
                    }
                }
                SettingsGroupDivider(inset = false)
                SwitchRow(
                    title = "Download over Wi-Fi only",
                    subtitle = "Downloads wait when you're on mobile data",
                    checked = uiState.downloadWifiOnly,
                    onCheckedChange = { onEvent(StorageUiEvent.OnDownloadWifiOnlyChanged(it)) }
                )
                if (uiState.canTranscode) {
                    SettingsGroupDivider(inset = false)
                    ChoiceRow(
                        title = "Download quality",
                        subtitle = "${qualityLabel(uiState.downloadQuality)} · applies to new downloads",
                        onClick = { onEvent(StorageUiEvent.OnDownloadQualityClicked) }
                    )
                }
            }

            Spacer(modifier = Modifier.size(6.dp))
            SectionLabel("Cache")
            SettingsGroup {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 80.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1F)) {
                        Text(text = "Streamed songs", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = (uiState.streamCacheBytes?.let { "${formatBytes(it)} · " } ?: "") +
                                "replays use no data",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    OutlinedButton(
                        onClick = { onEvent(StorageUiEvent.OnClearStreamCache) },
                        enabled = !uiState.isClearingStreamCache && (uiState.streamCacheBytes ?: 0L) > 0L,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .3F))
                    ) {
                        if (uiState.isClearingStreamCache) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Clear")
                        }
                    }
                }
                SettingsGroupDivider(inset = false)
                ChoiceRow(
                    title = "Streamed songs limit",
                    subtitle = "${streamCacheLabel(uiState.streamCacheMb)} · a change applies when the app next starts",
                    onClick = { onEvent(StorageUiEvent.OnStreamCacheLimitClicked) }
                )
                SettingsGroupDivider(inset = false)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 80.dp)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1F)) {
                        Text(text = "Image cache", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = (uiState.imageCacheBytes?.let { "${formatBytes(it)} · " } ?: "") +
                                "artwork reloads from the server when needed",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    OutlinedButton(
                        onClick = { onEvent(StorageUiEvent.OnClearImageCache) },
                        enabled = !uiState.isClearing && (uiState.imageCacheBytes ?: 0L) > 0L,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .3F))
                    ) {
                        if (uiState.isClearing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Clear")
                        }
                    }
                }
            }
        }
    }

    if (uiState.showDownloadQualityDialog) {
        ChoiceDialog(
            title = "Download quality",
            options = DOWNLOAD_QUALITIES.map { it to qualityLabel(it) },
            selected = uiState.downloadQuality,
            onPick = { onEvent(StorageUiEvent.OnDownloadQualityPicked(it)) },
            onDismiss = { onEvent(StorageUiEvent.OnDownloadQualityDismissed) }
        )
    }

    if (uiState.showStreamCacheLimitDialog) {
        ChoiceDialog(
            title = "Streamed songs limit",
            options = STREAM_CACHE_LIMITS_MB.map { it to streamCacheLabel(it) },
            selected = uiState.streamCacheMb,
            onPick = { onEvent(StorageUiEvent.OnStreamCacheLimitPicked(it)) },
            onDismiss = { onEvent(StorageUiEvent.OnStreamCacheLimitDismissed) }
        )
    }

    if (uiState.showRemoveDownloadsDialog) {
        AlertDialog(
            onDismissRequest = { onEvent(StorageUiEvent.OnRemoveDownloadsDismissed) },
            title = { Text("Remove all downloads?") },
            text = {
                Text("Every downloaded song is deleted from this device. Your library on the server isn't touched.")
            },
            confirmButton = {
                TextButton(onClick = { onEvent(StorageUiEvent.OnRemoveDownloadsConfirmed) }) {
                    Text("Remove all", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { onEvent(StorageUiEvent.OnRemoveDownloadsDismissed) }) { Text("Cancel") }
            }
        )
    }
}

private val DOWNLOAD_QUALITIES = listOf("original", "320", "192", "128")
private val STREAM_CACHE_LIMITS_MB = listOf(0, 250, 500, 1024, 2048)

private fun qualityLabel(quality: String): String =
    if (quality == "original") "Original" else "MP3 $quality kbps"

private fun streamCacheLabel(megabytes: Int): String = when {
    megabytes <= 0 -> "Off"
    megabytes >= 1024 -> "${megabytes / 1024} GB"
    else -> "$megabytes MB"
}

@Composable
private fun ChoiceRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(value) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = value == selected, onClick = { onPick(value) })
                        Text(text = label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp)
    )
}

private fun downloadsLabel(uiState: StorageUiState): String = when {
    uiState.downloadedSongs == 0 && uiState.hasDownloads -> "Downloading"
    uiState.downloadedSongs == 0 -> "Nothing downloaded"
    uiState.downloadedSongs == 1 -> "1 song · ${formatBytes(uiState.downloadedBytes)}"
    else -> "${uiState.downloadedSongs} songs · ${formatBytes(uiState.downloadedBytes)}"
}

@Preview(showBackground = true, backgroundColor = 0xFF0A0A0A)
@Composable
private fun StorageScreenContentPreview() {
    SwingMusicTheme {
        StorageScreenContent(
            uiState = StorageUiState(
                imageCacheBytes = 48L * 1024 * 1024,
                downloadedSongs = 42,
                downloadedBytes = 1_288_490_188L,
                hasDownloads = true
            ),
            onEvent = {}
        )
    }
}
