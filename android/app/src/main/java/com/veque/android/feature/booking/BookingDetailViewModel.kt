package com.veque.android.feature.booking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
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
) {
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

    companion object {
        val EDITABLE_BOOKING_STATUSES = setOf(
            "PENDING_REVIEW",
            "NEEDS_EDIT",
            "WAITING_CUSTOMER",
            "WAITING_CONFIRMATION",
        )
    }
}

@HiltViewModel
class BookingDetailViewModel @Inject constructor(
    private val bookingGateway: BookingGateway,
) : ViewModel() {

    private val _state = MutableStateFlow(BookingDetailUiState())
    val state: StateFlow<BookingDetailUiState> = _state.asStateFlow()

    fun load(bookingId: String, preserveActionError: Boolean = false) {
        if (bookingId.isBlank()) return
        _state.update {
            it.copy(
                bookingId = bookingId,
                loading = true,
                error = null,
                actionError = if (preserveActionError) it.actionError else null,
            )
        }
        viewModelScope.launch {
            val pending = bookingGateway.listPendingOperations()
                .firstOrNull {
                    it.operationType == "RESPOND_QUOTE" &&
                        it.sendState == SendState.UNKNOWN.name &&
                        PendingOperationMatcher.matchesBookingId(it, bookingId)
                }
            val (result, fallbackErr) = bookingGateway.getBookingDetail(bookingId)
            when (result) {
                is ApiResult.Success -> _state.update { cur ->
                    val nextSendState = when {
                        pending != null -> SendState.UNKNOWN
                        preserveActionError && cur.actionError != null -> SendState.FAILED
                        else -> SendState.NOT_SENT
                    }
                    cur.copy(
                        loading = false,
                        detail = result.data.data,
                        isOffline = result.data.isOffline,
                        fetchedAt = Instant.ofEpochMilli(result.data.fetchedAtMillis),
                        error = fallbackErr?.message,
                        pendingOperation = pending,
                        sendState = nextSendState,
                    )
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(
                        loading = false,
                        error = result.error.message,
                        isOffline = false,
                        pendingOperation = pending,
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
        viewModelScope.launch {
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

    private fun submitQuoteResponse(bookingId: String, request: QuoteResponseRequest) {
        viewModelScope.launch {
            when (val outcome = bookingGateway.respondToQuote(bookingId, request)) {
                is OperationOutcome.Succeeded -> _state.update {
                    it.copy(
                        detail = outcome.data,
                        sendState = SendState.SYNCED,
                        pendingOperation = null,
                        actionError = null,
                        requestEditNote = "",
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
                            lastAttemptAt = System.currentTimeMillis(),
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
