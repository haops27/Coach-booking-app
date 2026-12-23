package com.veque.android.feature.payments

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
class PaymentRepository @Inject constructor(
    private val api: ApiClient,
    private val coordinator: OperationCoordinator,
) : PaymentGateway {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> =
        coordinator.listPendingOperations()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<BookingPaymentsDto?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<BookingPaymentsDto>(element) },
    )

    override suspend fun getBookingPayments(bookingId: String): ApiResult<BookingPaymentsDto> =
        api.get("/bookings/$bookingId/payments", authenticated = true)

    override suspend fun createPaymentClaim(
        bookingId: String,
        request: CreatePaymentClaimRequest,
    ): OperationOutcome<BookingPaymentsDto> {
        val payload = json.encodeToJsonElement(request)
        return coordinator.execute(
            operationType = "CREATE_PAYMENT_CLAIM",
            payload = payload,
            targetBookingId = bookingId,
            send = { key ->
                api.post(
                    path = "/bookings/$bookingId/payment-claims",
                    payload = payload,
                    authenticated = true,
                    operationKey = key,
                )
            },
        )
    }
}
