package com.veque.android.feature.staff_trips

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

@Singleton
class StaffTripManagementRepository @Inject constructor(
    private val api: ApiClient,
    private val coordinator: OperationCoordinator,
) : StaffTripManagementGateway {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> =
        coordinator.listPendingOperations()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffTripDetailDto?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<StaffTripDetailDto>(element) },
    )

    override suspend fun getTripCreationMetadata(): ApiResult<StaffRoutesMetadataResponse> =
        api.get("/staff/routes", authenticated = true)

    override suspend fun createTrip(
        request: CreateStaffTripRequest,
    ): OperationOutcome<StaffTripDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CREATE_TRIP",
            payload = payload,
            send = { key ->
                api.post(
                    path = "/staff/trips",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun updateTrip(
        tripId: String,
        request: UpdateStaffTripRequest,
    ): OperationOutcome<StaffTripDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "UPDATE_TRIP",
            payload = payload,
            targetTripId = tripId,
            send = { key ->
                api.patch(
                    path = "/staff/trips/$tripId",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun publishPolicy(
        tripId: String,
        request: PublishTripPolicyRequest,
    ): OperationOutcome<StaffTripDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "PUBLISH_TRIP_POLICY",
            payload = payload,
            targetTripId = tripId,
            send = { key ->
                api.post(
                    path = "/staff/trips/$tripId/policies",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun changeTripStatus(
        tripId: String,
        request: ChangeTripStatusRequest,
    ): OperationOutcome<StaffTripDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CHANGE_TRIP_STATUS",
            payload = payload,
            targetTripId = tripId,
            send = { key ->
                api.post(
                    path = "/staff/trips/$tripId/status",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun cancelTrip(
        tripId: String,
        request: CancelTripRequest,
    ): OperationOutcome<CancelTripResponse> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CANCEL_TRIP",
            payload = payload,
            targetTripId = tripId,
            send = { key ->
                api.post(
                    path = "/staff/trips/$tripId/cancel",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun reconcileCancelTripOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<CancelTripResponse?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<CancelTripResponse>(element) },
    )
}
