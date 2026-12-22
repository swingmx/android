package com.android.swingmusic.album.presentation.state

import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.AlbumInfo
import com.android.swingmusic.core.domain.model.Track

data class AlbumWithInfoState(
    val albumHash: String? = null,
    val reloadRequired: Boolean = true,
    val orderedTracks: List<Track> = emptyList(),
    val infoResource: Resource<AlbumInfoWithGroupedTracks> = Resource.Loading(),
    /** True when the server couldn't be reached and the page shows what is downloaded. */
    val isOfflineCopy: Boolean = false,
    /** Saved with the album's download so the page can be shown offline. */
    val snapshot: String? = null,
    /** Every track of the downloaded album, finished or not, while [isOfflineCopy]. */
    val offlineGroupTracks: List<Track> = emptyList(),
)

data class AlbumInfoWithGroupedTracks(
    val albumInfo: AlbumInfo?,
    val groupedTracks: Map<Int, List<Track>>,
    val copyright: String?
)
