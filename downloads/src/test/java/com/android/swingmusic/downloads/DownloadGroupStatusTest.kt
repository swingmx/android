package com.android.swingmusic.downloads

import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.android.swingmusic.downloads.domain.DownloadState
import com.android.swingmusic.downloads.domain.DownloadStatus
import com.android.swingmusic.downloads.domain.asGroupStatus
import com.android.swingmusic.downloads.domain.downloadGroupStatus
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
    fun `every track completed is downloaded`() {
        val statuses = mapOf("a" to completed, "b" to completed, "other" to queued)
        assertEquals(DownloadGroupStatus.Downloaded, downloadGroupStatus(listOf("a", "b"), statuses))
    }

    @Test
    fun `some completed and nothing running is not downloaded`() {
        assertEquals(
            DownloadGroupStatus.NotDownloaded,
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
    fun `paused tracks keep the group in progress`() {
        val statuses = mapOf("a" to completed, "b" to DownloadStatus(DownloadState.PAUSED, 0.5f))
        assertEquals(DownloadGroupStatus.InProgress(0.75f), downloadGroupStatus(listOf("a", "b"), statuses))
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
    fun `failed tracks with nothing running are reported for retry`() {
        val statuses = mapOf("a" to completed, "b" to failed, "c" to failed)
        assertEquals(DownloadGroupStatus.Failed(2), downloadGroupStatus(listOf("a", "b", "c"), statuses))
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
}
