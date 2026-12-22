package com.android.swingmusic.settings.domain.repository

import com.android.swingmusic.core.domain.util.RepeatMode
import com.android.swingmusic.core.domain.util.SortBy
import com.android.swingmusic.core.domain.util.SortOrder
import kotlinx.coroutines.flow.Flow

interface AppSettingsRepository {
    val albumGridCount: Flow<Int>
    val albumSortBy: Flow<SortBy>
    val albumSortOrder: Flow<SortOrder>

    val artistGridCount: Flow<Int>
    val artistSortBy: Flow<SortBy>
    val artistSortOrder: Flow<SortOrder>

    suspend fun setAlbumGridCount(count: Int)
    suspend fun setAlbumSortBy(sortBy: SortBy)
    suspend fun setAlbumSortOrder(order: SortOrder)

    suspend fun setArtistGridCount(count: Int)
    suspend fun setArtistSortBy(sortBy: SortBy)
    suspend fun setArtistSortOrder(order: SortOrder)

    val useLyricsPlugin: Flow<Boolean>
    val lyricsAutoDownload: Flow<Boolean>
    val lyricsOverrideUnsynced: Flow<Boolean>

    /** Word-by-word colour sweep on the active line; off shows the whole line lit. */
    val lyricsWordSweep: Flow<Boolean>

    val searchOnBrandColours: Flow<Boolean>

    suspend fun setUseLyricsPlugin(enabled: Boolean)
    suspend fun setLyricsAutoDownload(enabled: Boolean)
    suspend fun setLyricsOverrideUnsynced(enabled: Boolean)
    suspend fun setLyricsWordSweep(enabled: Boolean)

    /** Downloads wait for Wi-Fi (an unmetered network) instead of using mobile data. */
    val downloadWifiOnly: Flow<Boolean>
    suspend fun setDownloadWifiOnly(enabled: Boolean)

    /** "original", or the MP3 bitrate in kbps ("320", "192", "128") new downloads are transcoded to. */
    val downloadQuality: Flow<String>
    suspend fun setDownloadQuality(quality: String)

    /** Most space, in MB, that streamed songs may keep for replays; 0 keeps none. Read when the app starts. */
    val streamCacheMb: Flow<Int>
    suspend fun setStreamCacheMb(megabytes: Int)

    val repeatMode: Flow<RepeatMode>
    suspend fun setRepeatMode(mode: RepeatMode)
    suspend fun setSearchOnBrandColours(enabled: Boolean)

    /** Survives log out: a returning user shouldn't see the same release notes twice. */
    val lastSeenChangelogVersionCode: Flow<Int>
    suspend fun setLastSeenChangelogVersionCode(versionCode: Int)
}
