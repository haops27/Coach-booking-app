package com.veque.android.feature.staff_finance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.feature.staff_trips.StaffTripGateway
import com.veque.android.feature.staff_trips.StaffTripSummaryDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.util.Optional
import javax.inject.Inject

data class RecordRefundDialogState(
    val visible: Boolean = false,
    val obligationId: String = "",
    val bookingCode: String = "",
    val maxRemainingVnd: Long = 0L,
    val amountVndInput: String = "",
    val method: String = "BANK_TRANSFER", // BANK_TRANSFER | CASH
    val recipientName: String = "",
    val recipientAccount: String = "",
    val referenceText: String = "",
    val paidAtVnInput: String = "",
    val amountError: String? = null,
    val recipientNameError: String? = null,
    val referenceError: String? = null,
    val paidAtError: String? = null,
    val submitError: String? = null,
) {
    val parsedAmountVnd: Long?
        get() = amountVndInput.trim().toLongOrNull()
}

data class StaffRefundUiState(
    val loading: Boolean = false,
    val trips: List<StaffTripSummaryDto> = emptyList(),
    val items: List<StaffRefundObligationItemDto> = emptyList(),
    val selectedTripId: String? = null,
    val selectedStatus: String? = null, // null = ALL | OPEN | CLOSED | VOID
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
    val permissionRevoked: Boolean = false,
    val sendState: SendState = SendState.NOT_SENT,
    val isSubmitting: Boolean = false,
    val actionError: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val refundDialog: RecordRefundDialogState = RecordRefundDialogState(),
    val notifyRefreshStaffRefundsEvent: Boolean = false,
) {
    val hasActiveFilter: Boolean
        get() = selectedTripId != null || selectedStatus != null

    fun canRecordRefund(item: StaffRefundObligationItemDto): Boolean =
        item.myPermissions.canRefund &&
            item.status == "OPEN" &&
            item.refundRemainingVnd > 0L &&
            !isOffline &&
            !isSubmitting &&
            sendState != SendState.SENDING &&
            sendState != SendState.UNKNOWN

    companion object {
        const val MIN_TEXT_LENGTH = 2
        const val MAX_TEXT_LENGTH = 120
        const val OP_RECORD_REFUND_PAYMENT = "RECORD_REFUND_PAYMENT"
        val VALID_METHODS: Set<String> = setOf("BANK_TRANSFER", "CASH")
        val STATUS_FILTERS: List<String?> = listOf(null, "OPEN", "CLOSED", "VOID")
    }
}

@HiltViewModel
class StaffRefundViewModel internal constructor(
    private val staffRefundGateway: StaffRefundGateway? = null,
    private val staffTripGateway: StaffTripGateway? = null,
    private val nowProvider: () -> Instant = { Instant.now() },
) : ViewModel() {

    @Inject
    constructor(
        staffRefundGateway: Optional<StaffRefundGateway>,
        staffTripGateway: StaffTripGateway,
    ) : this(
        staffRefundGateway = staffRefundGateway.orElse(null),
        staffTripGateway = staffTripGateway,
    )

    private val _state = MutableStateFlow(StaffRefundUiState())
    val state: StateFlow<StaffRefundUiState> = _state.asStateFlow()

    private var sessionGeneration: Long = 0L
    private var loadJob: Job? = null
    private var submitJob: Job? = null

    fun loadInitial() {
        loadInternal(reloadTrips = true, preserveActionError = false)
    }

    fun refresh(preserveActionError: Boolean = false) {
        loadInternal(reloadTrips = _state.value.trips.isEmpty(), preserveActionError = preserveActionError)
    }

    fun selectTrip(tripId: String?) {
        val normalized = tripId?.takeIf { it.isNotBlank() }
        if (_state.value.selectedTripId == normalized) return
        _state.update { it.copy(selectedTripId = normalized) }
        loadInternal(reloadTrips = false, preserveActionError = false)
    }

    fun selectStatus(status: String?) {
        val normalized = status?.takeIf { it.isNotBlank() }
        if (_state.value.selectedStatus == normalized) return
        _state.update { it.copy(selectedStatus = normalized) }
        loadInternal(reloadTrips = false, preserveActionError = false)
    }

    fun resetFilters() {
        _state.update { it.copy(selectedTripId = null, selectedStatus = null) }
        loadInternal(reloadTrips = false, preserveActionError = false)
    }

    fun openRecordRefundDialog(item: StaffRefundObligationItemDto) {
        if (!_state.value.canRecordRefund(item)) return
        _state.update {
            it.copy(
                refundDialog = RecordRefundDialogState(
                    visible = true,
                    obligationId = item.obligationId,
                    bookingCode = item.bookingCode,
                    maxRemainingVnd = item.refundRemainingVnd,
                    amountVndInput = item.refundRemainingVnd.toString(),
                    method = "BANK_TRANSFER",
                    recipientName = item.contactName,
                    recipientAccount = "",
                    referenceText = "",
                    paidAtVnInput = StaffFinanceValidator.formatCurrentVnInput(nowProvider()),
                ),
            )
        }
    }

    fun dismissRecordRefundDialog() {
        if (_state.value.isSubmitting) return
        _state.update { it.copy(refundDialog = RecordRefundDialogState()) }
    }

    fun onAmountChange(raw: String) {
        val digits = raw.filter { it.isDigit() }
        _state.update { current ->
            val d = current.refundDialog
            if (!d.visible) return@update current
            current.copy(refundDialog = d.copy(amountVndInput = digits, amountError = null, submitError = null))
        }
    }

    fun onMethodChange(method: String) {
        if (method !in StaffRefundUiState.VALID_METHODS) return
        _state.update { current ->
            val d = current.refundDialog
            if (!d.visible) return@update current
            current.copy(refundDialog = d.copy(method = method, submitError = null))
        }
    }

    fun onRecipientNameChange(value: String) {
        _state.update { current ->
            val d = current.refundDialog
            if (!d.visible) return@update current
            current.copy(refundDialog = d.copy(recipientName = value, recipientNameError = null, submitError = null))
        }
    }

    fun onRecipientAccountChange(value: String) {
        _state.update { current ->
            val d = current.refundDialog
            if (!d.visible) return@update current
            current.copy(refundDialog = d.copy(recipientAccount = value, submitError = null))
        }
    }

    fun onReferenceTextChange(value: String) {
        _state.update { current ->
            val d = current.refundDialog
            if (!d.visible) return@update current
            current.copy(refundDialog = d.copy(referenceText = value, referenceError = null, submitError = null))
        }
    }

    fun onPaidAtChange(value: String) {
        _state.update { current ->
            val d = current.refundDialog
            if (!d.visible) return@update current
            current.copy(refundDialog = d.copy(paidAtVnInput = value, paidAtError = null, submitError = null))
        }
    }

    fun submitRecordRefund(): Boolean {
        val current = _state.value
        val dialog = current.refundDialog
        if (!dialog.visible || current.isSubmitting || current.sendState == SendState.SENDING || current.sendState == SendState.UNKNOWN) {
            return false
        }
        val targetItem = current.items.firstOrNull { it.obligationId == dialog.obligationId }
        if (targetItem != null && !current.canRecordRefund(targetItem)) {
            return false
        }

        val amount = dialog.amountVndInput.trim().toLongOrNull()
        val amountErr = when {
            dialog.amountVndInput.isBlank() -> "Vui lòng nhập số tiền đã chi hoàn (VND nguyên)."
            amount == null -> "Số tiền phải là số nguyên VND hợp lệ."
            amount <= 0L -> "Số tiền chi hoàn phải lớn hơn 0 đ."
            dialog.maxRemainingVnd > 0L && amount > dialog.maxRemainingVnd ->
                "Số tiền hoàn không được vượt quá phần còn phải hoàn (${VeQueFormatters.formatVnd(dialog.maxRemainingVnd)})."
            else -> null
        }

        val trimmedRecipient = dialog.recipientName.trim()
        val recipientErr = when {
            trimmedRecipient.length < StaffRefundUiState.MIN_TEXT_LENGTH ->
                "Tên người nhận tối thiểu ${StaffRefundUiState.MIN_TEXT_LENGTH} ký tự."
            trimmedRecipient.length > StaffRefundUiState.MAX_TEXT_LENGTH ->
                "Tên người nhận không được vượt quá ${StaffRefundUiState.MAX_TEXT_LENGTH} ký tự."
            else -> null
        }

        val trimmedRef = dialog.referenceText.trim()
        val refErr = when {
            trimmedRef.length < StaffRefundUiState.MIN_TEXT_LENGTH ->
                "Mã tham chiếu tối thiểu ${StaffRefundUiState.MIN_TEXT_LENGTH} ký tự."
            trimmedRef.length > StaffRefundUiState.MAX_TEXT_LENGTH ->
                "Mã tham chiếu không được vượt quá ${StaffRefundUiState.MAX_TEXT_LENGTH} ký tự."
            else -> null
        }

        val (paidAtIsoUtc, paidAtErr) = if (dialog.paidAtVnInput.trim().isEmpty()) {
            null to "Vui lòng nhập thời điểm chi hoàn theo giờ Việt Nam (dd/MM/yyyy HH:mm)."
        } else {
            StaffFinanceValidator.parseVnInputToUtcIso(dialog.paidAtVnInput)
        }

        if (amountErr != null || recipientErr != null || refErr != null || paidAtErr != null || amount == null || paidAtIsoUtc == null) {
            _state.update {
                it.copy(
                    refundDialog = dialog.copy(
                        amountError = amountErr,
                        recipientNameError = recipientErr,
                        referenceError = refErr,
                        paidAtError = paidAtErr,
                    ),
                )
            }
            return false
        }

        val gw = staffRefundGateway ?: return false
        val generation = sessionGeneration
        val request = RecordRefundPaymentRequest(
            amountVnd = amount,
            method = dialog.method,
            referenceText = trimmedRef,
            recipientName = trimmedRecipient,
            recipientAccount = dialog.recipientAccount.trim().takeIf { it.isNotEmpty() },
            paidAt = paidAtIsoUtc,
        )

        _state.update {
            it.copy(
                isSubmitting = true,
                sendState = SendState.SENDING,
                actionError = null,
                refundDialog = dialog.copy(
                    amountError = null,
                    recipientNameError = null,
                    referenceError = null,
                    paidAtError = null,
                    submitError = null,
                ),
            )
        }

        submitJob?.cancel()
        submitJob = viewModelScope.launch {
            val outcome = gw.recordRefundPayment(dialog.obligationId, request)
            if (generation != sessionGeneration) return@launch

            when (outcome) {
                is OperationOutcome.Succeeded -> {
                    val updatedItem = outcome.data
                    _state.update { st ->
                        st.copy(
                            items = st.items.map { if (it.obligationId == updatedItem.obligationId) updatedItem else it },
                            isSubmitting = false,
                            sendState = SendState.SYNCED,
                            pendingOperation = null,
                            actionError = null,
                            refundDialog = RecordRefundDialogState(),
                            notifyRefreshStaffRefundsEvent = true,
                        )
                    }
                    refresh()
                }
                is OperationOutcome.UnknownOutcome -> {
                    val persisted = findPendingRefundOp(gw)
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = outcome.operationType,
                            payloadHash = "",
                            payloadJson = JsonObject(
                                mapOf("obligationId" to JsonPrimitive(dialog.obligationId)),
                            ).toString(),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    if (generation != sessionGeneration) return@launch
                    _state.update {
                        it.copy(
                            isSubmitting = false,
                            sendState = SendState.UNKNOWN,
                            pendingOperation = persisted,
                            actionError = null,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    applyRefundError(outcome.error)
                }
                OperationOutcome.StaleSession -> {
                    _state.update { it.copy(isSubmitting = false) }
                }
            }
        }
        return true
    }

    fun checkPendingResult() {
        val current = _state.value
        val pending = current.pendingOperation ?: return
        val gw = staffRefundGateway ?: return
        if (current.isSubmitting) return

        val generation = sessionGeneration
        _state.update { it.copy(isSubmitting = true, actionError = null) }

        submitJob?.cancel()
        submitJob = viewModelScope.launch {
            val outcome = gw.reconcilePendingOperation(pending)
            if (generation != sessionGeneration) return@launch

            when (outcome) {
                is OperationOutcome.Succeeded -> {
                    val resolved = outcome.data
                    if (resolved != null) {
                        _state.update { st ->
                            st.copy(
                                items = st.items.map { if (it.obligationId == resolved.obligationId) resolved else it },
                                isSubmitting = false,
                                sendState = SendState.SYNCED,
                                pendingOperation = null,
                                actionError = null,
                                refundDialog = RecordRefundDialogState(),
                                notifyRefreshStaffRefundsEvent = true,
                            )
                        }
                        refresh()
                    } else {
                        _state.update {
                            it.copy(
                                isSubmitting = false,
                                sendState = SendState.NOT_SENT,
                                pendingOperation = null,
                                actionError = "Máy chủ chưa ghi nhận giao dịch chi hoàn trước đó. Bạn có thể thực hiện lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> {
                    _state.update {
                        it.copy(
                            isSubmitting = false,
                            sendState = SendState.UNKNOWN,
                            actionError = outcome.message,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    _state.update { it.copy(pendingOperation = null) }
                    applyRefundError(outcome.error)
                }
                OperationOutcome.StaleSession -> {
                    _state.update { it.copy(isSubmitting = false) }
                }
            }
        }
    }

    fun consumeRefreshEvents() {
        _state.update { it.copy(notifyRefreshStaffRefundsEvent = false) }
    }

    /** AT13 session isolation: cancels all coroutines and wipes RAM + dialog state. */
    fun clearForSessionChange() {
        sessionGeneration += 1L
        loadJob?.cancel()
        submitJob?.cancel()
        loadJob = null
        submitJob = null
        _state.value = StaffRefundUiState()
    }

    private fun loadInternal(reloadTrips: Boolean, preserveActionError: Boolean) {
        loadJob?.cancel()
        val generation = sessionGeneration
        val current = _state.value

        val gw = staffRefundGateway
        if (gw == null) {
            _state.update {
                it.copy(
                    loading = false,
                    error = "Chức năng quản lý hoàn tiền đang chờ hoàn thiện kết nối dữ liệu.",
                )
            }
            return
        }

        _state.update {
            it.copy(
                loading = true,
                error = null,
                permissionRevoked = false,
                actionError = if (preserveActionError) it.actionError else null,
            )
        }

        loadJob = viewModelScope.launch {
            var trips = current.trips
            if (reloadTrips && staffTripGateway != null) {
                val tripRes = staffTripGateway.listTrips()
                if (generation != sessionGeneration) return@launch
                if (tripRes is ApiResult.Success) {
                    trips = tripRes.data.items
                }
            }

            val res = gw.listRefundObligations(
                tripId = current.selectedTripId,
                status = current.selectedStatus,
            )
            if (generation != sessionGeneration) return@launch

            when (res) {
                is ApiResult.Success -> {
                    val pending = findPendingRefundOp(gw)
                    if (generation != sessionGeneration) return@launch

                    _state.update { st ->
                        val nextSendState = when {
                            pending != null -> SendState.UNKNOWN
                            st.sendState == SendState.UNKNOWN -> SendState.NOT_SENT
                            !preserveActionError && st.sendState == SendState.FAILED -> SendState.NOT_SENT
                            else -> st.sendState
                        }
                        val nextActionError = when {
                            pending != null -> null
                            preserveActionError -> st.actionError
                            else -> null
                        }
                        st.copy(
                            loading = false,
                            trips = trips,
                            items = res.data.items,
                            isOffline = false,
                            fetchedAt = VeQueFormatters.parseIsoInstant(res.data.fetchedAt) ?: st.fetchedAt,
                            error = null,
                            permissionRevoked = false,
                            pendingOperation = pending,
                            sendState = nextSendState,
                            actionError = nextActionError,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    if (res.error is AppError.Forbidden) {
                        wipeForForbidden(res.error.message)
                    } else {
                        _state.update {
                            it.copy(
                                loading = false,
                                trips = trips,
                                isOffline = res.error is AppError.Connectivity,
                                error = res.error.message,
                            )
                        }
                    }
                }
                ApiResult.StaleSession -> {
                    _state.update { it.copy(loading = false) }
                }
            }
        }
    }

    private fun applyRefundError(error: AppError) {
        if (error is AppError.Forbidden) {
            wipeForForbidden(error.message)
            return
        }

        val mappedMessage = when (error) {
            is AppError.BusinessRule -> when (error.code) {
                "DUPLICATE_REFUND_REFERENCE" ->
                    "Mã tham chiếu chi hoàn này đã được ghi nhận trước đó trong cùng nhà xe và phương thức."
                "REFUND_EXCEEDS_OBLIGATION" ->
                    "Số tiền chi hoàn vượt quá phần còn phải hoàn của nghĩa vụ này."
                "INSUFFICIENT_RECEIPT_BALANCE" ->
                    "Số dư dương còn lại của các phiếu thu gốc trên đơn không đủ để trừ bút toán hoàn tiền."
                else -> error.message
            }
            else -> error.message
        }

        _state.update { current ->
            val d = current.refundDialog
            val fields = (error as? AppError.Validation)?.fields.orEmpty()
            val refInline = when {
                error is AppError.BusinessRule && error.code == "DUPLICATE_REFUND_REFERENCE" -> mappedMessage
                fields["referenceText"] != null -> fields["referenceText"]
                else -> d.referenceError
            }
            val amountInline = when {
                error is AppError.BusinessRule && error.code in setOf("REFUND_EXCEEDS_OBLIGATION", "INSUFFICIENT_RECEIPT_BALANCE") -> mappedMessage
                fields["amountVnd"] != null -> fields["amountVnd"]
                else -> d.amountError
            }
            current.copy(
                isSubmitting = false,
                sendState = SendState.FAILED,
                actionError = mappedMessage,
                refundDialog = if (d.visible) {
                    d.copy(
                        amountError = amountInline,
                        recipientNameError = fields["recipientName"] ?: d.recipientNameError,
                        referenceError = refInline,
                        paidAtError = fields["paidAt"] ?: d.paidAtError,
                        submitError = mappedMessage,
                    )
                } else {
                    d
                },
            )
        }
    }

    private fun wipeForForbidden(message: String) {
        _state.value = StaffRefundUiState(
            loading = false,
            permissionRevoked = true,
            error = message.ifBlank { "Bạn không còn quyền truy cập hoặc ghi nhận hoàn tiền." },
        )
    }

    private suspend fun findPendingRefundOp(gw: StaffRefundGateway): PendingOperationEntity? {
        return runCatching { gw.listPendingOperations() }
            .getOrDefault(emptyList())
            .firstOrNull { pending ->
                pending.operationType == StaffRefundUiState.OP_RECORD_REFUND_PAYMENT &&
                    pending.sendState == SendState.UNKNOWN.name
            }
    }
}
