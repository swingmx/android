package com.android.swingmusic.downloads

import com.android.swingmusic.downloads.data.OfflineImageStore
import com.android.swingmusic.downloads.data.PendingPlayQueue
import com.android.swingmusic.downloads.data.PendingPlayQueue.Outcome
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PendingPlayOutcomeTest {

    @Test
    fun `a play that went through is sent`() {
        assertEquals(Outcome.SENT, PendingPlayQueue.outcome(null))
    }

    @Test
    fun `no connection is retried later`() {
        assertEquals(Outcome.RETRY_LATER, PendingPlayQueue.outcome(IOException("offline")))
    }

    @Test
    fun `plays the server refuses are dropped so they don't block the rest`() {
        assertEquals(Outcome.DROPPED, PendingPlayQueue.outcome(400))
        assertEquals(Outcome.DROPPED, PendingPlayQueue.outcome(404))
        assertEquals(Outcome.DROPPED, PendingPlayQueue.outcome(422))
    }

    @Test
    fun `timeouts, rate limits, auth and server errors are retried later`() {
        listOf(401, 408, 429, 500, 502, 503).forEach {
            assertEquals("HTTP $it", Outcome.RETRY_LATER, PendingPlayQueue.outcome(it))
        }
    }

    @Test
    fun `track artwork paths drop the query and cover every size shown`() {
        assertEquals(
            listOf("img/thumbnail/a.webp", "img/thumbnail/small/a.webp", "img/thumbnail/medium/a.webp"),
            OfflineImageStore.trackImagePaths("a.webp?pathhash=123")
        )
        assertTrue(OfflineImageStore.trackImagePaths("").isEmpty())
    }

    @Test
    fun `group artwork paths depend on the kind of group`() {
        assertEquals(listOf("img/playlist/p.webp"), OfflineImageStore.groupImagePaths(DownloadGroupKind.PLAYLIST, "p.webp"))
        assertEquals(3, OfflineImageStore.groupImagePaths(DownloadGroupKind.ARTIST, "x.webp").size)
        assertEquals(
            OfflineImageStore.trackImagePaths("al.webp"),
            OfflineImageStore.groupImagePaths(DownloadGroupKind.ALBUM, "al.webp?pathhash=1")
        )
    }
}
