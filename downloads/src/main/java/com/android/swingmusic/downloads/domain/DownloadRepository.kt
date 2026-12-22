package com.android.swingmusic.downloads.domain

import com.android.swingmusic.core.domain.model.Track
import kotlinx.coroutines.flow.Flow

/** Downloads of the logged-in user on the current server. Everything is empty while logged out. */
interface DownloadRepository {

    /** Status by track hash, for every track that is downloaded or on its way. */
    fun observeStatus(): Flow<Map<String, DownloadStatus>>

    fun observeTracks(): Flow<List<DownloadedTrack>>

    fun observeGroups(): Flow<List<DownloadGroup>>

    /** What unfinished downloads are waiting for, or null when nothing holds them back. */
    fun observeWaitingFor(): Flow<DownloadWait?>

    /** Whether the server can transcode, i.e. whether a download quality other than original has any effect. */
    fun observeCanTranscode(): Flow<Boolean>

    /** Bytes used by songs kept from streaming. */
    suspend fun streamCacheBytes(): Long

    suspend fun clearStreamCache()

    /** Bytes used by finished downloads. */
    fun observeTotalBytes(): Flow<Long>

    /**
     * Downloads [tracks]. With a [group] they belong to it (and the group's track list is replaced
     * by them); without one each track is kept until removed on its own.
     */
    suspend fun download(tracks: List<Track>, group: DownloadGroup? = null)

    /** Stops keeping [trackHash] on its own. Its file goes unless a downloaded group still contains it. */
    suspend fun remove(trackHash: String)

    /** Removes the group and every track of it that nothing else keeps. */
    suspend fun removeGroup(groupId: String)

    suspend fun removeAll()

    suspend fun pauseAll()

    suspend fun resumeAll()

    suspend fun retryFailed()

    /**
     * Refreshes the name, image and page snapshot of a group that is already downloaded, e.g. when
     * its page was just loaded from the server. Does nothing for a group that isn't downloaded.
     */
    suspend fun updateGroupInfo(group: DownloadGroup)

    /** A synced group follows the server: tracks added there are downloaded, removed ones are dropped. */
    suspend fun setAutoSync(groupId: String, enabled: Boolean)

    /**
     * Brings synced groups in line with the server. Without [groupId] every synced group that
     * hasn't been checked for a while is synced; with one, that group is synced now.
     */
    suspend fun syncGroups(groupId: String? = null)
}
