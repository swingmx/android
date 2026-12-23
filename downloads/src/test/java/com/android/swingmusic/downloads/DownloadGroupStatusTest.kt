package com.android.swingmusic.downloads

import com.android.swingmusic.core.domain.util.TrackDownloadOption
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.domain.asGroupStatus
import com.android.swingmusic.downloads.domain.downloadGroupStatus
import com.android.swingmusic.downloads.presentation.groupDownloadCounts
import com.android.swingmusic.downloads.presentation.toMenuOption
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadGroupStatusTest {

    private val completed = DownloadStatus(DownloadState.COMPLETED)
    private val queued = DownloadStatus(DownloadState.QUEUED)
    private val failed = DownloadStatus(DownloadState.FAILED)

    private fun downloading(progress: Float?) = DownloadStatus(DownloadState.DOWNLOADING, progress)

    @Test
    fun `no tracks are not downloaded`() {
        assertEquals(DownloadGroupStatus.NotDownloaded, downloadGroupStatus(emptyList(), mapOf("a" to completed)))
    }

    @Test
    fun `tracks without a status are not downloaded`() {
        assertEquals(DownloadGroupStatus.NotDownloaded, downloadGroupStatus(listOf("a", "b"), emptyMap()))
    }

    @Test
    fun `a member that isn't downloaded makes the group partly downloaded`() {
        val statuses = mapOf("a" to completed, "b" to DownloadStatus(DownloadState.NOT_DOWNLOADED))
        assertEquals(
            DownloadGroupStatus.Partial(.5F, completedCount = 1, totalCount = 2, failedCount = 0),
            downloadGroupStatus(listOf("a", "b"), statuses)
        )
    }

    @Test
    fun `only members that aren't downloaded is not downloaded`() {
        val statuses = mapOf("a" to DownloadStatus(DownloadState.NOT_DOWNLOADED))
        assertEquals(DownloadGroupStatus.NotDownloaded, downloadGroupStatus(listOf("a"), statuses))
        assertEquals(TrackDownloadOption.Download, statuses["a"].toMenuOption())
    }

    @Test
    fun `every track completed is downloaded`() {
        val statuses = mapOf("a" to completed, "b" to completed, "other" to queued)
        assertEquals(DownloadGroupStatus.Downloaded, downloadGroupStatus(listOf("a", "b"), statuses))
    }

    @Test
    fun `some completed and nothing running is partly downloaded`() {
        assertEquals(
            DownloadGroupStatus.Partial(progress = 0.5f, completedCount = 1, totalCount = 2, failedCount = 0),
            downloadGroupStatus(listOf("a", "b"), mapOf("a" to completed))
        )
    }

    @Test
    fun `progress counts completed tracks and the progress of running ones`() {
        val statuses = mapOf("a" to completed, "b" to downloading(0.5f), "c" to queued)
        assertEquals(
            DownloadGroupStatus.InProgress(0.375f),
            downloadGroupStatus(listOf("a", "b", "c", "d"), statuses)
        )
    }

    @Test
    fun `a stopped group is partly downloaded and keeps its progress`() {
        val statuses = mapOf("a" to completed, "b" to DownloadStatus(DownloadState.PAUSED, 0.5f))
        assertEquals(
            DownloadGroupStatus.Partial(progress = 0.75f, completedCount = 1, totalCount = 2, failedCount = 0),
            downloadGroupStatus(listOf("a", "b"), statuses)
        )
    }

    @Test
    fun `a stopped track next to a running one is still in progress`() {
        val statuses = mapOf(
            "a" to DownloadStatus(DownloadState.PAUSED, 0.5f),
            "b" to DownloadStatus(DownloadState.DOWNLOADING, 0.5f)
        )
        assertEquals(DownloadGroupStatus.InProgress(0.5f), downloadGroupStatus(listOf("a", "b"), statuses))
    }

    @Test
    fun `a stopped single track is partly downloaded`() {
        assertEquals(
            DownloadGroupStatus.Partial(progress = 0.4f, completedCount = 0, totalCount = 1, failedCount = 0),
            DownloadStatus(DownloadState.PAUSED, 0.4f).asGroupStatus()
        )
    }

    @Test
    fun `progress is unknown until something is measured`() {
        val statuses = mapOf("a" to queued, "b" to downloading(null))
        assertEquals(DownloadGroupStatus.InProgress(null), downloadGroupStatus(listOf("a", "b"), statuses))
    }

    @Test
    fun `in progress wins over failed tracks`() {
        val statuses = mapOf("a" to failed, "b" to downloading(0.5f))
        assertEquals(DownloadGroupStatus.InProgress(0.25f), downloadGroupStatus(listOf("a", "b"), statuses))
    }

    @Test
    fun `failed tracks next to finished ones make the group partly downloaded`() {
        val statuses = mapOf("a" to completed, "b" to failed, "c" to failed)
        assertEquals(
            DownloadGroupStatus.Partial(progress = 1f / 3, completedCount = 1, totalCount = 3, failedCount = 2),
            downloadGroupStatus(listOf("a", "b", "c"), statuses)
        )
    }

    @Test
    fun `only failed tracks are reported for retry`() {
        val statuses = mapOf("a" to failed, "b" to failed)
        assertEquals(DownloadGroupStatus.Failed(2), downloadGroupStatus(listOf("a", "b"), statuses))
    }

    @Test
    fun `out of range progress is clamped`() {
        assertEquals(
            DownloadGroupStatus.InProgress(1f),
            downloadGroupStatus(listOf("a"), mapOf("a" to downloading(1.4f)))
        )
    }

    @Test
    fun `a single track maps to the same terms`() {
        val none: DownloadStatus? = null
        assertEquals(DownloadGroupStatus.NotDownloaded, none.asGroupStatus())
        assertEquals(DownloadGroupStatus.Downloaded, completed.asGroupStatus())
        assertEquals(DownloadGroupStatus.Failed(1), failed.asGroupStatus())
        assertEquals(DownloadGroupStatus.InProgress(null), queued.asGroupStatus())
        assertEquals(DownloadGroupStatus.InProgress(0.3f), downloading(0.3f).asGroupStatus())
    }

    @Test
    fun `a track's menu offers what fits its download`() {
        val none: DownloadStatus? = null
        assertEquals(TrackDownloadOption.Download, none.toMenuOption())
        assertEquals(TrackDownloadOption.Download, failed.toMenuOption())
        assertEquals(TrackDownloadOption.ResumeDownload, DownloadStatus(DownloadState.PAUSED, 0.4f).toMenuOption())
        assertEquals(TrackDownloadOption.CancelDownload, queued.toMenuOption())
        assertEquals(TrackDownloadOption.CancelDownload, downloading(0.3f).toMenuOption())
        assertEquals(TrackDownloadOption.RemoveDownload, completed.toMenuOption())
    }

    @Test
    fun `a group counts its finished tracks out of all it was downloaded with`() {
        val group = DownloadGroup("album:x", DownloadGroupKind.ALBUM, "x", "", listOf("a", "b", "c"))
        val statuses = mapOf("a" to completed, "b" to downloading(0.5f), "z" to completed)

        assertEquals(1 to 3, groupDownloadCounts(group.id, mapOf(group.id to group), statuses))
        assertEquals(0 to 0, groupDownloadCounts("album:y", mapOf(group.id to group), statuses))
    }
}
