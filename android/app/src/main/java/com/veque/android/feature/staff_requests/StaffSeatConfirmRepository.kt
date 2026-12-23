package com.veque.android.feature.staff_requests

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiClient
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StaffSeatConfirmRepository @Inject constructor(
    private val api: ApiClient,
    private val coordinator: OperationCoordinator,
) : StaffSeatConfirmGateway {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> =
        coordinator.listPendingOperations()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffBookingDetailDto?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<StaffBookingDetailDto>(element) },
    )

    override suspend fun confirmBookingSeats(
        bookingId: String,
        request: ConfirmSeatsRequest,
    ): OperationOutcome<StaffBookingDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CONFIRM_BOOKING_SEATS",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                api.post(
                    path = "/staff/bookings/$bookingId/confirm",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }
}
