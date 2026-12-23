package com.veque.android.feature.change

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.PendingOperationMatcher
import java.util.UUID

/**
 * In-memory fake ChangeGateway strictly for unit tests in src/test/.
 */
class FakeChangeGateway : ChangeGateway {
    val requestsByBookingId: MutableMap<String, MutableList<ChangeRequestDetailDto>> = mutableMapOf()
    val refundObligationsByBookingId: MutableMap<String, MutableList<RefundSummaryDto>> = mutableMapOf()
    val refundPaymentsByBookingId: MutableMap<String, MutableList<RefundPaymentDto>> = mutableMapOf()
    val pendingOperations: MutableList<PendingOperationEntity> = mutableListOf()

    var nextGetError: AppError? = null
    var nextCreateOutcome: OperationOutcome<ChangeRequestDetailDto>? = null
    var nextRespondOutcome: OperationOutcome<ChangeRequestDetailDto>? = null
    var nextReconcileOutcome: OperationOutcome<ChangeRequestDetailDto?>? = null
    var onCreateSuspending: (suspend () -> Unit)? = null
    var onRespondSuspending: (suspend () -> Unit)? = null

    val createdRequests: MutableList<Pair<String, CreateChangeRequestBody>> = mutableListOf()
    val respondedRequests: MutableList<Triple<String, String, RespondChangeProposalRequest>> = mutableListOf()
    val reconciledKeys: MutableList<String> = mutableListOf()
    var getChangeRequestsCallCount: Int = 0

    fun seedUnknownCreateOperation(
        clientKey: String,
        bookingId: String,
    ) {
        pendingOperations.add(
            PendingOperationEntity(
                ownerAuthSubject = "demo-customer-1",
                clientKey = clientKey,
                operationType = ChangeRequestCreateUiState.OP_CREATE_CHANGE_REQUEST,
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
    ): OperationOutcome<ChangeRequestDetailDto?> {
        reconciledKeys.add(pending.clientKey)
        nextReconcileOutcome?.let { preset ->
            if (preset is OperationOutcome.Succeeded) {
                pendingOperations.removeAll { it.clientKey == pending.clientKey }
            }
            return preset
        }
        pendingOperations.removeAll { it.clientKey == pending.clientKey }
        val bookingId = requestsByBookingId.keys.firstOrNull {
            PendingOperationMatcher.matchesBookingId(pending, it)
        }
        val latest = bookingId?.let { requestsByBookingId[it]?.firstOrNull() }
        return OperationOutcome.Succeeded(latest, pending.clientKey)
    }

    override suspend fun getBookingChangeRequests(
        bookingId: String,
    ): ApiResult<CustomerChangeRequestsResponse> {
        getChangeRequestsCallCount += 1
        nextGetError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(
            CustomerChangeRequestsResponse(
                fetchedAt = "2026-12-23T12:00:00Z",
                items = requestsByBookingId[bookingId].orEmpty().toList(),
                refundObligations = refundObligationsByBookingId[bookingId].orEmpty().toList(),
                refundPayments = refundPaymentsByBookingId[bookingId].orEmpty().toList(),
            ),
        )
    }

    override suspend fun createChangeRequest(
        bookingId: String,
        request: CreateChangeRequestBody,
    ): OperationOutcome<ChangeRequestDetailDto> {
        onCreateSuspending?.invoke()
        createdRequests.add(bookingId to request)
        nextCreateOutcome?.let { return it }

        val created = sampleDetail(
            changeRequestId = UUID.randomUUID().toString(),
            bookingId = bookingId,
            kind = request.kind,
            reason = request.reason,
        )
        requestsByBookingId.getOrPut(bookingId) { mutableListOf() }.add(0, created)
        return OperationOutcome.Succeeded(created, UUID.randomUUID().toString())
    }

    override suspend fun respondToProposal(
        changeRequestId: String,
        proposalId: String,
        request: RespondChangeProposalRequest,
    ): OperationOutcome<ChangeRequestDetailDto> {
        onRespondSuspending?.invoke()
        respondedRequests.add(Triple(changeRequestId, proposalId, request))
        nextRespondOutcome?.let { return it }

        val entry = requestsByBookingId.entries.firstOrNull { (_, list) ->
            list.any { it.changeRequestId == changeRequestId }
        } ?: return OperationOutcome.Failed(AppError.NotFound("Không tìm thấy đề nghị."), "")
        val idx = entry.value.indexOfFirst { it.changeRequestId == changeRequestId }
        val current = entry.value[idx]
        val updated = when (request.action) {
            "ACCEPT" -> current.copy(
                rowVersion = current.rowVersion + 1,
                proposals = current.proposals.map { prop ->
                    if (prop.proposalId == proposalId) prop.copy(acceptedAt = "2026-12-23T12:15:00Z") else prop
                },
            )
            "REJECT" -> current.copy(
                status = "PENDING",
                rowVersion = current.rowVersion + 1,
                proposals = current.proposals.map { it.copy(acceptedAt = null) },
            )
            else -> current.copy(
                status = "WITHDRAWN",
                rowVersion = current.rowVersion + 1,
                proposals = current.proposals.map { it.copy(acceptedAt = null) },
            )
        }
        entry.value[idx] = updated
        return OperationOutcome.Succeeded(updated, UUID.randomUUID().toString())
    }

    companion object {
        fun sampleDetail(
            changeRequestId: String = "cr-1",
            bookingId: String = "booking-confirmed",
            kind: String = "CANCEL",
            status: String = "PENDING",
            reason: String = "Thay đổi lịch về quê dịp Tết.",
        ): ChangeRequestDetailDto = ChangeRequestDetailDto(
            changeRequestId = changeRequestId,
            bookingId = bookingId,
            bookingCode = "VQ-20270202-A1B2C3",
            bookingStatus = "CONFIRMED",
            kind = kind,
            status = status,
            reason = reason,
            acceptedProposalId = null,
            rowVersion = 1,
            proposals = emptyList(),
            refundObligation = null,
            refundPayments = emptyList(),
            resolvedAt = null,
            createdAt = "2026-12-23T12:00:00Z",
            fetchedAt = "2026-12-23T12:00:00Z",
        )
    }
}
