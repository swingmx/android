package com.android.swingmusic.database.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.android.swingmusic.database.data.entity.PendingPlayEntity

@Dao
interface PendingPlayDao {

    @Insert
    suspend fun insert(play: PendingPlayEntity)

    @Query("SELECT * FROM pending_play WHERE ownerId = :ownerId ORDER BY timestamp, id")
    suspend fun getPending(ownerId: String): List<PendingPlayEntity>

    @Query("DELETE FROM pending_play WHERE id = :id")
    suspend fun delete(id: Long)
}
