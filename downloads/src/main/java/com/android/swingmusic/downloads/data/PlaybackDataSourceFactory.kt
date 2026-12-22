package com.android.swingmusic.downloads.data

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import dagger.Lazy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Which tracks of the current owner are fully downloaded, readable from any thread. */
@Singleton
class DownloadedTracks @Inject constructor() {
    @Volatile
    private var ownerId: String? = null

    /** Finished downloads: track hash to the quality of the copy on the device. */
    @Volatile
    private var completed: Map<String, String> = emptyMap()

    private val loaded = CountDownLatch(1)

    fun update(ownerId: String?, completed: Map<String, String>) {
        this.ownerId = ownerId
        this.completed = completed
        loaded.countDown()
    }

    /** The key of [trackHash] in the downloads cache, or null when it isn't fully downloaded. */
    fun cacheKeyFor(trackHash: String): String? {
        // Right after a cold start the list may still be loading; playback can wait a moment for it.
        loaded.await(2, TimeUnit.SECONDS)
        val owner = ownerId ?: return null
        return completed[trackHash]?.let { downloadId(owner, trackHash, it) }
    }
}

/**
 * Audio for the player: a finished download is read from the downloads cache, anything else
 * is streamed through the stream cache. Media items carry the track hash as their cache key.
 */
@Singleton
@OptIn(UnstableApi::class)
class PlaybackDataSourceFactory @Inject constructor(
    private val engine: Lazy<DownloadEngine>,
    private val downloadedTracks: DownloadedTracks
) : DataSource.Factory {

    private val offline by lazy {
        CacheDataSource.Factory()
            .setCache(engine.get().downloadCache)
            .setUpstreamDataSourceFactory(engine.get().httpFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    private val streaming by lazy {
        CacheDataSource.Factory()
            .setCache(engine.get().streamCache)
            .setUpstreamDataSourceFactory(engine.get().httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    override fun createDataSource(): DataSource = OfflineFirstDataSource(
        offline = offline.createDataSource(),
        streaming = if (engine.get().streamCacheEnabled) streaming.createDataSource()
        else engine.get().httpFactory.createDataSource(),
        downloadedTracks = downloadedTracks
    )
}

@OptIn(UnstableApi::class)
private class OfflineFirstDataSource(
    private val offline: DataSource,
    private val streaming: DataSource,
    private val downloadedTracks: DownloadedTracks
) : DataSource {

    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        offline.addTransferListener(transferListener)
        streaming.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val downloadKey = dataSpec.key?.let { downloadedTracks.cacheKeyFor(it) }
        return if (downloadKey != null) {
            active = offline
            offline.open(dataSpec.buildUpon().setKey(downloadKey).build())
        } else {
            active = streaming
            streaming.open(dataSpec)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        checkNotNull(active).read(buffer, offset, length)

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        active?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            active?.close()
        } finally {
            active = null
        }
    }
}
