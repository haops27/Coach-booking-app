package com.veque.android.feature.payments

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PendingOperationMatcher
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

/**
 * In-memory fake PaymentGateway strictly for unit tests in src/test/.
 */
class FakePaymentGateway : PaymentGateway {
    val paymentsByBookingId: MutableMap<String, BookingPaymentsDto> = mutableMapOf()
    val pendingOperations: MutableList<PendingOperationEntity> = mutableListOf()

    var nextGetPaymentsFailure: AppError? = null
    var nextCreateOutcome: OperationOutcome<BookingPaymentsDto>? = null
    var nextReconcileOutcome: OperationOutcome<BookingPaymentsDto?>? = null
    var onGetPaymentsSuspending: (suspend () -> Unit)? = null

    val createdRequests: MutableList<Pair<String, CreatePaymentClaimRequest>> = mutableListOf()
    val reconciledKeys: MutableList<String> = mutableListOf()

    init {
        paymentsByBookingId[BOOKING_ID_BANK_ALLOWED] = defaultBankAllowedPayments(BOOKING_ID_BANK_ALLOWED)
        paymentsByBookingId[BOOKING_ID_CASH_ONLY] = defaultCashOnlyPayments(BOOKING_ID_CASH_ONLY)
    }

    fun seedUnknownClaimOperation(
        clientKey: String,
        bookingId: String,
    ) {
        pendingOperations.add(
            PendingOperationEntity(
                ownerAuthSubject = "demo-customer-1",
                clientKey = clientKey,
                operationType = "CREATE_PAYMENT_CLAIM",
                payloadHash = "hash-$clientKey",
                payloadJson = PendingOperationMatcher.bookingPayloadJson(bookingId),
                sendState = SendState.UNKNOWN.name,
                lastAttemptAt = 1_797_953_400_000L,
            ),
        )
    }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> = pendingOperations.toList()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<BookingPaymentsDto?> {
        reconciledKeys.add(pending.clientKey)
        nextReconcileOutcome?.let { preset ->
            if (preset is OperationOutcome.Succeeded) {
                pendingOperations.removeAll { it.clientKey == pending.clientKey }
            }
            return preset
        }
        pendingOperations.removeAll { it.clientKey == pending.clientKey }
        val bookingId = paymentsByBookingId.keys.firstOrNull {
            PendingOperationMatcher.matchesBookingId(pending, it)
        }
        val dto = bookingId?.let { paymentsByBookingId[it] }
        return OperationOutcome.Succeeded(dto, pending.clientKey)
    }

    override suspend fun getBookingPayments(bookingId: String): ApiResult<BookingPaymentsDto> {
        onGetPaymentsSuspending?.invoke()
        nextGetPaymentsFailure?.let { return ApiResult.Failure(it) }
        val existing = paymentsByBookingId[bookingId]
            ?: defaultBankAllowedPayments(bookingId).also { paymentsByBookingId[bookingId] = it }
        return ApiResult.Success(existing)
    }

    override suspend fun createPaymentClaim(
        bookingId: String,
        request: CreatePaymentClaimRequest,
    ): OperationOutcome<BookingPaymentsDto> {
        createdRequests.add(bookingId to request)
        nextCreateOutcome?.let { return it }

        val current = paymentsByBookingId[bookingId] ?: defaultBankAllowedPayments(bookingId)
        val newClaim = PaymentClaimDto(
            claimId = UUID.randomUUID().toString(),
            bookingId = bookingId,
            claimedVnd = request.claimedVnd,
            claimedPaidAt = request.claimedPaidAt,
            referenceText = request.referenceText,
            status = "PENDING",
            reviewNote = null,
            createdAt = "2026-12-22T15:31:00Z",
        )
        // BR02: pendingClaimVnd increases, netFundsVnd MUST NOT change
        val updatedSummary = current.moneySummary.copy(
            pendingClaimVnd = current.moneySummary.pendingClaimVnd + request.claimedVnd,
        )
        val updated = current.copy(
            moneySummary = updatedSummary,
            claims = listOf(newClaim) + current.claims,
        )
        paymentsByBookingId[bookingId] = updated
        return OperationOutcome.Succeeded(updated, UUID.randomUUID().toString())
    }

    companion object {
        const val BOOKING_ID_BANK_ALLOWED = "70000000-0000-0000-0000-000000000004"
        const val BOOKING_ID_CASH_ONLY = "70000000-0000-0000-0000-000000000099"

        fun defaultBankAllowedPayments(bookingId: String): BookingPaymentsDto = BookingPaymentsDto(
            bookingId = bookingId,
            bookingCode = "VQ-20270202-A1B2C3",
            bookingStatus = "WAITING_CONFIRMATION",
            allowCashOnBoard = true,
            allowBankTransfer = true,
            prepayRequired = true,
            prepayVnd = 100_000L,
            payeeSnapshot = JsonObject(
                mapOf(
                    "payeeName" to JsonPrimitive("Nhà xe A (Demo)"),
                    "payeeAccount" to JsonPrimitive("DEMO-ACC-001"),
                    "bankName" to JsonPrimitive("Ngân hàng Demo"),
                ),
            ),
            moneySummary = MoneySummaryDto(
                dueVnd = 200_000L,
                netFundsVnd = 0L,
                remainingVnd = 200_000L,
                excessVnd = 0L,
                pendingClaimVnd = 0L,
            ),
            claims = emptyList(),
            receipts = emptyList(),
            fetchedAt = "2026-12-22T15:30:00Z",
        )

        fun defaultCashOnlyPayments(bookingId: String): BookingPaymentsDto = BookingPaymentsDto(
            bookingId = bookingId,
            bookingCode = "VQ-20270202-CASH01",
            bookingStatus = "WAITING_CONFIRMATION",
            allowCashOnBoard = true,
            allowBankTransfer = false,
            prepayRequired = false,
            prepayVnd = 0L,
            payeeSnapshot = JsonObject(emptyMap()),
            moneySummary = MoneySummaryDto(
                dueVnd = 100_000L,
                netFundsVnd = 0L,
                remainingVnd = 100_000L,
                excessVnd = 0L,
                pendingClaimVnd = 0L,
            ),
            claims = emptyList(),
            receipts = emptyList(),
            fetchedAt = "2026-12-22T15:30:00Z",
        )
    }
}
