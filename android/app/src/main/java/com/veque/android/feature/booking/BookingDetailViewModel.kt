package com.veque.android.feature.booking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.payments.BookingPaymentsDto
import com.veque.android.feature.payments.PaymentClaimDialogState
import com.veque.android.feature.payments.PaymentClaimValidator
import com.veque.android.feature.payments.PaymentGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Optional
import javax.inject.Inject

data class BookingDetailUiState(
    val bookingId: String = "",
    val loading: Boolean = false,
    val detail: BookingDetailDto? = null,
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
    val sendState: SendState = SendState.NOT_SENT,
    val actionError: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val showAcceptDialog: Boolean = false,
    val showRequestEditDialog: Boolean = false,
    val requestEditNote: String = "",
    val requestEditNoteError: String? = null,
    val showQuoteHistory: Boolean = false,
    val paymentClaim: PaymentClaimDialogState = PaymentClaimDialogState(),
    val notifyRefreshBookingsEvent: Boolean = false,
    val showCancelDialog: Boolean = false,
    val cancelReason: String = "",
    val cancelReasonError: String? = null,
    val cancelSendState: SendState = SendState.NOT_SENT,
    val cancelError: String? = null,
    val pendingCancelOperation: PendingOperationEntity? = null,
) {
    val canCancelBooking: Boolean
        get() {
            val d = detail ?: return false
            return d.status in CANCELLABLE_BOOKING_STATUSES &&
                d.trip.tripStatus != "CANCELLED" &&
                !isOffline &&
                cancelSendState != SendState.SENDING &&
                cancelSendState != SendState.UNKNOWN
        }
    val hasIncompleteQuote: Boolean
        get() {
            val q = detail?.currentQuote ?: return false
            return q.totalVnd == null || q.prepayVnd == null || q.lines.any { it.amountVnd == null }
        }

    val canAcceptQuote: Boolean
        get() {
            val d = detail ?: return false
            val q = d.currentQuote ?: return false
            return d.status == "WAITING_CUSTOMER" &&
                q.status == "OFFERED" &&
                !hasIncompleteQuote &&
                !isOffline &&
                sendState != SendState.SENDING &&
                sendState != SendState.UNKNOWN
        }

    val canRequestQuoteEdit: Boolean
        get() {
            val d = detail ?: return false
            val q = d.currentQuote ?: return false
            return d.status == "WAITING_CUSTOMER" &&
                q.status == "OFFERED" &&
                !isOffline &&
                sendState != SendState.SENDING &&
                sendState != SendState.UNKNOWN
        }

    val canEditBooking: Boolean
        get() {
            val status = detail?.status ?: return false
            return status in EDITABLE_BOOKING_STATUSES &&
                !isOffline &&
                sendState != SendState.SENDING &&
                sendState != SendState.UNKNOWN
        }

    val canOpenPaymentClaim: Boolean
        get() {
            val status = detail?.status ?: return false
            return status in PAYMENT_CLAIM_ELIGIBLE_STATUSES && !isOffline
        }

    companion object {
        val EDITABLE_BOOKING_STATUSES = setOf(
            "PENDING_REVIEW",
            "NEEDS_EDIT",
            "WAITING_CUSTOMER",
            "WAITING_CONFIRMATION",
        )
        val PAYMENT_CLAIM_ELIGIBLE_STATUSES = setOf(
            "WAITING_CONFIRMATION",
            "CONFIRMED",
        )
        val CANCELLABLE_BOOKING_STATUSES = setOf(
            "PENDING_REVIEW",
            "NEEDS_EDIT",
            "WAITING_CUSTOMER",
            "WAITING_CONFIRMATION",
            "CONFIRMED",
        )
        const val OP_CREATE_PAYMENT_CLAIM = "CREATE_PAYMENT_CLAIM"
        const val OP_CUSTOMER_CANCEL_BOOKING = "CUSTOMER_CANCEL_BOOKING"
    }
}

@HiltViewModel
class BookingDetailViewModel internal constructor(
    private val bookingGateway: BookingGateway,
    private val paymentGateway: PaymentGateway? = null,
    private val nowProvider: () -> Instant = { Instant.now() },
) : ViewModel() {

    @Inject
    constructor(
        bookingGateway: BookingGateway,
        paymentGateway: Optional<PaymentGateway>,
    ) : this(
        bookingGateway = bookingGateway,
        paymentGateway = paymentGateway.orElse(null),
    )

    private val _state = MutableStateFlow(BookingDetailUiState())
    val state: StateFlow<BookingDetailUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var paymentsLoadJob: Job? = null
    private var actionJob: Job? = null
    private var paymentActionJob: Job? = null

    /** Cancels all in-flight jobs and clears all RAM state including PaymentClaimDialog (AT13). */
    fun clearForSessionChange() {
        loadJob?.cancel()
        paymentsLoadJob?.cancel()
        actionJob?.cancel()
        paymentActionJob?.cancel()
        loadJob = null
        paymentsLoadJob = null
        actionJob = null
        paymentActionJob = null
        _state.value = BookingDetailUiState()
    }

    fun load(bookingId: String, preserveActionError: Boolean = false) {
        if (bookingId.isBlank()) return
        loadJob?.cancel()
        _state.update {
            it.copy(
                bookingId = bookingId,
                loading = true,
                error = null,
                actionError = if (preserveActionError) it.actionError else null,
            )
        }
        loadJob = viewModelScope.launch {
            val pendingQuoteOp = bookingGateway.listPendingOperations()
                .firstOrNull {
                    it.operationType == "RESPOND_QUOTE" &&
                        it.sendState == SendState.UNKNOWN.name &&
                        PendingOperationMatcher.matchesBookingId(it, bookingId)
                }
            val pendingClaimOp = paymentGateway?.listPendingOperations()
                ?.firstOrNull {
                    it.operationType == BookingDetailUiState.OP_CREATE_PAYMENT_CLAIM &&
                        it.sendState == SendState.UNKNOWN.name &&
                        PendingOperationMatcher.matchesBookingId(it, bookingId)
                }
            val pendingCancelOp = bookingGateway.listPendingOperations()
                .firstOrNull {
                    it.operationType == BookingDetailUiState.OP_CUSTOMER_CANCEL_BOOKING &&
                        it.sendState == SendState.UNKNOWN.name &&
                        PendingOperationMatcher.matchesBookingId(it, bookingId)
                }

            val (result, fallbackErr) = bookingGateway.getBookingDetail(bookingId)
            when (result) {
                is ApiResult.Success -> _state.update { cur ->
                    val nextSendState = when {
                        pendingQuoteOp != null -> SendState.UNKNOWN
                        preserveActionError && cur.actionError != null -> SendState.FAILED
                        else -> SendState.NOT_SENT
                    }
                    val nextClaimSendState = when {
                        pendingClaimOp != null -> SendState.UNKNOWN
                        cur.paymentClaim.sendState == SendState.UNKNOWN -> SendState.NOT_SENT
                        else -> cur.paymentClaim.sendState
                    }
                    val nextPaymentClaim = cur.paymentClaim.copy(
                        pendingOperation = pendingClaimOp,
                        sendState = nextClaimSendState,
                        submitError = if (pendingClaimOp == null && cur.paymentClaim.sendState == SendState.UNKNOWN) {
                            null
                        } else {
                            cur.paymentClaim.submitError
                        },
                    )
                    cur.copy(
                        loading = false,
                        detail = result.data.data,
                        isOffline = result.data.isOffline,
                        fetchedAt = Instant.ofEpochMilli(result.data.fetchedAtMillis),
                        error = fallbackErr?.message,
                        pendingOperation = pendingQuoteOp,
                        sendState = nextSendState,
                        pendingCancelOperation = pendingCancelOp,
                        cancelSendState = when {
                            pendingCancelOp != null -> SendState.UNKNOWN
                            preserveActionError && cur.cancelError != null -> SendState.FAILED
                            else -> SendState.NOT_SENT
                        },
                        paymentClaim = nextPaymentClaim,
                    )
                }
                is ApiResult.Failure -> _state.update { cur ->
                    val nextClaimSendState = when {
                        pendingClaimOp != null -> SendState.UNKNOWN
                        cur.paymentClaim.sendState == SendState.UNKNOWN -> SendState.NOT_SENT
                        else -> cur.paymentClaim.sendState
                    }
                    cur.copy(
                        loading = false,
                        error = result.error.message,
                        isOffline = false,
                        pendingOperation = pendingQuoteOp,
                        paymentClaim = cur.paymentClaim.copy(
                            pendingOperation = pendingClaimOp,
                            sendState = nextClaimSendState,
                            submitError = if (pendingClaimOp == null && cur.paymentClaim.sendState == SendState.UNKNOWN) {
                                null
                            } else {
                                cur.paymentClaim.submitError
                            },
                        ),
                    )
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun refresh() {
        val id = _state.value.bookingId
        if (id.isNotBlank()) load(id)
    }

    fun consumeRefreshBookingsEvent() {
        _state.update { it.copy(notifyRefreshBookingsEvent = false) }
    }

    fun toggleQuoteHistory() {
        _state.update { it.copy(showQuoteHistory = !it.showQuoteHistory) }
    }

    fun openAcceptDialog() {
        if (!_state.value.canAcceptQuote) return
        _state.update { it.copy(showAcceptDialog = true, actionError = null) }
    }

    fun dismissAcceptDialog() {
        _state.update { it.copy(showAcceptDialog = false) }
    }

    fun openRequestEditDialog() {
        if (!_state.value.canRequestQuoteEdit) return
        _state.update {
            it.copy(
                showRequestEditDialog = true,
                requestEditNoteError = null,
                actionError = null,
            )
        }
    }

    fun dismissRequestEditDialog() {
        _state.update { it.copy(showRequestEditDialog = false, requestEditNoteError = null) }
    }

    fun onRequestEditNoteChange(value: String) {
        _state.update {
            it.copy(
                requestEditNote = value,
                requestEditNoteError = null,
            )
        }
    }

    fun confirmAcceptQuote() {
        val cur = _state.value
        val detail = cur.detail ?: return
        val quote = detail.currentQuote ?: return
        if (!cur.canAcceptQuote) return

        _state.update { it.copy(showAcceptDialog = false, sendState = SendState.SENDING, actionError = null) }
        submitQuoteResponse(
            bookingId = detail.bookingId,
            request = QuoteResponseRequest(
                quoteId = quote.quoteId,
                expectedRowVersion = detail.rowVersion,
                action = "ACCEPT",
                note = null,
            ),
        )
    }

    fun submitRequestQuoteEdit(): Boolean {
        val cur = _state.value
        val detail = cur.detail ?: return false
        val quote = detail.currentQuote ?: return false
        val trimmed = cur.requestEditNote.trim()
        if (trimmed.length !in 2..500) {
            _state.update {
                it.copy(requestEditNoteError = "Nội dung yêu cầu điều chỉnh phải từ 2 đến 500 ký tự.")
            }
            return false
        }
        if (!cur.canRequestQuoteEdit) return false

        _state.update {
            it.copy(
                showRequestEditDialog = false,
                requestEditNoteError = null,
                sendState = SendState.SENDING,
                actionError = null,
            )
        }
        submitQuoteResponse(
            bookingId = detail.bookingId,
            request = QuoteResponseRequest(
                quoteId = quote.quoteId,
                expectedRowVersion = detail.rowVersion,
                action = "REQUEST_EDIT",
                note = trimmed,
            ),
        )
        return true
    }

    fun checkPendingResult() {
        val pending = _state.value.pendingOperation ?: return
        if (_state.value.sendState == SendState.SENDING) return
        _state.update { it.copy(sendState = SendState.SENDING, actionError = null) }
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            when (val outcome = bookingGateway.reconcilePendingOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    _state.update {
                        it.copy(
                            detail = outcome.data ?: it.detail,
                            sendState = if (outcome.data != null) SendState.SYNCED else SendState.NOT_SENT,
                            pendingOperation = null,
                            actionError = if (outcome.data == null) {
                                "Máy chủ chưa ghi nhận phản hồi trước đó. Bạn có thể thực hiện lại."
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

    // ================= U11: PAYMENT CLAIM DIALOG =================

    fun openPaymentClaimDialog() {
        val cur = _state.value
        val bookingId = cur.detail?.bookingId ?: cur.bookingId
        if (bookingId.isBlank()) return
        val defaultTime = cur.paymentClaim.claimedPaidAtVnInput.ifBlank {
            PaymentClaimValidator.formatCurrentVnInput(nowProvider())
        }
        _state.update {
            it.copy(
                paymentClaim = it.paymentClaim.copy(
                    isOpen = true,
                    claimedPaidAtVnInput = defaultTime,
                    loadError = null,
                    submitError = null,
                    infoMessage = null,
                ),
            )
        }
        loadBookingPayments(bookingId)
    }

    fun dismissPaymentClaimDialog() {
        paymentsLoadJob?.cancel()
        _state.update {
            it.copy(
                paymentClaim = it.paymentClaim.copy(
                    isOpen = false,
                    loadingPayments = false,
                ),
            )
        }
    }

    fun retryLoadPayments() {
        val bookingId = _state.value.detail?.bookingId ?: _state.value.bookingId
        if (bookingId.isNotBlank()) loadBookingPayments(bookingId)
    }

    fun onPaymentClaimAmountChange(value: String) {
        val digitsOnly = value.filter(Char::isDigit)
        _state.update {
            it.copy(
                paymentClaim = it.paymentClaim.copy(
                    claimedVndInput = digitsOnly,
                    claimedVndError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun onPaymentClaimPaidAtChange(value: String) {
        _state.update {
            it.copy(
                paymentClaim = it.paymentClaim.copy(
                    claimedPaidAtVnInput = value,
                    claimedPaidAtError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun onPaymentClaimReferenceChange(value: String) {
        _state.update {
            it.copy(
                paymentClaim = it.paymentClaim.copy(
                    referenceText = value,
                    referenceTextError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun submitPaymentClaim(): Boolean {
        val cur = _state.value
        val bookingId = cur.detail?.bookingId ?: cur.bookingId
        val claimState = cur.paymentClaim
        if (bookingId.isBlank() || !claimState.canSubmit || cur.isOffline) return false

        val validation = PaymentClaimValidator.validate(
            claimedVndInput = claimState.claimedVndInput,
            claimedPaidAtVnInput = claimState.claimedPaidAtVnInput,
            referenceText = claimState.referenceText,
            now = nowProvider(),
        )
        if (validation.request == null) {
            _state.update {
                it.copy(
                    paymentClaim = it.paymentClaim.copy(
                        claimedVndError = validation.claimedVndError,
                        claimedPaidAtError = validation.claimedPaidAtError,
                        referenceTextError = validation.referenceTextError,
                    ),
                )
            }
            return false
        }

        val gw = paymentGateway
        if (gw == null) {
            _state.update {
                it.copy(
                    paymentClaim = it.paymentClaim.copy(
                        sendState = SendState.FAILED,
                        submitError = "Dịch vụ thanh toán chưa được cấu hình.",
                    ),
                )
            }
            return false
        }

        _state.update {
            it.copy(
                paymentClaim = it.paymentClaim.copy(
                    claimedVndError = null,
                    claimedPaidAtError = null,
                    referenceTextError = null,
                    sendState = SendState.SENDING,
                    submitError = null,
                    infoMessage = null,
                ),
            )
        }

        paymentActionJob?.cancel()
        paymentActionJob = viewModelScope.launch {
            when (val outcome = gw.createPaymentClaim(bookingId, validation.request)) {
                is OperationOutcome.Succeeded -> {
                    onPaymentClaimSynced(bookingId, outcome.data)
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = gw.listPendingOperations()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = outcome.operationType,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.bookingPayloadJson(bookingId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = nowProvider().toEpochMilli(),
                        )
                    _state.update {
                        it.copy(
                            paymentClaim = it.paymentClaim.copy(
                                sendState = SendState.UNKNOWN,
                                pendingOperation = saved,
                                submitError = outcome.message,
                            ),
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    val err = outcome.error
                    if (err is AppError.Validation) {
                        val claimedVndErr = err.fields["claimedVnd"]
                        val claimedPaidAtErr = err.fields["claimedPaidAt"]
                        val referenceTextErr = err.fields["referenceText"]
                        val unmapped = err.fields
                            .filterKeys { it !in setOf("claimedVnd", "claimedPaidAt", "referenceText") }
                            .values
                            .filter { it.isNotBlank() }
                        val generalMsg = when {
                            unmapped.isNotEmpty() -> unmapped.joinToString("\n")
                            claimedVndErr == null && claimedPaidAtErr == null && referenceTextErr == null -> err.message
                            else -> null
                        }
                        _state.update {
                            it.copy(
                                paymentClaim = it.paymentClaim.copy(
                                    sendState = SendState.FAILED,
                                    claimedVndError = claimedVndErr,
                                    claimedPaidAtError = claimedPaidAtErr,
                                    referenceTextError = referenceTextErr,
                                    submitError = generalMsg,
                                ),
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                paymentClaim = it.paymentClaim.copy(
                                    sendState = SendState.FAILED,
                                    submitError = err.message,
                                ),
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> {
                    _state.update {
                        it.copy(paymentClaim = it.paymentClaim.copy(sendState = SendState.NOT_SENT))
                    }
                }
            }
        }
        return true
    }

    fun checkPendingPaymentClaim() {
        val cur = _state.value
        val bookingId = cur.detail?.bookingId ?: cur.bookingId
        val pending = cur.paymentClaim.pendingOperation ?: return
        val gw = paymentGateway ?: return
        if (cur.paymentClaim.sendState == SendState.SENDING) return

        _state.update {
            it.copy(
                paymentClaim = it.paymentClaim.copy(
                    sendState = SendState.SENDING,
                    submitError = null,
                    infoMessage = null,
                ),
            )
        }

        paymentActionJob?.cancel()
        paymentActionJob = viewModelScope.launch {
            when (val outcome = gw.reconcilePendingOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val updatedPayments = outcome.data
                    if (updatedPayments != null) {
                        onPaymentClaimSynced(bookingId, updatedPayments)
                    } else {
                        _state.update {
                            it.copy(
                                paymentClaim = it.paymentClaim.copy(
                                    sendState = SendState.NOT_SENT,
                                    pendingOperation = null,
                                    infoMessage = "Máy chủ chưa ghi nhận khai báo trước đó. Bạn có thể gửi lại.",
                                ),
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> {
                    _state.update {
                        it.copy(
                            paymentClaim = it.paymentClaim.copy(
                                sendState = SendState.UNKNOWN,
                                submitError = outcome.message,
                            ),
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    _state.update {
                        it.copy(
                            paymentClaim = it.paymentClaim.copy(
                                sendState = SendState.FAILED,
                                pendingOperation = null,
                                submitError = outcome.error.message,
                            ),
                        )
                    }
                }
                OperationOutcome.StaleSession -> {
                    _state.update {
                        it.copy(paymentClaim = it.paymentClaim.copy(sendState = SendState.NOT_SENT))
                    }
                }
            }
        }
    }

    private fun loadBookingPayments(bookingId: String) {
        val gw = paymentGateway
        if (gw == null) {
            _state.update {
                it.copy(
                    paymentClaim = it.paymentClaim.copy(
                        loadingPayments = false,
                        loadError = "Dịch vụ thanh toán chưa được cấu hình.",
                    ),
                )
            }
            return
        }
        paymentsLoadJob?.cancel()
        _state.update {
            it.copy(
                paymentClaim = it.paymentClaim.copy(
                    loadingPayments = true,
                    loadError = null,
                ),
            )
        }
        paymentsLoadJob = viewModelScope.launch {
            val pendingClaim = gw.listPendingOperations().firstOrNull {
                it.operationType == BookingDetailUiState.OP_CREATE_PAYMENT_CLAIM &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesBookingId(it, bookingId)
            }
            when (val res = gw.getBookingPayments(bookingId)) {
                is ApiResult.Success -> {
                    val data = res.data
                    val payeeInfo = PaymentClaimValidator.extractPayeeInfo(data.payeeSnapshot)
                    _state.update { cur ->
                        val prevClaim = cur.paymentClaim
                        val suggestedAmount = when {
                            prevClaim.claimedVndInput.isNotBlank() -> prevClaim.claimedVndInput
                            data.prepayVnd != null && data.prepayVnd > 0L -> data.prepayVnd.toString()
                            data.moneySummary.remainingVnd > 0L -> data.moneySummary.remainingVnd.toString()
                            else -> ""
                        }
                        cur.copy(
                            paymentClaim = prevClaim.copy(
                                loadingPayments = false,
                                loadError = null,
                                payments = data,
                                payeeInfo = payeeInfo,
                                claimedVndInput = suggestedAmount,
                                pendingOperation = pendingClaim ?: prevClaim.pendingOperation,
                                sendState = if (pendingClaim != null) SendState.UNKNOWN else prevClaim.sendState,
                            ),
                        )
                    }
                }
                is ApiResult.Failure -> {
                    _state.update { cur ->
                        cur.copy(
                            paymentClaim = cur.paymentClaim.copy(
                                loadingPayments = false,
                                loadError = res.error.message,
                                pendingOperation = pendingClaim ?: cur.paymentClaim.pendingOperation,
                                sendState = if (pendingClaim != null) SendState.UNKNOWN else cur.paymentClaim.sendState,
                            ),
                        )
                    }
                }
                ApiResult.StaleSession -> {
                    _state.update {
                        it.copy(paymentClaim = it.paymentClaim.copy(loadingPayments = false))
                    }
                }
            }
        }
    }

    private fun onPaymentClaimSynced(bookingId: String, updatedPayments: BookingPaymentsDto) {
        _state.update { cur ->
            val updatedDetail = cur.detail?.copy(
                moneySummary = updatedPayments.moneySummary,
                paymentClaims = updatedPayments.claims,
                paymentReceipts = updatedPayments.receipts,
            )
            cur.copy(
                detail = updatedDetail,
                notifyRefreshBookingsEvent = true,
                paymentClaim = PaymentClaimDialogState(
                    isOpen = false,
                    payments = updatedPayments,
                    payeeInfo = PaymentClaimValidator.extractPayeeInfo(updatedPayments.payeeSnapshot),
                    sendState = SendState.SYNCED,
                ),
            )
        }
        if (bookingId.isNotBlank()) {
            load(bookingId)
        }
    }

    fun openCancelDialog() {
        val cur = _state.value
        if (!cur.canCancelBooking) return
        _state.update {
            it.copy(
                showCancelDialog = true,
                cancelReasonError = null,
                cancelError = null,
            )
        }
    }

    fun dismissCancelDialog() {
        if (_state.value.cancelSendState == SendState.SENDING) return
        _state.update {
            it.copy(
                showCancelDialog = false,
                cancelReasonError = null,
            )
        }
    }

    fun onCancelReasonChange(reason: String) {
        _state.update {
            it.copy(
                cancelReason = reason,
                cancelReasonError = null,
                cancelError = null,
            )
        }
    }

    fun submitCancelBooking(): Boolean {
        val cur = _state.value
        val detail = cur.detail ?: return false
        if (!cur.canCancelBooking) return false

        val trimmed = cur.cancelReason.trim()
        if (trimmed.length !in 2..300) {
            _state.update { it.copy(cancelReasonError = "Vui lòng nhập lý do hủy (2–300 ký tự).") }
            return false
        }

        val req = CancelBookingRequest(
            expectedRowVersion = detail.rowVersion,
            reason = trimmed,
        )
        _state.update {
            it.copy(
                cancelSendState = SendState.SENDING,
                cancelReasonError = null,
                cancelError = null,
            )
        }
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            when (val outcome = bookingGateway.cancelBooking(detail.bookingId, req)) {
                is OperationOutcome.Succeeded -> _state.update {
                    it.copy(
                        detail = outcome.data,
                        showCancelDialog = false,
                        cancelReason = "",
                        cancelReasonError = null,
                        cancelSendState = SendState.SYNCED,
                        cancelError = null,
                        pendingCancelOperation = null,
                        notifyRefreshBookingsEvent = true,
                    )
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = bookingGateway.listPendingOperations()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                    _state.update {
                        it.copy(
                            showCancelDialog = false,
                            cancelSendState = SendState.UNKNOWN,
                            pendingCancelOperation = saved,
                            cancelError = outcome.message,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    val err = outcome.error
                    _state.update {
                        it.copy(
                            cancelSendState = SendState.FAILED,
                            cancelError = err.message,
                            cancelReasonError = (err as? AppError.Validation)?.fields?.get("reason"),
                        )
                    }
                    if (err is AppError.VersionConflict) {
                        _state.update { it.copy(showCancelDialog = false) }
                        load(detail.bookingId, preserveActionError = true)
                    }
                }
                OperationOutcome.StaleSession -> _state.update { it.copy(cancelSendState = SendState.NOT_SENT) }
            }
        }
        return true
    }

    fun checkPendingCancelResult() {
        val pending = _state.value.pendingCancelOperation ?: return
        if (_state.value.cancelSendState == SendState.SENDING) return
        _state.update { it.copy(cancelSendState = SendState.SENDING, cancelError = null) }
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            when (val outcome = bookingGateway.reconcilePendingOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val resolved = outcome.data
                    if (resolved != null) {
                        _state.update {
                            it.copy(
                                detail = resolved,
                                cancelSendState = SendState.SYNCED,
                                pendingCancelOperation = null,
                                cancelError = null,
                                cancelReason = "",
                                notifyRefreshBookingsEvent = true,
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                cancelSendState = SendState.NOT_SENT,
                                pendingCancelOperation = null,
                                cancelError = "Máy chủ chưa ghi nhận yêu cầu hủy trước đó. Bạn có thể thực hiện lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(cancelSendState = SendState.UNKNOWN, cancelError = outcome.message)
                }
                is OperationOutcome.Failed -> _state.update {
                    it.copy(
                        cancelSendState = SendState.FAILED,
                        pendingCancelOperation = null,
                        cancelError = outcome.error.message,
                    )
                }
                OperationOutcome.StaleSession -> _state.update { it.copy(cancelSendState = SendState.NOT_SENT) }
            }
        }
    }

    private fun submitQuoteResponse(bookingId: String, request: QuoteResponseRequest) {
        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            when (val outcome = bookingGateway.respondToQuote(bookingId, request)) {
                is OperationOutcome.Succeeded -> _state.update {
                    it.copy(
                        detail = outcome.data,
                        sendState = SendState.SYNCED,
                        pendingOperation = null,
                        actionError = null,
                        requestEditNote = "",
                        notifyRefreshBookingsEvent = true,
                    )
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = bookingGateway.listPendingOperations()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = outcome.operationType,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.bookingPayloadJson(bookingId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = nowProvider().toEpochMilli(),
                        )
                    _state.update {
                        it.copy(
                            sendState = SendState.UNKNOWN,
                            pendingOperation = saved,
                            actionError = outcome.message,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    val isVersionConflict = outcome.error is AppError.VersionConflict &&
                        outcome.error.code == "VERSION_CONFLICT"
                    _state.update {
                        it.copy(
                            sendState = SendState.FAILED,
                            actionError = outcome.error.message,
                        )
                    }
                    if (isVersionConflict) {
                        load(bookingId, preserveActionError = true)
                    }
                }
                OperationOutcome.StaleSession -> _state.update { it.copy(sendState = SendState.NOT_SENT) }
            }
        }
    }
}
