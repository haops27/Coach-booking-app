package com.veque.android.feature.staff_requests

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.operation.OperationOutcome

/**
 * Contract interface between Dev A (Staff Request Detail UI/ViewModel) and Dev B (Data/Repository)
 * for atomic seat confirmation (N06, N07, SD11).
 * Kept separate from StaffRequestGateway to preserve Phase 2 test compatibility;
 * Dev B provides the real Hilt binding in Chặng 3.2 (Phase3DataModule).
 */
interface StaffSeatConfirmGateway {
    suspend fun listPendingOperations(): List<PendingOperationEntity>

    suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffBookingDetailDto?>

    suspend fun confirmBookingSeats(
        bookingId: String,
        request: ConfirmSeatsRequest,
    ): OperationOutcome<StaffBookingDetailDto>
}
