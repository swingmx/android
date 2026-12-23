package com.android.swingmusic.database.data.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.android.swingmusic.database.data.dao.BaseUrlDao
import com.android.swingmusic.database.data.dao.DownloadDao
import com.android.swingmusic.database.data.dao.LastPlayedTrackDao
import com.android.swingmusic.database.data.dao.PendingPlayDao
import com.android.swingmusic.database.data.dao.QueueDao
import com.android.swingmusic.database.data.dao.UserDao
import com.android.swingmusic.database.data.database.AppDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            "app_database"
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            // An older build starts over instead of crashing. Downloaded files this leaves
            // without rows are cleaned up by the downloads reconcile on the next upgrade.
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()
    }

    @Provides
    fun provideUserDao(database: AppDatabase): UserDao {
        return database.userDao()
    }

    @Provides
    fun provideBaseUrlDao(database: AppDatabase): BaseUrlDao {
        return database.baseUrlDao()
    }

    @Provides
    fun provideTrackDao(database: AppDatabase): QueueDao {
        return database.queueDao()
    }

    @Provides
    fun provideLastPlayedTrackDao(database: AppDatabase): LastPlayedTrackDao {
        return database.lastPlayedTrackDao()
    }

    @Provides
    fun provideDownloadDao(database: AppDatabase): DownloadDao {
        return database.downloadDao()
    }

    @Provides
    fun providePendingPlayDao(database: AppDatabase): PendingPlayDao {
        return database.pendingPlayDao()
    }
}

/** Adds the blurhash column to the saved queue. */
internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE queue ADD COLUMN blurhash TEXT NOT NULL DEFAULT ''")
    }
}

/** Adds the downloads tables and the queue of plays waiting to be sent. */
internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `download_track` (`ownerId` TEXT NOT NULL, `trackHash` TEXT NOT NULL, `album` TEXT NOT NULL, `albumHash` TEXT NOT NULL, `bitrate` INTEGER NOT NULL, `duration` INTEGER NOT NULL, `filepath` TEXT NOT NULL, `folder` TEXT NOT NULL, `image` TEXT NOT NULL, `isFavorite` INTEGER NOT NULL, `title` TEXT NOT NULL, `albumTrackArtists` TEXT NOT NULL, `trackArtists` TEXT NOT NULL, `disc` INTEGER NOT NULL, `trackNumber` INTEGER NOT NULL, `blurhash` TEXT NOT NULL, `state` TEXT NOT NULL, `bytes` INTEGER NOT NULL, `quality` TEXT NOT NULL, `failure` TEXT, `pinned` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, `completedAt` INTEGER, PRIMARY KEY(`ownerId`, `trackHash`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `download_group` (`ownerId` TEXT NOT NULL, `groupId` TEXT NOT NULL, `kind` TEXT NOT NULL, `name` TEXT NOT NULL, `image` TEXT NOT NULL, `autoSync` INTEGER NOT NULL, `snapshot` TEXT, `createdAt` INTEGER NOT NULL, `lastSyncedAt` INTEGER, PRIMARY KEY(`ownerId`, `groupId`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `download_group_track` (`ownerId` TEXT NOT NULL, `groupId` TEXT NOT NULL, `trackHash` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`ownerId`, `groupId`, `trackHash`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_download_group_track_ownerId_trackHash` ON `download_group_track` (`ownerId`, `trackHash`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `pending_play` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `ownerId` TEXT NOT NULL, `trackHash` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `durationSec` INTEGER NOT NULL, `source` TEXT NOT NULL)")
    }
}
