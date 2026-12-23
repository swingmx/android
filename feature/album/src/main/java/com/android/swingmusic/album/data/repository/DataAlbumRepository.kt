package com.android.swingmusic.album.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.android.swingmusic.album.data.paging.AlbumsPagingSource
import com.android.swingmusic.album.domain.AlbumRepository
import com.android.swingmusic.auth.data.baseurlholder.BaseUrlHolder
import com.android.swingmusic.auth.domain.repository.AuthRepository
import com.android.swingmusic.core.data.mapper.Map.toAlbumWithInfo
import com.android.swingmusic.core.data.mapper.Map.toAllAlbums
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.Album
import com.android.swingmusic.core.domain.model.AlbumWithInfo
import com.android.swingmusic.network.data.api.service.NetworkApiService
import com.android.swingmusic.network.data.dto.ToggleFavoriteRequest
import com.android.swingmusic.network.data.dto.AlbumHashRequestDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import retrofit2.HttpException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

class DataAlbumRepository @Inject constructor(
    private val networkApiService: NetworkApiService,
    private val authRepository: AuthRepository
) : AlbumRepository {
    override suspend fun getAlbumCount(): Flow<Resource<Int>> {
        val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

        return flow {
            try {
                emit(Resource.Loading<Int>())

                emit(
                    Resource.Success(
                        data = networkApiService.getAlbumsCount(
                            url = "${baseUrl}getall/albums",
                            bearerToken = authRepository.requireBearerToken()
                        ).toAllAlbums().total
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emit(Resource.Error(message = "Error loading albums"))
            }
        }
    }

    override suspend fun getPagingAlbums(sortBy: String, sortOrder: Int): Flow<PagingData<Album>> {
        val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

        return Pager(
            config = PagingConfig(enablePlaceholders = false, pageSize = 20, prefetchDistance = 1),
            pagingSourceFactory = {
                AlbumsPagingSource(
                    baseUrl = "${baseUrl}getall/albums",
                    bearerToken = authRepository::requireBearerToken,
                    api = networkApiService,
                    sortBy = sortBy,
                    sortOrder = sortOrder
                )
            }
        ).flow
    }

    override suspend fun getAlbumWithInfo(albumHash: String): Flow<Resource<AlbumWithInfo>> {
        val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

        return flow {
            try {
                emit(Resource.Loading())

                val albumWithInfo = networkApiService.getAlbumWithInfo(
                    url = "${baseUrl}album",
                    albumHashRequest = AlbumHashRequestDto(albumHash),
                    bearerToken = authRepository.requireBearerToken(),
                ).toAlbumWithInfo()

                emit(Resource.Success(data = albumWithInfo))

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val notFound = e is HttpException && e.code() == 404
                emit(
                    Resource.Error(
                        message = if (notFound) AlbumRepository.ALBUM_NOT_FOUND else "Error loading album details"
                    )
                )
            }
        }
    }

    override suspend fun addAlbumToFavorite(albumHash: String): Flow<Resource<Boolean>> {
        return flow {
            try {
                emit(Resource.Loading())

                val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

                networkApiService.addFavorite(
                    url = "${baseUrl}favorites/add",
                    toggleFavoriteRequest = ToggleFavoriteRequest(hash = albumHash, type = "album"),
                    bearerToken = authRepository.requireBearerToken()
                )

                emit(Resource.Success(data = true)) // isFavorite = true

            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                emit(Resource.Error(message = "FAILED TO ADD ALBUM TO FAVORITE"))

            } catch (e: Exception) {
                emit(Resource.Error(message = "FAILED TO ADD ALBUM TO FAVORITE"))
            }
        }
    }

    override suspend fun removeAlbumFromFavorite(albumHash: String): Flow<Resource<Boolean>> {
        return flow {
            try {
                emit(Resource.Loading())

                val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

                networkApiService.removeFavorite(
                    url = "${baseUrl}favorites/remove",
                    toggleFavoriteRequest = ToggleFavoriteRequest(hash = albumHash, type = "album"),
                    bearerToken = authRepository.requireBearerToken()
                )

                emit(Resource.Success(data = false)) // isFavorite = false

            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                emit(Resource.Error(message = "FAILED TO REMOVE ALBUM FROM FAVORITE"))

            } catch (e: Exception) {
                emit(Resource.Error(message = "FAILED TO REMOVE ALBUM FROM FAVORITE"))
            }
        }
    }
}
