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
import com.android.swingmusic.auth.domain.repository.AuthRepository
import com.android.swingmusic.core.data.mapper.Map.toTrack
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.network.data.api.service.NetworkApiService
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
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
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
    private val appSettingsRepository: AppSettingsRepository,
    private val offlineImages: OfflineImageStore,
    private val offlineLyrics: OfflineLyricsStore,
    private val networkApiService: NetworkApiService,
    private val authRepository: AuthRepository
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

    private val canTranscode = MutableStateFlow(false)

    /** The download manager's last reported state per download id, to tell a real interruption from a restart. */
    private val lastRawState = HashMap<String, Int>()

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
            val interrupted = lastRawState.put(download.request.id, download.state) == Download.STATE_DOWNLOADING &&
                (download.state == Download.STATE_QUEUED || download.state == Download.STATE_STOPPED)
            if (interrupted && download.isTranscode() && download.bytesDownloaded > 0) {
                // A transcode resumed mid-file isn't the same stream, so it starts over instead.
                downloadManager.removeDownload(download.request.id)
                downloadManager.addDownload(download.request, download.stopReason)
                return
            }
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
                if (state == DownloadState.COMPLETED) saveExtras(ownerId, listOf(trackHash))
            }
            trackProgress(downloadManager)
        }

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
            lastRawState.remove(download.request.id)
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
            ownerProvider.owner.collectLatest { owner ->
                // What one user streamed isn't kept for the next.
                if (owner == null) clearStreamCache()
                reconcile(downloadManager, owner)
                canTranscode.value = owner != null && serverCanTranscode(owner)
                syncGroups()
            }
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

    override fun observeCanTranscode(): Flow<Boolean> = canTranscode

    override suspend fun streamCacheBytes(): Long = withContext(Dispatchers.IO) {
        engine.get().streamCache.cacheSpace
    }

    override suspend fun clearStreamCache() = withContext(Dispatchers.IO) {
        val cache = engine.get().streamCache
        cache.keys.toList().forEach { cache.removeResource(it) }
    }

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
        val wantedQuality = appSettingsRepository.downloadQuality.first()
        val qualities = toStart.associate {
            it.trackHash to DownloadBookkeeping.effectiveQuality(wantedQuality, canTranscode.value, it.bitrate)
        }

        dao.upsertTracks(wanted.mapIndexed { index, track ->
            val old = existing[track.trackHash]
            track.toDownloadEntity(
                ownerId = owner.id,
                state = if (track.trackHash in starting) DownloadState.QUEUED.name else old!!.state,
                bytes = if (track.trackHash in starting) 0 else old!!.bytes,
                quality = qualities[track.trackHash] ?: old?.quality ?: DownloadBookkeeping.QUALITY_ORIGINAL,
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
                    autoSync = oldGroup?.autoSync ?: (group.autoSync || group.kind == DownloadGroupKind.FAVOURITES),
                    snapshot = group.snapshot ?: oldGroup?.snapshot,
                    createdAt = oldGroup?.createdAt ?: now,
                    lastSyncedAt = oldGroup?.lastSyncedAt
                ),
                refs = wanted.mapIndexed { index, track ->
                    DownloadGroupTrackEntity(owner.id, group.id, track.trackHash, index)
                }
            )
        }

        if (group != null) {
            scope.launch(Dispatchers.IO) {
                offlineImages.save(owner.baseUrl, OfflineImageStore.groupImagePaths(group.kind, group.image))
            }
        }

        if (toStart.isEmpty()) return
        onManager { downloadManager ->
            toStart.forEach {
                downloadManager.addDownload(request(owner, it.trackHash, it.filepath, qualities.getValue(it.trackHash)))
            }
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
        val group = dao.getGroups(owner.id).firstOrNull { it.groupId == groupId }
        dao.deleteGroup(owner.id, groupId)
        if (group != null) {
            val kind = runCatching { DownloadGroupKind.valueOf(group.kind) }.getOrNull()
            if (kind != null) removeUnusedImages(OfflineImageStore.groupImagePaths(kind, group.image))
        }
        deleteTracks(
            owner,
            DownloadBookkeeping.tracksToDelete(removed, (byGroup - groupId).values, pinned)
        )
    }

    override suspend fun removeAll() {
        val owner = ownerProvider.current() ?: return
        val rows = dao.getTracks(owner.id)
        val groups = dao.getGroups(owner.id)
        val hashes = rows.map { it.trackHash }
        dao.deleteAll(owner.id)
        offlineLyrics.remove(owner.id, hashes)
        removeUnusedImages(
            rows.flatMap { OfflineImageStore.trackImagePaths(it.image) } + groups.flatMap { group ->
                runCatching { DownloadGroupKind.valueOf(group.kind) }.getOrNull()
                    ?.let { OfflineImageStore.groupImagePaths(it, group.image) }.orEmpty()
            }
        )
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
            failed.forEach { downloadManager.addDownload(request(owner, it.trackHash, it.filepath, it.quality)) }
            startService()
        }
    }

    override suspend fun updateGroupInfo(group: DownloadGroup) {
        val owner = ownerProvider.current() ?: return
        val saved = dao.getGroups(owner.id).firstOrNull { it.groupId == group.id } ?: return
        val snapshot = group.snapshot ?: saved.snapshot
        if (saved.name == group.name && saved.image == group.image && saved.snapshot == snapshot) return
        dao.updateGroupInfo(owner.id, group.id, group.name, group.image, snapshot)
        offlineImages.save(owner.baseUrl, OfflineImageStore.groupImagePaths(group.kind, group.image))
    }

    override suspend fun setAutoSync(groupId: String, enabled: Boolean) {
        val owner = ownerProvider.current() ?: return
        dao.setAutoSync(owner.id, groupId, enabled)
        if (enabled) syncGroups(groupId)
    }

    override suspend fun syncGroups(groupId: String?) {
        val owner = ownerProvider.current() ?: return
        val now = System.currentTimeMillis()
        val due = dao.getGroups(owner.id).filter { group ->
            group.autoSync && if (groupId != null) group.groupId == groupId
            else now - (group.lastSyncedAt ?: 0) >= SYNC_INTERVAL_MS
        }
        for (group in due) {
            val kind = runCatching { DownloadGroupKind.valueOf(group.kind) }.getOrNull() ?: continue
            val serverTracks = try {
                fetchGroupTracks(owner, kind, group.groupId) ?: continue
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                // Gone from the server: the music stays, it just stops following.
                if (e.code() == 404) dao.setAutoSync(owner.id, group.groupId, false)
                continue
            } catch (e: Exception) {
                continue
            }
            val local = dao.getGroupTracks(owner.id).filter { it.groupId == group.groupId }.map { it.trackHash }
            val diff = DownloadBookkeeping.syncDiff(serverTracks.map { it.trackHash }, local)
            download(serverTracks, group.toModel(emptyList()))
            if (diff.removed.isNotEmpty()) {
                val byGroup = dao.getGroupTracks(owner.id).groupBy({ it.groupId }, { it.trackHash })
                val pinned = dao.getTracks(owner.id).filter { it.pinned }.mapTo(HashSet()) { it.trackHash }
                deleteTracks(owner, DownloadBookkeeping.tracksToDelete(diff.removed, byGroup.values, pinned))
            }
            dao.setLastSynced(owner.id, group.groupId, now)
        }
    }

    /** The group's current tracks on the server, or null for a kind that isn't synced. */
    private suspend fun fetchGroupTracks(owner: DownloadOwner, kind: DownloadGroupKind, groupId: String): List<Track>? {
        val token = authRepository.requireBearerToken()
        return when (kind) {
            DownloadGroupKind.FAVOURITES -> networkApiService.getFavouriteTracks(
                url = "${owner.baseUrl}favorites/tracks", bearerToken = token, start = 0, limit = SYNC_FETCH_LIMIT
            ).tracks.orEmpty().map { it.toTrack() }

            DownloadGroupKind.PLAYLIST -> networkApiService.getPlaylist(
                url = "${owner.baseUrl}playlists/${groupId.substringAfter(':')}",
                bearerToken = token, start = 0, limit = SYNC_FETCH_LIMIT
            ).tracks.orEmpty().map { it.toTrack() }

            else -> null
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
        val images = dao.getTracks(owner.id).filter { it.trackHash in trackHashes }
            .flatMap { OfflineImageStore.trackImagePaths(it.image) }
        dao.deleteTracks(owner.id, trackHashes)
        offlineLyrics.remove(owner.id, trackHashes)
        removeUnusedImages(images)
        onManager { downloadManager ->
            trackHashes.forEach { downloadManager.removeDownload(downloadId(owner.id, it)) }
        }
    }

    /** Artwork and lyrics of finished downloads, fetched once each; failures are retried on the next start. */
    private suspend fun saveExtras(ownerId: String, trackHashes: List<String>) {
        val owner = ownerProvider.current()?.takeIf { it.id == ownerId } ?: return
        for (trackHash in trackHashes) {
            val row = dao.getTrack(ownerId, trackHash) ?: continue
            offlineImages.save(owner.baseUrl, OfflineImageStore.trackImagePaths(row.image))
            offlineLyrics.fetch(owner, trackHash, row.filepath)
        }
    }

    /** Deletes saved images that no remaining download, of any user, still shows. */
    private suspend fun removeUnusedImages(paths: List<String>) {
        if (paths.isEmpty()) return
        val inUse = HashSet<String>()
        dao.getAllTracks().forEach { inUse += OfflineImageStore.trackImagePaths(it.image) }
        dao.getAllGroups().forEach { group ->
            runCatching { DownloadGroupKind.valueOf(group.kind) }.getOrNull()
                ?.let { inUse += OfflineImageStore.groupImagePaths(it, group.image) }
        }
        offlineImages.remove(paths.distinct().filter { it !in inUse })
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
                    downloadManager.addDownload(request(owner!!, row.trackHash, row.filepath, row.quality))
                    unfinished = true
                }
                continue
            }

            if (mine && download!!.isTranscode() && download.bytesDownloaded > 0 &&
                download.state != Download.STATE_COMPLETED && download.state != Download.STATE_FAILED
            ) {
                // Left half done by a previous run: a transcode can't be resumed, so it starts over.
                downloadManager.removeDownload(id)
                downloadManager.addDownload(request(owner!!, row.trackHash, row.filepath, row.quality), download.stopReason)
                unfinished = true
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
        if (owner != null) {
            val finished = rows.filter { it.ownerId == owner.id && it.state == DownloadState.COMPLETED.name }
            scope.launch(Dispatchers.IO) { saveExtras(owner.id, finished.map { it.trackHash }) }
        }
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

    private fun request(owner: DownloadOwner, trackHash: String, filepath: String, quality: String): DownloadRequest {
        val id = downloadId(owner.id, trackHash)
        val path = Uri.encode(filepath)
        val uri = if (quality == DownloadBookkeeping.QUALITY_ORIGINAL) {
            "${owner.baseUrl}file/$trackHash/legacy?filepath=$path"
        } else {
            "${owner.baseUrl}file/$trackHash?filepath=$path&$QUALITY_PARAMETER=$quality"
        }
        return DownloadRequest.Builder(id, uri.toUri()).setCustomCacheKey(id).build()
    }

    private fun Download.isTranscode(): Boolean = request.uri.getQueryParameter(QUALITY_PARAMETER) != null

    /** Transcoding is a premium server feature, on when the server's licence is active. */
    private suspend fun serverCanTranscode(owner: DownloadOwner): Boolean = try {
        networkApiService.getServerSettings(
            url = "${owner.baseUrl}notsettings",
            bearerToken = authRepository.requireBearerToken()
        ).licenseInfo?.license?.status == "active"
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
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
        const val QUALITY_PARAMETER = "quality"
        const val SYNC_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val SYNC_FETCH_LIMIT = 100_000
        const val STOP_REASON_USER = 1
        const val STOP_REASON_OTHER_OWNER = 2
    }
}
