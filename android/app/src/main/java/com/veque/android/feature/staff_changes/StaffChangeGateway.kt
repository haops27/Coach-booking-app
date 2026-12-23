package com.veque.android.feature.staff_changes

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationOutcome

/**
 * Contract interface between Dev A (Staff Change/Cancel UI/ViewModel) and Dev B (Data/Repository)
 * for N09 (SD13 resolve-cancel, SD14 resolve-reschedule, proposals, reject).
 * Dev B provides the real Hilt-bound StaffChangeRepository in Chặng 4.2 (Phase4DataModule).
 */
interface StaffChangeGateway {
    suspend fun listPendingOperations(): List<PendingOperationEntity>

    suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffChangeRequestDetailDto?>

    suspend fun listChangeRequests(
        tripId: String? = null,
        status: String? = null,
        kind: String? = null,
    ): ApiResult<StaffChangeRequestsResponse>

    suspend fun getChangeRequestDetail(
        changeRequestId: String,
    ): ApiResult<StaffChangeRequestDetailDto>

    suspend fun createProposal(
        changeRequestId: String,
        request: CreateChangeProposalRequest,
    ): OperationOutcome<StaffChangeRequestDetailDto>

    suspend fun rejectChangeRequest(
        changeRequestId: String,
        request: RejectChangeRequestBody,
    ): OperationOutcome<StaffChangeRequestDetailDto>

    suspend fun resolveCancel(
        changeRequestId: String,
        request: ResolveCancelRequest,
    ): OperationOutcome<StaffChangeRequestDetailDto>

    suspend fun resolveReschedule(
        changeRequestId: String,
        request: ResolveRescheduleRequest,
    ): OperationOutcome<StaffChangeRequestDetailDto>
}
