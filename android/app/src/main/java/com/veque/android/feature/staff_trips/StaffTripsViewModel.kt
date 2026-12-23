package com.veque.android.feature.staff_trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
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
import javax.inject.Inject

data class StaffTripListUiState(
    val loading: Boolean = false,
    val selectedStatus: String? = null,
    val items: List<StaffTripSummaryDto> = emptyList(),
    val fetchedAt: String? = null,
    val error: String? = null,
    val isForbidden: Boolean = false,
    val canCreateTrips: Boolean = false,
)

data class StaffTripDetailUiState(
    val tripId: String = "",
    val loading: Boolean = false,
    val trip: StaffTripDetailDto? = null,
    val error: String? = null,
    val isForbidden: Boolean = false,
    val showCloseTripDialog: Boolean = false,
    val closeTripReason: String = "",
    val statusSendState: SendState = SendState.NOT_SENT,
    val statusActionError: String? = null,
    val statusInfoMessage: String? = null,
    val pendingStatusOperation: PendingOperationEntity? = null,
    val notifyRefreshTripsEvent: Boolean = false,
    val cancelDialog: CancelTripDialogState = CancelTripDialogState(),
    val cancelSendState: SendState = SendState.NOT_SENT,
    val cancelActionError: String? = null,
    val pendingCancelOperation: PendingOperationEntity? = null,
    val cancelSummary: CancelTripResponse? = null,
    val notifyRefreshAfterCancelEvent: Boolean = false,
) {
    val canManageTripActions: Boolean
        get() {
            val t = trip ?: return false
            return t.myPermissions.canManageTrips &&
                statusSendState != SendState.SENDING &&
                statusSendState != SendState.UNKNOWN &&
                cancelSendState != SendState.SENDING &&
                cancelSendState != SendState.UNKNOWN
        }

    val canCancelTrip: Boolean
        get() {
            val t = trip ?: return false
            return canManageTripActions && t.status in CANCELLABLE_TRIP_STATUSES
        }

    companion object {
        const val MIN_CANCEL_REASON_LENGTH = 5
        const val MAX_CANCEL_REASON_LENGTH = 300
        val CANCELLABLE_TRIP_STATUSES: Set<String> = setOf("DRAFT", "OPEN", "CLOSED")
    }
}

@HiltViewModel
class StaffTripListViewModel private constructor(
    private val repository: StaffTripGateway,
    private val managementGateway: StaffTripManagementGateway?,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) : ViewModel() {
    @Inject
    constructor(
        repository: StaffTripGateway,
        managementGateway: StaffTripManagementGateway,
    ) : this(repository, managementGateway, Unit)

    internal constructor(
        repository: StaffTripGateway,
    ) : this(repository, null, Unit)

    private val _state = MutableStateFlow(StaffTripListUiState())
    val state: StateFlow<StaffTripListUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        loadTrips(null)
    }

    fun clearForSessionChange() {
        loadJob?.cancel()
        loadJob = null
        _state.value = StaffTripListUiState()
    }

    fun selectStatus(status: String?) {
        if (_state.value.selectedStatus == status && !_state.value.loading && _state.value.error == null) return
        loadTrips(status)
    }

    fun refresh() {
        loadTrips(_state.value.selectedStatus)
    }

    private fun loadTrips(status: String?) {
        loadJob?.cancel()
        _state.update { it.copy(loading = true, selectedStatus = status, error = null, isForbidden = false) }
        loadJob = viewModelScope.launch {
            val meta = managementGateway?.getTripCreationMetadata()
            val canCreate = if (meta is ApiResult.Success) {
                meta.data.operators.any { it.canManageTrips && it.scope == "ALL_TRIPS" }
            } else {
                false
            }
            when (val result = repository.listTrips(status)) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        loading = false,
                        items = result.data.items,
                        fetchedAt = result.data.fetchedAt,
                        error = null,
                        isForbidden = false,
                        canCreateTrips = canCreate,
                    )
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(
                        loading = false,
                        items = if (result.error is AppError.Forbidden) emptyList() else it.items,
                        error = result.error.message,
                        isForbidden = result.error is AppError.Forbidden,
                        canCreateTrips = if (result.error is AppError.Forbidden) false else canCreate,
                    )
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }
}

@HiltViewModel
class StaffTripDetailViewModel private constructor(
    private val repository: StaffTripGateway,
    private val managementGateway: StaffTripManagementGateway?,
    @Suppress("UNUSED_PARAMETER") marker: Unit,
) : ViewModel() {
    @Inject
    constructor(
        repository: StaffTripGateway,
        managementGateway: StaffTripManagementGateway,
    ) : this(repository, managementGateway, Unit)

    internal constructor(
        repository: StaffTripGateway,
    ) : this(repository, null, Unit)

    private val _state = MutableStateFlow(StaffTripDetailUiState())
    val state: StateFlow<StaffTripDetailUiState> = _state.asStateFlow()

    private var sessionGeneration: Long = 0L
    private var loadJob: Job? = null
    private var statusJob: Job? = null
    private var cancelJob: Job? = null

    fun clearForSessionChange() {
        sessionGeneration += 1L
        loadJob?.cancel()
        statusJob?.cancel()
        cancelJob?.cancel()
        loadJob = null
        statusJob = null
        cancelJob = null
        _state.value = StaffTripDetailUiState()
    }

    fun consumeRefreshTripsEvent() {
        _state.update { it.copy(notifyRefreshTripsEvent = false) }
    }

    fun consumeRefreshAfterCancelEvent() {
        _state.update { it.copy(notifyRefreshAfterCancelEvent = false) }
    }

    fun dismissCancelSummary() {
        _state.update { it.copy(cancelSummary = null) }
    }

    fun load(tripId: String, preserveActionError: Boolean = false) {
        if (tripId.isBlank()) return
        loadJob?.cancel()
        val generation = sessionGeneration
        _state.update {
            it.copy(
                tripId = tripId,
                loading = true,
                error = null,
                isForbidden = false,
                statusActionError = if (preserveActionError) it.statusActionError else null,
                cancelActionError = if (preserveActionError) it.cancelActionError else null,
                statusInfoMessage = null,
            )
        }
        loadJob = viewModelScope.launch {
            val allPending = managementGateway?.listPendingOperations().orEmpty()
            if (generation != sessionGeneration) return@launch
            val pendingStatus = allPending.firstOrNull {
                it.operationType == OP_CHANGE_TRIP_STATUS &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesTripId(it, tripId)
            }
            val pendingCancel = allPending.firstOrNull {
                it.operationType == OP_CANCEL_TRIP &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesTripId(it, tripId)
            }
            when (val result = repository.getTripDetail(tripId)) {
                is ApiResult.Success -> {
                    if (generation != sessionGeneration) return@launch
                    _state.update { cur ->
                        val nextStatusSendState = when {
                            pendingStatus != null -> SendState.UNKNOWN
                            cur.statusSendState == SendState.UNKNOWN -> SendState.NOT_SENT
                            !preserveActionError && cur.statusSendState == SendState.FAILED -> SendState.NOT_SENT
                            else -> cur.statusSendState
                        }
                        val nextCancelSendState = when {
                            pendingCancel != null -> SendState.UNKNOWN
                            cur.cancelSendState == SendState.UNKNOWN -> SendState.NOT_SENT
                            !preserveActionError && cur.cancelSendState == SendState.FAILED -> SendState.NOT_SENT
                            else -> cur.cancelSendState
                        }
                        cur.copy(
                            loading = false,
                            trip = result.data,
                            error = null,
                            isForbidden = false,
                            pendingStatusOperation = pendingStatus,
                            statusSendState = nextStatusSendState,
                            pendingCancelOperation = pendingCancel,
                            cancelSendState = nextCancelSendState,
                            cancelActionError = if (pendingCancel != null) null else if (preserveActionError) cur.cancelActionError else null,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    if (generation != sessionGeneration) return@launch
                    val isForbidden = result.error is AppError.Forbidden
                    _state.update {
                        it.copy(
                            loading = false,
                            trip = if (isForbidden) null else it.trip,
                            error = result.error.message,
                            isForbidden = isForbidden,
                            showCloseTripDialog = if (isForbidden) false else it.showCloseTripDialog,
                            cancelDialog = if (isForbidden) CancelTripDialogState() else it.cancelDialog,
                            pendingStatusOperation = if (isForbidden) null else pendingStatus,
                            pendingCancelOperation = if (isForbidden) null else pendingCancel,
                        )
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun publishTrip() {
        val cur = _state.value
        val trip = cur.trip ?: return
        if (!cur.canManageTripActions) return
        if (trip.status != "DRAFT" && trip.status != "CLOSED") return
        changeTripStatus(trip.tripId, trip.rowVersion, targetStatus = "OPEN", reason = null)
    }

    fun openCloseTripDialog() {
        val cur = _state.value
        val trip = cur.trip ?: return
        if (!cur.canManageTripActions || trip.status != "OPEN") return
        _state.update {
            it.copy(
                showCloseTripDialog = true,
                closeTripReason = "",
                statusActionError = null,
                statusInfoMessage = null,
            )
        }
    }

    fun dismissCloseTripDialog() {
        _state.update { it.copy(showCloseTripDialog = false) }
    }

    fun onCloseTripReasonChange(value: String) {
        _state.update { it.copy(closeTripReason = value) }
    }

    fun confirmCloseTrip() {
        val cur = _state.value
        val trip = cur.trip ?: return
        if (!cur.canManageTripActions || trip.status != "OPEN") return
        val reason = cur.closeTripReason.trim().takeIf { it.isNotEmpty() }
        _state.update { it.copy(showCloseTripDialog = false) }
        changeTripStatus(trip.tripId, trip.rowVersion, targetStatus = "CLOSED", reason = reason)
    }

    fun checkPendingStatusResult() {
        val pending = _state.value.pendingStatusOperation ?: return
        val gw = managementGateway ?: return
        if (_state.value.statusSendState == SendState.SENDING) return
        _state.update { it.copy(statusSendState = SendState.SENDING, statusActionError = null, statusInfoMessage = null) }
        statusJob?.cancel()
        statusJob = viewModelScope.launch {
            when (val outcome = gw.reconcilePendingOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val updated = outcome.data
                    if (updated != null) {
                        _state.update {
                            it.copy(
                                trip = updated,
                                statusSendState = SendState.SYNCED,
                                pendingStatusOperation = null,
                                notifyRefreshTripsEvent = true,
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                statusSendState = SendState.NOT_SENT,
                                pendingStatusOperation = null,
                                statusInfoMessage = "Máy chủ chưa ghi nhận thay đổi trạng thái chuyến trước đó. Bạn có thể thực hiện lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(statusSendState = SendState.UNKNOWN, statusActionError = outcome.message)
                }
                is OperationOutcome.Failed -> {
                    if (outcome.error is AppError.Forbidden) {
                        _state.update {
                            it.copy(
                                trip = null,
                                isForbidden = true,
                                error = outcome.error.message,
                                pendingStatusOperation = null,
                                showCloseTripDialog = false,
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                statusSendState = SendState.FAILED,
                                pendingStatusOperation = null,
                                statusActionError = outcome.error.message,
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update { it.copy(statusSendState = SendState.NOT_SENT) }
            }
        }
    }

    private fun changeTripStatus(
        tripId: String,
        expectedRowVersion: Int,
        targetStatus: String,
        reason: String?,
    ) {
        val gw = managementGateway ?: return
        _state.update {
            it.copy(
                statusSendState = SendState.SENDING,
                statusActionError = null,
                statusInfoMessage = null,
            )
        }
        statusJob?.cancel()
        statusJob = viewModelScope.launch {
            val request = ChangeTripStatusRequest(
                expectedRowVersion = expectedRowVersion,
                targetStatus = targetStatus,
                reason = reason,
            )
            when (val outcome = gw.changeTripStatus(tripId, request)) {
                is OperationOutcome.Succeeded -> _state.update {
                    it.copy(
                        trip = outcome.data,
                        statusSendState = SendState.SYNCED,
                        pendingStatusOperation = null,
                        statusActionError = null,
                        notifyRefreshTripsEvent = true,
                    )
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = gw.listPendingOperations()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = OP_CHANGE_TRIP_STATUS,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.tripPayloadJson(tripId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    _state.update {
                        it.copy(
                            statusSendState = SendState.UNKNOWN,
                            pendingStatusOperation = saved,
                            statusActionError = outcome.message,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    when (val err = outcome.error) {
                        is AppError.Forbidden -> _state.update {
                            it.copy(
                                trip = null,
                                isForbidden = true,
                                error = err.message,
                                statusSendState = SendState.FAILED,
                                pendingStatusOperation = null,
                                showCloseTripDialog = false,
                            )
                        }
                        is AppError.VersionConflict -> {
                            _state.update {
                                it.copy(
                                    statusSendState = SendState.FAILED,
                                    statusActionError = err.message,
                                )
                            }
                            if (err.code == "VERSION_CONFLICT") {
                                load(tripId, preserveActionError = true)
                            }
                        }
                        else -> _state.update {
                            it.copy(
                                statusSendState = SendState.FAILED,
                                statusActionError = err.message,
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update { it.copy(statusSendState = SendState.NOT_SENT) }
            }
        }
    }

    // ================= 2-STEP CANCEL TRIP (N01 / SD16 / AT12) =================

    fun openCancelTripStep1() {
        if (!_state.value.canCancelTrip) return
        _state.update {
            it.copy(
                cancelDialog = CancelTripDialogState(step = 1),
                cancelActionError = null,
            )
        }
    }

    fun proceedToCancelTripStep2() {
        val cur = _state.value
        if (!cur.canCancelTrip || cur.cancelDialog.step != 1) return
        _state.update { it.copy(cancelDialog = cur.cancelDialog.copy(step = 2, reasonError = null, submitError = null)) }
    }

    fun backToCancelTripStep1() {
        val cur = _state.value
        if (cur.cancelSendState == SendState.SENDING || cur.cancelSendState == SendState.UNKNOWN) return
        _state.update { it.copy(cancelDialog = cur.cancelDialog.copy(step = 1, reasonError = null, submitError = null)) }
    }

    fun dismissCancelTripDialog() {
        if (_state.value.cancelSendState == SendState.SENDING) return
        _state.update { it.copy(cancelDialog = CancelTripDialogState()) }
    }

    fun onCancelTripReasonChange(value: String) {
        _state.update { cur ->
            if (!cur.cancelDialog.visible) return@update cur
            cur.copy(cancelDialog = cur.cancelDialog.copy(reason = value, reasonError = null, submitError = null))
        }
    }

    fun confirmCancelTrip(): Boolean {
        val cur = _state.value
        val trip = cur.trip ?: return false
        if (!cur.canCancelTrip || cur.cancelDialog.step != 2) return false

        val trimmed = cur.cancelDialog.reason.trim()
        val reasonErr = when {
            trimmed.length < StaffTripDetailUiState.MIN_CANCEL_REASON_LENGTH ->
                "Lý do hủy chuyến bắt buộc tối thiểu ${StaffTripDetailUiState.MIN_CANCEL_REASON_LENGTH} ký tự."
            trimmed.length > StaffTripDetailUiState.MAX_CANCEL_REASON_LENGTH ->
                "Lý do hủy chuyến không được vượt quá ${StaffTripDetailUiState.MAX_CANCEL_REASON_LENGTH} ký tự."
            else -> null
        }
        if (reasonErr != null) {
            _state.update { it.copy(cancelDialog = cur.cancelDialog.copy(reasonError = reasonErr)) }
            return false
        }

        val gw = managementGateway ?: return false
        val generation = sessionGeneration
        _state.update {
            it.copy(
                cancelSendState = SendState.SENDING,
                cancelActionError = null,
                cancelDialog = cur.cancelDialog.copy(reasonError = null, submitError = null),
            )
        }

        cancelJob?.cancel()
        cancelJob = viewModelScope.launch {
            val outcome = gw.cancelTrip(
                tripId = trip.tripId,
                request = CancelTripRequest(
                    expectedRowVersion = trip.rowVersion,
                    reason = trimmed,
                ),
            )
            if (generation != sessionGeneration) return@launch

            when (outcome) {
                is OperationOutcome.Succeeded -> {
                    _state.update {
                        it.copy(
                            cancelSendState = SendState.SYNCED,
                            pendingCancelOperation = null,
                            cancelActionError = null,
                            cancelDialog = CancelTripDialogState(),
                            cancelSummary = outcome.data,
                            notifyRefreshTripsEvent = true,
                            notifyRefreshAfterCancelEvent = true,
                        )
                    }
                    load(trip.tripId)
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = gw.listPendingOperations()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = OP_CANCEL_TRIP,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.tripPayloadJson(trip.tripId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    if (generation != sessionGeneration) return@launch
                    _state.update {
                        it.copy(
                            cancelSendState = SendState.UNKNOWN,
                            pendingCancelOperation = saved,
                            cancelActionError = null,
                        )
                    }
                }
                is OperationOutcome.Failed -> handleCancelError(outcome.error, trip.tripId)
                OperationOutcome.StaleSession -> _state.update { it.copy(cancelSendState = SendState.NOT_SENT) }
            }
        }
        return true
    }

    fun checkPendingCancelResult() {
        val pending = _state.value.pendingCancelOperation ?: return
        val gw = managementGateway ?: return
        if (_state.value.cancelSendState == SendState.SENDING) return

        val tripId = _state.value.tripId
        val generation = sessionGeneration
        _state.update { it.copy(cancelSendState = SendState.SENDING, cancelActionError = null) }

        cancelJob?.cancel()
        cancelJob = viewModelScope.launch {
            when (val outcome = gw.reconcileCancelTripOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    if (generation != sessionGeneration) return@launch
                    val summary = outcome.data
                    if (summary != null) {
                        _state.update {
                            it.copy(
                                cancelSendState = SendState.SYNCED,
                                pendingCancelOperation = null,
                                cancelActionError = null,
                                cancelDialog = CancelTripDialogState(),
                                cancelSummary = summary,
                                notifyRefreshTripsEvent = true,
                                notifyRefreshAfterCancelEvent = true,
                            )
                        }
                        if (tripId.isNotBlank()) load(tripId)
                    } else {
                        _state.update {
                            it.copy(
                                cancelSendState = SendState.NOT_SENT,
                                pendingCancelOperation = null,
                                statusInfoMessage = "Máy chủ chưa ghi nhận lệnh hủy chuyến trước đó. Bạn có thể thực hiện lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> {
                    if (generation != sessionGeneration) return@launch
                    _state.update {
                        it.copy(cancelSendState = SendState.UNKNOWN, cancelActionError = outcome.message)
                    }
                }
                is OperationOutcome.Failed -> {
                    if (generation != sessionGeneration) return@launch
                    _state.update { it.copy(pendingCancelOperation = null) }
                    handleCancelError(outcome.error, tripId)
                }
                OperationOutcome.StaleSession -> {
                    if (generation != sessionGeneration) return@launch
                    _state.update { it.copy(cancelSendState = SendState.NOT_SENT) }
                }
            }
        }
    }

    private fun handleCancelError(error: AppError, tripId: String) {
        when (error) {
            is AppError.Forbidden -> {
                _state.value = StaffTripDetailUiState(
                    tripId = tripId,
                    isForbidden = true,
                    error = error.message,
                )
            }
            is AppError.VersionConflict -> {
                val msg = "Thông tin chuyến vừa thay đổi phiên bản trên máy chủ. Hệ thống đang tải bản mới nhất."
                _state.update {
                    it.copy(
                        cancelSendState = SendState.FAILED,
                        cancelActionError = msg,
                        cancelDialog = if (it.cancelDialog.visible) it.cancelDialog.copy(submitError = msg) else it.cancelDialog,
                    )
                }
                if (tripId.isNotBlank()) {
                    load(tripId, preserveActionError = true)
                }
            }
            is AppError.Validation -> {
                val reasonErr = error.fields["reason"]
                _state.update {
                    it.copy(
                        cancelSendState = SendState.FAILED,
                        cancelActionError = error.message,
                        cancelDialog = if (it.cancelDialog.visible) {
                            it.cancelDialog.copy(
                                reasonError = reasonErr ?: it.cancelDialog.reasonError,
                                submitError = error.message,
                            )
                        } else {
                            it.cancelDialog
                        },
                    )
                }
            }
            is AppError.BusinessRule -> {
                val msg = when (error.code) {
                    "TRIP_NOT_CANCELLABLE" ->
                        "Chuyến này đã khởi hành, hoàn tất hoặc đã hủy trước đó nên không thể hủy."
                    else -> error.message
                }
                _state.update {
                    it.copy(
                        cancelSendState = SendState.FAILED,
                        cancelActionError = msg,
                        cancelDialog = if (it.cancelDialog.visible) it.cancelDialog.copy(submitError = msg) else it.cancelDialog,
                    )
                }
            }
            else -> {
                _state.update {
                    it.copy(
                        cancelSendState = SendState.FAILED,
                        cancelActionError = error.message,
                        cancelDialog = if (it.cancelDialog.visible) it.cancelDialog.copy(submitError = error.message) else it.cancelDialog,
                    )
                }
            }
        }
    }

    companion object {
        const val OP_CHANGE_TRIP_STATUS = "CHANGE_TRIP_STATUS"
        const val OP_CANCEL_TRIP = "CANCEL_TRIP"
    }
}
