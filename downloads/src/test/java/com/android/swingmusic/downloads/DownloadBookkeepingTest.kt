package com.android.swingmusic.downloads

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.data.DownloadOwnerProvider
import com.android.swingmusic.downloads.data.DownloadIdParts
import com.android.swingmusic.downloads.data.downloadId
import com.android.swingmusic.downloads.data.parseDownloadId
import com.android.swingmusic.downloads.domain.DownloadBookkeeping
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadBookkeepingTest {

    private fun track(hash: String, disc: Int = 1, number: Int = 0) = Track(
        album = "Album",
        albumTrackArtists = emptyList(),
        albumHash = "album",
        trackArtists = emptyList(),
        bitrate = 320,
        duration = 180,
        filepath = "/music/$hash.mp3",
        folder = "/music",
        image = "$hash.webp",
        isFavorite = false,
        title = hash,
        trackHash = hash,
        disc = disc,
        trackNumber = number
    )

    @Test
    fun `removing a group deletes only the tracks nothing else keeps`() {
        val deleted = DownloadBookkeeping.tracksToDelete(
            removedTrackHashes = listOf("a", "b", "c", "d"),
            remainingGroups = listOf(listOf("b", "x")),
            pinned = setOf("c")
        )
        assertEquals(listOf("a", "d"), deleted)
    }

    @Test
    fun `removing the only group deletes all its tracks once each`() {
        val deleted = DownloadBookkeeping.tracksToDelete(
            removedTrackHashes = listOf("a", "a", "b"),
            remainingGroups = emptyList(),
            pinned = emptySet()
        )
        assertEquals(listOf("a", "b"), deleted)
    }

    @Test
    fun `a track downloaded on its own stays when its album is removed`() {
        val deleted = DownloadBookkeeping.tracksToDelete(
            removedTrackHashes = listOf("single"),
            remainingGroups = emptyList(),
            pinned = setOf("single")
        )
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun `unpinning a track deletes it only when no group contains it`() {
        assertTrue(DownloadBookkeeping.deleteWhenUnpinned("a", listOf(listOf("b"))))
        assertFalse(DownloadBookkeeping.deleteWhenUnpinned("a", listOf(listOf("b"), listOf("a"))))
        assertTrue(DownloadBookkeeping.deleteWhenUnpinned("a", emptyList()))
    }

    @Test
    fun `only new, failed and not downloaded tracks start a download`() {
        assertTrue(DownloadBookkeeping.needsStart(null))
        assertTrue(DownloadBookkeeping.needsStart(DownloadState.NOT_DOWNLOADED))
        assertTrue(DownloadBookkeeping.needsStart(DownloadState.FAILED))
        assertFalse(DownloadBookkeeping.needsStart(DownloadState.QUEUED))
        assertFalse(DownloadBookkeeping.needsStart(DownloadState.DOWNLOADING))
        assertFalse(DownloadBookkeeping.needsStart(DownloadState.PAUSED))
        assertFalse(DownloadBookkeeping.needsStart(DownloadState.COMPLETED))
    }

    @Test
    fun `anything owed counts as pending, what is done or set aside does not`() {
        assertTrue(DownloadBookkeeping.isPending(DownloadState.QUEUED))
        assertTrue(DownloadBookkeeping.isPending(DownloadState.DOWNLOADING))
        assertTrue(DownloadBookkeeping.isPending(DownloadState.PAUSED))
        assertTrue(DownloadBookkeeping.isPending(DownloadState.FAILED))
        assertFalse(DownloadBookkeeping.isPending(DownloadState.COMPLETED))
        assertFalse(DownloadBookkeeping.isPending(DownloadState.NOT_DOWNLOADED))
    }

    @Test
    fun `an album is ordered by disc then track number`() {
        val group = DownloadGroup("album:x", DownloadGroupKind.ALBUM, "X", "", listOf("c", "a", "b"))
        val tracks = listOf(track("a", disc = 2, number = 1), track("b", disc = 1, number = 2), track("c", disc = 1, number = 1))
        assertEquals(listOf("c", "b", "a"), DownloadBookkeeping.ordered(tracks, group).map { it.trackHash })
    }

    @Test
    fun `other groups keep their saved order and skip tracks outside the group`() {
        val group = DownloadGroup("playlist:1", DownloadGroupKind.PLAYLIST, "P", "", listOf("c", "a", "b"))
        val tracks = listOf(track("a"), track("b"), track("c"), track("other"))
        assertEquals(listOf("c", "a", "b"), DownloadBookkeeping.ordered(tracks, group).map { it.trackHash })
    }

    @Test
    fun `sync finds what the server added and removed`() {
        val diff = DownloadBookkeeping.syncDiff(server = listOf("a", "c", "d", "d"), local = listOf("a", "b"))
        assertEquals(listOf("c", "d"), diff.added)
        assertEquals(listOf("b"), diff.removed)
    }

    @Test
    fun `sync of an unchanged group changes nothing`() {
        val diff = DownloadBookkeeping.syncDiff(server = listOf("a", "b"), local = listOf("b", "a"))
        assertTrue(diff.added.isEmpty())
        assertTrue(diff.removed.isEmpty())
    }

    @Test
    fun `owners differ by server and by user`() {
        val one = DownloadOwnerProvider.ownerId("https://a.example/", 1)
        assertEquals(one, DownloadOwnerProvider.ownerId("https://a.example/", 1))
        assertNotEquals(one, DownloadOwnerProvider.ownerId("https://a.example/", 2))
        assertNotEquals(one, DownloadOwnerProvider.ownerId("https://b.example/", 1))
        assertEquals(16, one.length)
    }

    @Test
    fun `download ids round trip and foreign ids are rejected`() {
        assertEquals(DownloadIdParts("owner", "hash", "original"), parseDownloadId(downloadId("owner", "hash")))
        assertEquals(DownloadIdParts("owner", "hash", "192"), parseDownloadId(downloadId("owner", "hash", "192")))
        assertEquals("owner:hash", downloadId("owner", "hash"))
        assertNull(parseDownloadId("owner:hash@"))
        assertNull(parseDownloadId("no-separator"))
        assertNull(parseDownloadId(":hash"))
        assertNull(parseDownloadId("owner:"))
    }

    @Test
    fun `a track is transcoded only when the server can and the file is above the wanted bitrate`() {
        assertEquals("192", DownloadBookkeeping.effectiveQuality("192", canTranscode = true, trackBitrateKbps = 1538))
        assertEquals("original", DownloadBookkeeping.effectiveQuality("192", canTranscode = false, trackBitrateKbps = 1538))
        assertEquals("original", DownloadBookkeeping.effectiveQuality("320", canTranscode = true, trackBitrateKbps = 128))
        assertEquals("original", DownloadBookkeeping.effectiveQuality("320", canTranscode = true, trackBitrateKbps = 320))
        assertEquals("original", DownloadBookkeeping.effectiveQuality("original", canTranscode = true, trackBitrateKbps = 1538))
    }

    @Test
    fun `a download can be upgraded only to something better than what is on the device`() {
        assertEquals("320", DownloadBookkeeping.upgradeTarget("128", "320", canTranscode = true, trackBitrateKbps = 1500))
        assertEquals("original", DownloadBookkeeping.upgradeTarget("128", "original", canTranscode = true, trackBitrateKbps = 1500))
        assertEquals("original", DownloadBookkeeping.upgradeTarget("128", "320", canTranscode = true, trackBitrateKbps = 256))
        assertNull(DownloadBookkeeping.upgradeTarget("320", "128", canTranscode = true, trackBitrateKbps = 1500))
        assertNull(DownloadBookkeeping.upgradeTarget("original", "320", canTranscode = true, trackBitrateKbps = 1500))
        assertNull(DownloadBookkeeping.upgradeTarget("192", "192", canTranscode = true, trackBitrateKbps = 1500))
    }
}
