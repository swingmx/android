package com.android.swingmusic.downloads.data

import android.content.Context
import com.android.swingmusic.auth.domain.repository.AuthRepository
import com.android.swingmusic.core.data.dto.LyricsDto
import com.android.swingmusic.core.data.dto.LyricsRequestDto
import com.android.swingmusic.downloads.domain.DownloadGroupKind
import com.android.swingmusic.network.data.api.service.NetworkApiService
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Artwork of downloaded music, kept apart from the image cache so that clearing the cache or
 * logging out leaves it. Files are keyed by the image's path on the server, e.g.
 * `img/thumbnail/small/abc.webp`.
 */
@Singleton
class OfflineImageStore @Inject constructor(
    @ApplicationContext context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val root = File(context.noBackupFilesDir, "offline_images")

    /** The saved copy of the image at [url], if there is one. */
    fun localFile(url: String): File? {
        val start = url.indexOf("/img/")
        if (start < 0) return null
        val path = url.substring(start + 1).substringBefore('?')
        return fileFor(path).takeIf { it.isFile }
    }

    suspend fun save(baseUrl: String, paths: List<String>) = withContext(Dispatchers.IO) {
        for (path in paths) {
            val target = fileFor(path)
            if (target.isFile) continue
            try {
                okHttpClient.newCall(Request.Builder().url(baseUrl + path).build()).execute().use { response ->
                    val body = response.body
                    if (!response.isSuccessful || body == null) return@use
                    target.parentFile?.mkdirs()
                    val partial = File(target.path + ".part")
                    partial.outputStream().use { body.byteStream().copyTo(it) }
                    partial.renameTo(target)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DOWNLOADS").w(e, "Couldn't save artwork for offline use")
            }
        }
    }

    suspend fun remove(paths: List<String>) = withContext(Dispatchers.IO) {
        paths.forEach { fileFor(it).delete() }
    }

    private fun fileFor(path: String): File = File(root, path.substringBefore('?'))

    companion object {
        /** Every size of a track's artwork the app shows. [image] may carry a query, which is dropped. */
        fun trackImagePaths(image: String): List<String> {
            val name = image.substringBefore('?')
            if (name.isEmpty()) return emptyList()
            return listOf("img/thumbnail/$name", "img/thumbnail/small/$name", "img/thumbnail/medium/$name")
        }

        /**
         * The images a downloaded group's own page and row show. A group's image is an artist
         * image for artists, a mix image for mixes and a track thumbnail for everything else.
         */
        fun groupImagePaths(kind: DownloadGroupKind, image: String): List<String> {
            val name = image.substringBefore('?')
            if (name.isEmpty()) return emptyList()
            return when (kind) {
                DownloadGroupKind.ARTIST -> listOf("img/artist/$name", "img/artist/small/$name", "img/artist/medium/$name")
                DownloadGroupKind.MIX -> listOf("img/mix/medium/$name")
                DownloadGroupKind.ALBUM, DownloadGroupKind.PLAYLIST, DownloadGroupKind.FOLDER,
                DownloadGroupKind.FAVOURITES -> trackImagePaths(name)
            }
        }
    }
}

/** Lyrics of downloaded tracks, as the server sent them. */
@Singleton
class OfflineLyricsStore @Inject constructor(
    @ApplicationContext context: Context,
    private val networkApiService: NetworkApiService,
    private val authRepository: AuthRepository
) {
    private val root = File(context.noBackupFilesDir, "offline_lyrics")
    private val gson = Gson()

    suspend fun read(ownerId: String, trackHash: String): LyricsDto? = withContext(Dispatchers.IO) {
        val file = fileFor(ownerId, trackHash)
        if (!file.isFile) return@withContext null
        runCatching { gson.fromJson(file.readText(), LyricsDto::class.java) }.getOrNull()
    }

    suspend fun save(ownerId: String, trackHash: String, lyrics: LyricsDto) = withContext(Dispatchers.IO) {
        if (lyrics.error == true || lyrics.lyrics.isNullOrEmpty()) return@withContext
        val file = fileFor(ownerId, trackHash)
        file.parentFile?.mkdirs()
        file.writeText(gson.toJson(lyrics))
    }

    suspend fun fetch(owner: DownloadOwner, trackHash: String, filepath: String) {
        if (fileFor(owner.id, trackHash).isFile) return
        try {
            val lyrics = networkApiService.getLyrics(
                url = "${owner.baseUrl}lyrics",
                request = LyricsRequestDto(filepath = filepath, trackhash = trackHash),
                bearerToken = authRepository.requireBearerToken()
            )
            save(owner.id, trackHash, lyrics)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("DOWNLOADS").w(e, "Lyrics unavailable for offline use")
        }
    }

    suspend fun remove(ownerId: String, trackHashes: List<String>) = withContext(Dispatchers.IO) {
        trackHashes.forEach { fileFor(ownerId, it).delete() }
    }

    private fun fileFor(ownerId: String, trackHash: String) = File(File(root, ownerId), "$trackHash.json")
}
