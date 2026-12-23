package com.veque.android.feature.staff_changes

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

/** Real repository implementation for staff change/cancel queue & atomic resolution (N09, SD13, SD14). */
@Singleton
class StaffChangeRepository @Inject constructor(
    private val api: ApiClient,
    private val coordinator: OperationCoordinator,
) : StaffChangeGateway {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> =
        coordinator.listPendingOperations()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffChangeRequestDetailDto?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<StaffChangeRequestDetailDto>(element) },
    )

    override suspend fun listChangeRequests(
        tripId: String?,
        status: String?,
        kind: String?,
    ): ApiResult<StaffChangeRequestsResponse> {
        val params = linkedMapOf<String, String>()
        if (!tripId.isNullOrBlank()) params["tripId"] = tripId
        if (!status.isNullOrBlank()) params["status"] = status
        if (!kind.isNullOrBlank()) params["kind"] = kind
        return api.get("/staff/change-requests", queryParams = params, authenticated = true)
    }

    override suspend fun getChangeRequestDetail(
        changeRequestId: String,
    ): ApiResult<StaffChangeRequestDetailDto> =
        api.get("/staff/change-requests/$changeRequestId", authenticated = true)

    override suspend fun createProposal(
        changeRequestId: String,
        request: CreateChangeProposalRequest,
    ): OperationOutcome<StaffChangeRequestDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CREATE_CHANGE_PROPOSAL",
            payload = payload,
            extraCorrelationFields = mapOf("changeRequestId" to changeRequestId),
            send = { key ->
                api.post(
                    path = "/staff/change-requests/$changeRequestId/proposals",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun rejectChangeRequest(
        changeRequestId: String,
        request: RejectChangeRequestBody,
    ): OperationOutcome<StaffChangeRequestDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "REJECT_CHANGE_REQUEST",
            payload = payload,
            extraCorrelationFields = mapOf("changeRequestId" to changeRequestId),
            send = { key ->
                api.post(
                    path = "/staff/change-requests/$changeRequestId/reject",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun resolveCancel(
        changeRequestId: String,
        request: ResolveCancelRequest,
    ): OperationOutcome<StaffChangeRequestDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "RESOLVE_CANCEL_REQUEST",
            payload = payload,
            extraCorrelationFields = mapOf("changeRequestId" to changeRequestId),
            send = { key ->
                api.post(
                    path = "/staff/change-requests/$changeRequestId/resolve-cancel",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun resolveReschedule(
        changeRequestId: String,
        request: ResolveRescheduleRequest,
    ): OperationOutcome<StaffChangeRequestDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "RESOLVE_RESCHEDULE_REQUEST",
            payload = payload,
            extraCorrelationFields = mapOf("changeRequestId" to changeRequestId),
            send = { key ->
                api.post(
                    path = "/staff/change-requests/$changeRequestId/resolve-reschedule",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }
}
