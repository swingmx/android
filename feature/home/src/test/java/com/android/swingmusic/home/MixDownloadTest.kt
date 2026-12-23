package com.android.swingmusic.home

import com.android.swingmusic.core.domain.model.Mix
import com.android.swingmusic.core.domain.model.MixImage
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.downloads.domain.DownloadGroupStatus
import com.android.swingmusic.home.presentation.state.HomeUiState
import com.android.swingmusic.home.presentation.state.toDownloadGroup
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

class MixDownloadTest {

    private val mix = Mix(
        id = "m1",
        title = "Juice WRLD Radio",
        description = "Featuring Juice WRLD and more",
        sourceHash = "juice",
        ogSourceHash = "juice-og",
        type = "artist",
        image = "m1.webp",
        color = "rgb(168, 116, 58)",
        images = listOf(MixImage("a.webp", true), MixImage("b.webp", false)),
        trackCount = 40
    )

    @Test
    fun `a mix is downloaded under its id with its cover and itself as the snapshot`() {
        val group = mix.toDownloadGroup()

        assertEquals("mix:m1", group.id)
        assertEquals(DownloadGroupKind.MIX, group.kind)
        assertEquals("Juice WRLD Radio", group.name)
        assertEquals("m1.webp", group.image)
        assertEquals(mix, Gson().fromJson(group.snapshot, Mix::class.java))
    }

    @Test
    fun `a mix without a cover has no image and still round trips`() {
        val coverless = mix.copy(image = null, color = null)
        val group = coverless.toDownloadGroup()

        assertEquals("", group.image)
        assertEquals(coverless, Gson().fromJson(group.snapshot, Mix::class.java))
    }

    @Test
    fun `a card shows its mix's download, or a spinner while its tracks are fetched`() {
        val state = HomeUiState(mixDownloads = mapOf("mix:m1" to DownloadGroupStatus.Downloaded))

        assertEquals(DownloadGroupStatus.Downloaded, state.mixDownloadStatus(mix))
        assertEquals(DownloadGroupStatus.NotDownloaded, state.mixDownloadStatus(mix.copy(id = "m2")))
        assertEquals(
            DownloadGroupStatus.InProgress(null),
            state.copy(preparingMixDownloadId = "m1").mixDownloadStatus(mix)
        )
    }
}
