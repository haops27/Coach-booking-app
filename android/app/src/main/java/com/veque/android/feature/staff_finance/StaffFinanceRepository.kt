package com.veque.android.feature.staff_finance

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.feature.staff_requests.StaffBookingDetailDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StaffFinanceRepository @Inject constructor(
    private val api: ApiClient,
    private val coordinator: OperationCoordinator,
) : StaffFinanceGateway {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> =
        coordinator.listPendingOperations()

    override suspend fun reconcileReceiptOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffBookingDetailDto?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<StaffBookingDetailDto>(element) },
    )

    override suspend fun reconcileReviewClaimOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffPaymentClaimItemDto?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<StaffPaymentClaimItemDto>(element) },
    )

    override suspend fun listPaymentClaims(
        tripId: String?,
        status: String?,
        bookingId: String?,
    ): ApiResult<StaffPaymentClaimsResponse> {
        val params = linkedMapOf<String, String>()
        if (!tripId.isNullOrBlank()) params["tripId"] = tripId
        if (!status.isNullOrBlank()) params["status"] = status
        if (!bookingId.isNullOrBlank()) params["bookingId"] = bookingId
        return api.get("/staff/payment-claims", queryParams = params, authenticated = true)
    }

    override suspend fun recordPaymentReceipt(
        bookingId: String,
        request: RecordPaymentReceiptRequest,
    ): OperationOutcome<StaffBookingDetailDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "RECORD_PAYMENT_RECEIPT",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                api.post(
                    path = "/staff/bookings/$bookingId/receipts",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }

    override suspend fun reviewPaymentClaim(
        claimId: String,
        request: ReviewPaymentClaimRequest,
    ): OperationOutcome<StaffPaymentClaimItemDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "REVIEW_PAYMENT_CLAIM",
            payload = payload,
            send = { key ->
                api.patch(
                    path = "/staff/payment-claims/$claimId",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }
}
