package com.veque.android.feature.staff_finance

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.change.RefundPaymentDto
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

/**
 * In-memory fake StaffRefundGateway strictly for unit tests in src/test/.
 */
class FakeStaffRefundGateway : StaffRefundGateway {
    val obligations: MutableList<StaffRefundObligationItemDto> = mutableListOf()
    val pendingOperations: MutableList<PendingOperationEntity> = mutableListOf()

    var nextListError: AppError? = null
    var nextRecordOutcome: OperationOutcome<StaffRefundObligationItemDto>? = null
    var nextReconcileOutcome: OperationOutcome<StaffRefundObligationItemDto?>? = null
    var onRecordSuspending: (suspend () -> Unit)? = null

    val recordedRequests: MutableList<Pair<String, RecordRefundPaymentRequest>> = mutableListOf()
    val reconciledKeys: MutableList<String> = mutableListOf()

    fun seedUnknownRefundOp(clientKey: String, obligationId: String) {
        pendingOperations.add(
            PendingOperationEntity(
                ownerAuthSubject = "demo-staff-1",
                clientKey = clientKey,
                operationType = StaffRefundUiState.OP_RECORD_REFUND_PAYMENT,
                payloadHash = "hash-$clientKey",
                payloadJson = JsonObject(
                    mapOf("obligationId" to JsonPrimitive(obligationId)),
                ).toString(),
                sendState = SendState.UNKNOWN.name,
                lastAttemptAt = 1_797_953_400_000L,
            ),
        )
    }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> = pendingOperations.toList()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffRefundObligationItemDto?> {
        reconciledKeys.add(pending.clientKey)
        nextReconcileOutcome?.let { preset ->
            if (preset is OperationOutcome.Succeeded) {
                pendingOperations.removeAll { it.clientKey == pending.clientKey }
            }
            return preset
        }
        pendingOperations.removeAll { it.clientKey == pending.clientKey }
        return OperationOutcome.Succeeded(obligations.firstOrNull(), pending.clientKey)
    }

    override suspend fun listRefundObligations(
        tripId: String?,
        status: String?,
    ): ApiResult<StaffRefundObligationsResponse> {
        nextListError?.let { return ApiResult.Failure(it) }
        val filtered = obligations.filter { ob ->
            (tripId == null || ob.tripId == tripId) &&
                (status == null || ob.status == status)
        }
        return ApiResult.Success(
            StaffRefundObligationsResponse(
                fetchedAt = "2026-12-23T12:00:00Z",
                items = filtered,
            ),
        )
    }

    override suspend fun recordRefundPayment(
        obligationId: String,
        request: RecordRefundPaymentRequest,
    ): OperationOutcome<StaffRefundObligationItemDto> {
        onRecordSuspending?.invoke()
        recordedRequests.add(obligationId to request)
        nextRecordOutcome?.let { return it }

        val idx = obligations.indexOfFirst { it.obligationId == obligationId }
        if (idx < 0) return OperationOutcome.Failed(AppError.NotFound("Không tìm thấy nghĩa vụ hoàn."), "")
        val current = obligations[idx]
        val newRefunded = current.refundedVnd + request.amountVnd
        val newRemaining = (current.authorizedVnd - newRefunded).coerceAtLeast(0L)
        val newStatus = if (newRemaining == 0L) "CLOSED" else "OPEN"
        val payment = RefundPaymentDto(
            refundPaymentId = UUID.randomUUID().toString(),
            obligationId = obligationId,
            amountVnd = request.amountVnd,
            method = request.method,
            referenceText = request.referenceText,
            paidAt = request.paidAt,
            createdAt = "2026-12-23T12:20:00Z",
        )
        val updated = current.copy(
            refundedVnd = newRefunded,
            refundRemainingVnd = newRemaining,
            status = newStatus,
            rowVersion = current.rowVersion + 1,
            payments = listOf(payment) + current.payments,
        )
        obligations[idx] = updated
        return OperationOutcome.Succeeded(updated, UUID.randomUUID().toString())
    }

    companion object {
        fun sampleObligation(
            obligationId: String = "ob-1",
            tripId: String = "trip-1",
            authorizedVnd: Long = 300_000L,
            refundedVnd: Long = 0L,
            status: String = "OPEN",
            canRefund: Boolean = true,
        ) = StaffRefundObligationItemDto(
            obligationId = obligationId,
            bookingId = "b-$obligationId",
            bookingCode = "VQ-20270202-$obligationId",
            bookingStatus = "CANCELLED",
            changeRequestId = "cr-$obligationId",
            tripId = tripId,
            tripCode = "DEMO-$tripId",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            authorizedVnd = authorizedVnd,
            refundedVnd = refundedVnd,
            refundRemainingVnd = if (status == "VOID") 0L else (authorizedVnd - refundedVnd).coerceAtLeast(0L),
            status = status,
            reason = "Hủy đơn theo phương án v2",
            rowVersion = 1,
            payments = emptyList(),
            myPermissions = StaffPermissionsDto(canRefund = canRefund),
            createdAt = "2026-12-23T11:00:00Z",
        )
    }
}
