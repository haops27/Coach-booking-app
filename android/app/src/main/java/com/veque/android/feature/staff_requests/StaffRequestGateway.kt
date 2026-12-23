package com.veque.android.feature.staff_requests

import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationOutcome

/**
 * Contract interface between Dev A (Staff UI/ViewModel) and Dev B (Data/Repository).
 * Dev A implements FakeStaffRequestGateway for parallel UI development & tests;
 * Dev B provides the real Hilt-bound StaffRequestRepository in Chặng 2.2.
 */
interface StaffRequestGateway {
    suspend fun listBookings(
        tripId: String? = null,
        status: String? = null,
        query: String? = null,
    ): ApiResult<StaffBookingsResponse>

    suspend fun getBookingDetail(
        bookingId: String,
    ): ApiResult<StaffBookingDetailDto>

    suspend fun submitReview(
        bookingId: String,
        request: SubmitReviewRequest,
    ): OperationOutcome<StaffBookingDetailDto>

    suspend fun createQuote(
        bookingId: String,
        request: CreateQuoteRequest,
    ): OperationOutcome<StaffBookingDetailDto>

    suspend fun decideBooking(
        bookingId: String,
        request: BookingDecisionRequest,
    ): OperationOutcome<StaffBookingDetailDto> =
        throw UnsupportedOperationException("decideBooking is not implemented")
}
