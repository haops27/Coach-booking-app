package com.veque.android.feature.staff_requests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.staff_finance.RecordReceiptDialogState
import com.veque.android.feature.staff_finance.StaffFinanceGateway
import com.veque.android.feature.staff_finance.StaffFinanceValidator
import com.veque.android.feature.staff_finance.StaffFinanceViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.util.Optional
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StaffOperationLookup @Inject constructor(
    private val coordinator: OperationCoordinator,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun listPendingOperations(): List<PendingOperationEntity> =
        coordinator.listPendingOperations()

    suspend fun reconcileStaffDetail(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffBookingDetailDto?> = coordinator.reconcile(
        pending = pending,
        decodePayload = { element -> json.decodeFromJsonElement<StaffBookingDetailDto>(element) },
    )
}

data class EditableLuggageDecision(
    val luggageItemId: String,
    val description: String,
    val totalPieces: Int,
    val decision: String = "ACCEPTED", // ACCEPTED | PARTIAL | REJECTED
    val acceptedPiecesText: String = totalPieces.toString(),
    val note: String = "",
)

data class ReviewDialogState(
    val visible: Boolean = false,
    val decision: String = "ACCEPTED", // ACCEPTED | NEEDS_EDIT | REJECTED
    val reason: String = "",
    val reasonError: String? = null,
    val luggageDecisions: List<EditableLuggageDecision> = emptyList(),
    val luggageErrors: Map<String, String> = emptyMap(),
    val submitError: String? = null,
)

data class DecisionDialogState(
    val visible: Boolean = false,
    val decision: String = "ACCEPT", // ACCEPT | REJECT
    val reason: String = "",
    val reasonError: String? = null,
    val submitError: String? = null,
)

data class StaffRequestDetailUiState(
    val bookingId: String = "",
    val loading: Boolean = false,
    val detail: StaffBookingDetailDto? = null,
    val error: String? = null,
    val permissionRevoked: Boolean = false,
    val sendState: SendState = SendState.NOT_SENT,
    val actionError: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val reviewDialog: ReviewDialogState = ReviewDialogState(),
    val showConfirmSeatsDialog: Boolean = false,
    val confirmSendState: SendState = SendState.NOT_SENT,
    val confirmError: String? = null,
    val confirmErrorCode: String? = null,
    val pendingConfirmOperation: PendingOperationEntity? = null,
    val notifyRefreshStaffRequestsEvent: Boolean = false,
    val receiptDialog: RecordReceiptDialogState = RecordReceiptDialogState(),
    val notifyRefreshStaffFinanceEvent: Boolean = false,
    val decisionDialog: DecisionDialogState = DecisionDialogState(),
    val decisionSendState: SendState = SendState.NOT_SENT,
    val decisionError: String? = null,
    val pendingDecisionOperation: PendingOperationEntity? = null,
) {
    val canAcceptDirect: Boolean
        get() {
            val d = detail ?: return false
            return d.myPermissions.canConfirmSeats &&
                d.status in ACTIONABLE_STATUSES &&
                decisionSendState != SendState.SENDING &&
                decisionSendState != SendState.UNKNOWN
        }

    val canRejectDirect: Boolean
        get() {
            val d = detail ?: return false
            return d.myPermissions.canReview &&
                d.status in ACTIONABLE_STATUSES &&
                decisionSendState != SendState.SENDING &&
                decisionSendState != SendState.UNKNOWN
        }
    val canOpenReview: Boolean
        get() {
            val d = detail ?: return false
            return d.myPermissions.canReview &&
                d.status in REVIEWABLE_STATUSES &&
                sendState != SendState.SENDING &&
                sendState != SendState.UNKNOWN
        }

    val canOpenQuote: Boolean
        get() {
            val d = detail ?: return false
            return d.myPermissions.canReview &&
                d.status in QUOTABLE_STATUSES &&
                hasAcceptedReviewForCurrentRevision &&
                sendState != SendState.SENDING &&
                sendState != SendState.UNKNOWN &&
                confirmSendState != SendState.SENDING &&
                confirmSendState != SendState.UNKNOWN
        }

    val canOpenConfirmSeats: Boolean
        get() {
            val d = detail ?: return false
            return d.myPermissions.canConfirmSeats &&
                d.status == "WAITING_CONFIRMATION" &&
                d.currentQuote != null &&
                sendState != SendState.SENDING &&
                confirmSendState != SendState.SENDING &&
                confirmSendState != SendState.UNKNOWN
        }

    val canOpenDirectReceipt: Boolean
        get() {
            val d = detail ?: return false
            return d.myPermissions.canReceiveMoney &&
                receiptDialog.sendState != SendState.SENDING &&
                receiptDialog.sendState != SendState.UNKNOWN
        }

    val hasAcceptedReviewForCurrentRevision: Boolean
        get() {
            val d = detail ?: return false
            val revId = d.currentRevision.revisionId
            return d.latestReview?.revisionId == revId && d.latestReview.decision == "ACCEPTED"
        }

    companion object {
        val ACTIONABLE_STATUSES = setOf("PENDING_REVIEW", "NEEDS_EDIT", "WAITING_CUSTOMER", "WAITING_CONFIRMATION")
        val REVIEWABLE_STATUSES = setOf("PENDING_REVIEW", "NEEDS_EDIT", "WAITING_CUSTOMER")
        val QUOTABLE_STATUSES = setOf("PENDING_REVIEW", "WAITING_CUSTOMER", "WAITING_CONFIRMATION")
    }
}

@HiltViewModel
class StaffRequestDetailViewModel internal constructor(
    private val requestGateway: StaffRequestGateway,
    private val listPendingOps: suspend () -> List<PendingOperationEntity>,
    private val reconcilePendingOp: suspend (PendingOperationEntity) -> OperationOutcome<StaffBookingDetailDto?>,
    private val seatConfirmGateway: StaffSeatConfirmGateway? = null,
    private val financeGateway: StaffFinanceGateway? = null,
) : ViewModel() {

    @Inject
    constructor(
        requestGateway: StaffRequestGateway,
        operationLookup: StaffOperationLookup,
        seatConfirmGateway: Optional<StaffSeatConfirmGateway>,
        financeGateway: StaffFinanceGateway,
    ) : this(
        requestGateway = requestGateway,
        listPendingOps = operationLookup::listPendingOperations,
        reconcilePendingOp = operationLookup::reconcileStaffDetail,
        seatConfirmGateway = seatConfirmGateway.orElse(null),
        financeGateway = financeGateway,
    )

    private val _state = MutableStateFlow(StaffRequestDetailUiState())
    val state: StateFlow<StaffRequestDetailUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var reviewJob: Job? = null
    private var confirmJob: Job? = null
    private var receiptJob: Job? = null
    private var decisionJob: Job? = null

    fun load(bookingId: String, preserveActionError: Boolean = false) {
        if (bookingId.isBlank()) return
        loadJob?.cancel()
        _state.update {
            it.copy(
                bookingId = bookingId,
                loading = true,
                error = null,
                permissionRevoked = false,
                actionError = if (preserveActionError) it.actionError else null,
                confirmError = if (preserveActionError) it.confirmError else null,
                confirmErrorCode = if (preserveActionError) it.confirmErrorCode else null,
            )
        }
        loadJob = viewModelScope.launch {
            val pending = listPendingOps().firstOrNull {
                it.operationType == OP_REVIEW_BOOKING &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesBookingId(it, bookingId)
            }
            val pendingConfirm = (seatConfirmGateway?.listPendingOperations() ?: listPendingOps()).firstOrNull {
                it.operationType == OP_CONFIRM_BOOKING_SEATS &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesBookingId(it, bookingId)
            }
            val pendingReceipt = financeGateway?.listPendingOperations()?.firstOrNull {
                it.operationType == StaffFinanceViewModel.OP_RECORD_PAYMENT_RECEIPT &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesBookingId(it, bookingId)
            }
            val pendingDecision = listPendingOps().firstOrNull {
                it.operationType == OP_DECIDE_BOOKING &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesBookingId(it, bookingId)
            }
            when (val result = requestGateway.getBookingDetail(bookingId)) {
                is ApiResult.Success -> _state.update { cur ->
                    val nextSendState = when {
                        pending != null -> SendState.UNKNOWN
                        preserveActionError && cur.actionError != null -> SendState.FAILED
                        else -> SendState.NOT_SENT
                    }
                    val nextDecisionSendState = when {
                        pendingDecision != null -> SendState.UNKNOWN
                        preserveActionError && cur.decisionError != null -> SendState.FAILED
                        else -> SendState.NOT_SENT
                    }
                    val nextConfirmSendState = when {
                        pendingConfirm != null -> SendState.UNKNOWN
                        preserveActionError && cur.confirmError != null -> SendState.FAILED
                        cur.confirmSendState == SendState.SYNCED -> SendState.SYNCED
                        else -> SendState.NOT_SENT
                    }
                    val nextReceiptSendState = when {
                        pendingReceipt != null -> SendState.UNKNOWN
                        cur.receiptDialog.sendState == SendState.UNKNOWN -> SendState.NOT_SENT
                        else -> cur.receiptDialog.sendState
                    }
                    val nextReceiptDialog = cur.receiptDialog.copy(
                        pendingOperation = pendingReceipt,
                        sendState = nextReceiptSendState,
                        submitError = if (pendingReceipt == null && cur.receiptDialog.sendState == SendState.UNKNOWN) {
                            null
                        } else {
                            cur.receiptDialog.submitError
                        },
                    )
                    cur.copy(
                        loading = false,
                        detail = result.data,
                        error = null,
                        permissionRevoked = false,
                        pendingOperation = pending,
                        sendState = nextSendState,
                        pendingConfirmOperation = pendingConfirm,
                        confirmSendState = nextConfirmSendState,
                        pendingDecisionOperation = pendingDecision,
                        decisionSendState = nextDecisionSendState,
                        receiptDialog = nextReceiptDialog,
                    )
                }
                is ApiResult.Failure -> {
                    val isForbidden = result.error is AppError.Forbidden
                    _state.update { cur ->
                        val nextReceiptSendState = when {
                            isForbidden -> SendState.NOT_SENT
                            pendingReceipt != null -> SendState.UNKNOWN
                            cur.receiptDialog.sendState == SendState.UNKNOWN -> SendState.NOT_SENT
                            else -> cur.receiptDialog.sendState
                        }
                        cur.copy(
                            loading = false,
                            detail = if (isForbidden) null else cur.detail,
                            permissionRevoked = isForbidden,
                            error = result.error.message,
                            pendingOperation = if (isForbidden) null else pending,
                            pendingConfirmOperation = if (isForbidden) null else pendingConfirm,
                            showConfirmSeatsDialog = if (isForbidden) false else cur.showConfirmSeatsDialog,
                            reviewDialog = if (isForbidden) ReviewDialogState(visible = false) else cur.reviewDialog,
                            receiptDialog = if (isForbidden) {
                                RecordReceiptDialogState(visible = false)
                            } else {
                                cur.receiptDialog.copy(
                                    pendingOperation = pendingReceipt,
                                    sendState = nextReceiptSendState,
                                )
                            },
                        )
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun refresh() {
        val id = _state.value.bookingId
        if (id.isNotBlank()) load(id)
    }

    fun clearForSessionChange() {
        loadJob?.cancel()
        reviewJob?.cancel()
        confirmJob?.cancel()
        receiptJob?.cancel()
        loadJob = null
        reviewJob = null
        confirmJob = null
        receiptJob = null
        _state.value = StaffRequestDetailUiState()
    }

    fun consumeRefreshStaffRequestsEvent() {
        _state.update { it.copy(notifyRefreshStaffRequestsEvent = false) }
    }

    fun consumeRefreshStaffFinanceEvent() {
        _state.update { it.copy(notifyRefreshStaffFinanceEvent = false) }
    }

    fun openReviewDialog() {
        val cur = _state.value
        val detail = cur.detail ?: return
        if (!cur.canOpenReview) return

        val latestByItemId = detail.latestReview
            ?.takeIf { it.revisionId == detail.currentRevision.revisionId }
            ?.luggageDecisions
            ?.associateBy { it.luggageItemId }
            .orEmpty()

        val initialLuggage = detail.currentRevision.luggageItems.map { item ->
            val prev = latestByItemId[item.id]
            EditableLuggageDecision(
                luggageItemId = item.id,
                description = item.description,
                totalPieces = item.pieceCount,
                decision = prev?.decision ?: "ACCEPTED",
                acceptedPiecesText = (prev?.acceptedPieces ?: item.pieceCount).toString(),
                note = prev?.note.orEmpty(),
            )
        }

        _state.update {
            it.copy(
                actionError = null,
                reviewDialog = ReviewDialogState(
                    visible = true,
                    decision = "ACCEPTED",
                    reason = "",
                    reasonError = null,
                    luggageDecisions = initialLuggage,
                    luggageErrors = emptyMap(),
                    submitError = null,
                ),
            )
        }
    }

    fun dismissReviewDialog() {
        _state.update { it.copy(reviewDialog = it.reviewDialog.copy(visible = false)) }
    }

    fun selectOverallDecision(decision: String) {
        if (decision !in VALID_OVERALL_DECISIONS) return
        _state.update { cur ->
            cur.copy(
                reviewDialog = cur.reviewDialog.copy(
                    decision = decision,
                    reasonError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun onReviewReasonChange(value: String) {
        _state.update { cur ->
            cur.copy(
                reviewDialog = cur.reviewDialog.copy(
                    reason = value,
                    reasonError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun selectLuggageDecision(luggageItemId: String, decision: String) {
        if (decision !in VALID_LUGGAGE_DECISIONS) return
        _state.update { cur ->
            val updated = cur.reviewDialog.luggageDecisions.map { item ->
                if (item.luggageItemId != luggageItemId) {
                    item
                } else {
                    val defaultPieces = when (decision) {
                        "ACCEPTED" -> item.totalPieces.toString()
                        "PARTIAL" -> (item.totalPieces - 1).coerceAtLeast(1).toString()
                        else -> "0"
                    }
                    item.copy(
                        decision = decision,
                        acceptedPiecesText = defaultPieces,
                    )
                }
            }
            cur.copy(
                reviewDialog = cur.reviewDialog.copy(
                    luggageDecisions = updated,
                    luggageErrors = cur.reviewDialog.luggageErrors - piecesErrorKey(luggageItemId) - noteErrorKey(luggageItemId),
                    submitError = null,
                ),
            )
        }
    }

    fun onLuggageAcceptedPiecesChange(luggageItemId: String, text: String) {
        val digitsOnly = text.filter { it.isDigit() }
        _state.update { cur ->
            cur.copy(
                reviewDialog = cur.reviewDialog.copy(
                    luggageDecisions = cur.reviewDialog.luggageDecisions.map {
                        if (it.luggageItemId == luggageItemId) it.copy(acceptedPiecesText = digitsOnly) else it
                    },
                    luggageErrors = cur.reviewDialog.luggageErrors - piecesErrorKey(luggageItemId),
                    submitError = null,
                ),
            )
        }
    }

    fun onLuggageNoteChange(luggageItemId: String, text: String) {
        _state.update { cur ->
            cur.copy(
                reviewDialog = cur.reviewDialog.copy(
                    luggageDecisions = cur.reviewDialog.luggageDecisions.map {
                        if (it.luggageItemId == luggageItemId) it.copy(note = text) else it
                    },
                    luggageErrors = cur.reviewDialog.luggageErrors - noteErrorKey(luggageItemId),
                    submitError = null,
                ),
            )
        }
    }

    fun submitReview(): Boolean {
        val cur = _state.value
        val detail = cur.detail ?: return false
        if (!cur.canOpenReview) return false

        val dialog = cur.reviewDialog
        var reasonError: String? = null
        val trimmedReason = dialog.reason.trim()
        if (dialog.decision == "NEEDS_EDIT" || dialog.decision == "REJECTED") {
            if (trimmedReason.length !in 2..500) {
                reasonError = "Vui lòng nhập lý do từ 2 đến 500 ký tự."
            }
        } else if (trimmedReason.length > 500) {
            reasonError = "Ghi chú không được vượt quá 500 ký tự."
        }

        val luggageErrors = linkedMapOf<String, String>()
        val expectedIds = detail.currentRevision.luggageItems.map { it.id }.toSet()
        val decisionInputs = mutableListOf<LuggageDecisionInputDto>()

        if (expectedIds.isNotEmpty()) {
            val byId = dialog.luggageDecisions.associateBy { it.luggageItemId }
            detail.currentRevision.luggageItems.forEach { item ->
                val editable = byId[item.id]
                if (editable == null) {
                    luggageErrors[noteErrorKey(item.id)] = "Thiếu kết quả duyệt cho nhóm hành lý này."
                } else {
                    val trimmedNote = editable.note.trim()
                    when (editable.decision) {
                        "ACCEPTED" -> {
                            decisionInputs += LuggageDecisionInputDto(
                                luggageItemId = item.id,
                                acceptedPieces = item.pieceCount,
                                decision = "ACCEPTED",
                                note = trimmedNote.takeIf { it.isNotEmpty() },
                            )
                        }
                        "PARTIAL" -> {
                            val pieces = editable.acceptedPiecesText.toIntOrNull()
                            if (pieces == null || pieces <= 0 || pieces >= item.pieceCount) {
                                luggageErrors[piecesErrorKey(item.id)] =
                                    "Số kiện nhận một phần phải lớn hơn 0 và nhỏ hơn ${item.pieceCount}."
                            }
                            if (trimmedNote.length !in 2..300) {
                                luggageErrors[noteErrorKey(item.id)] =
                                    "Bắt buộc ghi chú (2–300 ký tự) khi nhận một phần."
                            }
                            if (pieces != null && pieces > 0 && pieces < item.pieceCount && trimmedNote.length in 2..300) {
                                decisionInputs += LuggageDecisionInputDto(
                                    luggageItemId = item.id,
                                    acceptedPieces = pieces,
                                    decision = "PARTIAL",
                                    note = trimmedNote,
                                )
                            }
                        }
                        "REJECTED" -> {
                            if (trimmedNote.length !in 2..300) {
                                luggageErrors[noteErrorKey(item.id)] =
                                    "Bắt buộc nhập lý do từ chối (2–300 ký tự)."
                            } else {
                                decisionInputs += LuggageDecisionInputDto(
                                    luggageItemId = item.id,
                                    acceptedPieces = 0,
                                    decision = "REJECTED",
                                    note = trimmedNote,
                                )
                            }
                        }
                        else -> {
                            luggageErrors[noteErrorKey(item.id)] = "Quyết định hành lý không hợp lệ."
                        }
                    }
                }
            }
        }

        if (reasonError != null || luggageErrors.isNotEmpty()) {
            _state.update {
                it.copy(
                    reviewDialog = it.reviewDialog.copy(
                        reasonError = reasonError,
                        luggageErrors = luggageErrors,
                    ),
                )
            }
            return false
        }

        val request = SubmitReviewRequest(
            expectedRevisionId = detail.currentRevision.revisionId,
            expectedRowVersion = detail.rowVersion,
            decision = dialog.decision,
            reason = trimmedReason.takeIf { it.isNotEmpty() },
            luggageDecisions = decisionInputs,
        )

        _state.update {
            it.copy(
                sendState = SendState.SENDING,
                actionError = null,
                reviewDialog = it.reviewDialog.copy(submitError = null),
            )
        }
        reviewJob?.cancel()
        reviewJob = viewModelScope.launch {
            when (val outcome = requestGateway.submitReview(detail.bookingId, request)) {
                is OperationOutcome.Succeeded -> _state.update {
                    it.copy(
                        detail = outcome.data,
                        sendState = SendState.SYNCED,
                        pendingOperation = null,
                        actionError = null,
                        reviewDialog = ReviewDialogState(visible = false),
                    )
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = listPendingOps()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = OP_REVIEW_BOOKING,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.bookingPayloadJson(detail.bookingId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    _state.update {
                        it.copy(
                            sendState = SendState.UNKNOWN,
                            pendingOperation = saved,
                            actionError = outcome.message,
                            reviewDialog = it.reviewDialog.copy(visible = false),
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    when (val err = outcome.error) {
                        is AppError.Forbidden -> _state.update {
                            it.copy(
                                detail = null,
                                permissionRevoked = true,
                                error = err.message,
                                sendState = SendState.FAILED,
                                reviewDialog = ReviewDialogState(visible = false),
                            )
                        }
                        is AppError.VersionConflict -> {
                            _state.update {
                                it.copy(
                                    sendState = SendState.FAILED,
                                    actionError = err.message,
                                    reviewDialog = it.reviewDialog.copy(visible = false),
                                )
                            }
                            if (err.code == "VERSION_CONFLICT") {
                                load(detail.bookingId, preserveActionError = true)
                            }
                        }
                        is AppError.Validation -> {
                            var mappedReasonError: String? = null
                            val mappedLuggageErrors = linkedMapOf<String, String>()
                            val unmappedMessages = mutableListOf<String>()

                            err.fields.forEach { (key, message) ->
                                if (key == "reason") {
                                    mappedReasonError = message
                                } else {
                                    val match = LUGGAGE_FIELD_REGEX.matchEntire(key)
                                    val idx = match?.groupValues?.get(1)?.toIntOrNull()
                                    val fieldName = match?.groupValues?.get(2)
                                    val itemId = idx?.let { index ->
                                        request.luggageDecisions.getOrNull(index)?.luggageItemId
                                            ?: detail.currentRevision.luggageItems.getOrNull(index)?.id
                                            ?: _state.value.reviewDialog.luggageDecisions.getOrNull(index)?.luggageItemId
                                    }
                                    if (itemId != null && fieldName != null) {
                                        if (fieldName == "acceptedPieces") {
                                            mappedLuggageErrors[piecesErrorKey(itemId)] = message
                                        } else {
                                            mappedLuggageErrors[noteErrorKey(itemId)] = message
                                        }
                                    } else {
                                        unmappedMessages += message
                                    }
                                }
                            }

                            val dialogSubmitError = when {
                                unmappedMessages.isNotEmpty() -> unmappedMessages.joinToString("\n")
                                mappedReasonError == null && mappedLuggageErrors.isEmpty() -> err.message
                                else -> null
                            }

                            _state.update { curState ->
                                curState.copy(
                                    sendState = SendState.FAILED,
                                    actionError = err.message,
                                    reviewDialog = curState.reviewDialog.copy(
                                        visible = true,
                                        reasonError = mappedReasonError,
                                        luggageErrors = mappedLuggageErrors,
                                        submitError = dialogSubmitError,
                                    ),
                                )
                            }
                        }
                        else -> _state.update { curState ->
                            curState.copy(
                                sendState = SendState.FAILED,
                                actionError = err.message,
                                reviewDialog = curState.reviewDialog.copy(
                                    visible = true,
                                    submitError = err.message,
                                ),
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(sendState = SendState.NOT_SENT)
                }
            }
        }
        return true
    }

    fun checkPendingResult() {
        val pending = _state.value.pendingOperation ?: return
        if (_state.value.sendState == SendState.SENDING) return

        _state.update { it.copy(sendState = SendState.SENDING, actionError = null) }
        viewModelScope.launch {
            when (val outcome = reconcilePendingOp(pending)) {
                is OperationOutcome.Succeeded -> {
                    _state.update {
                        it.copy(
                            detail = outcome.data ?: it.detail,
                            sendState = if (outcome.data != null) SendState.SYNCED else SendState.NOT_SENT,
                            pendingOperation = null,
                            actionError = if (outcome.data == null) {
                                "Máy chủ chưa ghi nhận kết quả duyệt trước đó. Bạn có thể thực hiện lại."
                            } else {
                                null
                            },
                        )
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(sendState = SendState.UNKNOWN, actionError = outcome.message)
                }
                is OperationOutcome.Failed -> _state.update {
                    it.copy(sendState = SendState.FAILED, pendingOperation = null, actionError = outcome.error.message)
                }
                OperationOutcome.StaleSession -> _state.update { it.copy(sendState = SendState.NOT_SENT) }
            }
        }
    }

    fun openConfirmSeatsDialog() {
        if (!_state.value.canOpenConfirmSeats) return
        _state.update {
            it.copy(
                showConfirmSeatsDialog = true,
                confirmError = null,
                confirmErrorCode = null,
            )
        }
    }

    fun dismissConfirmSeatsDialog() {
        _state.update { it.copy(showConfirmSeatsDialog = false) }
    }

    fun confirmSeats() {
        val cur = _state.value
        val detail = cur.detail ?: return
        val quote = detail.currentQuote ?: return
        if (!cur.canOpenConfirmSeats) return

        val gw = seatConfirmGateway
        if (gw == null) {
            _state.update {
                it.copy(
                    showConfirmSeatsDialog = false,
                    confirmSendState = SendState.FAILED,
                    confirmError = "Dịch vụ xác nhận chỗ chưa được cấu hình.",
                )
            }
            return
        }

        val request = ConfirmSeatsRequest(
            expectedRevisionId = detail.currentRevision.revisionId,
            expectedQuoteId = quote.quoteId,
            expectedRowVersion = detail.rowVersion,
        )

        _state.update {
            it.copy(
                showConfirmSeatsDialog = false,
                confirmSendState = SendState.SENDING,
                confirmError = null,
                confirmErrorCode = null,
            )
        }

        confirmJob?.cancel()
        confirmJob = viewModelScope.launch {
            when (val outcome = gw.confirmBookingSeats(detail.bookingId, request)) {
                is OperationOutcome.Succeeded -> {
                    _state.update {
                        it.copy(
                            detail = outcome.data,
                            confirmSendState = SendState.SYNCED,
                            pendingConfirmOperation = null,
                            confirmError = null,
                            confirmErrorCode = null,
                            notifyRefreshStaffRequestsEvent = true,
                        )
                    }
                    load(detail.bookingId)
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = gw.listPendingOperations()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = OP_CONFIRM_BOOKING_SEATS,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.bookingPayloadJson(detail.bookingId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    _state.update {
                        it.copy(
                            confirmSendState = SendState.UNKNOWN,
                            pendingConfirmOperation = saved,
                            confirmError = outcome.message,
                            showConfirmSeatsDialog = false,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    when (val err = outcome.error) {
                        is AppError.Forbidden -> _state.update {
                            it.copy(
                                detail = null,
                                permissionRevoked = true,
                                error = err.message,
                                confirmSendState = SendState.FAILED,
                                showConfirmSeatsDialog = false,
                                reviewDialog = ReviewDialogState(visible = false),
                                pendingOperation = null,
                                pendingConfirmOperation = null,
                            )
                        }
                        is AppError.VersionConflict -> {
                            _state.update {
                                it.copy(
                                    confirmSendState = SendState.FAILED,
                                    confirmError = err.message,
                                    confirmErrorCode = err.code,
                                    actionError = err.message,
                                )
                            }
                            if (err.code == "VERSION_CONFLICT") {
                                load(detail.bookingId, preserveActionError = true)
                            }
                        }
                        is AppError.BusinessRule -> {
                            val formatted = formatConfirmBusinessError(err, detail.moneySummary.netFundsVnd)
                            _state.update {
                                it.copy(
                                    confirmSendState = SendState.FAILED,
                                    confirmError = formatted,
                                    confirmErrorCode = err.code,
                                )
                            }
                        }
                        else -> _state.update {
                            it.copy(
                                confirmSendState = SendState.FAILED,
                                confirmError = err.message,
                                confirmErrorCode = null,
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(confirmSendState = SendState.NOT_SENT)
                }
            }
        }
    }

    fun checkPendingConfirmResult() {
        val cur = _state.value
        val pending = cur.pendingConfirmOperation ?: return
        val gw = seatConfirmGateway ?: return
        if (cur.confirmSendState == SendState.SENDING) return

        _state.update {
            it.copy(
                confirmSendState = SendState.SENDING,
                confirmError = null,
                confirmErrorCode = null,
            )
        }

        confirmJob?.cancel()
        confirmJob = viewModelScope.launch {
            when (val outcome = gw.reconcilePendingOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val confirmedDetail = outcome.data
                    if (confirmedDetail != null) {
                        _state.update {
                            it.copy(
                                detail = confirmedDetail,
                                confirmSendState = SendState.SYNCED,
                                pendingConfirmOperation = null,
                                confirmError = null,
                                confirmErrorCode = null,
                                notifyRefreshStaffRequestsEvent = true,
                            )
                        }
                        load(confirmedDetail.bookingId)
                    } else {
                        _state.update {
                            it.copy(
                                confirmSendState = SendState.NOT_SENT,
                                pendingConfirmOperation = null,
                                confirmError = "Máy chủ chưa ghi nhận thao tác xác nhận chỗ trước đó. Bạn có thể kiểm tra lại và thực hiện lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(confirmSendState = SendState.UNKNOWN, confirmError = outcome.message)
                }
                is OperationOutcome.Failed -> {
                    if (outcome.error is AppError.Forbidden) {
                        _state.update {
                            it.copy(
                                detail = null,
                                permissionRevoked = true,
                                error = outcome.error.message,
                                confirmSendState = SendState.FAILED,
                                pendingOperation = null,
                                pendingConfirmOperation = null,
                                showConfirmSeatsDialog = false,
                                reviewDialog = ReviewDialogState(visible = false),
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                confirmSendState = SendState.FAILED,
                                pendingConfirmOperation = null,
                                confirmError = outcome.error.message,
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(confirmSendState = SendState.NOT_SENT)
                }
            }
        }
    }

    // ================= DIRECT RECEIPT SHORTCUT (N05 · canReceiveMoney) =================

    fun openDirectReceiptDialog() {
        val cur = _state.value
        val detail = cur.detail ?: return
        if (!detail.myPermissions.canReceiveMoney) return
        val existingPending = cur.receiptDialog.pendingOperation?.takeIf {
            PendingOperationMatcher.matchesBookingId(it, detail.bookingId)
        }
        val suggested = detail.moneySummary.remainingVnd.takeIf { it > 0L }?.toString().orEmpty()
        _state.update { state ->
            state.copy(
                receiptDialog = if (existingPending != null) {
                    state.receiptDialog.copy(
                        visible = true,
                        bookingId = detail.bookingId,
                        bookingCode = detail.code,
                        sendState = SendState.UNKNOWN,
                        pendingOperation = existingPending,
                    )
                } else {
                    RecordReceiptDialogState(
                        visible = true,
                        bookingId = detail.bookingId,
                        bookingCode = detail.code,
                        claimId = null,
                        amountVndInput = suggested,
                        method = "CASH",
                        referenceText = "",
                        receivedAtVnInput = StaffFinanceValidator.formatCurrentVnInput(),
                    )
                },
            )
        }
    }

    fun dismissDirectReceiptDialog() {
        _state.update { it.copy(receiptDialog = it.receiptDialog.copy(visible = false)) }
    }

    fun onDirectReceiptAmountChange(value: String) {
        _state.update {
            it.copy(receiptDialog = it.receiptDialog.copy(amountVndInput = value.filter(Char::isDigit), amountError = null, submitError = null))
        }
    }

    fun onDirectReceiptMethodChange(method: String) {
        _state.update { it.copy(receiptDialog = it.receiptDialog.copy(method = method, submitError = null)) }
    }

    fun onDirectReceiptReferenceChange(value: String) {
        _state.update { it.copy(receiptDialog = it.receiptDialog.copy(referenceText = value, referenceError = null, submitError = null)) }
    }

    fun onDirectReceiptReceivedAtChange(value: String) {
        _state.update { it.copy(receiptDialog = it.receiptDialog.copy(receivedAtVnInput = value, receivedAtError = null, submitError = null)) }
    }

    fun submitDirectReceipt(): Boolean {
        val cur = _state.value
        val detail = cur.detail ?: return false
        val dlg = cur.receiptDialog
        val gw = financeGateway ?: return false
        if (!detail.myPermissions.canReceiveMoney || !dlg.canSubmit) return false

        val validation = StaffFinanceValidator.validateReceipt(
            claimId = null,
            amountVndInput = dlg.amountVndInput,
            method = dlg.method,
            referenceText = dlg.referenceText,
            receivedAtVnInput = dlg.receivedAtVnInput,
        )
        if (validation.request == null) {
            _state.update {
                it.copy(
                    receiptDialog = it.receiptDialog.copy(
                        amountError = validation.amountError,
                        referenceError = validation.referenceError,
                        receivedAtError = validation.receivedAtError,
                    ),
                )
            }
            return false
        }

        _state.update {
            it.copy(
                receiptDialog = it.receiptDialog.copy(
                    amountError = null,
                    referenceError = null,
                    receivedAtError = null,
                    sendState = SendState.SENDING,
                    submitError = null,
                    submitErrorCode = null,
                ),
            )
        }

        receiptJob?.cancel()
        receiptJob = viewModelScope.launch {
            when (val outcome = gw.recordPaymentReceipt(detail.bookingId, validation.request)) {
                is OperationOutcome.Succeeded -> {
                    _state.update {
                        it.copy(
                            detail = outcome.data,
                            receiptDialog = RecordReceiptDialogState(visible = false),
                            notifyRefreshStaffFinanceEvent = true,
                            notifyRefreshStaffRequestsEvent = true,
                        )
                    }
                    load(detail.bookingId)
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = gw.listPendingOperations().firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = StaffFinanceViewModel.OP_RECORD_PAYMENT_RECEIPT,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.bookingPayloadJson(detail.bookingId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    _state.update {
                        it.copy(
                            receiptDialog = it.receiptDialog.copy(
                                sendState = SendState.UNKNOWN,
                                pendingOperation = saved,
                                submitError = outcome.message,
                            ),
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    when (val err = outcome.error) {
                        is AppError.Forbidden -> _state.update {
                            it.copy(
                                detail = null,
                                permissionRevoked = true,
                                error = err.message,
                                receiptDialog = RecordReceiptDialogState(visible = false),
                            )
                        }
                        is AppError.Validation -> _state.update {
                            it.copy(
                                receiptDialog = it.receiptDialog.copy(
                                    sendState = SendState.FAILED,
                                    amountError = err.fields["amountVnd"],
                                    referenceError = err.fields["referenceText"],
                                    receivedAtError = err.fields["receivedAt"],
                                    submitError = if (err.fields.isEmpty()) err.message else null,
                                ),
                            )
                        }
                        is AppError.BusinessRule -> _state.update {
                            it.copy(
                                receiptDialog = it.receiptDialog.copy(
                                    sendState = SendState.FAILED,
                                    submitErrorCode = err.code,
                                    submitError = StaffFinanceValidator.formatBusinessRuleMessage(err.code, err.message),
                                ),
                            )
                        }
                        else -> _state.update {
                            it.copy(
                                receiptDialog = it.receiptDialog.copy(
                                    sendState = SendState.FAILED,
                                    submitError = err.message,
                                ),
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(receiptDialog = it.receiptDialog.copy(sendState = SendState.NOT_SENT))
                }
            }
        }
        return true
    }

    fun checkPendingDirectReceiptResult() {
        val pending = _state.value.receiptDialog.pendingOperation ?: return
        val gw = financeGateway ?: return
        if (_state.value.receiptDialog.sendState == SendState.SENDING) return

        _state.update { it.copy(receiptDialog = it.receiptDialog.copy(sendState = SendState.SENDING, submitError = null)) }
        receiptJob?.cancel()
        receiptJob = viewModelScope.launch {
            when (val outcome = gw.reconcileReceiptOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val data = outcome.data
                    if (data != null) {
                        _state.update {
                            it.copy(
                                detail = data,
                                receiptDialog = RecordReceiptDialogState(visible = false),
                                notifyRefreshStaffFinanceEvent = true,
                                notifyRefreshStaffRequestsEvent = true,
                            )
                        }
                        load(data.bookingId)
                    } else {
                        _state.update {
                            it.copy(
                                receiptDialog = it.receiptDialog.copy(
                                    sendState = SendState.NOT_SENT,
                                    pendingOperation = null,
                                    infoMessage = "Máy chủ chưa ghi nhận phiếu thu trước đó. Bạn có thể gửi lại.",
                                ),
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(receiptDialog = it.receiptDialog.copy(sendState = SendState.UNKNOWN, submitError = outcome.message))
                }
                is OperationOutcome.Failed -> {
                    if (outcome.error is AppError.Forbidden) {
                        _state.update {
                            it.copy(
                                detail = null,
                                permissionRevoked = true,
                                error = outcome.error.message,
                                pendingOperation = null,
                                pendingConfirmOperation = null,
                                showConfirmSeatsDialog = false,
                                reviewDialog = ReviewDialogState(visible = false),
                                receiptDialog = RecordReceiptDialogState(visible = false),
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                receiptDialog = it.receiptDialog.copy(
                                    sendState = SendState.FAILED,
                                    pendingOperation = null,
                                    submitError = outcome.error.message,
                                ),
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(receiptDialog = it.receiptDialog.copy(sendState = SendState.NOT_SENT))
                }
            }
        }
    }

    private fun formatConfirmBusinessError(error: AppError.BusinessRule, netFundsVnd: Long): String =
        when (error.code) {
            "INSUFFICIENT_CAPACITY" -> if (netFundsVnd > 0L) {
                "Chuyến đã hết chỗ trống (${error.message}). Khoản tiền đã thu hợp lệ (${VeQueFormatters.formatVnd(netFundsVnd)}) vẫn được giữ nguyên trên sổ tiền để xử lý đổi chuyến hoặc hoàn tiền (Phase 6)."
            } else {
                "Chuyến đã hết chỗ trống (${error.message}). Không thể phân bổ thêm chỗ."
            }
            "PREPAY_NOT_MET" -> "Chưa đủ số tiền trả trước hợp lệ (${error.message}). Khai báo tự nhập của khách không tự cộng vào tiền thực nhận."
            "LUGGAGE_NOT_ACCEPTED" -> "Hành lý chưa được chấp nhận đủ 100% (${error.message}). Vui lòng kiểm tra lại kết quả duyệt hành lý."
            "QUOTE_NOT_ACCEPTED" -> "Khách chưa đồng ý báo giá hiện hành (${error.message})."
            "TRIP_NOT_OPEN" -> "Chuyến hiện không ở trạng thái mở bán (${error.message})."
            "BOOKING_NOT_CONFIRMABLE" -> "Đơn hiện không đủ điều kiện xác nhận chỗ (${error.message})."
            else -> error.message
        }

    fun openAcceptDecisionDialog() {
        val cur = _state.value
        if (!cur.canAcceptDirect) return
        _state.update {
            it.copy(
                decisionError = null,
                decisionDialog = DecisionDialogState(visible = true, decision = "ACCEPT"),
            )
        }
    }

    fun openRejectDecisionDialog() {
        val cur = _state.value
        if (!cur.canRejectDirect) return
        _state.update {
            it.copy(
                decisionError = null,
                decisionDialog = DecisionDialogState(visible = true, decision = "REJECT"),
            )
        }
    }

    fun dismissDecisionDialog() {
        if (_state.value.decisionSendState == SendState.SENDING) return
        _state.update { it.copy(decisionDialog = DecisionDialogState(visible = false)) }
    }

    fun onDecisionReasonChange(reason: String) {
        _state.update {
            it.copy(
                decisionDialog = it.decisionDialog.copy(
                    reason = reason,
                    reasonError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun submitDecision(): Boolean {
        val cur = _state.value
        val detail = cur.detail ?: return false
        val dialog = cur.decisionDialog
        if (cur.decisionSendState == SendState.SENDING || cur.decisionSendState == SendState.UNKNOWN) return false

        val trimmedReason = dialog.reason.trim().takeIf { it.isNotEmpty() }
        if (dialog.decision == "REJECT" && (trimmedReason == null || trimmedReason.length !in 2..500)) {
            _state.update {
                it.copy(
                    decisionDialog = it.decisionDialog.copy(
                        reasonError = "Vui lòng nhập lý do từ chối (2–500 ký tự).",
                    ),
                )
            }
            return false
        }

        val req = BookingDecisionRequest(
            expectedRevisionId = detail.currentRevision.revisionId,
            expectedRowVersion = detail.rowVersion,
            decision = dialog.decision,
            reason = trimmedReason,
        )
        _state.update {
            it.copy(
                decisionSendState = SendState.SENDING,
                decisionError = null,
                decisionDialog = it.decisionDialog.copy(submitError = null, reasonError = null),
            )
        }
        decisionJob?.cancel()
        decisionJob = viewModelScope.launch {
            when (val outcome = requestGateway.decideBooking(detail.bookingId, req)) {
                is OperationOutcome.Succeeded -> {
                    _state.update {
                        it.copy(
                            detail = outcome.data,
                            decisionSendState = SendState.SYNCED,
                            decisionError = null,
                            pendingDecisionOperation = null,
                            decisionDialog = DecisionDialogState(visible = false),
                            notifyRefreshStaffRequestsEvent = true,
                        )
                    }
                }
                is OperationOutcome.UnknownOutcome -> {
                    val pendingOp = listPendingOps().firstOrNull {
                        it.operationType == outcome.operationType && it.clientKey == outcome.clientKey
                    }
                    _state.update {
                        it.copy(
                            decisionSendState = SendState.UNKNOWN,
                            decisionError = outcome.message,
                            pendingDecisionOperation = pendingOp,
                            decisionDialog = DecisionDialogState(visible = false),
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    when (val err = outcome.error) {
                        is AppError.Forbidden -> _state.update {
                            it.copy(
                                detail = null,
                                permissionRevoked = true,
                                error = err.message,
                                decisionSendState = SendState.NOT_SENT,
                                pendingDecisionOperation = null,
                                decisionDialog = DecisionDialogState(visible = false),
                            )
                        }
                        is AppError.VersionConflict -> {
                            _state.update {
                                it.copy(
                                    decisionSendState = SendState.FAILED,
                                    decisionError = err.message,
                                    decisionDialog = DecisionDialogState(visible = false),
                                )
                            }
                            load(detail.bookingId, preserveActionError = true)
                        }
                        is AppError.Validation -> _state.update {
                            it.copy(
                                decisionSendState = SendState.FAILED,
                                decisionError = err.message,
                                decisionDialog = it.decisionDialog.copy(
                                    reasonError = err.fields["reason"],
                                    submitError = err.message,
                                ),
                            )
                        }
                        else -> _state.update {
                            it.copy(
                                decisionSendState = SendState.FAILED,
                                decisionError = err.message,
                                decisionDialog = it.decisionDialog.copy(submitError = err.message),
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(decisionSendState = SendState.NOT_SENT)
                }
            }
        }
        return true
    }

    fun checkPendingDecisionResult() {
        val pending = _state.value.pendingDecisionOperation ?: return
        if (_state.value.decisionSendState == SendState.SENDING) return
        _state.update { it.copy(decisionSendState = SendState.SENDING, decisionError = null) }
        decisionJob?.cancel()
        decisionJob = viewModelScope.launch {
            when (val outcome = reconcilePendingOp(pending)) {
                is OperationOutcome.Succeeded -> {
                    val data = outcome.data
                    if (data != null) {
                        _state.update {
                            it.copy(
                                detail = data,
                                decisionSendState = SendState.SYNCED,
                                pendingDecisionOperation = null,
                                decisionError = null,
                                notifyRefreshStaffRequestsEvent = true,
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                decisionSendState = SendState.NOT_SENT,
                                pendingDecisionOperation = null,
                                decisionError = "Máy chủ chưa ghi nhận thao tác trước đó. Bạn có thể thực hiện lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(decisionSendState = SendState.UNKNOWN, decisionError = outcome.message)
                }
                is OperationOutcome.Failed -> _state.update {
                    it.copy(
                        decisionSendState = SendState.FAILED,
                        pendingDecisionOperation = null,
                        decisionError = outcome.error.message,
                    )
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(decisionSendState = SendState.NOT_SENT)
                }
            }
        }
    }

    companion object {
        const val OP_REVIEW_BOOKING = "REVIEW_BOOKING"
        const val OP_CONFIRM_BOOKING_SEATS = "CONFIRM_BOOKING_SEATS"
        const val OP_DECIDE_BOOKING = "DECIDE_BOOKING"
        private val VALID_OVERALL_DECISIONS = setOf("ACCEPTED", "NEEDS_EDIT", "REJECTED")
        private val VALID_LUGGAGE_DECISIONS = setOf("ACCEPTED", "PARTIAL", "REJECTED")
        private val LUGGAGE_FIELD_REGEX = Regex("""^luggageDecisions\[(\d+)]\.(.+)$""")

        fun piecesErrorKey(luggageItemId: String) = "pieces_$luggageItemId"
        fun noteErrorKey(luggageItemId: String) = "note_$luggageItemId"
    }
}
