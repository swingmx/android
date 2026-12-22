package com.android.swingmusic.folder

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.folder.presentation.viewmodel.offlineFolderContent
import com.android.swingmusic.folder.presentation.viewmodel.offlineNavFolders
import com.android.swingmusic.folder.presentation.viewmodel.offlineRootPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineFolderBrowsingTest {

    private fun track(folder: String, name: String) = Track(
        album = "Album",
        albumTrackArtists = emptyList(),
        albumHash = "album",
        trackArtists = emptyList(),
        bitrate = 320,
        duration = 200,
        filepath = "${folder.trimEnd('/')}/$name.mp3",
        folder = folder,
        image = "$name.webp",
        isFavorite = false,
        title = name,
        trackHash = "${folder.trimEnd('/')}/$name",
        disc = 1,
        trackNumber = 1
    )

    @Test
    fun `no downloads have no root`() {
        assertNull(offlineRootPath(emptyList()))
    }

    @Test
    fun `the root is the deepest folder all downloads share`() {
        val root = offlineRootPath(listOf("/music/Albums/A", "/music/Albums/B", "/music/Downloads/Tracks"))

        assertEquals("/music", root)
    }

    @Test
    fun `a single folder is listed itself`() {
        val tracks = listOf(track("/music/Albums/A", "one"), track("/music/Albums/A", "two"))

        val root = offlineRootPath(tracks.map { it.folder })
        val content = offlineFolderContent(root!!, tracks)

        assertEquals("/music/Albums", root)
        assertEquals(listOf("/music/Albums/A"), content.folders.map { it.path })
        assertEquals(2, content.folders.single().trackCount)
        assertTrue(content.tracks.isEmpty())
    }

    @Test
    fun `a shared folder that holds tracks itself is listed rather than opened`() {
        val root = offlineRootPath(listOf("/music/Albums", "/music/Albums/A"))

        assertEquals("/music", root)
    }

    @Test
    fun `different top level folders meet at the filesystem root`() {
        val tracks = listOf(track("/music/Rock", "a"), track("/mnt/usb/Jazz", "b"))

        val root = offlineRootPath(tracks.map { it.folder })
        val content = offlineFolderContent(root!!, tracks)

        assertEquals("/", root)
        assertEquals(listOf("/mnt", "/music"), content.folders.map { it.path })
    }

    @Test
    fun `trailing slashes make no difference`() {
        val tracks = listOf(track("/music/Albums/A/", "one"), track("/music/Albums/A", "two"), track("/music/Albums/B/", "x"))

        assertEquals("/music/Albums", offlineRootPath(tracks.map { it.folder }))
        assertEquals(
            listOf("one", "two"),
            offlineFolderContent("/music/Albums/A/", tracks).tracks.map { it.title }
        )
    }

    @Test
    fun `paths without a leading slash stay that way`() {
        val tracks = listOf(track("C:/Music/Rock", "a"), track("C:/Music/Jazz", "b"))

        val root = offlineRootPath(tracks.map { it.folder })

        assertEquals("C:/Music", root)
        assertEquals(listOf("C:/Music/Jazz", "C:/Music/Rock"), offlineFolderContent(root!!, tracks).folders.map { it.path })
    }

    @Test
    fun `a folder shows its own tracks and the subfolders that hold downloads`() {
        val tracks = listOf(
            track("/music/Albums", "loose"),
            track("/music/Albums/B", "b1"),
            track("/music/Albums/a", "a2"),
            track("/music/Albums/a", "a1"),
            track("/music/Albums/a/Disc 1", "d1"),
            track("/music/Albums/a/Disc 2", "d2"),
            track("/music/Albumsque", "other"),
            track("/music/Downloads/Tracks", "elsewhere")
        )

        val content = offlineFolderContent("/music/Albums", tracks)

        assertEquals(listOf("loose"), content.tracks.map { it.title })
        assertEquals(listOf("a", "B"), content.folders.map { it.name })
        assertEquals(listOf("/music/Albums/a", "/music/Albums/B"), content.folders.map { it.path })
        assertEquals(listOf(2, 1), content.folders.map { it.trackCount })
        assertEquals(listOf(2, 0), content.folders.map { it.folderCount })
    }

    @Test
    fun `a folder that only leads to downloads deeper down counts its subfolders`() {
        val content = offlineFolderContent("/music", listOf(track("/music/Downloads/Tracks", "t")))

        val folder = content.folders.single()
        assertEquals("Downloads", folder.name)
        assertEquals(0, folder.trackCount)
        assertEquals(1, folder.folderCount)
    }

    @Test
    fun `tracks in a folder are ordered by file`() {
        val tracks = listOf(track("/music/A", "02 b"), track("/music/A", "01 a"), track("/music/A", "03 c"))

        assertEquals(listOf("01 a", "02 b", "03 c"), offlineFolderContent("/music/A", tracks).tracks.map { it.title })
    }

    @Test
    fun `a folder without downloads is empty`() {
        val content = offlineFolderContent("/music/Other", listOf(track("/music/A", "a")))

        assertTrue(content.isEmpty)
    }

    @Test
    fun `the way to a folder starts below the root`() {
        val folders = offlineNavFolders("/music", "/music/Albums/A/")

        assertEquals(listOf("Albums", "A"), folders.map { it.name })
        assertEquals(listOf("/music/Albums", "/music/Albums/A"), folders.map { it.path })
    }

    @Test
    fun `a folder outside the root is reached directly`() {
        assertEquals(listOf("/other/Place"), offlineNavFolders("/music", "/other/Place").map { it.path })
        assertEquals(listOf("/other/Place"), offlineNavFolders(null, "/other/Place").map { it.path })
        assertEquals(listOf("/music"), offlineNavFolders("/music", "/music").map { it.path })
    }
}
