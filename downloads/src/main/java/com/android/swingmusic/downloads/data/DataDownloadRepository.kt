package com.android.swingmusic.downloads.data

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.database.data.dao.DownloadDao
import com.android.swingmusic.database.data.entity.DownloadGroupEntity
import com.android.swingmusic.database.data.entity.DownloadGroupTrackEntity
import com.android.swingmusic.database.data.entity.DownloadTrackEntity
import com.android.swingmusic.database.data.mapper.toEntity
import com.android.swingmusic.database.data.mapper.toModel
import com.android.swingmusic.downloads.domain.DownloadBookkeeping
import com.android.swingmusic.downloads.domain.DownloadFailure
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.domain.DownloadWait
import com.android.swingmusic.downloads.domain.DownloadedTrack
import com.android.swingmusic.settings.domain.repository.AppSettingsRepository
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
class DataDownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: DownloadDao,
    private val ownerProvider: DownloadOwnerProvider,
    private val engine: Lazy<DownloadEngine>,
    private val downloadedTracks: DownloadedTracks,
    private val appSettingsRepository: AppSettingsRepository
) : DownloadRepository {

    // The download manager is only touched from the main thread.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // One at a time, so a download's state changes reach the database in the order they happened.
    private val stateWrites = Dispatchers.IO.limitedParallelism(1)

    private val manager = CompletableDeferred<DownloadManager>()

    /** Progress (0..1, null when the size isn't known) of running downloads, by download id. */
    private val progress = MutableStateFlow<Map<String, Float?>>(emptyMap())
    private var progressJob: Job? = null

    private val waitingFor = MutableStateFlow<DownloadWait?>(null)

    private val ownedRows: Flow<Pair<DownloadOwner?, List<DownloadTrackEntity>>> =
        ownerProvider.owner.flatMapLatest { owner ->
            if (owner == null) flowOf(null to emptyList())
            else dao.observeTracks(owner.id).map { owner to it }
        }

    private val listener = object : DownloadManager.Listener {
        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?
        ) {
            val (ownerId, trackHash) = parseDownloadId(download.request.id) ?: return
            val state = download.toState() ?: return
            val failure = if (state == DownloadState.FAILED) classify(finalException) else null
            val bytes = download.bytesDownloaded
            scope.launch(stateWrites) {
                dao.updateState(
                    ownerId = ownerId,
                    trackHash = trackHash,
                    state = state.name,
                    bytes = bytes,
                    failure = failure?.name,
                    completedAt = if (state == DownloadState.COMPLETED) System.currentTimeMillis() else null
                )
            }
            trackProgress(downloadManager)
        }

        override fun onWaitingForRequirementsChanged(
            downloadManager: DownloadManager,
            waitingForRequirements: Boolean
        ) = updateWaitingFor(downloadManager)

        override fun onRequirementsStateChanged(
            downloadManager: DownloadManager,
            requirements: Requirements,
            notMetRequirements: Int
        ) = updateWaitingFor(downloadManager)
    }

    private fun updateWaitingFor(downloadManager: DownloadManager) {
        val notMet = downloadManager.notMetRequirements
        waitingFor.value = when {
            !downloadManager.isWaitingForRequirements -> null
            notMet and Requirements.NETWORK_UNMETERED != 0 -> DownloadWait.WIFI
            else -> DownloadWait.NETWORK
        }
    }

    init {
        scope.launch {
            val downloadManager = withContext(Dispatchers.IO) { engine.get().downloadManager }
            downloadManager.addListener(listener)
            manager.complete(downloadManager)
            launch {
                appSettingsRepository.downloadWifiOnly.collect { wifiOnly ->
                    downloadManager.requirements = Requirements(
                        if (wifiOnly) Requirements.NETWORK_UNMETERED else Requirements.NETWORK
                    )
                    updateWaitingFor(downloadManager)
                }
            }
            ownerProvider.owner.collectLatest { owner -> reconcile(downloadManager, owner) }
        }
        scope.launch {
            ownedRows.collect { (owner, rows) ->
                downloadedTracks.update(
                    ownerId = owner?.id,
                    completed = rows.filter { it.state == DownloadState.COMPLETED.name }
                        .mapTo(HashSet()) { it.trackHash }
                )
            }
        }
    }

    override fun observeStatus(): Flow<Map<String, DownloadStatus>> =
        combine(ownedRows, progress) { (owner, rows), running ->
            rows.associate { row ->
                val state = row.downloadState()
                row.trackHash to DownloadStatus(
                    state = state,
                    progress = if (state == DownloadState.DOWNLOADING && owner != null) {
                        running[downloadId(owner.id, row.trackHash)]
                    } else null,
                    failure = row.downloadFailure()
                )
            }
        }

    override fun observeWaitingFor(): Flow<DownloadWait?> = waitingFor

    override fun observeTracks(): Flow<List<DownloadedTrack>> =
        ownedRows.map { (_, rows) -> rows.map { it.toDownloadedTrack() } }

    override fun observeGroups(): Flow<List<DownloadGroup>> =
        ownerProvider.owner.flatMapLatest { owner ->
            if (owner == null) flowOf(emptyList())
            else combine(dao.observeGroups(owner.id), dao.observeGroupTracks(owner.id)) { groups, refs ->
                val hashesByGroup = refs.groupBy({ it.groupId }, { it.trackHash })
                groups.map { it.toModel(hashesByGroup[it.groupId].orEmpty()) }
            }
        }

    override fun observeTotalBytes(): Flow<Long> =
        ownedRows.map { (_, rows) ->
            rows.filter { it.state == DownloadState.COMPLETED.name }.sumOf { it.bytes }
        }

    override suspend fun download(tracks: List<Track>, group: DownloadGroup?) {
        val owner = ownerProvider.current() ?: return
        val now = System.currentTimeMillis()
        val existing = dao.getTracks(owner.id).associateBy { it.trackHash }
        val wanted = tracks.distinctBy { it.trackHash }
        val toStart = wanted.filter { DownloadBookkeeping.needsStart(existing[it.trackHash]?.downloadState()) }
        val starting = toStart.mapTo(HashSet()) { it.trackHash }

        dao.upsertTracks(wanted.mapIndexed { index, track ->
            val old = existing[track.trackHash]
            track.toDownloadEntity(
                ownerId = owner.id,
                state = if (track.trackHash in starting) DownloadState.QUEUED.name else old!!.state,
                bytes = if (track.trackHash in starting) 0 else old!!.bytes,
                quality = old?.quality ?: QUALITY_ORIGINAL,
                failure = if (track.trackHash in starting) null else old!!.failure,
                pinned = (old?.pinned ?: false) || group == null,
                addedAt = old?.addedAt ?: (now + index),
                completedAt = if (track.trackHash in starting) null else old!!.completedAt
            )
        })

        if (group != null) {
            val oldGroup = dao.getGroups(owner.id).firstOrNull { it.groupId == group.id }
            dao.replaceGroup(
                group = DownloadGroupEntity(
                    ownerId = owner.id,
                    groupId = group.id,
                    kind = group.kind.name,
                    name = group.name,
                    image = group.image,
                    autoSync = oldGroup?.autoSync ?: group.autoSync,
                    snapshot = group.snapshot ?: oldGroup?.snapshot,
                    createdAt = oldGroup?.createdAt ?: now,
                    lastSyncedAt = oldGroup?.lastSyncedAt
                ),
                refs = wanted.mapIndexed { index, track ->
                    DownloadGroupTrackEntity(owner.id, group.id, track.trackHash, index)
                }
            )
        }

        if (toStart.isEmpty()) return
        onManager { downloadManager ->
            toStart.forEach { downloadManager.addDownload(request(owner, it.trackHash, it.filepath)) }
            startService()
        }
    }

    override suspend fun remove(trackHash: String) {
        val owner = ownerProvider.current() ?: return
        dao.setPinned(owner.id, trackHash, false)
        val groups = dao.getGroupTracks(owner.id).groupBy({ it.groupId }, { it.trackHash }).values
        if (DownloadBookkeeping.deleteWhenUnpinned(trackHash, groups)) {
            deleteTracks(owner, listOf(trackHash))
        }
    }

    override suspend fun removeGroup(groupId: String) {
        val owner = ownerProvider.current() ?: return
        val byGroup = dao.getGroupTracks(owner.id).groupBy({ it.groupId }, { it.trackHash })
        val removed = byGroup[groupId].orEmpty()
        val pinned = dao.getTracks(owner.id).filter { it.pinned }.mapTo(HashSet()) { it.trackHash }
        dao.deleteGroup(owner.id, groupId)
        deleteTracks(
            owner,
            DownloadBookkeeping.tracksToDelete(removed, (byGroup - groupId).values, pinned)
        )
    }

    override suspend fun removeAll() {
        val owner = ownerProvider.current() ?: return
        val hashes = dao.getTracks(owner.id).map { it.trackHash }
        dao.deleteAll(owner.id)
        onManager { downloadManager ->
            hashes.forEach { downloadManager.removeDownload(downloadId(owner.id, it)) }
        }
    }

    override suspend fun pauseAll() = setStopReason(STOP_REASON_USER)

    override suspend fun resumeAll() {
        setStopReason(Download.STOP_REASON_NONE)
        onManager { startService() }
    }

    override suspend fun retryFailed() {
        val owner = ownerProvider.current() ?: return
        val failed = dao.getTracks(owner.id).filter { it.state == DownloadState.FAILED.name }
        if (failed.isEmpty()) return
        failed.forEach { dao.updateState(owner.id, it.trackHash, DownloadState.QUEUED.name, 0, null, null) }
        onManager { downloadManager ->
            failed.forEach { downloadManager.addDownload(request(owner, it.trackHash, it.filepath)) }
            startService()
        }
    }

    private suspend fun setStopReason(reason: Int) {
        val owner = ownerProvider.current() ?: return
        val unfinished = dao.getTracks(owner.id).filter {
            it.state != DownloadState.COMPLETED.name && it.state != DownloadState.FAILED.name
        }
        onManager { downloadManager ->
            unfinished.forEach { downloadManager.setStopReason(downloadId(owner.id, it.trackHash), reason) }
        }
    }

    private suspend fun deleteTracks(owner: DownloadOwner, trackHashes: List<String>) {
        if (trackHashes.isEmpty()) return
        dao.deleteTracks(owner.id, trackHashes)
        onManager { downloadManager ->
            trackHashes.forEach { downloadManager.removeDownload(downloadId(owner.id, it)) }
        }
    }

    private suspend fun onManager(block: (DownloadManager) -> Unit) {
        val downloadManager = manager.await()
        withContext(Dispatchers.Main.immediate) { block(downloadManager) }
    }

    /**
     * Brings the database and the download manager back in line, on start and whenever the
     * logged-in user changes: rows whose files are gone are downloaded again, files without rows
     * are deleted, and only the current owner's downloads are allowed to run.
     */
    private suspend fun reconcile(downloadManager: DownloadManager, owner: DownloadOwner?) {
        val rows = dao.getAllTracks()
        val (index, cachedKeys) = withContext(Dispatchers.IO) {
            val downloads = downloadManager.downloadIndex.getDownloads().use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.download) }
            }
            downloads to engine.get().downloadCache.keys
        }
        val byId = index.associateBy { it.request.id }
        val known = rows.mapTo(HashSet()) { downloadId(it.ownerId, it.trackHash) }

        index.filter { it.request.id !in known }.forEach { downloadManager.removeDownload(it.request.id) }

        var unfinished = false
        for (row in rows) {
            val id = downloadId(row.ownerId, row.trackHash)
            val mine = owner != null && row.ownerId == owner.id
            val download = byId[id]
            val fileMissing = download == null ||
                (download.state == Download.STATE_COMPLETED && id !in cachedKeys)

            if (fileMissing) {
                if (row.state != DownloadState.QUEUED.name) {
                    dao.updateState(row.ownerId, row.trackHash, DownloadState.QUEUED.name, 0, null, null)
                }
                if (mine) {
                    downloadManager.addDownload(request(owner!!, row.trackHash, row.filepath))
                    unfinished = true
                }
                continue
            }

            val state = download!!.toState()
            if (state != null && state.name != row.state) {
                dao.updateState(
                    ownerId = row.ownerId,
                    trackHash = row.trackHash,
                    state = state.name,
                    bytes = download.bytesDownloaded,
                    failure = if (state == DownloadState.FAILED) DownloadFailure.UNKNOWN.name else null,
                    completedAt = if (state == DownloadState.COMPLETED) System.currentTimeMillis() else null
                )
            }
            val stopReason = when {
                !mine -> STOP_REASON_OTHER_OWNER
                download.stopReason == STOP_REASON_OTHER_OWNER -> Download.STOP_REASON_NONE
                else -> download.stopReason
            }
            if (download.stopReason != stopReason) downloadManager.setStopReason(id, stopReason)
            if (mine && (state == DownloadState.QUEUED || state == DownloadState.DOWNLOADING)) unfinished = true
        }
        if (unfinished) startService()
    }

    private fun trackProgress(downloadManager: DownloadManager) {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (true) {
                progress.value = downloadManager.currentDownloads
                    .filter { it.state == Download.STATE_DOWNLOADING }
                    .associate { it.request.id to it.percentDownloaded.takeIf { p -> p >= 0f }?.div(100f) }
                if (downloadManager.isIdle) break
                delay(1_000)
            }
            progress.value = emptyMap()
        }
    }

    // The app is usually in the foreground when downloads are added; if it isn't, the service
    // can't start and downloads simply run for as long as the app stays alive.
    private fun startService() {
        try {
            DownloadService.start(context, SwingDownloadService::class.java)
        } catch (e: IllegalStateException) {
            Timber.tag("DOWNLOADS").w(e, "Couldn't start the download service")
        }
    }

    private fun request(owner: DownloadOwner, trackHash: String, filepath: String): DownloadRequest {
        val id = downloadId(owner.id, trackHash)
        val uri = "${owner.baseUrl}file/$trackHash/legacy?filepath=${Uri.encode(filepath)}".toUri()
        return DownloadRequest.Builder(id, uri).setCustomCacheKey(id).build()
    }

    private fun classify(error: Throwable?): DownloadFailure {
        var cause = error
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return when (cause.responseCode) {
                    404 -> DownloadFailure.NOT_FOUND
                    401, 403, 422 -> DownloadFailure.UNAUTHORIZED
                    else -> DownloadFailure.UNKNOWN
                }
            }
            val message = cause.message.orEmpty()
            if ("ENOSPC" in message || "No space left" in message) return DownloadFailure.NO_SPACE
            cause = cause.cause
        }
        return DownloadFailure.UNKNOWN
    }

    private fun Download.toState(): DownloadState? = when (state) {
        Download.STATE_QUEUED -> DownloadState.QUEUED
        Download.STATE_STOPPED -> DownloadState.PAUSED
        Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> DownloadState.DOWNLOADING
        Download.STATE_COMPLETED -> DownloadState.COMPLETED
        Download.STATE_FAILED -> DownloadState.FAILED
        else -> null
    }

    private fun DownloadTrackEntity.downloadState(): DownloadState =
        runCatching { DownloadState.valueOf(state) }.getOrDefault(DownloadState.QUEUED)

    private fun DownloadTrackEntity.downloadFailure(): DownloadFailure? =
        failure?.let { runCatching { DownloadFailure.valueOf(it) }.getOrDefault(DownloadFailure.UNKNOWN) }

    private fun DownloadTrackEntity.toDownloadedTrack() = DownloadedTrack(
        track = Track(
            album = album,
            albumTrackArtists = albumTrackArtists.map { it.toModel() },
            albumHash = albumHash,
            trackArtists = trackArtists.map { it.toModel() },
            bitrate = bitrate,
            duration = duration,
            filepath = filepath,
            folder = folder,
            image = image,
            isFavorite = isFavorite,
            title = title,
            trackHash = trackHash,
            disc = disc,
            trackNumber = trackNumber,
            blurhash = blurhash
        ),
        state = downloadState(),
        bytes = bytes,
        pinned = pinned,
        quality = quality,
        failure = downloadFailure()
    )

    private fun Track.toDownloadEntity(
        ownerId: String,
        state: String,
        bytes: Long,
        quality: String,
        failure: String?,
        pinned: Boolean,
        addedAt: Long,
        completedAt: Long?
    ) = DownloadTrackEntity(
        ownerId = ownerId,
        trackHash = trackHash,
        album = album,
        albumHash = albumHash,
        bitrate = bitrate,
        duration = duration,
        filepath = filepath,
        folder = folder,
        image = image,
        isFavorite = isFavorite,
        title = title,
        albumTrackArtists = albumTrackArtists.map { it.toEntity() },
        trackArtists = trackArtists.map { it.toEntity() },
        disc = disc,
        trackNumber = trackNumber,
        blurhash = blurhash,
        state = state,
        bytes = bytes,
        quality = quality,
        failure = failure,
        pinned = pinned,
        addedAt = addedAt,
        completedAt = completedAt
    )

    private fun DownloadGroupEntity.toModel(trackHashes: List<String>) = DownloadGroup(
        id = groupId,
        kind = runCatching { DownloadGroupKind.valueOf(kind) }.getOrDefault(DownloadGroupKind.ALBUM),
        name = name,
        image = image,
        trackHashes = trackHashes,
        autoSync = autoSync,
        snapshot = snapshot
    )

    private companion object {
        const val QUALITY_ORIGINAL = "original"
        const val STOP_REASON_USER = 1
        const val STOP_REASON_OTHER_OWNER = 2
    }
}
