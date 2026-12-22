package com.android.swingmusic.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.swingmusic.database.data.database.AppDatabase
import com.android.swingmusic.database.data.di.MIGRATION_2_3
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    @Test
    fun migrating2To3KeepsTheQueueAndAddsDownloadTables() {
        helper.createDatabase(TEST_DB, 2).use { db ->
            db.execSQL(
                "INSERT INTO queue (trackHash, album, albumHash, bitrate, duration, filepath, folder, image, " +
                    "isFavorite, title, albumTrackArtists, trackArtists, disc, trackNumber, blurhash) " +
                    "VALUES ('hash', 'Album', 'albumhash', 320, 180, '/music/a.mp3', '/music', 'a.webp', " +
                    "0, 'Title', '[]', '[]', 1, 1, '')"
            )
        }

        helper.runMigrationsAndValidate(TEST_DB, 3, true, MIGRATION_2_3).use { db ->
            db.query("SELECT title FROM queue").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToFirst()
                assertEquals("Title", cursor.getString(0))
            }
            listOf("download_track", "download_group", "download_group_track", "pending_play").forEach { table ->
                db.query("SELECT COUNT(*) FROM $table").use { cursor ->
                    cursor.moveToFirst()
                    assertEquals(0, cursor.getInt(0))
                }
            }
        }
    }

    private companion object {
        const val TEST_DB = "migration-test"
    }
}
