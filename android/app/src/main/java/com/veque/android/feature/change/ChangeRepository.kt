package com.veque.android.feature.change

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject
import javax.inject.Singleton

/** Real repository implementation for customer change/cancel & refund tracking (U13). */
@Singleton
class ChangeRepository @Inject constructor(
    private val api: ApiClient,
    private val coordinator: OperationCoordinator,
) : ChangeGateway {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> =
        coordinator.listPendingOperations()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<ChangeRequestDetailDto?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<ChangeRequestDetailDto>(element) },
    )

    override suspend fun getBookingChangeRequests(
        bookingId: String,
    ): ApiResult<CustomerChangeRequestsResponse> =
        api.get("/bookings/$bookingId/change-requests", authenticated = true)

    override suspend fun createChangeRequest(
        bookingId: String,
        request: CreateChangeRequestBody,
    ): OperationOutcome<ChangeRequestDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CREATE_CHANGE_REQUEST",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                api.post(
                    path = "/bookings/$bookingId/change-requests",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun respondToProposal(
        changeRequestId: String,
        proposalId: String,
        request: RespondChangeProposalRequest,
    ): OperationOutcome<ChangeRequestDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "RESPOND_CHANGE_PROPOSAL",
            payload = payload,
            extraCorrelationFields = mapOf(
                "changeRequestId" to changeRequestId,
                "proposalId" to proposalId,
            ),
            send = { key ->
                api.post(
                    path = "/change-requests/$changeRequestId/proposals/$proposalId/respond",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }
}
