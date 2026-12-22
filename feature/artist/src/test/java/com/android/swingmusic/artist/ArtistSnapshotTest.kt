package com.android.swingmusic.artist

import com.android.swingmusic.artist.presentation.state.ArtistSnapshot
import com.android.swingmusic.core.domain.model.Album
import com.android.swingmusic.core.domain.model.AlbumsAndAppearances
import com.android.swingmusic.core.domain.model.ArtistExpanded
import com.android.swingmusic.core.domain.model.ArtistInfo
import com.android.swingmusic.core.domain.model.Genre
import com.android.swingmusic.core.domain.model.Listening
import com.android.swingmusic.core.domain.model.StatItem
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistSnapshotTest {

    private val album = Album(
        albumArtists = emptyList(),
        albumHash = "lnd",
        colors = listOf("rgb(1, 2, 3)"),
        createdDate = 1.0,
        date = 2020,
        helpText = "",
        image = "lnd.webp",
        title = "Legends Never Die",
        versions = listOf("deluxe")
    )

    private val track = Track(
        album = "Legends Never Die",
        albumTrackArtists = emptyList(),
        albumHash = "lnd",
        trackArtists = emptyList(),
        bitrate = 320,
        duration = 200,
        filepath = "/music/a.mp3",
        folder = "/music",
        image = "lnd.webp",
        isFavorite = false,
        title = "Wishing Well",
        trackHash = "wishing",
        disc = 1,
        trackNumber = 9
    )

    private val info = ArtistInfo(
        albumsAndAppearances = AlbumsAndAppearances(
            albums = listOf(album),
            appearances = listOf(album.copy(albumHash = "feat")),
            artistName = "Juice WRLD",
            compilations = emptyList(),
            singlesAndEps = listOf(album.copy(albumHash = "single"))
        ),
        artist = ArtistExpanded(
            albumCount = 3,
            artistHash = "juice",
            color = "rgb(168, 116, 58)",
            duration = 4200,
            genres = listOf(Genre(genreHash = "rap", name = "Rap")),
            image = "juice.webp",
            isFavorite = true,
            name = "Juice WRLD",
            trackCount = 42
        ),
        tracks = listOf(track),
        stats = listOf(StatItem(type = "toptrack", value = "1", text = "Top track", image = null)),
        listening = Listening(
            playDuration = 10,
            playCount = 2,
            lastPlayedAgo = null,
            rank = null,
            topAlbum = null,
            topTrack = null
        )
    )

    @Test
    fun `the page survives being saved, without its tracks and stats`() {
        val restored = ArtistSnapshot.decode(ArtistSnapshot.encode(info))

        assertEquals(info.copy(tracks = emptyList(), stats = emptyList(), listening = null), restored)
    }

    @Test
    fun `text that is not a saved page is rejected`() {
        assertNull(ArtistSnapshot.decode("not json"))
        assertNull(ArtistSnapshot.decode(""))
        assertNull(ArtistSnapshot.decode("{}"))
        assertNull(ArtistSnapshot.decode("""{"artist":{"artistHash":"juice"},"albumsAndAppearances":{}}"""))
    }

    @Test
    fun `the download is the artist's, with their portrait and page`() {
        val group = ArtistSnapshot.group(info)

        assertEquals("artist:juice", group.id)
        assertEquals(DownloadGroupKind.ARTIST, group.kind)
        assertEquals("Juice WRLD", group.name)
        assertEquals("juice.webp", group.image)
        assertEquals(ArtistSnapshot.encode(info), group.snapshot)
    }
}
