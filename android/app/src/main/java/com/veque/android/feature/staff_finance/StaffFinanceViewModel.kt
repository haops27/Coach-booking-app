package com.veque.android.feature.staff_finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.staff_trips.StaffTripGateway
import com.veque.android.feature.staff_trips.StaffTripSummaryDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import javax.inject.Inject

enum class ClaimStatusFilter(val apiValue: String?, val label: String) {
    PENDING("PENDING", "Chờ kiểm tra"),
    NEEDS_REVIEW("NEEDS_REVIEW", "Cần bổ sung"),
    MATCHED("MATCHED", "Đã đối soát"),
    REJECTED("REJECTED", "Từ chối"),
    ALL(null, "Tất cả"),
}

data class ReviewClaimDialogState(
    val visible: Boolean = false,
    val claimId: String = "",
    val bookingId: String = "",
    val bookingCode: String = "",
    val decision: String = "NEEDS_REVIEW", // NEEDS_REVIEW | REJECTED
    val reviewNote: String = "",
    val noteError: String? = null,
    val sendState: SendState = SendState.NOT_SENT,
    val submitError: String? = null,
    val submitErrorCode: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val infoMessage: String? = null,
) {
    val canSubmit: Boolean
        get() = visible &&
            claimId.isNotBlank() &&
            sendState != SendState.SENDING &&
            sendState != SendState.UNKNOWN
}

data class StaffFinanceUiState(
    val loading: Boolean = false,
    val trips: List<StaffTripSummaryDto> = emptyList(),
    val selectedTripId: String? = null,
    val selectedStatus: ClaimStatusFilter = ClaimStatusFilter.PENDING,
    val items: List<StaffPaymentClaimItemDto> = emptyList(),
    val fetchedAt: String? = null,
    val isOffline: Boolean = false,
    val error: String? = null,
    val permissionRevoked: Boolean = false,
    val receiptDialog: RecordReceiptDialogState = RecordReceiptDialogState(),
    val reviewDialog: ReviewClaimDialogState = ReviewClaimDialogState(),
    val pendingReceiptOp: PendingOperationEntity? = null,
    val pendingReviewOp: PendingOperationEntity? = null,
    val reconcilingKey: String? = null,
    val infoMessage: String? = null,
)

@HiltViewModel
class StaffFinanceViewModel internal constructor(
    private val financeGateway: StaffFinanceGateway,
    private val tripGateway: StaffTripGateway? = null,
    private val nowProvider: () -> Instant = { Instant.now() },
) : ViewModel() {

    @Inject
    constructor(
        financeGateway: StaffFinanceGateway,
        tripGateway: StaffTripGateway,
    ) : this(
        financeGateway = financeGateway,
        tripGateway = tripGateway,
        nowProvider = { Instant.now() },
    )

    private val _state = MutableStateFlow(StaffFinanceUiState())
    val state: StateFlow<StaffFinanceUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var receiptJob: Job? = null
    private var reviewJob: Job? = null

    /** Cancels all active coroutines and wipes all RAM state + dialogs on logout/switch (AT13). */
    fun clearForSessionChange() {
        loadJob?.cancel()
        receiptJob?.cancel()
        reviewJob?.cancel()
        loadJob = null
        receiptJob = null
        reviewJob = null
        _state.value = StaffFinanceUiState()
    }

    fun loadInitial(initialTripId: String? = null) {
        if (!initialTripId.isNullOrBlank()) {
            _state.update { it.copy(selectedTripId = initialTripId) }
        }
        loadClaims(loadTrips = true)
    }

    fun refresh() = loadClaims(loadTrips = _state.value.trips.isEmpty())

    fun selectTrip(tripId: String?) {
        if (_state.value.selectedTripId == tripId && !_state.value.loading) return
        _state.update { it.copy(selectedTripId = tripId) }
        loadClaims(loadTrips = false)
    }

    fun selectStatus(status: ClaimStatusFilter) {
        if (_state.value.selectedStatus == status && !_state.value.loading) return
        _state.update { it.copy(selectedStatus = status) }
        loadClaims(loadTrips = false)
    }

    fun resetFilters() {
        _state.update { it.copy(selectedTripId = null, selectedStatus = ClaimStatusFilter.ALL) }
        loadClaims(loadTrips = false)
    }

    private fun loadClaims(loadTrips: Boolean) {
        loadJob?.cancel()
        val curTripId = _state.value.selectedTripId
        val curStatus = _state.value.selectedStatus
        _state.update {
            it.copy(
                loading = true,
                error = null,
                isOffline = false,
                permissionRevoked = false,
                infoMessage = null,
            )
        }
        loadJob = viewModelScope.launch {
            if (loadTrips && tripGateway != null) {
                when (val tripRes = tripGateway.listTrips(null)) {
                    is ApiResult.Success -> _state.update { it.copy(trips = tripRes.data.items) }
                    is ApiResult.Failure -> if (tripRes.error is AppError.Forbidden) {
                        clearRamOnForbidden(tripRes.error.message)
                        return@launch
                    }
                    ApiResult.StaleSession -> return@launch
                }
            }

            val pendingOps = financeGateway.listPendingOperations()
            val pendingReceipt = pendingOps.firstOrNull {
                it.operationType == OP_RECORD_PAYMENT_RECEIPT && it.sendState == SendState.UNKNOWN.name
            }
            val pendingReview = pendingOps.firstOrNull {
                it.operationType == OP_REVIEW_PAYMENT_CLAIM && it.sendState == SendState.UNKNOWN.name
            }

            when (val res = financeGateway.listPaymentClaims(tripId = curTripId, status = curStatus.apiValue)) {
                is ApiResult.Success -> _state.update { cur ->
                    cur.copy(
                        loading = false,
                        items = res.data.items,
                        fetchedAt = res.data.fetchedAt,
                        isOffline = false,
                        error = null,
                        permissionRevoked = false,
                        pendingReceiptOp = pendingReceipt,
                        pendingReviewOp = pendingReview,
                    )
                }
                is ApiResult.Failure -> {
                    when (val err = res.error) {
                        is AppError.Forbidden -> clearRamOnForbidden(err.message)
                        is AppError.Connectivity -> _state.update { cur ->
                            cur.copy(
                                loading = false,
                                isOffline = true,
                                error = err.message,
                                pendingReceiptOp = pendingReceipt,
                                pendingReviewOp = pendingReview,
                            )
                        }
                        else -> _state.update { cur ->
                            cur.copy(
                                loading = false,
                                isOffline = false,
                                error = err.message,
                                pendingReceiptOp = pendingReceipt,
                                pendingReviewOp = pendingReview,
                            )
                        }
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    // ================= RECORD RECEIPT DIALOG (N05) =================

    fun openReceiptDialogForClaim(claim: StaffPaymentClaimItemDto) {
        if (!claim.myPermissions.canReceiveMoney) return
        if (claim.status !in REVIEWABLE_CLAIM_STATUSES) return
        val matchingPending = _state.value.pendingReceiptOp?.takeIf {
            PendingOperationMatcher.matchesBookingId(it, claim.bookingId)
        }
        _state.update { cur ->
            cur.copy(
                receiptDialog = RecordReceiptDialogState(
                    visible = true,
                    bookingId = claim.bookingId,
                    bookingCode = claim.bookingCode,
                    claimId = claim.claimId,
                    amountVndInput = claim.claimedVnd.toString(),
                    method = "BANK_TRANSFER",
                    referenceText = claim.referenceText,
                    receivedAtVnInput = StaffFinanceValidator.formatIsoToVnInput(claim.claimedPaidAt, nowProvider()),
                    sendState = if (matchingPending != null) SendState.UNKNOWN else SendState.NOT_SENT,
                    pendingOperation = matchingPending,
                ),
            )
        }
    }

    fun dismissReceiptDialog() {
        _state.update { it.copy(receiptDialog = it.receiptDialog.copy(visible = false)) }
    }

    fun onReceiptAmountChange(value: String) {
        _state.update {
            it.copy(
                receiptDialog = it.receiptDialog.copy(
                    amountVndInput = value.filter(Char::isDigit),
                    amountError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun onReceiptMethodChange(method: String) {
        _state.update {
            it.copy(
                receiptDialog = it.receiptDialog.copy(
                    method = method,
                    submitError = null,
                ),
            )
        }
    }

    fun onReceiptReferenceChange(value: String) {
        _state.update {
            it.copy(
                receiptDialog = it.receiptDialog.copy(
                    referenceText = value,
                    referenceError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun onReceiptReceivedAtChange(value: String) {
        _state.update {
            it.copy(
                receiptDialog = it.receiptDialog.copy(
                    receivedAtVnInput = value,
                    receivedAtError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun submitRecordReceipt(): Boolean {
        val dlg = _state.value.receiptDialog
        if (!dlg.canSubmit) return false

        val validation = StaffFinanceValidator.validateReceipt(
            claimId = dlg.claimId,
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
                    infoMessage = null,
                ),
            )
        }

        receiptJob?.cancel()
        receiptJob = viewModelScope.launch {
            when (val outcome = financeGateway.recordPaymentReceipt(dlg.bookingId, validation.request)) {
                is OperationOutcome.Succeeded -> {
                    _state.update {
                        it.copy(
                            receiptDialog = RecordReceiptDialogState(visible = false),
                            pendingReceiptOp = null,
                            infoMessage = "Đã ghi nhận phiếu thu cho đơn ${dlg.bookingCode}.",
                        )
                    }
                    loadClaims(loadTrips = false)
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = financeGateway.listPendingOperations()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = OP_RECORD_PAYMENT_RECEIPT,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.bookingPayloadJson(dlg.bookingId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = nowProvider().toEpochMilli(),
                        )
                    _state.update {
                        it.copy(
                            pendingReceiptOp = saved,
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
                        is AppError.Forbidden -> clearRamOnForbidden(err.message)
                        is AppError.Validation -> {
                            val amtErr = err.fields["amountVnd"]
                            val refErr = err.fields["referenceText"]
                            val timeErr = err.fields["receivedAt"]
                            val unmapped = err.fields
                                .filterKeys { it !in setOf("amountVnd", "referenceText", "receivedAt") }
                                .values
                                .filter { it.isNotBlank() }
                            val generalMsg = when {
                                unmapped.isNotEmpty() -> unmapped.joinToString("\n")
                                amtErr == null && refErr == null && timeErr == null -> err.message
                                else -> null
                            }
                            _state.update {
                                it.copy(
                                    receiptDialog = it.receiptDialog.copy(
                                        sendState = SendState.FAILED,
                                        amountError = amtErr,
                                        referenceError = refErr,
                                        receivedAtError = timeErr,
                                        submitError = generalMsg,
                                        submitErrorCode = "VALIDATION_ERROR",
                                    ),
                                )
                            }
                        }
                        is AppError.BusinessRule -> {
                            val msg = StaffFinanceValidator.formatBusinessRuleMessage(err.code, err.message)
                            _state.update {
                                it.copy(
                                    receiptDialog = it.receiptDialog.copy(
                                        sendState = SendState.FAILED,
                                        submitError = msg,
                                        submitErrorCode = err.code,
                                        referenceError = if (err.code == "DUPLICATE_PAYMENT_REFERENCE") {
                                            "Mã tham chiếu đã tồn tại — kiểm tra lại để tránh cộng tiền 2 lần."
                                        } else {
                                            null
                                        },
                                    ),
                                )
                            }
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

    fun checkPendingReceiptResult() {
        val pending = _state.value.receiptDialog.pendingOperation ?: _state.value.pendingReceiptOp ?: return
        if (_state.value.reconcilingKey != null) return

        _state.update {
            it.copy(
                reconcilingKey = pending.clientKey,
                receiptDialog = it.receiptDialog.copy(sendState = SendState.SENDING, submitError = null),
            )
        }
        receiptJob?.cancel()
        receiptJob = viewModelScope.launch {
            when (val outcome = financeGateway.reconcileReceiptOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val data = outcome.data
                    if (data != null) {
                        _state.update {
                            it.copy(
                                reconcilingKey = null,
                                pendingReceiptOp = null,
                                receiptDialog = RecordReceiptDialogState(visible = false),
                                infoMessage = "Đã đối soát phiếu thu cho đơn ${data.code}.",
                            )
                        }
                        loadClaims(loadTrips = false)
                    } else {
                        _state.update {
                            it.copy(
                                reconcilingKey = null,
                                pendingReceiptOp = null,
                                receiptDialog = it.receiptDialog.copy(
                                    sendState = SendState.NOT_SENT,
                                    pendingOperation = null,
                                    infoMessage = "Máy chủ chưa ghi nhận phiếu thu trước đó. Bạn có thể kiểm tra lại và gửi lại.",
                                ),
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(
                        reconcilingKey = null,
                        receiptDialog = it.receiptDialog.copy(
                            sendState = SendState.UNKNOWN,
                            submitError = outcome.message,
                        ),
                    )
                }
                is OperationOutcome.Failed -> {
                    if (outcome.error is AppError.Forbidden) {
                        clearRamOnForbidden(outcome.error.message)
                    } else {
                        _state.update {
                            it.copy(
                                reconcilingKey = null,
                                pendingReceiptOp = null,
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
                    it.copy(
                        reconcilingKey = null,
                        receiptDialog = it.receiptDialog.copy(sendState = SendState.NOT_SENT),
                    )
                }
            }
        }
    }

    // ================= REVIEW CLAIM DIALOG (NEEDS_REVIEW / REJECTED) =================

    fun openReviewClaimDialog(claim: StaffPaymentClaimItemDto) {
        if (!claim.myPermissions.canReceiveMoney) return
        if (claim.status !in REVIEWABLE_CLAIM_STATUSES) return
        val matchingPending = _state.value.pendingReviewOp?.takeIf { pending ->
            PendingOperationMatcher.matchesBookingId(pending, claim.bookingId) ||
                !hasBookingIdInPayload(pending.payloadJson)
        }
        _state.update { cur ->
            cur.copy(
                reviewDialog = ReviewClaimDialogState(
                    visible = true,
                    claimId = claim.claimId,
                    bookingId = claim.bookingId,
                    bookingCode = claim.bookingCode,
                    decision = "NEEDS_REVIEW",
                    reviewNote = claim.reviewNote.orEmpty(),
                    sendState = if (matchingPending != null) SendState.UNKNOWN else SendState.NOT_SENT,
                    pendingOperation = matchingPending,
                ),
            )
        }
    }

    fun dismissReviewClaimDialog() {
        _state.update { it.copy(reviewDialog = it.reviewDialog.copy(visible = false)) }
    }

    fun onReviewDecisionChange(decision: String) {
        _state.update {
            it.copy(reviewDialog = it.reviewDialog.copy(decision = decision, submitError = null))
        }
    }

    fun onReviewNoteChange(note: String) {
        _state.update {
            it.copy(reviewDialog = it.reviewDialog.copy(reviewNote = note, noteError = null, submitError = null))
        }
    }

    fun submitReviewClaim(): Boolean {
        val dlg = _state.value.reviewDialog
        if (!dlg.canSubmit) return false

        val (request, noteError) = StaffFinanceValidator.validateReviewNote(dlg.decision, dlg.reviewNote)
        if (request == null) {
            _state.update { it.copy(reviewDialog = it.reviewDialog.copy(noteError = noteError)) }
            return false
        }

        _state.update {
            it.copy(
                reviewDialog = it.reviewDialog.copy(
                    noteError = null,
                    sendState = SendState.SENDING,
                    submitError = null,
                    submitErrorCode = null,
                    infoMessage = null,
                ),
            )
        }

        reviewJob?.cancel()
        reviewJob = viewModelScope.launch {
            when (val outcome = financeGateway.reviewPaymentClaim(dlg.claimId, request)) {
                is OperationOutcome.Succeeded -> {
                    _state.update {
                        it.copy(
                            reviewDialog = ReviewClaimDialogState(visible = false),
                            pendingReviewOp = null,
                            infoMessage = "Đã cập nhật trạng thái khai báo cho đơn ${dlg.bookingCode} (không cộng tiền vào sổ).",
                        )
                    }
                    loadClaims(loadTrips = false)
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = financeGateway.listPendingOperations()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = OP_REVIEW_PAYMENT_CLAIM,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.bookingPayloadJson(dlg.bookingId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = nowProvider().toEpochMilli(),
                        )
                    _state.update {
                        it.copy(
                            pendingReviewOp = saved,
                            reviewDialog = it.reviewDialog.copy(
                                sendState = SendState.UNKNOWN,
                                pendingOperation = saved,
                                submitError = outcome.message,
                            ),
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    when (val err = outcome.error) {
                        is AppError.Forbidden -> clearRamOnForbidden(err.message)
                        is AppError.Validation -> _state.update {
                            it.copy(
                                reviewDialog = it.reviewDialog.copy(
                                    sendState = SendState.FAILED,
                                    noteError = err.fields["reviewNote"],
                                    submitError = if (err.fields["reviewNote"] == null) err.message else null,
                                ),
                            )
                        }
                        is AppError.BusinessRule -> {
                            val msg = StaffFinanceValidator.formatBusinessRuleMessage(err.code, err.message)
                            _state.update {
                                it.copy(
                                    reviewDialog = it.reviewDialog.copy(
                                        sendState = SendState.FAILED,
                                        submitError = msg,
                                        submitErrorCode = err.code,
                                    ),
                                )
                            }
                        }
                        else -> _state.update {
                            it.copy(
                                reviewDialog = it.reviewDialog.copy(
                                    sendState = SendState.FAILED,
                                    submitError = err.message,
                                ),
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(reviewDialog = it.reviewDialog.copy(sendState = SendState.NOT_SENT))
                }
            }
        }
        return true
    }

    fun checkPendingReviewResult() {
        val pending = _state.value.reviewDialog.pendingOperation ?: _state.value.pendingReviewOp ?: return
        if (_state.value.reconcilingKey != null) return

        _state.update {
            it.copy(
                reconcilingKey = pending.clientKey,
                reviewDialog = it.reviewDialog.copy(sendState = SendState.SENDING, submitError = null),
            )
        }
        reviewJob?.cancel()
        reviewJob = viewModelScope.launch {
            when (val outcome = financeGateway.reconcileReviewClaimOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val data = outcome.data
                    if (data != null) {
                        _state.update {
                            it.copy(
                                reconcilingKey = null,
                                pendingReviewOp = null,
                                reviewDialog = ReviewClaimDialogState(visible = false),
                                infoMessage = "Đã đối soát kết quả xử lý khai báo cho đơn ${data.bookingCode}.",
                            )
                        }
                        loadClaims(loadTrips = false)
                    } else {
                        _state.update {
                            it.copy(
                                reconcilingKey = null,
                                pendingReviewOp = null,
                                reviewDialog = it.reviewDialog.copy(
                                    sendState = SendState.NOT_SENT,
                                    pendingOperation = null,
                                    infoMessage = "Máy chủ chưa ghi nhận kết quả đối soát trước đó. Bạn có thể thực hiện lại.",
                                ),
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(
                        reconcilingKey = null,
                        reviewDialog = it.reviewDialog.copy(
                            sendState = SendState.UNKNOWN,
                            submitError = outcome.message,
                        ),
                    )
                }
                is OperationOutcome.Failed -> {
                    if (outcome.error is AppError.Forbidden) {
                        clearRamOnForbidden(outcome.error.message)
                    } else {
                        _state.update {
                            it.copy(
                                reconcilingKey = null,
                                pendingReviewOp = null,
                                reviewDialog = it.reviewDialog.copy(
                                    sendState = SendState.FAILED,
                                    pendingOperation = null,
                                    submitError = outcome.error.message,
                                ),
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(
                        reconcilingKey = null,
                        reviewDialog = it.reviewDialog.copy(sendState = SendState.NOT_SENT),
                    )
                }
            }
        }
    }

    private fun clearRamOnForbidden(message: String) {
        _state.value = StaffFinanceUiState(
            permissionRevoked = true,
            error = message,
        )
    }

    private fun hasBookingIdInPayload(payloadJson: String): Boolean = runCatching {
        val obj = payloadJsonParser.parseToJsonElement(payloadJson) as? JsonObject ?: return false
        val bookingId = (obj["bookingId"] as? JsonPrimitive)?.contentOrNull
        val targetBookingId = (obj["targetBookingId"] as? JsonPrimitive)?.contentOrNull
        !bookingId.isNullOrBlank() || !targetBookingId.isNullOrBlank()
    }.getOrDefault(false)

    companion object {
        private val payloadJsonParser = Json { ignoreUnknownKeys = true }
        const val OP_RECORD_PAYMENT_RECEIPT = "RECORD_PAYMENT_RECEIPT"
        const val OP_REVIEW_PAYMENT_CLAIM = "REVIEW_PAYMENT_CLAIM"
        val REVIEWABLE_CLAIM_STATUSES = setOf("PENDING", "NEEDS_REVIEW")
    }
}
