package com.android.swingmusic.home.presentation.state

import androidx.compose.runtime.Immutable
import com.android.swingmusic.core.domain.model.HomeItem
import com.android.swingmusic.core.domain.model.HomeSection
import com.android.swingmusic.core.domain.model.Mix
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.google.gson.Gson

@Immutable
internal data class HomeUiState(
    val baseUrl: String = "",
    val avatarModel: String? = null,
    val avatarInitials: String = "",
    val isRefreshing: Boolean = false,

    val isLoadingSections: Boolean = true,
    val errorLoadingSections: String? = null,
    val sections: List<HomeSection> = emptyList(),

    val loadingItemKey: String? = null,

    val hasDownloads: Boolean = false,
    val mixDownloads: Map<String, DownloadGroupStatus> = emptyMap(),
    val preparingMixDownloadId: String? = null,
    val mixPendingRemoval: Mix? = null,
    /** Tracks on the device and tracks in all, by the id of each downloaded mix. */
    val mixDownloadCounts: Map<String, Pair<Int, Int>> = emptyMap(),
    val mixPendingStop: Mix? = null,
) {
    /** What the download badge of [mix]'s card shows. */
    fun mixDownloadStatus(mix: Mix): DownloadGroupStatus = when {
        preparingMixDownloadId == mix.id -> DownloadGroupStatus.InProgress(null)
        else -> mixDownloads[mix.downloadGroupId] ?: DownloadGroupStatus.NotDownloaded
    }
}

internal val Mix.downloadGroupId: String
    get() = DownloadGroup.mixId(id)

private val gson = Gson()

/** A mix as it is downloaded: its cover by name, and the mix itself kept as JSON for opening it later. */
internal fun Mix.toDownloadGroup() = DownloadGroup(
    id = downloadGroupId,
    kind = DownloadGroupKind.MIX,
    name = title,
    image = image.orEmpty(),
    snapshot = gson.toJson(this)
)

internal val HomeItem.key: String
    get() = when (this) {
        is HomeItem.AlbumItem -> "album:${album.albumHash}"
        is HomeItem.ArtistItem -> "artist:${artist.artistHash}"
        is HomeItem.TrackItem -> "track:${track.trackHash}"
        is HomeItem.PlaylistItem -> "playlist:${playlist.id}"
        is HomeItem.MixItem -> "mix:${mix.id}"
        is HomeItem.FolderItem -> "folder:${folder.path}"
    }
