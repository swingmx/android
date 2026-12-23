package com.android.swingmusic.database.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.android.swingmusic.database.data.entity.DownloadGroupEntity
import com.android.swingmusic.database.data.entity.DownloadGroupTrackEntity
import com.android.swingmusic.database.data.entity.DownloadTrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM download_track WHERE ownerId = :ownerId ORDER BY addedAt")
    fun observeTracks(ownerId: String): Flow<List<DownloadTrackEntity>>

    @Query("SELECT * FROM download_group WHERE ownerId = :ownerId ORDER BY createdAt")
    fun observeGroups(ownerId: String): Flow<List<DownloadGroupEntity>>

    @Query("SELECT * FROM download_group_track WHERE ownerId = :ownerId ORDER BY groupId, position")
    fun observeGroupTracks(ownerId: String): Flow<List<DownloadGroupTrackEntity>>

    @Query("SELECT * FROM download_track")
    suspend fun getAllTracks(): List<DownloadTrackEntity>

    @Query("SELECT * FROM download_track WHERE ownerId = :ownerId")
    suspend fun getTracks(ownerId: String): List<DownloadTrackEntity>

    @Query("SELECT * FROM download_track WHERE ownerId = :ownerId AND trackHash = :trackHash")
    suspend fun getTrack(ownerId: String, trackHash: String): DownloadTrackEntity?

    @Query("SELECT * FROM download_group")
    suspend fun getAllGroups(): List<DownloadGroupEntity>

    @Query("SELECT * FROM download_group WHERE ownerId = :ownerId")
    suspend fun getGroups(ownerId: String): List<DownloadGroupEntity>

    @Query("SELECT * FROM download_group_track WHERE ownerId = :ownerId ORDER BY groupId, position")
    suspend fun getGroupTracks(ownerId: String): List<DownloadGroupTrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<DownloadTrackEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroup(group: DownloadGroupEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGroupTracks(refs: List<DownloadGroupTrackEntity>)

    @Query("DELETE FROM download_group_track WHERE ownerId = :ownerId AND groupId = :groupId")
    suspend fun deleteGroupTracks(ownerId: String, groupId: String)

    @Query("DELETE FROM download_group WHERE ownerId = :ownerId AND groupId = :groupId")
    suspend fun deleteGroupRow(ownerId: String, groupId: String)

    @Query(
        "DELETE FROM download_group_track WHERE NOT EXISTS (SELECT 1 FROM download_track t " +
            "WHERE t.ownerId = download_group_track.ownerId AND t.trackHash = download_group_track.trackHash)"
    )
    suspend fun deleteGroupTracksWithoutTrack()

    @Query("DELETE FROM download_track WHERE ownerId = :ownerId AND trackHash IN (:trackHashes)")
    suspend fun deleteTracks(ownerId: String, trackHashes: List<String>)

    @Query("UPDATE download_track SET state = :state WHERE ownerId = :ownerId AND trackHash IN (:trackHashes)")
    suspend fun setStates(ownerId: String, trackHashes: List<String>, state: String)

    @Query(
        "UPDATE download_track SET state = :state, bytes = 0, failure = NULL, completedAt = NULL, pinned = 0 " +
            "WHERE ownerId = :ownerId AND trackHash IN (:trackHashes)"
    )
    suspend fun resetTracks(ownerId: String, trackHashes: List<String>, state: String)

    @Query("UPDATE download_track SET pinned = :pinned WHERE ownerId = :ownerId AND trackHash = :trackHash")
    suspend fun setPinned(ownerId: String, trackHash: String, pinned: Boolean)

    @Query(
        "UPDATE download_track SET state = :state, bytes = :bytes, failure = :failure, completedAt = :completedAt " +
            "WHERE ownerId = :ownerId AND trackHash = :trackHash"
    )
    suspend fun updateState(
        ownerId: String,
        trackHash: String,
        state: String,
        bytes: Long,
        failure: String?,
        completedAt: Long?
    )

    @Query(
        "UPDATE download_group SET name = :name, image = :image, snapshot = :snapshot " +
            "WHERE ownerId = :ownerId AND groupId = :groupId"
    )
    suspend fun updateGroupInfo(ownerId: String, groupId: String, name: String, image: String, snapshot: String?)

    @Query("UPDATE download_group SET autoSync = :autoSync WHERE ownerId = :ownerId AND groupId = :groupId")
    suspend fun setAutoSync(ownerId: String, groupId: String, autoSync: Boolean)

    @Query("UPDATE download_group SET lastSyncedAt = :lastSyncedAt WHERE ownerId = :ownerId AND groupId = :groupId")
    suspend fun setLastSynced(ownerId: String, groupId: String, lastSyncedAt: Long)

    @Query(
        "UPDATE download_track SET quality = :quality, bytes = :bytes, completedAt = :completedAt " +
            "WHERE ownerId = :ownerId AND trackHash = :trackHash"
    )
    suspend fun updateQuality(ownerId: String, trackHash: String, quality: String, bytes: Long, completedAt: Long)

    @Query("DELETE FROM download_track WHERE ownerId = :ownerId")
    suspend fun deleteAllTracks(ownerId: String)

    @Query("DELETE FROM download_group WHERE ownerId = :ownerId")
    suspend fun deleteAllGroups(ownerId: String)

    @Query("DELETE FROM download_group_track WHERE ownerId = :ownerId")
    suspend fun deleteAllGroupTracks(ownerId: String)

    @Transaction
    suspend fun replaceGroup(group: DownloadGroupEntity, refs: List<DownloadGroupTrackEntity>) {
        upsertGroup(group)
        deleteGroupTracks(group.ownerId, group.groupId)
        insertGroupTracks(refs)
    }

    @Transaction
    suspend fun deleteGroup(ownerId: String, groupId: String) {
        deleteGroupTracks(ownerId, groupId)
        deleteGroupRow(ownerId, groupId)
    }

    @Transaction
    suspend fun deleteAll(ownerId: String) {
        deleteAllGroupTracks(ownerId)
        deleteAllGroups(ownerId)
        deleteAllTracks(ownerId)
    }
}
