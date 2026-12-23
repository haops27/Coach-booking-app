package com.veque.android.feature.staff_finance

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

/** Real repository implementation for manual refund tracking & payments (N10, SD15). */
@Singleton
class StaffRefundRepository @Inject constructor(
    private val api: ApiClient,
    private val coordinator: OperationCoordinator,
) : StaffRefundGateway {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> =
        coordinator.listPendingOperations()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffRefundObligationItemDto?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<StaffRefundObligationItemDto>(element) },
    )

    override suspend fun listRefundObligations(
        tripId: String?,
        status: String?,
    ): ApiResult<StaffRefundObligationsResponse> {
        val params = linkedMapOf<String, String>()
        if (!tripId.isNullOrBlank()) params["tripId"] = tripId
        if (!status.isNullOrBlank()) params["status"] = status
        return api.get("/staff/refund-obligations", queryParams = params, authenticated = true)
    }

    override suspend fun recordRefundPayment(
        obligationId: String,
        request: RecordRefundPaymentRequest,
    ): OperationOutcome<StaffRefundObligationItemDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "RECORD_REFUND_PAYMENT",
            payload = payload,
            extraCorrelationFields = mapOf("obligationId" to obligationId),
            send = { key ->
                api.post(
                    path = "/staff/refund-obligations/$obligationId/payments",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }
}
