package com.veque.android.feature.staff_requests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.PendingOperationMatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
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
) {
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
                sendState != SendState.UNKNOWN
        }

    val hasAcceptedReviewForCurrentRevision: Boolean
        get() {
            val d = detail ?: return false
            val revId = d.currentRevision.revisionId
            return d.latestReview?.revisionId == revId && d.latestReview.decision == "ACCEPTED"
        }

    companion object {
        val REVIEWABLE_STATUSES = setOf("PENDING_REVIEW", "NEEDS_EDIT", "WAITING_CUSTOMER")
        val QUOTABLE_STATUSES = setOf("PENDING_REVIEW", "WAITING_CUSTOMER", "WAITING_CONFIRMATION")
    }
}

@HiltViewModel
class StaffRequestDetailViewModel internal constructor(
    private val requestGateway: StaffRequestGateway,
    private val listPendingOps: suspend () -> List<PendingOperationEntity>,
    private val reconcilePendingOp: suspend (PendingOperationEntity) -> OperationOutcome<StaffBookingDetailDto?>,
) : ViewModel() {

    @Inject
    constructor(
        requestGateway: StaffRequestGateway,
        operationLookup: StaffOperationLookup,
    ) : this(
        requestGateway = requestGateway,
        listPendingOps = operationLookup::listPendingOperations,
        reconcilePendingOp = operationLookup::reconcileStaffDetail,
    )

    private val _state = MutableStateFlow(StaffRequestDetailUiState())
    val state: StateFlow<StaffRequestDetailUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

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
            )
        }
        loadJob = viewModelScope.launch {
            val pending = listPendingOps().firstOrNull {
                it.operationType == OP_REVIEW_BOOKING &&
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
                    cur.copy(
                        loading = false,
                        detail = result.data,
                        error = null,
                        permissionRevoked = false,
                        pendingOperation = pending,
                        sendState = nextSendState,
                    )
                }
                is ApiResult.Failure -> {
                    val isForbidden = result.error is AppError.Forbidden
                    _state.update {
                        it.copy(
                            loading = false,
                            detail = if (isForbidden) null else it.detail,
                            permissionRevoked = isForbidden,
                            error = result.error.message,
                            pendingOperation = if (isForbidden) null else pending,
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
        _state.value = StaffRequestDetailUiState()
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
        viewModelScope.launch {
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

    companion object {
        const val OP_REVIEW_BOOKING = "REVIEW_BOOKING"
        private val VALID_OVERALL_DECISIONS = setOf("ACCEPTED", "NEEDS_EDIT", "REJECTED")
        private val VALID_LUGGAGE_DECISIONS = setOf("ACCEPTED", "PARTIAL", "REJECTED")
        private val LUGGAGE_FIELD_REGEX = Regex("""^luggageDecisions\[(\d+)]\.(.+)$""")

        fun piecesErrorKey(luggageItemId: String) = "pieces_$luggageItemId"
        fun noteErrorKey(luggageItemId: String) = "note_$luggageItemId"
    }
}
