package com.android.swingmusic.downloads

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGuard
import com.android.swingmusic.downloads.domain.GroupDownloadPrompt
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadGuardTest {

    private val mb = 1024L * 1024
    private val gb = 1024 * mb

    private fun track(bitrate: Int, duration: Int) = Track(
        album = "Album",
        albumTrackArtists = emptyList(),
        albumHash = "album",
        trackArtists = emptyList(),
        bitrate = bitrate,
        duration = duration,
        filepath = "/music/track.mp3",
        folder = "/music",
        image = "track.webp",
        isFavorite = false,
        title = "Track",
        trackHash = "track",
        disc = 1,
        trackNumber = 1
    )

    private fun prompts(
        trackCount: Int = 10,
        estimatedBytes: Long = 100 * mb,
        freeBytes: Long = 10 * gb,
        metered: Boolean = false,
        wifiOnly: Boolean = false
    ) = DownloadGuard.prompts(trackCount, estimatedBytes, freeBytes, metered, wifiOnly)

    @Test
    fun `size is bitrate times duration`() {
        val tracks = listOf(track(bitrate = 320, duration = 200), track(bitrate = 128, duration = 60))
        assertEquals(320L * 1000 / 8 * 200 + 128L * 1000 / 8 * 60, DownloadGuard.estimatedBytes(tracks))
    }

    @Test
    fun `tracks that will be transcoded count at the chosen bitrate`() {
        val tracks = listOf(track(bitrate = 1500, duration = 100), track(bitrate = 128, duration = 100))
        assertEquals(
            192L * 1000 / 8 * 100 + 128L * 1000 / 8 * 100,
            DownloadGuard.estimatedBytes(tracks, quality = "192", canTranscode = true)
        )
        assertEquals(
            DownloadGuard.estimatedBytes(tracks),
            DownloadGuard.estimatedBytes(tracks, quality = "192", canTranscode = false)
        )
    }

    @Test
    fun `size ignores tracks without a bitrate or duration and doesn't overflow`() {
        assertEquals(0, DownloadGuard.estimatedBytes(listOf(track(0, 200), track(320, 0), track(-1, 200))))
        val lossless = List(5_000) { track(bitrate = 9_216, duration = 3_600) }
        assertEquals(5_000L * 9_216 * 1000 / 8 * 3_600, DownloadGuard.estimatedBytes(lossless))
    }

    @Test
    fun `an ordinary download on Wi-Fi asks nothing`() {
        assertEquals(emptyList<GroupDownloadPrompt>(), prompts())
    }

    @Test
    fun `nothing to fetch asks nothing even with a full disk`() {
        assertEquals(emptyList<GroupDownloadPrompt>(), prompts(trackCount = 0, estimatedBytes = 0, freeBytes = 0))
    }

    @Test
    fun `more than 200 tracks asks first`() {
        assertEquals(emptyList<GroupDownloadPrompt>(), prompts(trackCount = 200))
        assertEquals(
            listOf(GroupDownloadPrompt.LargeDownload(201, 100 * mb)),
            prompts(trackCount = 201)
        )
    }

    @Test
    fun `more than 2 GB asks first`() {
        assertEquals(emptyList<GroupDownloadPrompt>(), prompts(estimatedBytes = 2 * gb))
        assertEquals(
            listOf(GroupDownloadPrompt.LargeDownload(10, 2 * gb + 1)),
            prompts(estimatedBytes = 2 * gb + 1)
        )
    }

    @Test
    fun `mobile data asks unless downloads wait for Wi-Fi`() {
        assertEquals(listOf(GroupDownloadPrompt.MobileData), prompts(metered = true))
        assertEquals(emptyList<GroupDownloadPrompt>(), prompts(metered = true, wifiOnly = true))
    }

    @Test
    fun `a large download on mobile data asks about size, then data`() {
        assertEquals(
            listOf(GroupDownloadPrompt.LargeDownload(300, 100 * mb), GroupDownloadPrompt.MobileData),
            prompts(trackCount = 300, metered = true)
        )
    }

    @Test
    fun `leaving under 500 MB free refuses and asks nothing else`() {
        assertEquals(
            listOf(GroupDownloadPrompt.NotEnoughStorage(100 * mb, 599 * mb)),
            prompts(trackCount = 300, freeBytes = 599 * mb, metered = true)
        )
        assertEquals(emptyList<GroupDownloadPrompt>(), prompts(freeBytes = 600 * mb))
    }
}
