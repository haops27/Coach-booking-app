package com.veque.android.feature.change

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationOutcome

/**
 * Contract interface between Dev A (Customer Change/Cancel UI/ViewModel) and Dev B (Data/Repository)
 * for U13 (creating CHANGE/CANCEL requests, responding to versioned proposals, tracking refunds).
 * Dev B provides the real Hilt-bound ChangeRepository in Chặng 4.2 (Phase4DataModule).
 */
interface ChangeGateway {
    suspend fun listPendingOperations(): List<PendingOperationEntity>

    suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<ChangeRequestDetailDto?>

    suspend fun getBookingChangeRequests(
        bookingId: String,
    ): ApiResult<CustomerChangeRequestsResponse>

    suspend fun createChangeRequest(
        bookingId: String,
        request: CreateChangeRequestBody,
    ): OperationOutcome<ChangeRequestDetailDto>

    suspend fun respondToProposal(
        changeRequestId: String,
        proposalId: String,
        request: RespondChangeProposalRequest,
    ): OperationOutcome<ChangeRequestDetailDto>
}
