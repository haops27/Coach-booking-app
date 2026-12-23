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
) {
    val canManageTripActions: Boolean
        get() {
            val t = trip ?: return false
            return t.myPermissions.canManageTrips &&
                statusSendState != SendState.SENDING &&
                statusSendState != SendState.UNKNOWN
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

    private var loadJob: Job? = null
    private var statusJob: Job? = null

    fun clearForSessionChange() {
        loadJob?.cancel()
        statusJob?.cancel()
        loadJob = null
        statusJob = null
        _state.value = StaffTripDetailUiState()
    }

    fun consumeRefreshTripsEvent() {
        _state.update { it.copy(notifyRefreshTripsEvent = false) }
    }

    fun load(tripId: String, preserveActionError: Boolean = false) {
        if (tripId.isBlank()) return
        loadJob?.cancel()
        _state.update {
            it.copy(
                tripId = tripId,
                loading = true,
                error = null,
                isForbidden = false,
                statusActionError = if (preserveActionError) it.statusActionError else null,
                statusInfoMessage = null,
            )
        }
        loadJob = viewModelScope.launch {
            val pendingStatus = managementGateway?.listPendingOperations()?.firstOrNull {
                it.operationType == OP_CHANGE_TRIP_STATUS &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesTripId(it, tripId)
            }
            when (val result = repository.getTripDetail(tripId)) {
                is ApiResult.Success -> _state.update { cur ->
                    val nextStatusSendState = when {
                        pendingStatus != null -> SendState.UNKNOWN
                        preserveActionError && cur.statusActionError != null -> SendState.FAILED
                        cur.statusSendState == SendState.UNKNOWN -> SendState.NOT_SENT
                        else -> cur.statusSendState
                    }
                    cur.copy(
                        loading = false,
                        trip = result.data,
                        error = null,
                        isForbidden = false,
                        pendingStatusOperation = pendingStatus,
                        statusSendState = nextStatusSendState,
                    )
                }
                is ApiResult.Failure -> {
                    val isForbidden = result.error is AppError.Forbidden
                    _state.update {
                        it.copy(
                            loading = false,
                            trip = if (isForbidden) null else it.trip,
                            error = result.error.message,
                            isForbidden = isForbidden,
                            showCloseTripDialog = if (isForbidden) false else it.showCloseTripDialog,
                            pendingStatusOperation = if (isForbidden) null else pendingStatus,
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

    companion object {
        const val OP_CHANGE_TRIP_STATUS = "CHANGE_TRIP_STATUS"
    }
}
