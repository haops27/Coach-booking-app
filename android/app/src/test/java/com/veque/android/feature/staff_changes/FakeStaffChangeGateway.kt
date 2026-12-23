package com.veque.android.feature.staff_changes

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.change.ChangeProposalDto
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

/**
 * In-memory fake StaffChangeGateway strictly for unit tests in src/test/.
 */
class FakeStaffChangeGateway : StaffChangeGateway {
    val items: MutableList<StaffChangeRequestItemDto> = mutableListOf()
    val detailsById: MutableMap<String, StaffChangeRequestDetailDto> = mutableMapOf()
    val pendingOperations: MutableList<PendingOperationEntity> = mutableListOf()

    var nextListError: AppError? = null
    var nextDetailError: AppError? = null
    var nextCreateProposalOutcome: OperationOutcome<StaffChangeRequestDetailDto>? = null
    var nextRejectOutcome: OperationOutcome<StaffChangeRequestDetailDto>? = null
    var nextResolveCancelOutcome: OperationOutcome<StaffChangeRequestDetailDto>? = null
    var nextResolveRescheduleOutcome: OperationOutcome<StaffChangeRequestDetailDto>? = null
    var nextReconcileOutcome: OperationOutcome<StaffChangeRequestDetailDto?>? = null
    var onActionSuspending: (suspend () -> Unit)? = null

    val listCalls: MutableList<Triple<String?, String?, String?>> = mutableListOf()
    val createProposalCalls: MutableList<Pair<String, CreateChangeProposalRequest>> = mutableListOf()
    val rejectCalls: MutableList<Pair<String, RejectChangeRequestBody>> = mutableListOf()
    val resolveCancelCalls: MutableList<Pair<String, ResolveCancelRequest>> = mutableListOf()
    val resolveRescheduleCalls: MutableList<Pair<String, ResolveRescheduleRequest>> = mutableListOf()
    val reconciledKeys: MutableList<String> = mutableListOf()
    var getDetailCallCount: Int = 0

    fun seedUnknownOperation(
        clientKey: String,
        operationType: String,
        changeRequestId: String,
    ) {
        pendingOperations.add(
            PendingOperationEntity(
                ownerAuthSubject = "demo-staff-1",
                clientKey = clientKey,
                operationType = operationType,
                payloadHash = "hash-$clientKey",
                payloadJson = JsonObject(
                    mapOf("changeRequestId" to JsonPrimitive(changeRequestId)),
                ).toString(),
                sendState = SendState.UNKNOWN.name,
                lastAttemptAt = 1_797_953_400_000L,
            ),
        )
    }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> = pendingOperations.toList()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffChangeRequestDetailDto?> {
        reconciledKeys.add(pending.clientKey)
        nextReconcileOutcome?.let { preset ->
            if (preset is OperationOutcome.Succeeded) {
                pendingOperations.removeAll { it.clientKey == pending.clientKey }
            }
            return preset
        }
        pendingOperations.removeAll { it.clientKey == pending.clientKey }
        return OperationOutcome.Succeeded(detailsById.values.firstOrNull(), pending.clientKey)
    }

    override suspend fun listChangeRequests(
        tripId: String?,
        status: String?,
        kind: String?,
    ): ApiResult<StaffChangeRequestsResponse> {
        listCalls.add(Triple(tripId, status, kind))
        nextListError?.let { return ApiResult.Failure(it) }
        val filtered = items.filter { item ->
            (tripId == null || item.tripId == tripId) &&
                (status == null || item.status == status) &&
                (kind == null || item.kind == kind)
        }
        return ApiResult.Success(
            StaffChangeRequestsResponse(
                fetchedAt = "2026-12-23T12:00:00Z",
                items = filtered,
            ),
        )
    }

    override suspend fun getChangeRequestDetail(
        changeRequestId: String,
    ): ApiResult<StaffChangeRequestDetailDto> {
        getDetailCallCount += 1
        nextDetailError?.let { return ApiResult.Failure(it) }
        val found = detailsById[changeRequestId]
            ?: return ApiResult.Failure(AppError.NotFound("Không tìm thấy đề nghị."))
        return ApiResult.Success(found)
    }

    override suspend fun createProposal(
        changeRequestId: String,
        request: CreateChangeProposalRequest,
    ): OperationOutcome<StaffChangeRequestDetailDto> {
        onActionSuspending?.invoke()
        createProposalCalls.add(changeRequestId to request)
        nextCreateProposalOutcome?.let { return it }
        val current = detailsById[changeRequestId]
            ?: return OperationOutcome.Failed(AppError.NotFound("Không tìm thấy đề nghị."), "")
        val nextVer = (current.proposals.maxOfOrNull { it.versionNo } ?: 0) + 1
        val newProp = ChangeProposalDto(
            proposalId = UUID.randomUUID().toString(),
            changeRequestId = changeRequestId,
            versionNo = nextVer,
            replacementBookingId = request.replacementBookingId,
            replacementQuoteId = request.replacementQuoteId,
            cancellationFeeVnd = request.cancellationFeeVnd,
            refundEstimateVnd = (current.moneySummary.netFundsVnd - request.cancellationFeeVnd).coerceAtLeast(0L),
            terms = request.terms,
            createdAt = "2026-12-23T12:10:00Z",
        )
        val updated = current.copy(
            status = "WAITING_CUSTOMER",
            rowVersion = current.rowVersion + 1,
            proposals = listOf(newProp) + current.proposals,
        )
        detailsById[changeRequestId] = updated
        return OperationOutcome.Succeeded(updated, UUID.randomUUID().toString())
    }

    override suspend fun rejectChangeRequest(
        changeRequestId: String,
        request: RejectChangeRequestBody,
    ): OperationOutcome<StaffChangeRequestDetailDto> {
        onActionSuspending?.invoke()
        rejectCalls.add(changeRequestId to request)
        nextRejectOutcome?.let { return it }
        val current = detailsById[changeRequestId]
            ?: return OperationOutcome.Failed(AppError.NotFound("Không tìm thấy đề nghị."), "")
        val updated = current.copy(status = "REJECTED", rowVersion = current.rowVersion + 1)
        detailsById[changeRequestId] = updated
        return OperationOutcome.Succeeded(updated, UUID.randomUUID().toString())
    }

    override suspend fun resolveCancel(
        changeRequestId: String,
        request: ResolveCancelRequest,
    ): OperationOutcome<StaffChangeRequestDetailDto> {
        onActionSuspending?.invoke()
        resolveCancelCalls.add(changeRequestId to request)
        nextResolveCancelOutcome?.let { return it }
        val current = detailsById[changeRequestId]
            ?: return OperationOutcome.Failed(AppError.NotFound("Không tìm thấy đề nghị."), "")
        val updated = current.copy(
            status = "ACCEPTED",
            bookingStatus = "CANCELLED",
            rowVersion = current.rowVersion + 1,
        )
        detailsById[changeRequestId] = updated
        return OperationOutcome.Succeeded(updated, UUID.randomUUID().toString())
    }

    override suspend fun resolveReschedule(
        changeRequestId: String,
        request: ResolveRescheduleRequest,
    ): OperationOutcome<StaffChangeRequestDetailDto> {
        onActionSuspending?.invoke()
        resolveRescheduleCalls.add(changeRequestId to request)
        nextResolveRescheduleOutcome?.let { return it }
        val current = detailsById[changeRequestId]
            ?: return OperationOutcome.Failed(AppError.NotFound("Không tìm thấy đề nghị."), "")
        val updated = current.copy(
            status = "ACCEPTED",
            bookingStatus = "CANCELLED",
            rowVersion = current.rowVersion + 1,
        )
        detailsById[changeRequestId] = updated
        return OperationOutcome.Succeeded(updated, UUID.randomUUID().toString())
    }

    companion object {
        fun sampleItem(
            changeRequestId: String = "cr-1",
            tripId: String = "trip-1",
            kind: String = "CANCEL",
            status: String = "PENDING",
            canProcessChanges: Boolean = true,
        ) = StaffChangeRequestItemDto(
            changeRequestId = changeRequestId,
            bookingId = "b-$changeRequestId",
            bookingCode = "VQ-20270202-$changeRequestId",
            bookingStatus = "CONFIRMED",
            tripId = tripId,
            tripCode = "DEMO-$tripId",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            kind = kind,
            status = status,
            reason = "Lý do đổi/hủy mẫu.",
            rowVersion = 1,
            moneySummary = MoneySummaryDto(dueVnd = 400_000L, netFundsVnd = 400_000L),
            myPermissions = StaffPermissionsDto(canProcessChanges = canProcessChanges),
            createdAt = "2026-12-23T10:00:00Z",
        )

        fun sampleDetail(
            changeRequestId: String = "cr-1",
            kind: String = "CANCEL",
            status: String = "WAITING_CUSTOMER",
            rowVersion: Int = 2,
            canProcessChanges: Boolean = true,
            proposals: List<ChangeProposalDto> = emptyList(),
        ) = StaffChangeRequestDetailDto(
            changeRequestId = changeRequestId,
            bookingId = "b-$changeRequestId",
            bookingCode = "VQ-20270202-$changeRequestId",
            bookingStatus = "CONFIRMED",
            confirmationCode = "CF-20270202-8K2P9Q",
            tripId = "trip-1",
            tripCode = "DEMO-TRIP-1",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            changeCancelRules = "Hỗ trợ đổi/hủy trước 48 giờ (dữ liệu demo).",
            kind = kind,
            status = status,
            reason = "Gia đình thay đổi lịch về quê dịp Tết.",
            rowVersion = rowVersion,
            moneySummary = MoneySummaryDto(dueVnd = 400_000L, netFundsVnd = 400_000L),
            proposals = proposals,
            myPermissions = StaffPermissionsDto(canProcessChanges = canProcessChanges),
            createdAt = "2026-12-23T10:00:00Z",
            fetchedAt = "2026-12-23T12:00:00Z",
        )
    }
}
