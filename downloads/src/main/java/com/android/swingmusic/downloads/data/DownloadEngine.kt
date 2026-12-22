package com.android.swingmusic.downloads.data

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.DownloadManager
import com.android.swingmusic.auth.data.tokenholder.AuthTokenHolder
import com.android.swingmusic.auth.domain.repository.AuthRepository
import com.android.swingmusic.settings.domain.repository.AppSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The Media3 pieces shared by downloading and playback. Opening the caches reads from disk,
 * so the first use should be off the main thread.
 */
@Singleton
@OptIn(UnstableApi::class)
class DownloadEngine @Inject constructor(
    @ApplicationContext context: Context,
    okHttpClient: OkHttpClient,
    authRepository: AuthRepository,
    appSettingsRepository: AppSettingsRepository
) {
    private val databaseProvider = StandaloneDatabaseProvider(context)

    /** Explicit downloads. Never evicted, and kept out of device backups. */
    val downloadCache: Cache = SimpleCache(
        File(context.noBackupFilesDir, "downloads"),
        NoOpCacheEvictor(),
        databaseProvider
    )

    // The cache's size is fixed once it is open, so a changed limit applies from the next start.
    private val streamCacheMb = runBlocking { appSettingsRepository.streamCacheMb.first() }

    /** False when the user turned the stream cache off; streamed songs then aren't kept. */
    val streamCacheEnabled: Boolean = streamCacheMb > 0

    /** Songs kept as they are streamed, oldest dropped first. */
    val streamCache: Cache = SimpleCache(
        File(context.cacheDir, "stream"),
        LeastRecentlyUsedCacheEvictor(streamCacheMb.coerceAtLeast(1) * 1024L * 1024L),
        databaseProvider
    )

    // The app's client with what suits whole audio files: no overall time limit, no debug
    // interceptors (they buffer whole bodies), and the token added per request so the token
    // interceptor that follows can refresh an expired one.
    private val audioClient: OkHttpClient = okHttpClient.newBuilder().apply {
        interceptors().removeAll { interceptor ->
            val name = interceptor.javaClass.name
            "HttpLoggingInterceptor" in name || "Chucker" in name
        }
        interceptors().add(0, Interceptor { chain ->
            val token = AuthTokenHolder.accessToken
                ?: runBlocking { authRepository.getAccessToken() }
            val request = if (token.isNullOrEmpty()) chain.request() else {
                chain.request().newBuilder().header("Authorization", "Bearer $token").build()
            }
            chain.proceed(request)
        })
        callTimeout(0, TimeUnit.SECONDS)
        readTimeout(30, TimeUnit.SECONDS)
    }.build()

    val httpFactory: DataSource.Factory = OkHttpDataSource.Factory(audioClient)

    val downloadManager: DownloadManager = DownloadManager(
        context,
        databaseProvider,
        downloadCache,
        httpFactory,
        Executors.newFixedThreadPool(MAX_PARALLEL_DOWNLOADS)
    ).apply {
        maxParallelDownloads = MAX_PARALLEL_DOWNLOADS
        minRetryCount = 3
    }

    private companion object {
        const val MAX_PARALLEL_DOWNLOADS = 3
    }
}
