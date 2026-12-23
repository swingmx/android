package com.android.swingmusic.downloads.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.util.TrackDownloadOption
import com.android.swingmusic.downloads.data.DownloadPrecheck
import com.android.swingmusic.downloads.domain.DownloadBookkeeping
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.android.swingmusic.downloads.domain.DownloadRepository
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.domain.GroupDownloadPrompt
import com.android.swingmusic.downloads.domain.downloadGroupStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Outlives screens: a download or removal asked for on a screen finishes after leaving it. */
@Singleton
class DownloadsScope @Inject constructor() :
    CoroutineScope by CoroutineScope(SupervisorJob() + Dispatchers.Default)

/**
 * Download state and actions for any screen that lists tracks, so each screen doesn't have to
 * carry them in its own ViewModel.
 */
@HiltViewModel
class TrackDownloadsViewModel @Inject constructor(
    private val downloadRepository: DownloadRepository,
    private val downloadsScope: DownloadsScope,
    private val downloadPrecheck: DownloadPrecheck
) : ViewModel() {

    /** Status by track hash. */
    val statuses: StateFlow<Map<String, DownloadStatus>> = downloadRepository.observeStatus()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Downloaded groups by id. */
    val groups: StateFlow<Map<String, DownloadGroup>> = downloadRepository.observeGroups()
        .map { groups -> groups.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val pendingGroupDownload = MutableStateFlow<PendingGroupDownload?>(null)

    /** What [requestGroupDownload] needs answered before it downloads, or null. */
    val groupDownloadPrompt: StateFlow<GroupDownloadPrompt?> = pendingGroupDownload
        .map { it?.prompts?.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun download(track: Track) {
        downloadsScope.launch { downloadRepository.download(listOf(track)) }
    }

    fun download(tracks: List<Track>, group: DownloadGroup) {
        downloadsScope.launch { downloadRepository.download(tracks, group) }
    }

    /**
     * Downloads [tracks] as [group] once nothing stands in the way. Anything that does shows up in
     * [groupDownloadPrompt], to be answered with [confirmGroupDownloadPrompt] or
     * [dismissGroupDownloadPrompt].
     */
    fun requestGroupDownload(tracks: List<Track>, group: DownloadGroup) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val current = downloadRepository.observeStatus().first()
            val toFetch = tracks
                .distinctBy { it.trackHash }
                .filter { current[it.trackHash]?.state != DownloadState.COMPLETED }
            val prompts = downloadPrecheck.prompts(toFetch)
            if (prompts.isEmpty()) {
                download(tracks, group)
            } else {
                pendingGroupDownload.value = PendingGroupDownload(tracks, group, prompts)
            }
        }
    }

    fun confirmGroupDownloadPrompt() {
        val pending = pendingGroupDownload.value ?: return
        val remaining = pending.prompts.drop(1)
        when {
            pending.prompts.first() is GroupDownloadPrompt.NotEnoughStorage ->
                pendingGroupDownload.value = null

            remaining.isEmpty() -> {
                pendingGroupDownload.value = null
                download(pending.tracks, pending.group)
            }

            else -> pendingGroupDownload.update { it?.copy(prompts = remaining) }
        }
    }

    fun dismissGroupDownloadPrompt() {
        pendingGroupDownload.value = null
    }

    fun remove(trackHash: String) {
        downloadsScope.launch { downloadRepository.remove(trackHash) }
    }

    /** Stops what is still downloading in the group; finished tracks stay and it can be resumed. */
    fun stopGroup(groupId: String) {
        downloadsScope.launch { downloadRepository.stopGroup(groupId) }
    }

    fun resumeGroup(groupId: String) {
        downloadsScope.launch { downloadRepository.resumeGroup(groupId) }
    }

    /** Replaces the download with a better copy, where the quality setting now allows one. */
    fun upgradeQuality(trackHash: String) {
        downloadsScope.launch { downloadRepository.upgradeQuality(listOf(trackHash)) }
    }

    /** Discards what the group still owes: tracks on their way, stopped or failed. Finished ones stay. */
    fun cancelPending(groupId: String) {
        downloadsScope.launch { downloadRepository.cancelPending(groupId) }
    }

    fun removeGroup(groupId: String) {
        downloadsScope.launch { downloadRepository.removeGroup(groupId) }
    }

    private data class PendingGroupDownload(
        val tracks: List<Track>,
        val group: DownloadGroup,
        val prompts: List<GroupDownloadPrompt>
    )
}

/** The menu item to offer for a track in this download state. */
fun DownloadStatus?.toMenuOption(): TrackDownloadOption = when (this?.state) {
    null, DownloadState.FAILED, DownloadState.NOT_DOWNLOADED -> TrackDownloadOption.Download
    DownloadState.PAUSED -> TrackDownloadOption.ResumeDownload
    DownloadState.COMPLETED -> TrackDownloadOption.RemoveDownload
    DownloadState.QUEUED, DownloadState.DOWNLOADING -> TrackDownloadOption.CancelDownload
}

/**
 * The state of the download control for the group [groupId]. It is measured over the tracks the
 * group was downloaded with, so a group that was never downloaded is not downloaded even when
 * some of its tracks are there for another reason.
 */
fun groupDownloadStatus(
    groupId: String,
    groups: Map<String, DownloadGroup>,
    statuses: Map<String, DownloadStatus>
): DownloadGroupStatus = downloadGroupStatus(groups[groupId]?.trackHashes.orEmpty(), statuses)

/** How many tracks of the group [groupId] are on the device, and how many tracks it has. */
fun groupDownloadCounts(
    groupId: String,
    groups: Map<String, DownloadGroup>,
    statuses: Map<String, DownloadStatus>
): Pair<Int, Int> {
    val hashes = groups[groupId]?.trackHashes.orEmpty()
    return hashes.count { statuses[it]?.state == DownloadState.COMPLETED } to hashes.size
}

/** Whether some of the group [groupId] is on its way, paused or failed, i.e. there is something to cancel. */
fun groupHasPending(
    groupId: String,
    groups: Map<String, DownloadGroup>,
    statuses: Map<String, DownloadStatus>
): Boolean = groups[groupId]?.trackHashes.orEmpty().any { hash ->
    statuses[hash]?.state?.let(DownloadBookkeeping::isPending) == true
}
