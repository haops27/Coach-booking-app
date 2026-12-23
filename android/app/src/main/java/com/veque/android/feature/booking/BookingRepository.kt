package com.veque.android.feature.booking

import com.veque.android.core.local.AccountLocalStore
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BookingRepository @Inject constructor(
    private val api: ApiClient,
    private val localStore: AccountLocalStore,
    private val coordinator: OperationCoordinator,
) : BookingGateway {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun loadDraft(tripId: String): BookingFormDraft? {
        return try {
            val entity = localStore.draft(draftId(tripId)) ?: return null
            runCatching { json.decodeFromString<BookingFormDraft>(entity.payloadJson) }.getOrNull()
        } catch (_: CancellationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    override suspend fun saveDraft(draft: BookingFormDraft) {
        if (draft.tripId.isBlank()) return
        try {
            localStore.saveDraft(
                id = draftId(draft.tripId),
                type = DRAFT_TYPE,
                payloadJson = json.encodeToString(draft),
                updatedAt = System.currentTimeMillis(),
            )
        } catch (_: CancellationException) {
            // Session switched while persisting draft; ignore safely.
        } catch (_: IllegalArgumentException) {
            // No active authenticated owner.
        }
    }

    override suspend fun deleteDraft(tripId: String) {
        try {
            localStore.deleteDraft(draftId(tripId))
        } catch (_: CancellationException) {
            // Session switched; leave isolated draft untouched.
        } catch (_: IllegalArgumentException) {
            // No active authenticated owner.
        }
    }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> =
        coordinator.listPendingOperations()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<BookingDetailDto?> = coordinator.reconcile(pending) { payload ->
        json.decodeFromJsonElement<BookingDetailDto>(payload)
    }

    override suspend fun createBooking(request: CreateBookingRequest): OperationOutcome<BookingDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CREATE_BOOKING",
            payload = payload,
            targetTripId = request.tripId,
            send = { key ->
                val res: ApiResult<BookingDetailDto> = api.post(
                    path = "/bookings",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
                if (res is ApiResult.Success) {
                    cacheBookingDetail(res.data)
                }
                res
            },
        )
    }

    override suspend fun updateRevision(
        bookingId: String,
        request: UpdateBookingRevisionRequest,
    ): OperationOutcome<BookingDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "UPDATE_BOOKING_REVISION",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                val res: ApiResult<BookingDetailDto> = api.put(
                    path = "/bookings/$bookingId/revisions",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
                if (res is ApiResult.Success) {
                    cacheBookingDetail(res.data)
                }
                res
            },
        )
    }

    override suspend fun listMyBookings(
        bucket: String?,
        status: String?,
    ): Pair<ApiResult<CachedBookingData<List<BookingSummaryDto>>>, AppError?> {
        val query = linkedMapOf<String, String>()
        if (!bucket.isNullOrBlank()) query["bucket"] = bucket
        if (!status.isNullOrBlank()) query["status"] = status
        val cacheKey = listCacheKey(bucket, status)

        val remote: ApiResult<CustomerBookingsResponse> = api.get(
            path = "/bookings",
            queryParams = query,
            authenticated = true,
        )
        return when (remote) {
            is ApiResult.Success -> {
                val now = System.currentTimeMillis()
                runCatching {
                    localStore.savePrivateCache(
                        type = CACHE_LIST_TYPE,
                        id = cacheKey,
                        payloadJson = json.encodeToString(remote.data.items),
                        version = null,
                        fetchedAt = now,
                    )
                }
                ApiResult.Success(CachedBookingData(remote.data.items, now, isOffline = false)) to null
            }
            is ApiResult.Failure -> {
                if (remote.error is AppError.Connectivity) {
                    val cached = readPrivateCache<List<BookingSummaryDto>>(CACHE_LIST_TYPE, cacheKey)
                    if (cached != null) {
                        return ApiResult.Success(
                            CachedBookingData(cached.first, cached.second, isOffline = true)
                        ) to remote.error
                    }
                }
                remote to remote.error
            }
            ApiResult.StaleSession -> ApiResult.StaleSession to null
        }
    }

    override suspend fun getBookingDetail(
        bookingId: String,
    ): Pair<ApiResult<CachedBookingData<BookingDetailDto>>, AppError?> {
        val remote: ApiResult<BookingDetailDto> = api.get(
            path = "/bookings/$bookingId",
            authenticated = true,
        )
        return when (remote) {
            is ApiResult.Success -> {
                val now = System.currentTimeMillis()
                cacheBookingDetail(remote.data, now)
                ApiResult.Success(CachedBookingData(remote.data, now, isOffline = false)) to null
            }
            is ApiResult.Failure -> {
                if (remote.error is AppError.Connectivity) {
                    val cached = readPrivateCache<BookingDetailDto>(CACHE_DETAIL_TYPE, bookingId)
                    if (cached != null) {
                        return ApiResult.Success(
                            CachedBookingData(cached.first, cached.second, isOffline = true)
                        ) to remote.error
                    }
                }
                remote to remote.error
            }
            ApiResult.StaleSession -> ApiResult.StaleSession to null
        }
    }

    override suspend fun respondToQuote(
        bookingId: String,
        request: QuoteResponseRequest,
    ): OperationOutcome<BookingDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "RESPOND_QUOTE",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                val res: ApiResult<BookingDetailDto> = api.post(
                    path = "/bookings/$bookingId/quote-response",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
                if (res is ApiResult.Success) {
                    cacheBookingDetail(res.data)
                }
                res
            },
        )
    }

    override suspend fun cancelBooking(
        bookingId: String,
        request: CancelBookingRequest,
    ): OperationOutcome<BookingDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CUSTOMER_CANCEL_BOOKING",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                val res: ApiResult<BookingDetailDto> = api.post(
                    path = "/bookings/$bookingId/cancel",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
                if (res is ApiResult.Success) {
                    cacheBookingDetail(res.data)
                }
                res
            },
        )
    }

    private suspend fun cacheBookingDetail(detail: BookingDetailDto, fetchedAt: Long = System.currentTimeMillis()) {
        runCatching {
            localStore.savePrivateCache(
                type = CACHE_DETAIL_TYPE,
                id = detail.bookingId,
                payloadJson = json.encodeToString(detail),
                version = detail.rowVersion.toLong(),
                fetchedAt = fetchedAt,
            )
        }
    }

    private suspend inline fun <reified T> readPrivateCache(type: String, id: String): Pair<T, Long>? = try {
        val entity = localStore.privateCache(type, id) ?: return null
        json.decodeFromString<T>(entity.payloadJson) to entity.fetchedAt
    } catch (_: CancellationException) {
        null
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val DRAFT_TYPE = "BOOKING_DRAFT"
        private const val CACHE_LIST_TYPE = "BOOKING_LIST"
        private const val CACHE_DETAIL_TYPE = "BOOKING_DETAIL"

        private fun draftId(tripId: String) = "BOOKING_DRAFT:$tripId"
        private fun listCacheKey(bucket: String?, status: String?) =
            "b=${bucket.orEmpty().uppercase()}|s=${status.orEmpty().uppercase()}"
    }
}
