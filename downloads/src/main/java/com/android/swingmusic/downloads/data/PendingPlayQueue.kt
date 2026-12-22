package com.android.swingmusic.downloads.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import com.android.swingmusic.auth.domain.repository.AuthRepository
import com.android.swingmusic.database.data.dao.PendingPlayDao
import com.android.swingmusic.database.data.entity.PendingPlayEntity
import com.android.swingmusic.downloads.presentation.DownloadsScope
import com.android.swingmusic.network.data.api.service.NetworkApiService
import com.android.swingmusic.network.data.dto.LogTrackRequestDto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import retrofit2.HttpException
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Plays waiting to be sent to the server, kept in the database so plays made offline still
 * arrive, with the time they actually happened.
 */
@Singleton
class PendingPlayQueue @Inject constructor(
    @ApplicationContext context: Context,
    private val dao: PendingPlayDao,
    private val ownerProvider: DownloadOwnerProvider,
    private val networkApiService: NetworkApiService,
    private val authRepository: AuthRepository,
    private val scope: DownloadsScope
) {
    enum class Outcome { SENT, DROPPED, RETRY_LATER }

    private val flushing = Mutex()

    init {
        // Send what piled up offline as soon as there is a connection again.
        runCatching {
            context.getSystemService(ConnectivityManager::class.java)
                ?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        scope.launch { flush() }
                    }
                })
        }
        scope.launch { flush() }
    }

    suspend fun record(trackHash: String, timestamp: Long, durationSec: Int, source: String) {
        val owner = ownerProvider.current() ?: return
        dao.insert(
            PendingPlayEntity(
                ownerId = owner.id,
                trackHash = trackHash,
                timestamp = timestamp,
                durationSec = durationSec,
                source = source
            )
        )
        flush()
    }

    /** Sends waiting plays oldest first, stopping at the first one worth retrying later. */
    suspend fun flush() {
        if (!flushing.tryLock()) return
        try {
            val owner = ownerProvider.current() ?: return
            for (play in dao.getPending(owner.id)) {
                when (outcome(send(owner, play))) {
                    Outcome.SENT, Outcome.DROPPED -> dao.delete(play.id)
                    Outcome.RETRY_LATER -> return
                }
            }
        } finally {
            flushing.unlock()
        }
    }

    private suspend fun send(owner: DownloadOwner, play: PendingPlayEntity): Throwable? = try {
        networkApiService.logLastPlayedTrackToServer(
            logTrackRequest = LogTrackRequestDto(
                duration = play.durationSec,
                source = play.source,
                timestamp = play.timestamp,
                trackHash = play.trackHash
            ),
            url = "${owner.baseUrl}logger/track/log",
            bearerToken = authRepository.requireBearerToken()
        )
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag("PLAYS").w(e, "Couldn't log a play to the server")
        e
    }

    companion object {
        /**
         * Whether a failed send is worth retrying. The server answers 4xx for plays it won't
         * accept and for tracks it doesn't have; those never succeed, and keeping them would
         * block every play queued after them.
         */
        fun outcome(error: Throwable?): Outcome = when {
            error == null -> Outcome.SENT
            error is HttpException -> outcome(error.code())
            else -> Outcome.RETRY_LATER
        }

        fun outcome(httpCode: Int): Outcome =
            if (httpCode in 400..499 && httpCode != 408 && httpCode != 429 && httpCode != 401) Outcome.DROPPED
            else Outcome.RETRY_LATER
    }
}
