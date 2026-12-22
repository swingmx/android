package com.android.swingmusic.settings.data.repository

import com.android.swingmusic.core.domain.util.SortBy
import com.android.swingmusic.core.domain.util.SortOrder
import com.android.swingmusic.settings.data.datastore.AppSettings
import com.android.swingmusic.settings.domain.repository.AppSettingsRepository
import kotlinx.coroutines.flow.Flow
import com.android.swingmusic.core.domain.util.RepeatMode
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppSettingsDataRepository @Inject constructor(
    private val appSettings: AppSettings
) : AppSettingsRepository {

    // --- Album Settings ---
    override val albumGridCount: Flow<Int> = appSettings.getAlbumGridCount

    override val albumSortBy: Flow<SortBy> = appSettings.getAlbumSortBy.map {
        SortBy.valueOf(it)
    }

    override val albumSortOrder: Flow<SortOrder> = appSettings.getAlbumSortOrder.map {
        SortOrder.valueOf(it)
    }

    override suspend fun setAlbumGridCount(count: Int) {
        appSettings.updateAlbumGridCount(count)
    }

    override suspend fun setAlbumSortBy(sortBy: SortBy) {
        appSettings.updateAlbumSortBy(sortBy.name)
    }

    override suspend fun setAlbumSortOrder(order: SortOrder) {
        appSettings.updateAlbumSortOrder(order.name)
    }

    // --- Artist Settings ---
    override val artistGridCount: Flow<Int> = appSettings.getArtistGridCount

    override val artistSortBy: Flow<SortBy> = appSettings.getArtistSortBy.map {
        SortBy.valueOf(it)
    }

    override val artistSortOrder: Flow<SortOrder> = appSettings.getArtistSortOrder.map {
        SortOrder.valueOf(it)
    }

    override suspend fun setArtistGridCount(count: Int) {
        appSettings.updateArtistGridCount(count)
    }

    override suspend fun setArtistSortBy(sortBy: SortBy) {
        appSettings.updateArtistSortBy(sortBy.name)
    }

    override suspend fun setArtistSortOrder(order: SortOrder) {
        appSettings.updateArtistSortOrder(order.name)
    }

    // --- Lyrics Settings ---
    override val useLyricsPlugin: Flow<Boolean> = appSettings.getUseLyricsPlugin
    override val lyricsAutoDownload: Flow<Boolean> = appSettings.getLyricsAutoDownload
    override val lyricsOverrideUnsynced: Flow<Boolean> = appSettings.getLyricsOverrideUnsynced
    override val lyricsWordSweep: Flow<Boolean> = appSettings.getLyricsWordSweep

    override val searchOnBrandColours: Flow<Boolean> = appSettings.getSearchOnBrandColours

    override val downloadWifiOnly: Flow<Boolean> = appSettings.getDownloadWifiOnly

    override suspend fun setDownloadWifiOnly(enabled: Boolean) {
        appSettings.updateDownloadWifiOnly(enabled)
    }

    override val downloadQuality: Flow<String> = appSettings.getDownloadQuality

    override val streamCacheMb: Flow<Int> = appSettings.getStreamCacheMb

    override suspend fun setStreamCacheMb(megabytes: Int) {
        appSettings.updateStreamCacheMb(megabytes)
    }

    override suspend fun setDownloadQuality(quality: String) {
        appSettings.updateDownloadQuality(quality)
    }

    override suspend fun setUseLyricsPlugin(enabled: Boolean) {
        appSettings.updateUseLyricsPlugin(enabled)
    }

    override suspend fun setLyricsAutoDownload(enabled: Boolean) {
        appSettings.updateLyricsAutoDownload(enabled)
    }

    override suspend fun setLyricsOverrideUnsynced(enabled: Boolean) {
        appSettings.updateLyricsOverrideUnsynced(enabled)
    }

    override suspend fun setLyricsWordSweep(enabled: Boolean) {
        appSettings.updateLyricsWordSweep(enabled)
    }

    override val repeatMode: Flow<RepeatMode> = appSettings.getRepeatMode.map { name ->
        RepeatMode.entries.firstOrNull { it.name == name } ?: RepeatMode.REPEAT_OFF
    }

    override suspend fun setRepeatMode(mode: RepeatMode) {
        appSettings.updateRepeatMode(mode.name)
    }

    override suspend fun setSearchOnBrandColours(enabled: Boolean) {
        appSettings.updateSearchOnBrandColours(enabled)
    }

    override val lastSeenChangelogVersionCode: Flow<Int> = appSettings.getLastSeenChangelogVersionCode

    override suspend fun setLastSeenChangelogVersionCode(versionCode: Int) {
        appSettings.updateLastSeenChangelogVersionCode(versionCode)
    }
}
