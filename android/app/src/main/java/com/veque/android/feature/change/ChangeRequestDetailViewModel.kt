package com.veque.android.feature.change

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.feature.booking.PendingOperationMatcher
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
import java.util.Optional
import javax.inject.Inject

data class ProposalRespondDialogState(
    val changeRequestId: String,
    val proposalId: String,
    val proposalVersionNo: Int,
    val action: String, // ACCEPT | REJECT | WITHDRAW
    val note: String = "",
    val noteError: String? = null,
)

data class ChangeRequestDetailUiState(
    val bookingId: String = "",
    val loading: Boolean = false,
    val items: List<ChangeRequestDetailDto> = emptyList(),
    val refundObligations: List<RefundSummaryDto> = emptyList(),
    val refundPayments: List<RefundPaymentDto> = emptyList(),
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
    val sendState: SendState = SendState.NOT_SENT,
    val isResponding: Boolean = false,
    val actionError: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val respondDialog: ProposalRespondDialogState? = null,
    val notifyRefreshChangeRequestsEvent: Boolean = false,
    val notifyRefreshBookingsEvent: Boolean = false,
) {
    fun latestProposalFor(request: ChangeRequestDetailDto): ChangeProposalDto? =
        request.proposals.maxByOrNull { it.versionNo }

    fun canRespondToProposal(
        request: ChangeRequestDetailDto,
        proposal: ChangeProposalDto,
    ): Boolean {
        if (request.status != "WAITING_CUSTOMER") return false
        val latest = latestProposalFor(request) ?: return false
        if (latest.proposalId != proposal.proposalId) return false
        return !isOffline &&
            !isResponding &&
            sendState != SendState.SENDING &&
            sendState != SendState.UNKNOWN
    }

    fun canAcceptProposal(
        request: ChangeRequestDetailDto,
        proposal: ChangeProposalDto,
    ): Boolean = canRespondToProposal(request, proposal) && proposal.acceptedAt == null

    companion object {
        const val ACTION_ACCEPT = "ACCEPT"
        const val ACTION_REJECT = "REJECT"
        const val ACTION_WITHDRAW = "WITHDRAW"
        const val MAX_NOTE_LENGTH = 300
        const val OP_RESPOND_CHANGE_PROPOSAL = "RESPOND_CHANGE_PROPOSAL"

        val ALLOWED_ACTIONS: Set<String> = setOf(ACTION_ACCEPT, ACTION_REJECT, ACTION_WITHDRAW)
    }
}

@HiltViewModel
class ChangeRequestDetailViewModel internal constructor(
    private val changeGateway: ChangeGateway? = null,
) : ViewModel() {

    @Inject
    constructor(
        changeGateway: Optional<ChangeGateway>,
    ) : this(
        changeGateway = changeGateway.orElse(null),
    )

    private val _state = MutableStateFlow(ChangeRequestDetailUiState())
    val state: StateFlow<ChangeRequestDetailUiState> = _state.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }
    private var sessionGeneration: Long = 0L
    private var loadJob: Job? = null
    private var actionJob: Job? = null

    fun load(bookingId: String, preserveActionError: Boolean = false) {
        if (bookingId.isBlank()) return
        loadJob?.cancel()
        val generation = sessionGeneration

        _state.update { current ->
            if (current.bookingId == bookingId) {
                current.copy(
                    loading = true,
                    error = null,
                    actionError = if (preserveActionError) current.actionError else null,
                )
            } else {
                ChangeRequestDetailUiState(bookingId = bookingId, loading = true)
            }
        }

        val gw = changeGateway
        if (gw == null) {
            _state.update {
                it.copy(
                    loading = false,
                    error = "Chức năng theo dõi đổi/hủy đang chờ hoàn thiện kết nối dữ liệu.",
                )
            }
            return
        }

        loadJob = viewModelScope.launch {
            val result = gw.getBookingChangeRequests(bookingId)
            if (generation != sessionGeneration) return@launch

            when (result) {
                is ApiResult.Success -> {
                    val response = result.data
                    val sortedItems = response.items.map { item ->
                        item.copy(proposals = item.proposals.sortedByDescending { it.versionNo })
                    }
                    val mergedObligations = mergeRefundObligations(sortedItems, response.refundObligations)
                    val mergedPayments = mergeRefundPayments(sortedItems, response.refundPayments)
                    val requestIds = sortedItems.map { it.changeRequestId }.toSet()
                    val pending = findPendingRespondOperation(gw, bookingId, requestIds)
                    if (generation != sessionGeneration) return@launch

                    val fetchedAt = VeQueFormatters.parseIsoInstant(response.fetchedAt)
                    _state.update { current ->
                        val nextSendState = when {
                            pending != null -> SendState.UNKNOWN
                            current.sendState == SendState.UNKNOWN -> SendState.NOT_SENT
                            !preserveActionError && current.sendState == SendState.FAILED -> SendState.NOT_SENT
                            else -> current.sendState
                        }
                        val nextActionError = when {
                            pending != null -> null
                            preserveActionError -> current.actionError
                            else -> null
                        }
                        current.copy(
                            bookingId = bookingId,
                            loading = false,
                            items = sortedItems,
                            refundObligations = mergedObligations,
                            refundPayments = mergedPayments,
                            isOffline = false,
                            fetchedAt = fetchedAt ?: current.fetchedAt,
                            error = null,
                            pendingOperation = pending,
                            sendState = nextSendState,
                            actionError = nextActionError,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    _state.update { current ->
                        current.copy(
                            bookingId = bookingId,
                            loading = false,
                            isOffline = result.error is AppError.Connectivity,
                            error = result.error.message,
                        )
                    }
                }
                ApiResult.StaleSession -> {
                    _state.update { it.copy(loading = false) }
                }
            }
        }
    }

    fun refresh() {
        val id = _state.value.bookingId
        if (id.isNotBlank()) load(id)
    }

    fun openRespondDialog(
        changeRequestId: String,
        proposalId: String,
        proposalVersionNo: Int,
        action: String,
    ) {
        if (action !in ChangeRequestDetailUiState.ALLOWED_ACTIONS) return
        val current = _state.value
        val req = current.items.firstOrNull { it.changeRequestId == changeRequestId } ?: return
        val prop = req.proposals.firstOrNull { it.proposalId == proposalId } ?: return
        if (!current.canRespondToProposal(req, prop)) return
        if (action == ChangeRequestDetailUiState.ACTION_ACCEPT && !current.canAcceptProposal(req, prop)) return

        _state.update {
            it.copy(
                respondDialog = ProposalRespondDialogState(
                    changeRequestId = changeRequestId,
                    proposalId = proposalId,
                    proposalVersionNo = proposalVersionNo,
                    action = action,
                ),
                actionError = null,
            )
        }
    }

    fun dismissRespondDialog() {
        _state.update { it.copy(respondDialog = null) }
    }

    fun onRespondNoteChange(note: String) {
        _state.update { current ->
            val dialog = current.respondDialog ?: return@update current
            current.copy(
                respondDialog = dialog.copy(
                    note = note,
                    noteError = null,
                ),
            )
        }
    }

    fun submitRespondDialog(): Boolean {
        val dialog = _state.value.respondDialog ?: return false
        val trimmed = dialog.note.trim()
        if (trimmed.length > ChangeRequestDetailUiState.MAX_NOTE_LENGTH) {
            _state.update { current ->
                current.copy(
                    respondDialog = dialog.copy(
                        noteError = "Ghi chú không được vượt quá ${ChangeRequestDetailUiState.MAX_NOTE_LENGTH} ký tự.",
                    ),
                )
            }
            return false
        }
        return respondToProposal(
            changeRequestId = dialog.changeRequestId,
            proposalId = dialog.proposalId,
            action = dialog.action,
            note = trimmed.takeIf { it.isNotEmpty() },
        )
    }

    fun respondToProposal(
        changeRequestId: String,
        proposalId: String,
        action: String,
        note: String? = null,
    ): Boolean {
        if (action !in ChangeRequestDetailUiState.ALLOWED_ACTIONS) return false
        val current = _state.value
        if (current.isResponding ||
            current.sendState == SendState.SENDING ||
            current.sendState == SendState.UNKNOWN ||
            current.isOffline
        ) {
            return false
        }
        val requestItem = current.items.firstOrNull { it.changeRequestId == changeRequestId } ?: return false
        val proposal = requestItem.proposals.firstOrNull { it.proposalId == proposalId } ?: return false
        if (!current.canRespondToProposal(requestItem, proposal)) return false
        if (action == ChangeRequestDetailUiState.ACTION_ACCEPT && !current.canAcceptProposal(requestItem, proposal)) {
            return false
        }

        val gw = changeGateway ?: return false
        val generation = sessionGeneration
        val body = RespondChangeProposalRequest(
            expectedRowVersion = requestItem.rowVersion,
            action = action,
            note = note?.trim()?.takeIf { it.isNotEmpty() },
        )

        _state.update {
            it.copy(
                isResponding = true,
                sendState = SendState.SENDING,
                actionError = null,
                respondDialog = null,
            )
        }

        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            val outcome = gw.respondToProposal(changeRequestId, proposalId, body)
            if (generation != sessionGeneration) return@launch

            when (outcome) {
                is OperationOutcome.Succeeded -> {
                    val updated = outcome.data.copy(
                        proposals = outcome.data.proposals.sortedByDescending { it.versionNo },
                    )
                    _state.update { stateNow ->
                        val nextItems = stateNow.items.map {
                            if (it.changeRequestId == updated.changeRequestId) updated else it
                        }
                        stateNow.copy(
                            items = nextItems,
                            refundObligations = mergeRefundObligations(nextItems, stateNow.refundObligations),
                            refundPayments = mergeRefundPayments(nextItems, stateNow.refundPayments),
                            isResponding = false,
                            sendState = SendState.SYNCED,
                            pendingOperation = null,
                            actionError = null,
                            notifyRefreshChangeRequestsEvent = true,
                            notifyRefreshBookingsEvent = true,
                        )
                    }
                    load(current.bookingId)
                }
                is OperationOutcome.UnknownOutcome -> {
                    val requestIds = current.items.map { it.changeRequestId }.toSet()
                    val persisted = findPendingRespondOperation(gw, current.bookingId, requestIds)
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = outcome.operationType,
                            payloadHash = "",
                            payloadJson = JsonObject(
                                mapOf(
                                    "bookingId" to JsonPrimitive(current.bookingId),
                                    "changeRequestId" to JsonPrimitive(changeRequestId),
                                ),
                            ).toString(),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    if (generation != sessionGeneration) return@launch
                    _state.update {
                        it.copy(
                            isResponding = false,
                            sendState = SendState.UNKNOWN,
                            pendingOperation = persisted,
                            actionError = null,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    handleRespondError(outcome.error, current.bookingId)
                }
                OperationOutcome.StaleSession -> {
                    _state.update { it.copy(isResponding = false) }
                }
            }
        }
        return true
    }

    fun checkPendingResult() {
        val current = _state.value
        val pending = current.pendingOperation ?: return
        val gw = changeGateway ?: return
        if (current.isResponding) return

        val generation = sessionGeneration
        _state.update { it.copy(isResponding = true, actionError = null) }

        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            val outcome = gw.reconcilePendingOperation(pending)
            if (generation != sessionGeneration) return@launch

            when (outcome) {
                is OperationOutcome.Succeeded -> {
                    val resolved = outcome.data
                    if (resolved != null) {
                        val normalized = resolved.copy(
                            proposals = resolved.proposals.sortedByDescending { it.versionNo },
                        )
                        _state.update { stateNow ->
                            val nextItems = if (stateNow.items.any { it.changeRequestId == normalized.changeRequestId }) {
                                stateNow.items.map {
                                    if (it.changeRequestId == normalized.changeRequestId) normalized else it
                                }
                            } else {
                                listOf(normalized) + stateNow.items
                            }
                            stateNow.copy(
                                items = nextItems,
                                refundObligations = mergeRefundObligations(nextItems, stateNow.refundObligations),
                                refundPayments = mergeRefundPayments(nextItems, stateNow.refundPayments),
                                isResponding = false,
                                sendState = SendState.SYNCED,
                                pendingOperation = null,
                                actionError = null,
                                notifyRefreshChangeRequestsEvent = true,
                                notifyRefreshBookingsEvent = true,
                            )
                        }
                        load(current.bookingId)
                    } else {
                        _state.update {
                            it.copy(
                                isResponding = false,
                                sendState = SendState.NOT_SENT,
                                pendingOperation = null,
                                actionError = "Máy chủ chưa ghi nhận phản hồi trước đó. Bạn có thể thực hiện lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> {
                    _state.update {
                        it.copy(
                            isResponding = false,
                            sendState = SendState.UNKNOWN,
                            actionError = outcome.message,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    _state.update { it.copy(pendingOperation = null) }
                    handleRespondError(outcome.error, current.bookingId)
                }
                OperationOutcome.StaleSession -> {
                    _state.update { it.copy(isResponding = false) }
                }
            }
        }
    }

    fun consumeRefreshEvents() {
        _state.update {
            it.copy(
                notifyRefreshChangeRequestsEvent = false,
                notifyRefreshBookingsEvent = false,
            )
        }
    }

    /** AT13 session isolation: cancels coroutines and wipes RAM state on logout/account switch. */
    fun clearForSessionChange() {
        sessionGeneration += 1L
        loadJob?.cancel()
        actionJob?.cancel()
        loadJob = null
        actionJob = null
        _state.value = ChangeRequestDetailUiState()
    }

    private fun handleRespondError(error: AppError, bookingId: String) {
        when (error) {
            is AppError.VersionConflict -> {
                _state.update {
                    it.copy(
                        isResponding = false,
                        sendState = SendState.FAILED,
                        actionError = "Đề nghị hoặc phương án vừa thay đổi phiên bản trên máy chủ. Hệ thống đã tải bản mới nhất để bạn kiểm tra lại.",
                    )
                }
                if (bookingId.isNotBlank()) {
                    load(bookingId, preserveActionError = true)
                }
            }
            is AppError.BusinessRule -> {
                val msg = when (error.code) {
                    "CHANGE_REQUEST_NOT_ACTIONABLE" ->
                        "Trạng thái hiện tại của đề nghị hoặc phương án không còn cho phép phản hồi."
                    else -> error.message
                }
                _state.update {
                    it.copy(
                        isResponding = false,
                        sendState = SendState.FAILED,
                        actionError = msg,
                    )
                }
            }
            else -> {
                _state.update {
                    it.copy(
                        isResponding = false,
                        sendState = SendState.FAILED,
                        actionError = error.message,
                    )
                }
            }
        }
    }

    private fun mergeRefundObligations(
        items: List<ChangeRequestDetailDto>,
        topLevel: List<RefundSummaryDto>,
    ): List<RefundSummaryDto> {
        val byId = linkedMapOf<String, RefundSummaryDto>()
        topLevel.forEach { byId[it.obligationId] = it }
        items.forEach { item ->
            item.refundObligation?.let { byId.putIfAbsent(it.obligationId, it) }
        }
        return byId.values.toList()
    }

    private fun mergeRefundPayments(
        items: List<ChangeRequestDetailDto>,
        topLevel: List<RefundPaymentDto>,
    ): List<RefundPaymentDto> {
        val byId = linkedMapOf<String, RefundPaymentDto>()
        topLevel.forEach { byId[it.refundPaymentId] = it }
        items.forEach { item ->
            item.refundPayments.forEach { payment ->
                byId.putIfAbsent(payment.refundPaymentId, payment)
            }
        }
        return byId.values.sortedByDescending { it.paidAt }
    }

    private suspend fun findPendingRespondOperation(
        gw: ChangeGateway,
        bookingId: String,
        changeRequestIds: Set<String>,
    ): PendingOperationEntity? {
        return runCatching { gw.listPendingOperations() }
            .getOrDefault(emptyList())
            .firstOrNull { pending ->
                pending.operationType == ChangeRequestDetailUiState.OP_RESPOND_CHANGE_PROPOSAL &&
                    pending.sendState == SendState.UNKNOWN.name &&
                    matchesBookingOrRequest(pending, bookingId, changeRequestIds)
            }
    }

    private fun matchesBookingOrRequest(
        pending: PendingOperationEntity,
        bookingId: String,
        changeRequestIds: Set<String>,
    ): Boolean {
        if (PendingOperationMatcher.matchesBookingId(pending, bookingId)) return true
        val reqId = runCatching {
            val obj = json.parseToJsonElement(pending.payloadJson) as? JsonObject ?: return false
            (obj["changeRequestId"] as? JsonPrimitive)?.contentOrNull
        }.getOrNull()
        return !reqId.isNullOrBlank() && reqId in changeRequestIds
    }
}
