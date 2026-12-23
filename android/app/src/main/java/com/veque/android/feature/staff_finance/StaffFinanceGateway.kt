package com.veque.android.feature.staff_finance

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.feature.staff_requests.StaffBookingDetailDto

/**
 * Contract interface between Dev A (Staff Finance UI/ViewModel) and Dev B (Data/Repository).
 * Covers N05 (listing claims, recording verified receipts, marking claims NEEDS_REVIEW/REJECTED).
 * Dev B provides the real Hilt-bound StaffFinanceRepository in Chặng 3.2 (Phase3DataModule).
 */
interface StaffFinanceGateway {
    suspend fun listPendingOperations(): List<PendingOperationEntity>

    suspend fun reconcileReceiptOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffBookingDetailDto?>

    suspend fun reconcileReviewClaimOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffPaymentClaimItemDto?>

    suspend fun listPaymentClaims(
        tripId: String? = null,
        status: String? = null,
        bookingId: String? = null,
    ): ApiResult<StaffPaymentClaimsResponse>

    suspend fun recordPaymentReceipt(
        bookingId: String,
        request: RecordPaymentReceiptRequest,
    ): OperationOutcome<StaffBookingDetailDto>

    suspend fun reviewPaymentClaim(
        claimId: String,
        request: ReviewPaymentClaimRequest,
    ): OperationOutcome<StaffPaymentClaimItemDto>
}
