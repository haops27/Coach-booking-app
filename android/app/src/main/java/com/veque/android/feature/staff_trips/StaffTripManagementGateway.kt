package com.veque.android.feature.staff_trips

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationOutcome

/**
 * Contract interface between Dev A (Staff Trip Form UI/ViewModel) and Dev B (Data/Repository)
 * for full trip management (N01: create, update, publish immutable policy, publish/close trip).
 * Kept separate from StaffTripGateway to preserve Phase 1-2 test compatibility;
 * Dev B provides the real Hilt binding in Chặng 3.2 (Phase3DataModule).
 */
interface StaffTripManagementGateway {
    suspend fun listPendingOperations(): List<PendingOperationEntity>

    suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffTripDetailDto?>

    suspend fun getTripCreationMetadata(): ApiResult<StaffRoutesMetadataResponse>

    suspend fun createTrip(
        request: CreateStaffTripRequest,
    ): OperationOutcome<StaffTripDetailDto>

    suspend fun updateTrip(
        tripId: String,
        request: UpdateStaffTripRequest,
    ): OperationOutcome<StaffTripDetailDto>

    suspend fun publishPolicy(
        tripId: String,
        request: PublishTripPolicyRequest,
    ): OperationOutcome<StaffTripDetailDto>

    suspend fun changeTripStatus(
        tripId: String,
        request: ChangeTripStatusRequest,
    ): OperationOutcome<StaffTripDetailDto>
}
