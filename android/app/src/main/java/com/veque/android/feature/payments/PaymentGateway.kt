package com.veque.android.feature.payments

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationOutcome

/**
 * Contract interface between Dev A (Customer Payment UI/ViewModel) and Dev B (Data/Repository).
 * Dev B provides the real Hilt-bound PaymentRepository in Chặng 3.2 (Phase3DataModule).
 */
interface PaymentGateway {
    suspend fun listPendingOperations(): List<PendingOperationEntity>

    suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<BookingPaymentsDto?>

    suspend fun getBookingPayments(bookingId: String): ApiResult<BookingPaymentsDto>

    suspend fun createPaymentClaim(
        bookingId: String,
        request: CreatePaymentClaimRequest,
    ): OperationOutcome<BookingPaymentsDto>
}
