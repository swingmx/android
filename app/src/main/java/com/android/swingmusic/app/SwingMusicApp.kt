package com.android.swingmusic.app

import android.app.Application
import androidx.work.Configuration
import com.android.swingmusic.auth.data.workmanager.TokenRefreshWorkerFactory
import com.android.swingmusic.BuildConfig
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.intercept.Interceptor
import com.android.swingmusic.downloads.data.OfflineImageStore
import com.android.swingmusic.downloads.domain.DownloadRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import timber.log.Timber
import javax.inject.Inject

@HiltAndroidApp
class SwingMusicApp : Application(), Configuration.Provider, ImageLoaderFactory {

    @Inject
    lateinit var workerFactory: TokenRefreshWorkerFactory

    // Created with the app so unfinished downloads resume and stale files are cleaned up.
    @Inject
    lateinit var downloadRepository: DownloadRepository

    @Inject
    lateinit var offlineImages: OfflineImageStore

    // Artwork saved with downloads is served from its file, so it shows without a connection.
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(Interceptor { chain ->
                val saved = (chain.request.data as? String)?.let { offlineImages.localFile(it) }
                chain.proceed(if (saved == null) chain.request else chain.request.newBuilder().data(saved).build())
            })
        }
        .build()

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }
    }

    override val workManagerConfiguration: Configuration by lazy {
        Configuration.Builder()
            .setExecutor(Dispatchers.Default.asExecutor())
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(android.util.Log.DEBUG)
            .build()
    }
}
