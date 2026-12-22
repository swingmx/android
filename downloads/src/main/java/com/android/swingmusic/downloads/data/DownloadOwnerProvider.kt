package com.android.swingmusic.downloads.data

import com.android.swingmusic.database.data.dao.BaseUrlDao
import com.android.swingmusic.database.data.dao.UserDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Who downloads belong to: one user on one server. */
data class DownloadOwner(val id: String, val baseUrl: String)

@Singleton
class DownloadOwnerProvider @Inject constructor(
    userDao: UserDao,
    baseUrlDao: BaseUrlDao
) {
    /** Null while logged out. */
    val owner: Flow<DownloadOwner?> =
        combine(userDao.observeLoggedInUser(), baseUrlDao.observeBaseUrl()) { user, baseUrl ->
            if (user == null || baseUrl == null) null
            else DownloadOwner(id = ownerId(baseUrl.url, user.id), baseUrl = baseUrl.url)
        }.distinctUntilChanged()

    suspend fun current(): DownloadOwner? = owner.first()

    companion object {
        fun ownerId(baseUrl: String, userId: Int): String =
            MessageDigest.getInstance("SHA-1")
                .digest("$baseUrl|$userId".toByteArray())
                .joinToString("") { "%02x".format(it) }
                .take(16)
    }
}

/** The id of a download in the download manager, also its key in the downloads cache. */
fun downloadId(ownerId: String, trackHash: String): String = "$ownerId:$trackHash"

/** Owner id and track hash of a [downloadId], or null for an id this app didn't make. */
fun parseDownloadId(id: String): Pair<String, String>? {
    val separator = id.indexOf(':')
    if (separator <= 0 || separator == id.lastIndex) return null
    return id.substring(0, separator) to id.substring(separator + 1)
}
