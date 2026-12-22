package com.android.swingmusic.artist.presentation.state

import com.android.swingmusic.core.domain.model.ArtistInfo
import com.android.swingmusic.downloads.domain.DownloadGroup
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.google.gson.Gson

/** The artist page as a downloaded artist keeps it, for showing the page without the server. */
internal object ArtistSnapshot {
    private val gson = Gson()

    /**
     * Tracks are left out because the downloaded ones stand in for them offline, and listening
     * stats because they would be frozen at the time of the download.
     */
    fun encode(info: ArtistInfo): String =
        gson.toJson(info.copy(tracks = emptyList(), stats = emptyList(), listening = null))

    @Suppress("SENSELESS_COMPARISON")
    fun decode(snapshot: String): ArtistInfo? {
        val info = runCatching { gson.fromJson(snapshot, ArtistInfo::class.java) }.getOrNull() ?: return null
        // Gson fills fields missing from the JSON with null whatever their Kotlin type says
        val albums = info.albumsAndAppearances
        val complete = info.artist != null && info.artist.artistHash != null && info.artist.name != null &&
            info.artist.image != null && info.artist.genres != null &&
            albums != null && albums.albums != null && albums.appearances != null &&
            albums.compilations != null && albums.singlesAndEps != null
        if (!complete) return null
        return info.copy(tracks = emptyList(), stats = emptyList(), listening = null)
    }

    fun group(info: ArtistInfo) = DownloadGroup(
        id = DownloadGroup.artistId(info.artist.artistHash),
        kind = DownloadGroupKind.ARTIST,
        name = info.artist.name,
        image = info.artist.image,
        snapshot = encode(info)
    )
}
