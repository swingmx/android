package com.android.swingmusic.artist.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.android.swingmusic.artist.data.paging.ArtistsPagingSource
import com.android.swingmusic.artist.domain.repository.ArtistRepository
import com.android.swingmusic.auth.data.baseurlholder.BaseUrlHolder
import com.android.swingmusic.auth.domain.repository.AuthRepository
import com.android.swingmusic.core.data.mapper.Map.toAllArtists
import com.android.swingmusic.core.data.mapper.Map.toArtist
import com.android.swingmusic.core.data.mapper.Map.toArtistInfo
import com.android.swingmusic.core.data.mapper.Map.toTrack
import com.android.swingmusic.core.data.util.Resource
import com.android.swingmusic.core.domain.model.Artist
import com.android.swingmusic.core.domain.model.ArtistInfo
import com.android.swingmusic.core.domain.model.Track
import com.android.swingmusic.network.data.api.service.NetworkApiService
import com.android.swingmusic.network.data.dto.ToggleFavoriteRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import retrofit2.HttpException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

class DataArtistRepository @Inject constructor(
    private val networkApiService: NetworkApiService,
    private val authRepository: AuthRepository
) : ArtistRepository {

    override suspend fun getArtistsCount(): Flow<Resource<Int>> {
        val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

        return flow {
            try {
                emit(Resource.Loading<Int>())

                emit(
                    Resource.Success(
                        data = networkApiService.getArtistsCount(
                            url = "${baseUrl}getall/artists",
                            bearerToken = authRepository.requireBearerToken()
                        ).toAllArtists().total
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emit(Resource.Error(message = "Error loading artists"))
            }
        }
    }

    override fun getPagingArtists(sortBy: String, sortOrder: Int): Flow<PagingData<Artist>> {
        val baseUrl = BaseUrlHolder.baseUrl

        return Pager(
            config = PagingConfig(enablePlaceholders = false, pageSize = 20, prefetchDistance = 1),
            pagingSourceFactory = {
                ArtistsPagingSource(
                    baseUrl = "${baseUrl}getall/artists",
                    bearerToken = authRepository::requireBearerToken,
                    api = networkApiService,
                    sortBy = sortBy,
                    sortOrder = sortOrder
                )
            }
        ).flow
    }

    override fun getArtistInfo(artistHash: String): Flow<Resource<ArtistInfo>> {

        return flow {
            val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

            try {
                emit(Resource.Loading())

                emit(
                    Resource.Success(
                        data = networkApiService.getArtistInfo(
                            url = "${baseUrl}artist/$artistHash",
                            bearerToken = authRepository.requireBearerToken()
                        ).toArtistInfo()
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emit(Resource.Error(message = "Error loading artist info"))
            }
        }
    }

    override fun getSimilarArtists(artistHash: String): Flow<Resource<List<Artist>>> {

        return flow {
            val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

            try {
                emit(Resource.Loading())

                emit(
                    Resource.Success(
                        data = networkApiService.getSimilarArtists(
                            url = "${baseUrl}artist/${artistHash}/similar",
                            bearerToken = authRepository.requireBearerToken()
                        ).map { it.toArtist() }
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emit(Resource.Error(message = "Error loading similar artists"))
            }
        }
    }

    override suspend fun getArtistTracks(artistHash: String): Resource<List<Track>> {
        return try {
            val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()
            Resource.Success(
                networkApiService.getArtistTracks(
                    url = "${baseUrl}artist/$artistHash/tracks",
                    bearerToken = authRepository.requireBearerToken()
                ).map { it.toTrack() }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Resource.Error(message = "Couldn't load this artist's tracks")
        }
    }

    override suspend fun addArtistToFavorite(artistHash: String): Flow<Resource<Boolean>> {
        return flow {
            try {
                emit(Resource.Loading())

                val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

                networkApiService.addFavorite(
                    url = "${baseUrl}favorites/add",
                    toggleFavoriteRequest = ToggleFavoriteRequest(hash = artistHash, type = "artist"),
                    bearerToken = authRepository.requireBearerToken()
                )

                emit(Resource.Success(data = true)) // isFavorite = true

            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                emit(Resource.Error(message = "FAILED TO ADD ARTIST TO FAVORITE"))

            } catch (e: Exception) {
                emit(Resource.Error(message = "FAILED TO ADD ARTIST TO FAVORITE"))
            }
        }
    }

    override suspend fun removeArtistFromFavorite(artistHash: String): Flow<Resource<Boolean>> {
        return flow {
            try {
                emit(Resource.Loading())

                val baseUrl = BaseUrlHolder.baseUrl ?: authRepository.getBaseUrl()

                networkApiService.removeFavorite(
                    url = "${baseUrl}favorites/remove",
                    toggleFavoriteRequest = ToggleFavoriteRequest(hash = artistHash, type = "artist"),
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
