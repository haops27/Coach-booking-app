package com.veque.android.feature.booking

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome

/**
 * Contract interface between Dev A (UI/ViewModel) and Dev B (Data/Repository).
 * Dev A implements FakeBookingGateway for parallel UI development & tests;
 * Dev B provides the real Hilt-bound BookingRepository in Chặng 2.2.
 */
interface BookingGateway {
    suspend fun loadDraft(tripId: String): BookingFormDraft?
    suspend fun saveDraft(draft: BookingFormDraft)
    suspend fun deleteDraft(tripId: String)

    suspend fun listPendingOperations(): List<PendingOperationEntity>
    suspend fun reconcilePendingOperation(pending: PendingOperationEntity): OperationOutcome<BookingDetailDto?>

    suspend fun createBooking(request: CreateBookingRequest): OperationOutcome<BookingDetailDto>
    suspend fun updateRevision(
        bookingId: String,
        request: UpdateBookingRevisionRequest,
    ): OperationOutcome<BookingDetailDto>

    suspend fun listMyBookings(
        bucket: String? = null, // ACTIVE | CONFIRMED | HISTORY
        status: String? = null,
    ): Pair<ApiResult<CachedBookingData<List<BookingSummaryDto>>>, AppError?>

    suspend fun getBookingDetail(
        bookingId: String,
    ): Pair<ApiResult<CachedBookingData<BookingDetailDto>>, AppError?>

    suspend fun respondToQuote(
        bookingId: String,
        request: QuoteResponseRequest,
    ): OperationOutcome<BookingDetailDto>

    suspend fun cancelBooking(
        bookingId: String,
        request: CancelBookingRequest,
    ): OperationOutcome<BookingDetailDto> =
        throw UnsupportedOperationException("cancelBooking is not implemented")
}
