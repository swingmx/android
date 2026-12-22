package com.android.swingmusic.downloads.data

import com.android.swingmusic.downloads.domain.DownloadRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadsModule {

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(repository: DataDownloadRepository): DownloadRepository
}
