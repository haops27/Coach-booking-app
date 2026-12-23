package com.veque.android.feature.staff_finance

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationOutcome

/**
 * Contract interface between Dev A (Staff Refund UI/ViewModel) and Dev B (Data/Repository)
 * for N10 (listing refund_obligations and recording manual refund_payments).
 * Dev B provides the real Hilt-bound StaffRefundRepository in Chặng 4.2 (Phase4DataModule).
 */
interface StaffRefundGateway {
    suspend fun listPendingOperations(): List<PendingOperationEntity>

    suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffRefundObligationItemDto?>

    suspend fun listRefundObligations(
        tripId: String? = null,
        status: String? = null,
    ): ApiResult<StaffRefundObligationsResponse>

    suspend fun recordRefundPayment(
        obligationId: String,
        request: RecordRefundPaymentRequest,
    ): OperationOutcome<StaffRefundObligationItemDto>
}
