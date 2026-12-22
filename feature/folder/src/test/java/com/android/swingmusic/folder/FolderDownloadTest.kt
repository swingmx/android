package com.android.swingmusic.folder

import com.android.swingmusic.core.domain.model.Folder
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.folder.presentation.viewmodel.fetchAllFolderTracks
import com.android.swingmusic.folder.presentation.viewmodel.folderDownloadGroup
import com.android.swingmusic.folder.presentation.viewmodel.folderDownloadGroupId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderDownloadTest {

    private fun track(hash: String, image: String = "$hash.webp") = Track(
        album = "Album",
        albumTrackArtists = emptyList(),
        albumHash = "album",
        trackArtists = emptyList(),
        bitrate = 320,
        duration = 200,
        filepath = "/music/$hash.mp3",
        folder = "/music",
        image = image,
        isFavorite = false,
        title = hash,
        trackHash = hash,
        disc = 1,
        trackNumber = 1
    )

    private fun folder(path: String, name: String = "Rock") =
        Folder(path = path, name = name, trackCount = 0, folderCount = 0, isSym = false)

    @Test
    fun `fetches page after page until an empty one`() = runTest {
        val server = (1..7).map { track("t$it") }
        val requests = mutableListOf<Pair<Int, Int>>()

        val tracks = fetchAllFolderTracks(pageSize = 3) { start, limit ->
            requests += start to limit
            server.drop(start).take(limit)
        }

        assertEquals(server, tracks)
        assertEquals(listOf(0 to 3, 3 to 3, 6 to 3, 7 to 3), requests)
    }

    @Test
    fun `a folder without tracks gives an empty list`() = runTest {
        assertEquals(emptyList<Track>(), fetchAllFolderTracks { _, _ -> emptyList() })
    }

    @Test
    fun `a page that fails fails the whole fetch`() = runTest {
        val tracks = fetchAllFolderTracks(pageSize = 2) { start, _ ->
            if (start == 0) listOf(track("a"), track("b")) else null
        }

        assertNull(tracks)
    }

    @Test
    fun `stops when the server keeps sending the same page`() = runTest {
        var requests = 0

        val tracks = fetchAllFolderTracks(pageSize = 2) { _, _ ->
            requests++
            listOf(track("a"), track("b"))
        }

        assertEquals(listOf("a", "b"), tracks?.map { it.trackHash })
        assertEquals(2, requests)
    }

    @Test
    fun `a folder is one download with or without a trailing slash`() {
        assertEquals(folderDownloadGroupId("/music/Rock"), folderDownloadGroupId("/music/Rock/"))
        assertEquals("folder:/music/Rock", folderDownloadGroupId("/music/Rock/"))
    }

    @Test
    fun `the group is named after the folder and shows its first track`() {
        val group = folderDownloadGroup(folder("/music/Rock/"), listOf(track("a", "a.webp"), track("b")))

        assertEquals("folder:/music/Rock", group.id)
        assertEquals(DownloadGroupKind.FOLDER, group.kind)
        assertEquals("Rock", group.name)
        assertEquals("a.webp", group.image)
    }

    @Test
    fun `a folder without a name is named after the end of its path`() {
        val group = folderDownloadGroup(folder("/music/Jazz/", name = ""), listOf(track("a")))

        assertEquals("Jazz", group.name)
    }
}
