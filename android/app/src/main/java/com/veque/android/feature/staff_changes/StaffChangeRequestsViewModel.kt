package com.veque.android.feature.staff_changes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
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
import java.time.Instant
import java.util.Optional
import javax.inject.Inject

data class StaffChangeRequestsUiState(
    val loading: Boolean = false,
    val trips: List<StaffTripSummaryDto> = emptyList(),
    val items: List<StaffChangeRequestItemDto> = emptyList(),
    val selectedTripId: String? = null,
    val selectedStatus: String? = null, // null = ALL | PENDING | WAITING_CUSTOMER | ACCEPTED | REJECTED | WITHDRAWN
    val selectedKind: String? = null, // null = ALL | CANCEL | CHANGE | OPERATOR_CANCEL
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
    val permissionRevoked: Boolean = false,
) {
    val hasActiveFilter: Boolean
        get() = selectedTripId != null || selectedStatus != null || selectedKind != null

    companion object {
        val STATUS_FILTERS: List<String?> = listOf(
            null,
            "PENDING",
            "WAITING_CUSTOMER",
            "ACCEPTED",
            "REJECTED",
            "WITHDRAWN",
        )

        val KIND_FILTERS: List<String?> = listOf(
            null,
            "CANCEL",
            "CHANGE",
            "OPERATOR_CANCEL",
        )
    }
}

@HiltViewModel
class StaffChangeRequestsViewModel internal constructor(
    private val staffChangeGateway: StaffChangeGateway? = null,
    private val staffTripGateway: StaffTripGateway? = null,
) : ViewModel() {

    @Inject
    constructor(
        staffChangeGateway: Optional<StaffChangeGateway>,
        staffTripGateway: StaffTripGateway,
    ) : this(
        staffChangeGateway = staffChangeGateway.orElse(null),
        staffTripGateway = staffTripGateway,
    )

    private val _state = MutableStateFlow(StaffChangeRequestsUiState())
    val state: StateFlow<StaffChangeRequestsUiState> = _state.asStateFlow()

    private var sessionGeneration: Long = 0L
    private var loadJob: Job? = null

    fun loadInitial() {
        loadInternal(reloadTrips = true)
    }

    fun refresh() {
        loadInternal(reloadTrips = _state.value.trips.isEmpty())
    }

    fun selectTrip(tripId: String?) {
        val normalized = tripId?.takeIf { it.isNotBlank() }
        if (_state.value.selectedTripId == normalized) return
        _state.update { it.copy(selectedTripId = normalized) }
        loadInternal(reloadTrips = false)
    }

    fun selectStatus(status: String?) {
        val normalized = status?.takeIf { it.isNotBlank() }
        if (_state.value.selectedStatus == normalized) return
        _state.update { it.copy(selectedStatus = normalized) }
        loadInternal(reloadTrips = false)
    }

    fun selectKind(kind: String?) {
        val normalized = kind?.takeIf { it.isNotBlank() }
        if (_state.value.selectedKind == normalized) return
        _state.update { it.copy(selectedKind = normalized) }
        loadInternal(reloadTrips = false)
    }

    fun resetFilters() {
        _state.update {
            it.copy(
                selectedTripId = null,
                selectedStatus = null,
                selectedKind = null,
            )
        }
        loadInternal(reloadTrips = false)
    }

    /** AT13 session isolation: cancels all coroutines and clears RAM state on logout/switch. */
    fun clearForSessionChange() {
        sessionGeneration += 1L
        loadJob?.cancel()
        loadJob = null
        _state.value = StaffChangeRequestsUiState()
    }

    private fun loadInternal(reloadTrips: Boolean) {
        loadJob?.cancel()
        val generation = sessionGeneration
        val current = _state.value

        val gw = staffChangeGateway
        if (gw == null) {
            _state.update {
                it.copy(
                    loading = false,
                    error = "Chức năng hàng đợi đổi/hủy đang chờ hoàn thiện kết nối dữ liệu.",
                )
            }
            return
        }

        _state.update { it.copy(loading = true, error = null, permissionRevoked = false) }

        loadJob = viewModelScope.launch {
            var trips = current.trips
            if (reloadTrips && staffTripGateway != null) {
                val tripRes = staffTripGateway.listTrips()
                if (generation != sessionGeneration) return@launch
                if (tripRes is ApiResult.Success) {
                    trips = tripRes.data.items
                }
            }

            val res = gw.listChangeRequests(
                tripId = current.selectedTripId,
                status = current.selectedStatus,
                kind = current.selectedKind,
            )
            if (generation != sessionGeneration) return@launch

            when (res) {
                is ApiResult.Success -> {
                    _state.update {
                        it.copy(
                            loading = false,
                            trips = trips,
                            items = res.data.items,
                            isOffline = false,
                            fetchedAt = VeQueFormatters.parseIsoInstant(res.data.fetchedAt) ?: it.fetchedAt,
                            error = null,
                            permissionRevoked = false,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    if (res.error is AppError.Forbidden) {
                        _state.value = StaffChangeRequestsUiState(
                            loading = false,
                            permissionRevoked = true,
                            error = res.error.message,
                        )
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
}
