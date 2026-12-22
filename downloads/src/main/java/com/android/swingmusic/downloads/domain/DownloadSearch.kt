package com.android.swingmusic.downloads.domain

import com.android.swingmusic.core.domain.model.Album
import com.android.swingmusic.core.domain.model.Artist
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.core.domain.model.TrackArtist
import java.text.Normalizer

/** Search over tracks that are on the device, for when the server can't be asked. */
object DownloadSearch {

    private val combiningMarks = Regex("\\p{Mn}+")
    private val whitespace = Regex("\\s+")

    /**
     * Tracks whose title, artists and album together contain every word of [query], ignoring case
     * and accents. Title matches come first (titles starting with the query ahead of the rest),
     * then matches that need an artist name, then those that need the album name.
     */
    fun match(query: String, tracks: List<Track>): List<Track> {
        val words = normalise(query).split(whitespace).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val phrase = words.joinToString(" ")

        return tracks
            .mapNotNull { track -> rank(track, words, phrase)?.let { it to track } }
            .sortedBy { it.first }
            .map { it.second }
    }

    fun albums(matches: List<Track>): List<Album> =
        matches.distinctBy { it.albumHash }.map { track ->
            Album(
                albumArtists = track.albumTrackArtists.map { it.toArtist() },
                albumHash = track.albumHash,
                colors = emptyList(),
                createdDate = 0.0,
                date = 0,
                helpText = "",
                image = track.image,
                title = track.album,
                versions = emptyList(),
                blurhash = track.blurhash
            )
        }

    fun artists(matches: List<Track>): List<Artist> =
        matches
            .flatMap { it.trackArtists + it.albumTrackArtists }
            .distinctBy { it.artistHash }
            .map { it.toArtist() }

    private fun rank(track: Track, words: List<String>, phrase: String): Int? {
        val title = normalise(track.title)
        if (words.all { it in title }) return if (title.startsWith(phrase)) 0 else 1

        val artists = normalise(
            (track.trackArtists + track.albumTrackArtists).joinToString(" ") { it.name }
        )
        if (words.all { it in title || it in artists }) return 2

        val album = normalise(track.album)
        return if (words.all { it in title || it in artists || it in album }) 3 else null
    }

    private fun normalise(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(combiningMarks, "")
            .lowercase()
            .trim()

    private fun TrackArtist.toArtist() = Artist(
        artistHash = artistHash,
        colors = emptyList(),
        createdDate = 0.0,
        helpText = "",
        image = image,
        name = name
    )
}
