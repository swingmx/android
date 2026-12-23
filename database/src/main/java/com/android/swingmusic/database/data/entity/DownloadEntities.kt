package com.android.swingmusic.database.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A track kept for offline playback, with the track as it was when downloaded. */
@Entity(tableName = "download_track", primaryKeys = ["ownerId", "trackHash"])
data class DownloadTrackEntity(
    val ownerId: String,
    val trackHash: String,
    val album: String,
    val albumHash: String,
    val bitrate: Int,
    val duration: Int,
    val filepath: String,
    val folder: String,
    val image: String,
    val isFavorite: Boolean,
    val title: String,
    val albumTrackArtists: List<TrackArtistEntity>,
    val trackArtists: List<TrackArtistEntity>,
    val disc: Int,
    val trackNumber: Int,
    val blurhash: String,
    val state: String,
    val bytes: Long,
    val quality: String,
    val failure: String?,
    /** Downloaded on its own, so it stays when the groups containing it are removed. */
    val pinned: Boolean,
    val addedAt: Long,
    val completedAt: Long?
)

@Entity(tableName = "download_group", primaryKeys = ["ownerId", "groupId"])
data class DownloadGroupEntity(
    val ownerId: String,
    val groupId: String,
    val kind: String,
    val name: String,
    val image: String,
    val autoSync: Boolean,
    val snapshot: String?,
    val createdAt: Long,
    val lastSyncedAt: Long?
)

@Entity(
    tableName = "download_group_track",
    primaryKeys = ["ownerId", "groupId", "trackHash"],
    indices = [Index("ownerId", "trackHash")]
)
data class DownloadGroupTrackEntity(
    val ownerId: String,
    val groupId: String,
    val trackHash: String,
    val position: Int
)

/** A play waiting to be sent to the server, with the time it actually happened. */
@Entity(tableName = "pending_play")
data class PendingPlayEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val ownerId: String,
    val trackHash: String,
    val timestamp: Long,
    val durationSec: Int,
    val source: String
)
