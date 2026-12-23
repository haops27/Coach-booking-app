package com.veque.android.feature.staff_changes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.feature.change.ChangeProposalDto
import com.veque.android.feature.staff_requests.StaffRequestGateway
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

data class ReplacementBookingCandidate(
    val bookingId: String,
    val bookingCode: String,
    val tripCode: String,
    val departureAt: String,
    val contactName: String,
    val quoteId: String,
    val quoteTotalVnd: Long,
    val quotePrepayVnd: Long,
    val netFundsVnd: Long,
)

data class CreateProposalDialogState(
    val visible: Boolean = false,
    val isOperatorCancel: Boolean = false,
    val isChangeKind: Boolean = false,
    val netFundsOldVnd: Long = 0L,
    val cancellationFeeInput: String = "0",
    val cancellationFeeError: String? = null,
    val terms: String = "",
    val termsError: String? = null,
    val loadingReplacements: Boolean = false,
    val replacementCandidates: List<ReplacementBookingCandidate> = emptyList(),
    val selectedReplacementBookingId: String = "",
    val selectedReplacementQuoteId: String = "",
    val replacementError: String? = null,
    val submitError: String? = null,
) {
    val parsedFeeVnd: Long
        get() = if (isOperatorCancel) 0L else cancellationFeeInput.trim().toLongOrNull()?.coerceAtLeast(0L) ?: 0L

    val selectedCandidate: ReplacementBookingCandidate?
        get() = replacementCandidates.firstOrNull { it.bookingId == selectedReplacementBookingId }

    val transferableVnd: Long
        get() = (netFundsOldVnd - parsedFeeVnd).coerceAtLeast(0L)

    val estimatedTransferVnd: Long
        get() {
            if (!isChangeKind) return 0L
            val cand = selectedCandidate ?: return 0L
            val newRemaining = (cand.quoteTotalVnd - cand.netFundsVnd).coerceAtLeast(0L)
            return minOf(transferableVnd, newRemaining)
        }

    val estimatedRefundVnd: Long
        get() = if (isChangeKind) {
            if (selectedCandidate != null) (transferableVnd - estimatedTransferVnd).coerceAtLeast(0L) else transferableVnd
        } else {
            transferableVnd
        }
}

data class RejectChangeDialogState(
    val visible: Boolean = false,
    val reason: String = "",
    val reasonError: String? = null,
    val submitError: String? = null,
)

data class ResolveConfirmDialogState(
    val visible: Boolean = false,
    val mode: String = MODE_CANCEL, // CANCEL | RESCHEDULE
    val reason: String = "",
) {
    companion object {
        const val MODE_CANCEL = "CANCEL"
        const val MODE_RESCHEDULE = "RESCHEDULE"
    }
}

data class StaffChangeDetailUiState(
    val changeRequestId: String = "",
    val loading: Boolean = false,
    val detail: StaffChangeRequestDetailDto? = null,
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
    val permissionRevoked: Boolean = false,
    val sendState: SendState = SendState.NOT_SENT,
    val isSubmitting: Boolean = false,
    val actionError: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val proposalDialog: CreateProposalDialogState = CreateProposalDialogState(),
    val rejectDialog: RejectChangeDialogState = RejectChangeDialogState(),
    val resolveDialog: ResolveConfirmDialogState = ResolveConfirmDialogState(),
    val notifyRefreshStaffChangesEvent: Boolean = false,
    val notifyRefreshStaffRefundsEvent: Boolean = false,
) {
    val hasProcessPermission: Boolean
        get() = detail?.myPermissions?.canProcessChanges == true

    val latestProposal: ChangeProposalDto?
        get() = detail?.proposals?.maxByOrNull { it.versionNo }

    private val isLockedBySend: Boolean
        get() = isOffline ||
            isSubmitting ||
            sendState == SendState.SENDING ||
            sendState == SendState.UNKNOWN

    val canCreateProposal: Boolean
        get() {
            val d = detail ?: return false
            return hasProcessPermission &&
                !isLockedBySend &&
                d.status in ACTIONABLE_STATUSES
        }

    val canResolveCancel: Boolean
        get() {
            val d = detail ?: return false
            if (!hasProcessPermission || isLockedBySend) return false
            return when (d.kind) {
                "CANCEL" -> d.status == "WAITING_CUSTOMER" && latestProposal?.acceptedAt != null
                "OPERATOR_CANCEL" -> d.status in ACTIONABLE_STATUSES
                else -> false
            }
        }

    val canResolveReschedule: Boolean
        get() {
            val d = detail ?: return false
            if (!hasProcessPermission || isLockedBySend) return false
            return d.kind == "CHANGE" &&
                d.status == "WAITING_CUSTOMER" &&
                latestProposal?.acceptedAt != null
        }

    val canReject: Boolean
        get() {
            val d = detail ?: return false
            return hasProcessPermission &&
                !isLockedBySend &&
                d.status in ACTIONABLE_STATUSES
        }

    companion object {
        const val MIN_TERMS_LENGTH = 5
        const val MAX_TERMS_LENGTH = 1000
        const val MIN_REJECT_REASON_LENGTH = 5
        const val MAX_REJECT_REASON_LENGTH = 300

        val ACTIONABLE_STATUSES: Set<String> = setOf("PENDING", "WAITING_CUSTOMER")
        val STAFF_CHANGE_OP_TYPES: Set<String> = setOf(
            "CREATE_CHANGE_PROPOSAL",
            "REJECT_CHANGE_REQUEST",
            "RESOLVE_CANCEL_REQUEST",
            "RESOLVE_RESCHEDULE_REQUEST",
        )
    }
}

@HiltViewModel
class StaffChangeDetailViewModel internal constructor(
    private val staffChangeGateway: StaffChangeGateway? = null,
    private val staffRequestGateway: StaffRequestGateway? = null,
) : ViewModel() {

    @Inject
    constructor(
        staffChangeGateway: Optional<StaffChangeGateway>,
        staffRequestGateway: StaffRequestGateway,
    ) : this(
        staffChangeGateway = staffChangeGateway.orElse(null),
        staffRequestGateway = staffRequestGateway,
    )

    private val _state = MutableStateFlow(StaffChangeDetailUiState())
    val state: StateFlow<StaffChangeDetailUiState> = _state.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }
    private var sessionGeneration: Long = 0L
    private var loadJob: Job? = null
    private var candidatesJob: Job? = null
    private var actionJob: Job? = null

    fun load(changeRequestId: String, preserveActionError: Boolean = false) {
        if (changeRequestId.isBlank()) return
        loadJob?.cancel()
        val generation = sessionGeneration

        _state.update { current ->
            if (current.changeRequestId == changeRequestId) {
                current.copy(
                    loading = true,
                    error = null,
                    permissionRevoked = false,
                    actionError = if (preserveActionError) current.actionError else null,
                )
            } else {
                StaffChangeDetailUiState(changeRequestId = changeRequestId, loading = true)
            }
        }

        val gw = staffChangeGateway
        if (gw == null) {
            _state.update {
                it.copy(
                    loading = false,
                    error = "Chức năng chi tiết đổi/hủy đang chờ hoàn thiện kết nối dữ liệu.",
                )
            }
            return
        }

        loadJob = viewModelScope.launch {
            val res = gw.getChangeRequestDetail(changeRequestId)
            if (generation != sessionGeneration) return@launch

            when (res) {
                is ApiResult.Success -> {
                    val normalized = res.data.copy(
                        proposals = res.data.proposals.sortedByDescending { it.versionNo },
                    )
                    val pending = findPendingOperation(gw, changeRequestId)
                    if (generation != sessionGeneration) return@launch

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
                        val canStillAct = normalized.status in StaffChangeDetailUiState.ACTIONABLE_STATUSES &&
                            normalized.myPermissions.canProcessChanges
                        current.copy(
                            changeRequestId = changeRequestId,
                            loading = false,
                            detail = normalized,
                            isOffline = false,
                            fetchedAt = VeQueFormatters.parseIsoInstant(normalized.fetchedAt) ?: current.fetchedAt,
                            error = null,
                            permissionRevoked = false,
                            pendingOperation = pending,
                            sendState = nextSendState,
                            actionError = nextActionError,
                            proposalDialog = if (canStillAct) current.proposalDialog else CreateProposalDialogState(),
                            rejectDialog = if (canStillAct) current.rejectDialog else RejectChangeDialogState(),
                            resolveDialog = if (canStillAct) current.resolveDialog else ResolveConfirmDialogState(),
                        )
                    }
                }
                is ApiResult.Failure -> {
                    if (res.error is AppError.Forbidden) {
                        wipeForForbidden(res.error.message)
                    } else {
                        _state.update {
                            it.copy(
                                changeRequestId = changeRequestId,
                                loading = false,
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

    fun refresh() {
        val id = _state.value.changeRequestId
        if (id.isNotBlank()) load(id)
    }

    // ================= CREATE PROPOSAL DIALOG =================

    fun openCreateProposalDialog() {
        val current = _state.value
        val detail = current.detail ?: return
        if (!current.canCreateProposal) return

        val isOpCancel = detail.kind == "OPERATOR_CANCEL"
        val isChange = detail.kind == "CHANGE"
        _state.update {
            it.copy(
                proposalDialog = CreateProposalDialogState(
                    visible = true,
                    isOperatorCancel = isOpCancel,
                    isChangeKind = isChange,
                    netFundsOldVnd = detail.moneySummary.netFundsVnd,
                    cancellationFeeInput = "0",
                    terms = if (isOpCancel) {
                        "Nhà xe hủy chuyến, hoàn 100% số tiền khách đã thanh toán thực tế."
                    } else {
                        ""
                    },
                ),
            )
        }
        if (isChange) {
            loadReplacementCandidates(detail)
        }
    }

    fun dismissCreateProposalDialog() {
        candidatesJob?.cancel()
        _state.update { it.copy(proposalDialog = CreateProposalDialogState()) }
    }

    fun onProposalFeeChange(raw: String) {
        _state.update { current ->
            val dialog = current.proposalDialog
            if (!dialog.visible || dialog.isOperatorCancel) return@update current
            val digits = raw.filter { it.isDigit() }
            current.copy(
                proposalDialog = dialog.copy(
                    cancellationFeeInput = digits,
                    cancellationFeeError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun onProposalTermsChange(value: String) {
        _state.update { current ->
            val dialog = current.proposalDialog
            if (!dialog.visible) return@update current
            current.copy(
                proposalDialog = dialog.copy(
                    terms = value,
                    termsError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun onSelectReplacementCandidate(candidate: ReplacementBookingCandidate) {
        _state.update { current ->
            val dialog = current.proposalDialog
            if (!dialog.visible) return@update current
            current.copy(
                proposalDialog = dialog.copy(
                    selectedReplacementBookingId = candidate.bookingId,
                    selectedReplacementQuoteId = candidate.quoteId,
                    replacementError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun onReplacementBookingIdChange(value: String) {
        _state.update { current ->
            val dialog = current.proposalDialog
            if (!dialog.visible) return@update current
            current.copy(
                proposalDialog = dialog.copy(
                    selectedReplacementBookingId = value,
                    replacementError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun onReplacementQuoteIdChange(value: String) {
        _state.update { current ->
            val dialog = current.proposalDialog
            if (!dialog.visible) return@update current
            current.copy(
                proposalDialog = dialog.copy(
                    selectedReplacementQuoteId = value,
                    replacementError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun submitCreateProposal(): Boolean {
        val current = _state.value
        val detail = current.detail ?: return false
        val dialog = current.proposalDialog
        if (!dialog.visible || !current.canCreateProposal) return false

        val feeVnd: Long = if (dialog.isOperatorCancel) {
            0L
        } else {
            val parsed = dialog.cancellationFeeInput.trim().toLongOrNull()
            if (parsed == null || parsed < 0L) {
                _state.update {
                    it.copy(
                        proposalDialog = dialog.copy(
                            cancellationFeeError = "Phí giữ lại phải là số nguyên VND lớn hơn hoặc bằng 0.",
                        ),
                    )
                }
                return false
            }
            parsed
        }

        val trimmedTerms = dialog.terms.trim()
        if (trimmedTerms.length < StaffChangeDetailUiState.MIN_TERMS_LENGTH ||
            trimmedTerms.length > StaffChangeDetailUiState.MAX_TERMS_LENGTH
        ) {
            _state.update {
                it.copy(
                    proposalDialog = dialog.copy(
                        termsError = "Điều khoản phải từ ${StaffChangeDetailUiState.MIN_TERMS_LENGTH} đến ${StaffChangeDetailUiState.MAX_TERMS_LENGTH} ký tự.",
                    ),
                )
            }
            return false
        }

        val replBookingId = if (dialog.isChangeKind) dialog.selectedReplacementBookingId.trim() else null
        val replQuoteId = if (dialog.isChangeKind) dialog.selectedReplacementQuoteId.trim() else null
        if (dialog.isChangeKind && (replBookingId.isNullOrBlank() || replQuoteId.isNullOrBlank())) {
            _state.update {
                it.copy(
                    proposalDialog = dialog.copy(
                        replacementError = "Đề nghị đổi chuyến bắt buộc chọn đơn thay thế và báo giá đã đồng ý.",
                    ),
                )
            }
            return false
        }

        val gw = staffChangeGateway ?: return false
        val generation = sessionGeneration
        val request = CreateChangeProposalRequest(
            expectedRowVersion = detail.rowVersion,
            cancellationFeeVnd = feeVnd,
            terms = trimmedTerms,
            replacementBookingId = replBookingId,
            replacementQuoteId = replQuoteId,
        )

        _state.update {
            it.copy(
                isSubmitting = true,
                sendState = SendState.SENDING,
                actionError = null,
                proposalDialog = dialog.copy(submitError = null),
            )
        }

        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            val outcome = gw.createProposal(detail.changeRequestId, request)
            if (generation != sessionGeneration) return@launch
            handleWriteOutcome(outcome, detail.changeRequestId, source = WriteSource.PROPOSAL)
        }
        return true
    }

    // ================= RESOLVE CANCEL / RESCHEDULE =================

    fun openResolveCancelDialog() {
        if (!_state.value.canResolveCancel) return
        _state.update {
            it.copy(
                resolveDialog = ResolveConfirmDialogState(
                    visible = true,
                    mode = ResolveConfirmDialogState.MODE_CANCEL,
                ),
            )
        }
    }

    fun openResolveRescheduleDialog() {
        if (!_state.value.canResolveReschedule) return
        _state.update {
            it.copy(
                resolveDialog = ResolveConfirmDialogState(
                    visible = true,
                    mode = ResolveConfirmDialogState.MODE_RESCHEDULE,
                ),
            )
        }
    }

    fun dismissResolveDialog() {
        _state.update { it.copy(resolveDialog = ResolveConfirmDialogState()) }
    }

    fun onResolveReasonChange(value: String) {
        _state.update { current ->
            current.copy(resolveDialog = current.resolveDialog.copy(reason = value))
        }
    }

    fun confirmResolveCancel(reasonOverride: String? = null): Boolean {
        val current = _state.value
        val detail = current.detail ?: return false
        if (!current.canResolveCancel) return false
        val gw = staffChangeGateway ?: return false

        val latest = current.latestProposal
        val proposalId = if (detail.kind == "CANCEL") {
            latest?.takeIf { it.acceptedAt != null }?.proposalId ?: return false
        } else {
            latest?.takeIf { it.acceptedAt != null }?.proposalId
        }

        val reason = (reasonOverride ?: current.resolveDialog.reason).trim().takeIf { it.isNotEmpty() }
        val generation = sessionGeneration

        _state.update {
            it.copy(
                isSubmitting = true,
                sendState = SendState.SENDING,
                actionError = null,
                resolveDialog = ResolveConfirmDialogState(),
            )
        }

        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            val outcome = gw.resolveCancel(
                changeRequestId = detail.changeRequestId,
                request = ResolveCancelRequest(
                    expectedRowVersion = detail.rowVersion,
                    proposalId = proposalId,
                    reason = reason,
                ),
            )
            if (generation != sessionGeneration) return@launch
            handleWriteOutcome(outcome, detail.changeRequestId, source = WriteSource.RESOLVE)
        }
        return true
    }

    fun confirmResolveReschedule(reasonOverride: String? = null): Boolean {
        val current = _state.value
        val detail = current.detail ?: return false
        if (!current.canResolveReschedule) return false
        val gw = staffChangeGateway ?: return false

        val latest = current.latestProposal?.takeIf { it.acceptedAt != null } ?: return false
        val reason = (reasonOverride ?: current.resolveDialog.reason).trim().takeIf { it.isNotEmpty() }
        val generation = sessionGeneration

        _state.update {
            it.copy(
                isSubmitting = true,
                sendState = SendState.SENDING,
                actionError = null,
                resolveDialog = ResolveConfirmDialogState(),
            )
        }

        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            val outcome = gw.resolveReschedule(
                changeRequestId = detail.changeRequestId,
                request = ResolveRescheduleRequest(
                    expectedRowVersion = detail.rowVersion,
                    proposalId = latest.proposalId,
                    reason = reason,
                ),
            )
            if (generation != sessionGeneration) return@launch
            handleWriteOutcome(outcome, detail.changeRequestId, source = WriteSource.RESOLVE)
        }
        return true
    }

    // ================= REJECT DIALOG =================

    fun openRejectDialog() {
        if (!_state.value.canReject) return
        _state.update { it.copy(rejectDialog = RejectChangeDialogState(visible = true)) }
    }

    fun dismissRejectDialog() {
        _state.update { it.copy(rejectDialog = RejectChangeDialogState()) }
    }

    fun onRejectReasonChange(value: String) {
        _state.update { current ->
            val dialog = current.rejectDialog
            if (!dialog.visible) return@update current
            current.copy(
                rejectDialog = dialog.copy(
                    reason = value,
                    reasonError = null,
                    submitError = null,
                ),
            )
        }
    }

    fun submitReject(): Boolean {
        val current = _state.value
        val detail = current.detail ?: return false
        val dialog = current.rejectDialog
        if (!dialog.visible || !current.canReject) return false

        val trimmed = dialog.reason.trim()
        if (trimmed.length < StaffChangeDetailUiState.MIN_REJECT_REASON_LENGTH ||
            trimmed.length > StaffChangeDetailUiState.MAX_REJECT_REASON_LENGTH
        ) {
            _state.update {
                it.copy(
                    rejectDialog = dialog.copy(
                        reasonError = "Lý do từ chối bắt buộc từ ${StaffChangeDetailUiState.MIN_REJECT_REASON_LENGTH} đến ${StaffChangeDetailUiState.MAX_REJECT_REASON_LENGTH} ký tự.",
                    ),
                )
            }
            return false
        }

        val gw = staffChangeGateway ?: return false
        val generation = sessionGeneration

        _state.update {
            it.copy(
                isSubmitting = true,
                sendState = SendState.SENDING,
                actionError = null,
                rejectDialog = dialog.copy(submitError = null),
            )
        }

        actionJob?.cancel()
        actionJob = viewModelScope.launch {
            val outcome = gw.rejectChangeRequest(
                changeRequestId = detail.changeRequestId,
                request = RejectChangeRequestBody(
                    expectedRowVersion = detail.rowVersion,
                    reason = trimmed,
                ),
            )
            if (generation != sessionGeneration) return@launch
            handleWriteOutcome(outcome, detail.changeRequestId, source = WriteSource.REJECT)
        }
        return true
    }

    // ================= RECONCILE UNKNOWN =================

    fun checkPendingResult() {
        val current = _state.value
        val pending = current.pendingOperation ?: return
        val gw = staffChangeGateway ?: return
        if (current.isSubmitting) return

        val generation = sessionGeneration
        _state.update { it.copy(isSubmitting = true, actionError = null) }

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
                        _state.update {
                            it.copy(
                                detail = normalized,
                                isSubmitting = false,
                                sendState = SendState.SYNCED,
                                pendingOperation = null,
                                actionError = null,
                                proposalDialog = CreateProposalDialogState(),
                                rejectDialog = RejectChangeDialogState(),
                                resolveDialog = ResolveConfirmDialogState(),
                                notifyRefreshStaffChangesEvent = true,
                                notifyRefreshStaffRefundsEvent = true,
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                isSubmitting = false,
                                sendState = SendState.NOT_SENT,
                                pendingOperation = null,
                                actionError = "Máy chủ chưa ghi nhận thao tác trước đó. Bạn có thể thực hiện lại.",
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
                    applyError(outcome.error, current.changeRequestId, WriteSource.RESOLVE)
                }
                OperationOutcome.StaleSession -> {
                    _state.update { it.copy(isSubmitting = false) }
                }
            }
        }
    }

    fun consumeRefreshEvents() {
        _state.update {
            it.copy(
                notifyRefreshStaffChangesEvent = false,
                notifyRefreshStaffRefundsEvent = false,
            )
        }
    }

    /** AT13 session isolation: cancels all coroutines and clears RAM + dialogs. */
    fun clearForSessionChange() {
        sessionGeneration += 1L
        loadJob?.cancel()
        candidatesJob?.cancel()
        actionJob?.cancel()
        loadJob = null
        candidatesJob = null
        actionJob = null
        _state.value = StaffChangeDetailUiState()
    }

    private fun loadReplacementCandidates(detail: StaffChangeRequestDetailDto) {
        val reqGw = staffRequestGateway ?: return
        candidatesJob?.cancel()
        val generation = sessionGeneration
        _state.update {
            it.copy(proposalDialog = it.proposalDialog.copy(loadingReplacements = true))
        }
        candidatesJob = viewModelScope.launch {
            val res = reqGw.listBookings(status = "WAITING_CONFIRMATION")
            if (generation != sessionGeneration) return@launch
            if (res is ApiResult.Success) {
                val matching = res.data.items.filter { item ->
                    item.bookingId != detail.bookingId &&
                        item.contactPhone == detail.contactPhone &&
                        item.luggageStatus in setOf("ACCEPTED", "NO_LUGGAGE") &&
                        item.quoteStatus == "ACCEPTED"
                }
                val candidates = mutableListOf<ReplacementBookingCandidate>()
                for (summary in matching) {
                    val detailRes = reqGw.getBookingDetail(summary.bookingId)
                    if (generation != sessionGeneration) return@launch
                    val full = (detailRes as? ApiResult.Success)?.data ?: continue
                    val quote = full.currentQuote ?: continue
                    if (quote.status != "OFFERED" || quote.acceptedAt == null || quote.totalVnd == null) continue
                    candidates.add(
                        ReplacementBookingCandidate(
                            bookingId = full.bookingId,
                            bookingCode = full.code,
                            tripCode = full.trip.code,
                            departureAt = full.trip.departureAt,
                            contactName = full.currentRevision.contactName,
                            quoteId = quote.quoteId,
                            quoteTotalVnd = quote.totalVnd,
                            quotePrepayVnd = quote.prepayVnd ?: 0L,
                            netFundsVnd = full.moneySummary.netFundsVnd,
                        ),
                    )
                }
                _state.update { current ->
                    current.copy(
                        proposalDialog = current.proposalDialog.copy(
                            loadingReplacements = false,
                            replacementCandidates = candidates,
                        ),
                    )
                }
            } else {
                _state.update { current ->
                    current.copy(
                        proposalDialog = current.proposalDialog.copy(loadingReplacements = false),
                    )
                }
            }
        }
    }

    private suspend fun handleWriteOutcome(
        outcome: OperationOutcome<StaffChangeRequestDetailDto>,
        changeRequestId: String,
        source: WriteSource,
    ) {
        when (outcome) {
            is OperationOutcome.Succeeded -> {
                val normalized = outcome.data.copy(
                    proposals = outcome.data.proposals.sortedByDescending { it.versionNo },
                )
                _state.update {
                    it.copy(
                        detail = normalized,
                        isSubmitting = false,
                        sendState = SendState.SYNCED,
                        pendingOperation = null,
                        actionError = null,
                        proposalDialog = CreateProposalDialogState(),
                        rejectDialog = RejectChangeDialogState(),
                        resolveDialog = ResolveConfirmDialogState(),
                        notifyRefreshStaffChangesEvent = true,
                        notifyRefreshStaffRefundsEvent = true,
                    )
                }
            }
            is OperationOutcome.UnknownOutcome -> {
                val gw = staffChangeGateway
                val persisted = gw?.let { findPendingOperation(it, changeRequestId) }
                    ?: PendingOperationEntity(
                        ownerAuthSubject = "",
                        clientKey = outcome.clientKey,
                        operationType = outcome.operationType,
                        payloadHash = "",
                        payloadJson = JsonObject(
                            mapOf("changeRequestId" to JsonPrimitive(changeRequestId)),
                        ).toString(),
                        sendState = SendState.UNKNOWN.name,
                        lastAttemptAt = System.currentTimeMillis(),
                    )
                _state.update {
                    it.copy(
                        isSubmitting = false,
                        sendState = SendState.UNKNOWN,
                        pendingOperation = persisted,
                        actionError = null,
                        proposalDialog = CreateProposalDialogState(),
                        rejectDialog = RejectChangeDialogState(),
                        resolveDialog = ResolveConfirmDialogState(),
                    )
                }
            }
            is OperationOutcome.Failed -> {
                applyError(outcome.error, changeRequestId, source)
            }
            OperationOutcome.StaleSession -> {
                _state.update { it.copy(isSubmitting = false) }
            }
        }
    }

    private fun applyError(
        error: AppError,
        changeRequestId: String,
        source: WriteSource,
    ) {
        if (error is AppError.Forbidden) {
            wipeForForbidden(error.message)
            return
        }

        if (error is AppError.VersionConflict) {
            val msg = "Đề nghị vừa thay đổi phiên bản trên máy chủ. Hệ thống đang tải bản mới nhất."
            _state.update {
                it.copy(
                    isSubmitting = false,
                    sendState = SendState.FAILED,
                    actionError = msg,
                    proposalDialog = if (source == WriteSource.PROPOSAL) it.proposalDialog.copy(submitError = msg) else it.proposalDialog,
                    rejectDialog = if (source == WriteSource.REJECT) it.rejectDialog.copy(submitError = msg) else it.rejectDialog,
                )
            }
            load(changeRequestId, preserveActionError = true)
            return
        }

        val mappedMessage = when (error) {
            is AppError.BusinessRule -> when (error.code) {
                "INSUFFICIENT_CAPACITY" ->
                    "Chuyến mới không đủ chỗ trống. Chỗ cũ và tiền cũ vẫn được giữ nguyên."
                "PREPAY_NOT_MET" ->
                    "Khoản tiền chuyển sang đơn mới chưa đủ mức trả trước. Chỗ cũ và tiền cũ vẫn được giữ nguyên."
                "PROPOSAL_NOT_ACCEPTED" ->
                    "Khách chưa đồng ý phương án phiên bản mới nhất."
                "CHANGE_REQUEST_NOT_ACTIONABLE" ->
                    "Trạng thái hiện tại của đề nghị không cho phép thực hiện thao tác này."
                "REPLACEMENT_BOOKING_INVALID" ->
                    "Đơn thay thế chưa hợp lệ (phải cùng khách, đang chờ xác nhận, hành lý đã chấp nhận đủ và báo giá đã đồng ý)."
                "CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED" ->
                    "Không hỗ trợ đổi chuyến sang nhà xe khác."
                else -> error.message
            }
            else -> error.message
        }

        val isReplacementErr = error is AppError.BusinessRule &&
            error.code in setOf("REPLACEMENT_BOOKING_INVALID", "CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED")

        _state.update { current ->
            current.copy(
                isSubmitting = false,
                sendState = SendState.FAILED,
                actionError = mappedMessage,
                proposalDialog = if (source == WriteSource.PROPOSAL && current.proposalDialog.visible) {
                    val fields = (error as? AppError.Validation)?.fields.orEmpty()
                    current.proposalDialog.copy(
                        cancellationFeeError = fields["cancellationFeeVnd"] ?: current.proposalDialog.cancellationFeeError,
                        termsError = fields["terms"] ?: current.proposalDialog.termsError,
                        replacementError = if (isReplacementErr) mappedMessage else (fields["replacementBookingId"] ?: current.proposalDialog.replacementError),
                        submitError = mappedMessage,
                    )
                } else {
                    current.proposalDialog
                },
                rejectDialog = if (source == WriteSource.REJECT && current.rejectDialog.visible) {
                    val fields = (error as? AppError.Validation)?.fields.orEmpty()
                    current.rejectDialog.copy(
                        reasonError = fields["reason"] ?: current.rejectDialog.reasonError,
                        submitError = mappedMessage,
                    )
                } else {
                    current.rejectDialog
                },
            )
        }
    }

    private fun wipeForForbidden(message: String) {
        candidatesJob?.cancel()
        _state.value = StaffChangeDetailUiState(
            loading = false,
            permissionRevoked = true,
            error = message.ifBlank { "Bạn không còn quyền xử lý hoặc truy cập đề nghị đổi/hủy này." },
        )
    }

    private suspend fun findPendingOperation(
        gw: StaffChangeGateway,
        changeRequestId: String,
    ): PendingOperationEntity? {
        return runCatching { gw.listPendingOperations() }
            .getOrDefault(emptyList())
            .firstOrNull { pending ->
                pending.operationType in StaffChangeDetailUiState.STAFF_CHANGE_OP_TYPES &&
                    pending.sendState == SendState.UNKNOWN.name &&
                    matchesChangeRequestId(pending, changeRequestId)
            }
    }

    private fun matchesChangeRequestId(
        pending: PendingOperationEntity,
        changeRequestId: String,
    ): Boolean {
        val id = runCatching {
            val obj = json.parseToJsonElement(pending.payloadJson) as? JsonObject ?: return false
            (obj["changeRequestId"] as? JsonPrimitive)?.contentOrNull
        }.getOrNull()
        return id == changeRequestId
    }

    private enum class WriteSource { PROPOSAL, REJECT, RESOLVE }
}
