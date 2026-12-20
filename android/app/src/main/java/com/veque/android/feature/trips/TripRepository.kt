package com.veque.android.feature.trips

import com.veque.android.core.local.AccountLocalStore
import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.ui.VeQueFormatters
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import javax.inject.Inject
import javax.inject.Singleton

interface TripGateway {
    suspend fun getLocations(): Pair<ApiResult<CachedTripData<List<LocationDto>>>, AppError?>
    suspend fun searchTrips(
        originId: String,
        destinationId: String,
        dateIso: String,
    ): Pair<ApiResult<CachedTripData<List<PublicTripSummaryDto>>>, AppError?>
    suspend fun getTripDetail(tripId: String): Pair<ApiResult<CachedTripData<PublicTripDetailDto>>, AppError?>
}

@Singleton
class TripRepository @Inject constructor(
    private val api: ApiClient,
    private val localStore: AccountLocalStore,
) : TripGateway {

    override suspend fun getLocations(): Pair<ApiResult<CachedTripData<List<LocationDto>>>, AppError?> {
        val result: ApiResult<LocationsResponse> = api.get("/locations", authenticated = false)
        return when (result) {
            is ApiResult.Success -> {
                val fetchedMs = VeQueFormatters.parseIsoInstant(result.data.fetchedAt)?.toEpochMilli() ?: System.currentTimeMillis()
                savePublicSafely(TYPE_LOCATIONS, "active", api.json.encodeToString(result.data), fetchedMs)
                ApiResult.Success(CachedTripData(result.data.items, fetchedMs, isOffline = false)) to null
            }
            is ApiResult.Failure -> {
                val cached = readPublicSafely<LocationsResponse>(TYPE_LOCATIONS, "active")
                if (cached != null) {
                    ApiResult.Success(CachedTripData(cached.first.items, cached.second, isOffline = true)) to result.error
                } else {
                    result to result.error
                }
            }
            ApiResult.StaleSession -> ApiResult.StaleSession to null
        }
    }

    override suspend fun searchTrips(
        originId: String,
        destinationId: String,
        dateIso: String,
    ): Pair<ApiResult<CachedTripData<List<PublicTripSummaryDto>>>, AppError?> {
        val cacheKey = "${originId}_${destinationId}_${dateIso}"
        val result: ApiResult<PublicTripsResponse> = api.get(
            path = "/trips",
            queryParams = mapOf("originId" to originId, "destinationId" to destinationId, "date" to dateIso),
            authenticated = false,
        )
        return when (result) {
            is ApiResult.Success -> {
                val fetchedMs = VeQueFormatters.parseIsoInstant(result.data.fetchedAt)?.toEpochMilli() ?: System.currentTimeMillis()
                savePublicSafely(TYPE_TRIP_SEARCH, cacheKey, api.json.encodeToString(result.data), fetchedMs)
                ApiResult.Success(CachedTripData(result.data.items, fetchedMs, isOffline = false)) to null
            }
            is ApiResult.Failure -> {
                val cached = if (result.error is AppError.Connectivity || result.error is AppError.ServerFailure) {
                    readPublicSafely<PublicTripsResponse>(TYPE_TRIP_SEARCH, cacheKey)
                } else null
                if (cached != null) {
                    ApiResult.Success(CachedTripData(cached.first.items, cached.second, isOffline = true)) to result.error
                } else {
                    result to result.error
                }
            }
            ApiResult.StaleSession -> ApiResult.StaleSession to null
        }
    }

    override suspend fun getTripDetail(tripId: String): Pair<ApiResult<CachedTripData<PublicTripDetailDto>>, AppError?> {
        val result: ApiResult<PublicTripDetailDto> = api.get("/trips/$tripId", authenticated = false)
        return when (result) {
            is ApiResult.Success -> {
                val fetchedMs = VeQueFormatters.parseIsoInstant(result.data.fetchedAt)?.toEpochMilli() ?: System.currentTimeMillis()
                savePublicSafely(TYPE_TRIP_DETAIL, tripId, api.json.encodeToString(result.data), fetchedMs)
                ApiResult.Success(CachedTripData(result.data, fetchedMs, isOffline = false)) to null
            }
            is ApiResult.Failure -> {
                val cached = if (result.error is AppError.Connectivity || result.error is AppError.ServerFailure) {
                    readPublicSafely<PublicTripDetailDto>(TYPE_TRIP_DETAIL, tripId)
                } else null
                if (cached != null) {
                    ApiResult.Success(CachedTripData(cached.first, cached.second, isOffline = true)) to result.error
                } else {
                    result to result.error
                }
            }
            ApiResult.StaleSession -> ApiResult.StaleSession to null
        }
    }

    private suspend fun savePublicSafely(type: String, id: String, jsonText: String, fetchedAt: Long) {
        try {
            localStore.savePublicCache(type, id, jsonText, version = null, fetchedAt = fetchedAt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Never fail live reads when cache write fails.
        }
    }

    private suspend inline fun <reified T> readPublicSafely(type: String, id: String): Pair<T, Long>? = try {
        localStore.publicCache(type, id)?.let { entry ->
            api.json.decodeFromString<T>(entry.payloadJson) to entry.fetchedAt
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    companion object {
        const val TYPE_LOCATIONS = "PUBLIC_LOCATIONS"
        const val TYPE_TRIP_SEARCH = "PUBLIC_TRIP_SEARCH"
        const val TYPE_TRIP_DETAIL = "PUBLIC_TRIP_DETAIL"
    }
}
