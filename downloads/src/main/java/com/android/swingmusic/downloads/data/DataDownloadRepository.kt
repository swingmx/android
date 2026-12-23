package com.android.swingmusic.downloads.data

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.app.NotificationManagerCompat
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
import kotlinx.coroutines.channels.Channel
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
import kotlinx.coroutines.flow.update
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

    // A download's state changes reach the database strictly in the order they happened: each is
    // queued here and the next one starts only when the one before it has finished.
    private val stateWrites = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private val manager = CompletableDeferred<DownloadManager>()

    /** Progress (0..1, null when the size isn't known) of running downloads, by download id. */
    private val progress = MutableStateFlow<Map<String, Float?>>(emptyMap())
    private var progressJob: Job? = null

    /** Progress of downloads that are stopped or waiting their turn, by download id. */
    private val settledProgress = MutableStateFlow<Map<String, Float>>(emptyMap())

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
            val id = download.request.id
            val parts = parseDownloadId(id) ?: return
            val interrupted = lastRawState.put(id, download.state) == Download.STATE_DOWNLOADING &&
                (download.state == Download.STATE_QUEUED || download.state == Download.STATE_STOPPED)
            if (interrupted && download.isTranscode() && download.bytesDownloaded > 0) {
                // A transcode resumed mid-file isn't the same stream, so it starts over instead.
                downloadManager.removeDownload(id)
                downloadManager.addDownload(download.request, download.stopReason)
                return
            }
            val state = download.toState() ?: return
            val failure = if (state == DownloadState.FAILED) classify(finalException) else null
            val bytes = download.bytesDownloaded
            rememberSettledProgress(download)
            stateWrites.trySend {
                val row = dao.getTrack(parts.ownerId, parts.trackHash) ?: return@trySend
                // A late report about a download that has since been discarded.
                if (row.state == DownloadState.NOT_DOWNLOADED.name) return@trySend
                if (row.quality != parts.quality) {
                    finishUpgrade(row, parts.quality, state, bytes)
                    return@trySend
                }
                if (row.state == state.name && row.bytes == bytes && state != DownloadState.COMPLETED) return@trySend
                dao.updateState(
                    ownerId = parts.ownerId,
                    trackHash = parts.trackHash,
                    state = state.name,
                    bytes = bytes,
                    failure = failure?.name,
                    completedAt = if (state == DownloadState.COMPLETED) System.currentTimeMillis() else null
                )
                if (state == DownloadState.COMPLETED) {
                    saveExtras(parts.ownerId, listOf(parts.trackHash))
                    dropFromStreamCache(parts.trackHash)
                }
            }
            trackProgress(downloadManager)
        }

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
            lastRawState.remove(download.request.id)
            settledProgress.update { it - download.request.id }
        }

        override fun onWaitingForRequirementsChanged(
            downloadManager: DownloadManager,
            waitingForRequirements: Boolean
        ) = updateWaitingFor(downloadManager)

        override fun onRequirementsStateChanged(
            downloadManager: DownloadManager,
            requirements: Requirements,
            notMetRequirements: Int
        ) {
            updateWaitingFor(downloadManager)
            // The connection is back: give downloads that failed without it another go.
            if (notMetRequirements == 0) scope.launch { retryFailed(automatic = true) }
        }
    }

    /** How far a download that isn't running got, so a stopped one still shows its progress. */
    private fun rememberSettledProgress(download: Download) {
        val waiting = download.state == Download.STATE_STOPPED || download.state == Download.STATE_QUEUED
        val percent = download.percentDownloaded
        settledProgress.update {
            if (waiting && percent >= 0f) it + (download.request.id to percent / 100f) else it - download.request.id
        }
    }

    /** A better copy of an already finished download arrived (or didn't): swap it in, or drop it. */
    private suspend fun finishUpgrade(row: DownloadTrackEntity, newQuality: String, state: DownloadState, bytes: Long) {
        when (state) {
            DownloadState.COMPLETED -> {
                dao.updateQuality(row.ownerId, row.trackHash, newQuality, bytes, System.currentTimeMillis())
                onManager { it.removeDownload(downloadId(row.ownerId, row.trackHash, row.quality)) }
            }
            DownloadState.FAILED -> onManager { it.removeDownload(downloadId(row.ownerId, row.trackHash, newQuality)) }
            else -> Unit
        }
    }

    // A downloaded track plays from its download, so a copy kept from streaming is only dead weight.
    private suspend fun dropFromStreamCache(trackHash: String) = withContext(Dispatchers.IO) {
        runCatching { engine.get().streamCache.removeResource(trackHash) }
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
        scope.launch(Dispatchers.IO) {
            for (write in stateWrites) {
                try {
                    write()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("DOWNLOADS").e(e, "Couldn't record a download's state")
                }
            }
        }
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
                    DownloadResumeWorker.schedule(context, wifiOnly, replace = true)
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
                        .associate { it.trackHash to it.quality }
                )
            }
        }
    }

    override fun observeStatus(): Flow<Map<String, DownloadStatus>> = combine(
        ownedRows,
        progress,
        settledProgress,
        appSettingsRepository.downloadQuality,
        canTranscode
    ) { (owner, rows), running, settled, wantedQuality, canTranscode ->
        rows.associate { row ->
            val state = row.downloadState()
            val id = owner?.let { downloadId(it.id, row.trackHash, row.quality) }
            row.trackHash to DownloadStatus(
                state = state,
                progress = when (state) {
                    DownloadState.DOWNLOADING -> running[id]
                    DownloadState.PAUSED, DownloadState.QUEUED -> settled[id]
                    else -> null
                },
                failure = row.downloadFailure(),
                quality = row.quality,
                upgradeTo = if (state == DownloadState.COMPLETED) {
                    DownloadBookkeeping.upgradeTarget(row.quality, wantedQuality, canTranscode, row.bitrate)
                } else null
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

    override suspend fun download(tracks: List<Track>, group: DownloadGroup?) = enroll(tracks, group, start = true)

    /**
     * Records [tracks] (as members of [group], when given) and, with [start], downloads the ones
     * that aren't there yet. Without it, tracks new to the device are only listed as not downloaded.
     */
    private suspend fun enroll(tracks: List<Track>, group: DownloadGroup?, start: Boolean) {
        val owner = ownerProvider.current() ?: return
        val now = System.currentTimeMillis()
        val existing = dao.getTracks(owner.id).associateBy { it.trackHash }
        val wanted = tracks.distinctBy { it.trackHash }
        val toStart = if (!start) emptyList() else {
            wanted.filter { DownloadBookkeeping.needsStart(existing[it.trackHash]?.downloadState()) }
        }
        val starting = toStart.mapTo(HashSet()) { it.trackHash }
        val toResume = if (!start) emptyList() else {
            wanted.mapNotNull { existing[it.trackHash] }.filter { it.state == DownloadState.PAUSED.name }
        }
        val wantedQuality = appSettingsRepository.downloadQuality.first()
        val qualities = toStart.associate {
            it.trackHash to DownloadBookkeeping.effectiveQuality(wantedQuality, canTranscode.value, it.bitrate)
        }

        dao.upsertTracks(wanted.mapIndexed { index, track ->
            val old = existing[track.trackHash]?.takeIf { track.trackHash !in starting }
            track.toDownloadEntity(
                ownerId = owner.id,
                state = when {
                    track.trackHash in starting -> DownloadState.QUEUED.name
                    old != null -> old.state
                    else -> DownloadState.NOT_DOWNLOADED.name
                },
                bytes = old?.bytes ?: 0,
                quality = qualities[track.trackHash] ?: existing[track.trackHash]?.quality
                    ?: DownloadBookkeeping.QUALITY_ORIGINAL,
                failure = old?.failure,
                pinned = (existing[track.trackHash]?.pinned ?: false) || (group == null && start),
                addedAt = existing[track.trackHash]?.addedAt ?: (now + index),
                completedAt = old?.completedAt
            )
        })
        if (toResume.isNotEmpty()) setStates(owner, toResume.map { it.trackHash }, DownloadState.QUEUED)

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

        if (toStart.isEmpty() && toResume.isEmpty()) return
        onManager { downloadManager ->
            toStart.forEach {
                downloadManager.addDownload(
                    request(owner, it.trackHash, it.filepath, qualities.getValue(it.trackHash), it.title)
                )
            }
            toResume.forEach {
                downloadManager.setStopReason(downloadId(owner.id, it.trackHash, it.quality), Download.STOP_REASON_NONE)
            }
            keepDownloading()
        }
    }

    override suspend fun remove(trackHash: String) {
        val owner = ownerProvider.current() ?: return
        discard(owner, listOf(trackHash))
    }

    override suspend fun cancelPending(groupId: String?) {
        val owner = ownerProvider.current() ?: return
        val refs = dao.getGroupTracks(owner.id)
        val members = groupId?.let { id -> refs.filter { it.groupId == id }.mapTo(HashSet()) { it.trackHash } }
        val rows = dao.getTracks(owner.id)
        discard(
            owner,
            rows.filter { (members == null || it.trackHash in members) && DownloadBookkeeping.isPending(it.downloadState()) }
                .map { it.trackHash }
        )
        // A group with nothing on the device and nothing on its way has no reason to stay listed.
        val completed = rows.filter { it.state == DownloadState.COMPLETED.name }.mapTo(HashSet()) { it.trackHash }
        refs.groupBy({ it.groupId }, { it.trackHash })
            .filter { (id, hashes) -> (groupId == null || id == groupId) && hashes.none { it in completed } }
            .keys.forEach { removeGroup(it) }
        if (groupId == null) dismissPausedNotification()
    }

    /**
     * Throws away the downloads of [trackHashes] with whatever had arrived. Tracks a group
     * contains stay listed as not downloaded; the rest are forgotten.
     */
    private suspend fun discard(owner: DownloadOwner, trackHashes: List<String>) {
        if (trackHashes.isEmpty()) return
        val grouped = dao.getGroupTracks(owner.id).mapTo(HashSet()) { it.trackHash }
        val (kept, loose) = trackHashes.distinct().partition { it in grouped }
        if (kept.isNotEmpty()) {
            val rows = dao.getTracks(owner.id).filter { it.trackHash in kept }
            kept.chunked(BATCH).forEach { dao.resetTracks(owner.id, it, DownloadState.NOT_DOWNLOADED.name) }
            offlineLyrics.remove(owner.id, kept)
            onManager { downloadManager -> rows.forEach { row -> row.downloadIds().forEach(downloadManager::removeDownload) } }
        }
        deleteTracks(owner, loose)
    }

    private suspend fun setStates(owner: DownloadOwner, trackHashes: List<String>, state: DownloadState) {
        trackHashes.chunked(BATCH).forEach { dao.setStates(owner.id, it, state.name) }
    }

    /** A finished track may also have a better copy on its way under another id; an unfinished one has just its own. */
    private fun DownloadTrackEntity.downloadIds(): List<String> =
        if (state == DownloadState.COMPLETED.name) variantIds(ownerId, trackHash)
        else listOf(downloadId(ownerId, trackHash, quality))

    override suspend fun stopGroup(groupId: String) {
        val owner = ownerProvider.current() ?: return
        val members = dao.getGroupTracks(owner.id).filter { it.groupId == groupId }.mapTo(HashSet()) { it.trackHash }
        val unfinished = dao.getTracks(owner.id).filter {
            it.trackHash in members &&
                (it.state == DownloadState.QUEUED.name || it.state == DownloadState.DOWNLOADING.name)
        }
        // The screen shows the change at once; the download manager confirms each track after.
        setStates(owner, unfinished.map { it.trackHash }, DownloadState.PAUSED)
        onManager { downloadManager ->
            unfinished.forEach {
                downloadManager.setStopReason(downloadId(owner.id, it.trackHash, it.quality), STOP_REASON_USER)
            }
        }
    }

    override suspend fun resumeGroup(groupId: String) {
        val owner = ownerProvider.current() ?: return
        val members = dao.getGroupTracks(owner.id).filter { it.groupId == groupId }.mapTo(HashSet()) { it.trackHash }
        val rows = dao.getTracks(owner.id).filter { it.trackHash in members }
        val paused = rows.filter { it.state == DownloadState.PAUSED.name }
        val failed = rows.filter { it.state == DownloadState.FAILED.name }
        val wantedQuality = appSettingsRepository.downloadQuality.first()
        val absent = rows.filter { it.state == DownloadState.NOT_DOWNLOADED.name }.map {
            it.copy(
                state = DownloadState.QUEUED.name,
                quality = DownloadBookkeeping.effectiveQuality(wantedQuality, canTranscode.value, it.bitrate)
            )
        }
        if (paused.isEmpty() && failed.isEmpty() && absent.isEmpty()) return
        setStates(owner, paused.map { it.trackHash }, DownloadState.QUEUED)
        failed.forEach { dao.updateState(owner.id, it.trackHash, DownloadState.QUEUED.name, 0, null, null) }
        absent.chunked(BATCH).forEach { dao.upsertTracks(it) }
        onManager { downloadManager ->
            paused.forEach {
                downloadManager.setStopReason(downloadId(owner.id, it.trackHash, it.quality), Download.STOP_REASON_NONE)
            }
            (failed + absent).forEach {
                downloadManager.addDownload(request(owner, it.trackHash, it.filepath, it.quality, it.title))
            }
            keepDownloading()
        }
    }

    override suspend fun upgradeQuality(trackHashes: List<String>) {
        val owner = ownerProvider.current() ?: return
        val wanted = appSettingsRepository.downloadQuality.first()
        val wantedHashes = trackHashes.toSet()
        val upgrades = dao.getTracks(owner.id)
            .filter { it.trackHash in wantedHashes && it.state == DownloadState.COMPLETED.name }
            .mapNotNull { row ->
                DownloadBookkeeping.upgradeTarget(row.quality, wanted, canTranscode.value, row.bitrate)
                    ?.let { target -> row to target }
            }
        if (upgrades.isEmpty()) return
        // The copy on the device stays until the better one has fully arrived.
        onManager { downloadManager ->
            upgrades.forEach { (row, target) ->
                downloadManager.addDownload(request(owner, row.trackHash, row.filepath, target, row.title))
            }
            keepDownloading()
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
            hashes.forEach { hash -> variantIds(owner.id, hash).forEach(downloadManager::removeDownload) }
        }
        dismissPausedNotification()
    }

    override suspend fun pauseAll() = setStopReason(STOP_REASON_USER)

    override suspend fun resumeAll() {
        setStopReason(Download.STOP_REASON_NONE)
        onManager { keepDownloading() }
    }

    override suspend fun retryFailed() = retryFailed(automatic = false)

    /** An [automatic] retry leaves tracks the server no longer has alone; asking for those again is pointless. */
    private suspend fun retryFailed(automatic: Boolean) {
        val owner = ownerProvider.current() ?: return
        val failed = dao.getTracks(owner.id).filter {
            it.state == DownloadState.FAILED.name &&
                !(automatic && it.failure == DownloadFailure.NOT_FOUND.name)
        }
        if (failed.isEmpty()) return
        failed.forEach { dao.updateState(owner.id, it.trackHash, DownloadState.QUEUED.name, 0, null, null) }
        onManager { downloadManager ->
            failed.forEach {
                downloadManager.addDownload(request(owner, it.trackHash, it.filepath, it.quality, it.title))
            }
            keepDownloading()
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
            // Tracks new on the server are listed as not downloaded; fetching them is the user's call.
            enroll(serverTracks, group.toModel(emptyList()), start = false)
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
        val resuming = reason == Download.STOP_REASON_NONE
        val unfinished = dao.getTracks(owner.id).filter {
            if (resuming) it.state == DownloadState.PAUSED.name
            else it.state == DownloadState.QUEUED.name || it.state == DownloadState.DOWNLOADING.name
        }
        // The screen shows the change at once; the download manager confirms each track after.
        setStates(owner, unfinished.map { it.trackHash }, if (resuming) DownloadState.QUEUED else DownloadState.PAUSED)
        onManager { downloadManager ->
            unfinished.forEach {
                downloadManager.setStopReason(downloadId(owner.id, it.trackHash, it.quality), reason)
            }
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
            trackHashes.forEach { hash -> variantIds(owner.id, hash).forEach(downloadManager::removeDownload) }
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

    /** Every id a track's download can have: the original and each transcoded copy. */
    private fun variantIds(ownerId: String, trackHash: String): List<String> =
        QUALITIES.map { downloadId(ownerId, trackHash, it) }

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
        // Earlier versions dropped a removed track's row but left it in its groups, where nothing could fetch it again.
        dao.deleteGroupTracksWithoutTrack()
        val rows = dao.getAllTracks()
        val (index, cachedKeys) = withContext(Dispatchers.IO) {
            val downloads = downloadManager.downloadIndex.getDownloads().use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.download) }
            }
            downloads to engine.get().downloadCache.keys
        }
        val byId = index.associateBy { it.request.id }
        val expected = rows.mapTo(HashSet()) { downloadId(it.ownerId, it.trackHash, it.quality) }
        val rowsByTrack = rows.associateBy { it.ownerId to it.trackHash }
        var unfinished = false

        for (download in index) {
            val id = download.request.id
            if (id in expected) continue
            val parts = parseDownloadId(id)
            val row = parts?.let { rowsByTrack[it.ownerId to it.trackHash] }
            // Anything else here is either a file without a row, or a better copy of a finished download.
            if (row == null || parts.quality != download.quality()) {
                downloadManager.removeDownload(id)
                continue
            }
            when (download.state) {
                Download.STATE_COMPLETED ->
                    finishUpgrade(row, parts.quality, DownloadState.COMPLETED, download.bytesDownloaded)
                Download.STATE_FAILED -> downloadManager.removeDownload(id)
                else -> if (owner != null && row.ownerId == owner.id) unfinished = true
            }
        }

        for (row in rows) {
            val id = downloadId(row.ownerId, row.trackHash, row.quality)
            val mine = owner != null && row.ownerId == owner.id
            val download = byId[id]
            if (row.state == DownloadState.NOT_DOWNLOADED.name) {
                if (download != null) downloadManager.removeDownload(id)
                continue
            }
            val fileMissing = download == null ||
                (download.state == Download.STATE_COMPLETED && id !in cachedKeys)

            if (fileMissing) {
                if (row.state != DownloadState.QUEUED.name) {
                    dao.updateState(row.ownerId, row.trackHash, DownloadState.QUEUED.name, 0, null, null)
                }
                if (mine) {
                    downloadManager.addDownload(request(owner!!, row.trackHash, row.filepath, row.quality, row.title))
                    unfinished = true
                }
                continue
            }

            if (mine && download!!.isTranscode() && download.bytesDownloaded > 0 &&
                download.state != Download.STATE_COMPLETED && download.state != Download.STATE_FAILED
            ) {
                // Left half done by a previous run: a transcode can't be resumed, so it starts over.
                downloadManager.removeDownload(id)
                downloadManager.addDownload(
                    request(owner!!, row.trackHash, row.filepath, row.quality, row.title),
                    download.stopReason
                )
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
        index.forEach(::rememberSettledProgress)
        if (unfinished) keepDownloading()
        retryFailed(automatic = true)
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
    /** Keeps unfinished downloads going: the service while the app is around, background work after that. */
    private fun keepDownloading() {
        dismissPausedNotification()
        startService()
        scope.launch {
            DownloadResumeWorker.schedule(context, appSettingsRepository.downloadWifiOnly.first(), replace = false)
        }
    }

    override suspend fun awaitDownloadsFinished() {
        manager.await()
        ownedRows.first { (_, rows) ->
            rows.none { it.state == DownloadState.QUEUED.name || it.state == DownloadState.DOWNLOADING.name }
        }
    }

    private fun dismissPausedNotification() =
        NotificationManagerCompat.from(context).cancel(SwingDownloadService.PAUSED_NOTIFICATION_ID)

    private fun startService() {
        try {
            DownloadService.start(context, SwingDownloadService::class.java)
        } catch (e: IllegalStateException) {
            Timber.tag("DOWNLOADS").w(e, "Couldn't start the download service")
        }
    }

    private fun request(
        owner: DownloadOwner,
        trackHash: String,
        filepath: String,
        quality: String,
        title: String
    ): DownloadRequest {
        val id = downloadId(owner.id, trackHash, quality)
        val path = Uri.encode(filepath)
        val uri = if (quality == QUALITY_ORIGINAL) {
            "${owner.baseUrl}file/$trackHash/legacy?filepath=$path"
        } else {
            "${owner.baseUrl}file/$trackHash?filepath=$path&$QUALITY_PARAMETER=$quality"
        }
        // The title rides along for the progress notification.
        return DownloadRequest.Builder(id, uri.toUri())
            .setCustomCacheKey(id)
            .setData(title.toByteArray())
            .build()
    }

    private fun Download.quality(): String = request.uri.getQueryParameter(QUALITY_PARAMETER) ?: QUALITY_ORIGINAL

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
        val QUALITIES = listOf(QUALITY_ORIGINAL, "320", "256", "192", "128", "96")
        const val SYNC_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val SYNC_FETCH_LIMIT = 100_000
        const val STOP_REASON_USER = 1
        const val STOP_REASON_OTHER_OWNER = 2
        const val BATCH = 500
    }
}
