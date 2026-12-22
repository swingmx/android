package com.android.swingmusic.downloads

import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.model.TrackArtist
import com.android.swingmusic.downloads.domain.DownloadSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSearchTest {

    private fun artist(name: String) =
        TrackArtist(artistHash = "artist-${name.lowercase()}", image = "$name.webp", name = name)

    private fun track(
        title: String,
        artists: List<String> = listOf("Someone"),
        album: String = "Some Album",
        albumArtists: List<String> = artists
    ) = Track(
        album = album,
        albumTrackArtists = albumArtists.map(::artist),
        albumHash = "album-${album.lowercase()}",
        trackArtists = artists.map(::artist),
        bitrate = 320,
        duration = 200,
        filepath = "/music/$title.mp3",
        folder = "/music",
        image = "$album.webp",
        isFavorite = false,
        title = title,
        trackHash = "track-${title.lowercase()}-${artists.joinToString()}",
        disc = 1,
        trackNumber = 1
    )

    private fun titles(query: String, tracks: List<Track>) =
        DownloadSearch.match(query, tracks).map { it.title }

    @Test
    fun `blank query matches nothing`() {
        val tracks = listOf(track("Alive"))

        assertTrue(DownloadSearch.match("", tracks).isEmpty())
        assertTrue(DownloadSearch.match("   ", tracks).isEmpty())
    }

    @Test
    fun `match ignores case`() {
        val tracks = listOf(track("Alive"), track("Chandelier"))

        assertEquals(listOf("Alive"), titles("ALIVE", tracks))
        assertEquals(listOf("Chandelier"), titles("chAnD", tracks))
    }

    @Test
    fun `match ignores accents on either side`() {
        val tracks = listOf(track("Déjà Vu", artists = listOf("Beyoncé")), track("Senorita"))

        assertEquals(listOf("Déjà Vu"), titles("deja vu", tracks))
        assertEquals(listOf("Déjà Vu"), titles("beyonce", tracks))
        assertEquals(listOf("Senorita"), titles("señorita", tracks))
    }

    @Test
    fun `every word must appear somewhere in title artists or album`() {
        val tracks = listOf(
            track("Alive", artists = listOf("Sia"), album = "This Is Acting"),
            track("Alive", artists = listOf("Pearl Jam"), album = "Ten"),
            track("Cheap Thrills", artists = listOf("Sia"), album = "This Is Acting")
        )

        assertEquals(listOf("track-alive-Sia"), DownloadSearch.match("sia alive", tracks).map { it.trackHash })
        assertEquals(listOf("track-alive-Sia"), DownloadSearch.match("  alive   acting ", tracks).map { it.trackHash })
        assertTrue(DownloadSearch.match("sia ten", tracks).isEmpty())
    }

    @Test
    fun `album artists are searched too`() {
        val tracks = listOf(
            track("Intro", artists = listOf("Guest"), albumArtists = listOf("Host"))
        )

        assertEquals(listOf("Intro"), titles("host", tracks))
    }

    @Test
    fun `title matches come before artist matches and album matches last`() {
        val tracks = listOf(
            track("Opener", album = "Alive Sessions"),
            track("Other", artists = listOf("Alive Band")),
            track("Still Alive"),
            track("Alive Again")
        )

        assertEquals(
            listOf("Alive Again", "Still Alive", "Other", "Opener"),
            titles("alive", tracks)
        )
    }

    @Test
    fun `title starting with the whole query beats a title that only contains the words`() {
        val tracks = listOf(
            track("Day One Of Many"),
            track("One Day"),
            track("One Day More")
        )

        assertEquals(listOf("One Day", "One Day More", "Day One Of Many"), titles("one day", tracks))
    }

    @Test
    fun `input order is kept within a rank`() {
        val tracks = listOf(track("Love B"), track("Love A"), track("Love C"))

        assertEquals(listOf("Love B", "Love A", "Love C"), titles("love", tracks))
    }

    @Test
    fun `albums are distinct and in order of first appearance`() {
        val matches = listOf(
            track("One", album = "Second", albumArtists = listOf("Sia")),
            track("Two", album = "First"),
            track("Three", album = "Second", albumArtists = listOf("Sia"))
        )

        val albums = DownloadSearch.albums(matches)

        assertEquals(listOf("album-second", "album-first"), albums.map { it.albumHash })
        assertEquals(listOf("Second", "First"), albums.map { it.title })
        assertEquals("Second.webp", albums.first().image)
        assertEquals(listOf("Sia"), albums.first().albumArtists.map { it.name })
        assertEquals(listOf("artist-sia"), albums.first().albumArtists.map { it.artistHash })
    }

    @Test
    fun `artists are distinct and in order of first appearance`() {
        val matches = listOf(
            track("One", artists = listOf("Sia", "Diplo"), albumArtists = listOf("LSD")),
            track("Two", artists = listOf("Diplo")),
            track("Three", artists = listOf("Labrinth", "Sia"), albumArtists = listOf("LSD"))
        )

        val artists = DownloadSearch.artists(matches)

        assertEquals(listOf("Sia", "Diplo", "LSD", "Labrinth"), artists.map { it.name })
        assertEquals("artist-sia", artists.first().artistHash)
        assertEquals("Sia.webp", artists.first().image)
    }

    @Test
    fun `nothing derived from no matches`() {
        assertTrue(DownloadSearch.albums(emptyList()).isEmpty())
        assertTrue(DownloadSearch.artists(emptyList()).isEmpty())
    }
}
