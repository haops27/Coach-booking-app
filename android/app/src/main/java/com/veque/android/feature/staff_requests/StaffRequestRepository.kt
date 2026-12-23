package com.veque.android.feature.staff_requests

import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StaffRequestRepository @Inject constructor(
    private val api: ApiClient,
    private val coordinator: OperationCoordinator,
) : StaffRequestGateway {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun listBookings(
        tripId: String?,
        status: String?,
        query: String?,
    ): ApiResult<StaffBookingsResponse> {
        val params = linkedMapOf<String, String>()
        if (!tripId.isNullOrBlank()) params["tripId"] = tripId
        if (!status.isNullOrBlank()) params["status"] = status
        if (!query.isNullOrBlank()) params["q"] = query.trim()
        return api.get("/staff/bookings", queryParams = params, authenticated = true)
    }

    override suspend fun getBookingDetail(bookingId: String): ApiResult<StaffBookingDetailDto> =
        api.get("/staff/bookings/$bookingId", authenticated = true)

    override suspend fun submitReview(
        bookingId: String,
        request: SubmitReviewRequest,
    ): OperationOutcome<StaffBookingDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "REVIEW_BOOKING",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                api.post(
                    path = "/staff/bookings/$bookingId/reviews",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun createQuote(
        bookingId: String,
        request: CreateQuoteRequest,
    ): OperationOutcome<StaffBookingDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CREATE_QUOTE",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                api.post(
                    path = "/staff/bookings/$bookingId/quotes",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun decideBooking(
        bookingId: String,
        request: BookingDecisionRequest,
    ): OperationOutcome<StaffBookingDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "DECIDE_BOOKING",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                api.post(
                    path = "/staff/bookings/$bookingId/decision",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }
}
