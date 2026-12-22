package com.veque.android.feature.staff_requests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.feature.staff_trips.StaffTripGateway
import com.veque.android.feature.staff_trips.StaffTripSummaryDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class StaffStatusFilter(val label: String, val apiStatus: String?) {
    ALL("Tất cả", null),
    PENDING_REVIEW("Chờ duyệt", "PENDING_REVIEW"),
    NEEDS_EDIT("Cần sửa", "NEEDS_EDIT"),
    WAITING_CUSTOMER("Chờ khách đồng ý", "WAITING_CUSTOMER"),
    WAITING_CONFIRMATION("Chờ xác nhận", "WAITING_CONFIRMATION"),
    CONFIRMED("Đã xác nhận", "CONFIRMED"),
    REJECTED_OR_CANCELLED("Từ chối/Hủy", null),
}

data class StaffRequestListUiState(
    val loading: Boolean = false,
    val loadingTrips: Boolean = false,
    val trips: List<StaffTripSummaryDto> = emptyList(),
    val selectedTripId: String? = null,
    val selectedStatus: StaffStatusFilter = StaffStatusFilter.ALL,
    val query: String = "",
    val items: List<StaffBookingSummaryDto> = emptyList(),
    val fetchedAt: String? = null,
    val error: String? = null,
    val permissionRevoked: Boolean = false,
) {
    val hasActiveFilters: Boolean
        get() = selectedTripId != null || selectedStatus != StaffStatusFilter.ALL || query.isNotBlank()
}

@HiltViewModel
class StaffRequestListViewModel @Inject constructor(
    private val requestGateway: StaffRequestGateway,
    private val tripGateway: StaffTripGateway,
) : ViewModel() {

    private val _state = MutableStateFlow(StaffRequestListUiState())
    val state: StateFlow<StaffRequestListUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var tripsJob: Job? = null
    private var searchDebounceJob: Job? = null

    fun loadInitial() {
        loadTripsForFilter()
        loadBookings()
    }

    fun selectTrip(tripId: String?) {
        if (_state.value.selectedTripId == tripId && !_state.value.loading && _state.value.error == null) {
            return
        }
        _state.update { it.copy(selectedTripId = tripId) }
        loadBookings()
    }

    fun selectStatus(status: StaffStatusFilter) {
        if (_state.value.selectedStatus == status && !_state.value.loading && _state.value.error == null) {
            return
        }
        _state.update { it.copy(selectedStatus = status) }
        loadBookings()
    }

    fun onQueryChange(value: String) {
        _state.update { it.copy(query = value) }
        searchDebounceJob?.cancel()
        searchDebounceJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            loadBookings()
        }
    }

    fun submitSearch() {
        searchDebounceJob?.cancel()
        loadBookings()
    }

    fun clearQuery() {
        searchDebounceJob?.cancel()
        if (_state.value.query.isBlank()) return
        _state.update { it.copy(query = "") }
        loadBookings()
    }

    fun resetFilters() {
        searchDebounceJob?.cancel()
        _state.update {
            it.copy(
                selectedTripId = null,
                selectedStatus = StaffStatusFilter.ALL,
                query = "",
            )
        }
        loadBookings()
    }

    fun refresh() {
        if (_state.value.trips.isEmpty()) {
            loadTripsForFilter()
        }
        loadBookings()
    }

    /** Clears all in-memory staff request data immediately on logout or account switch (AT13). */
    fun clearForSessionChange() {
        loadJob?.cancel()
        tripsJob?.cancel()
        searchDebounceJob?.cancel()
        _state.value = StaffRequestListUiState()
    }

    private fun loadTripsForFilter() {
        tripsJob?.cancel()
        _state.update { it.copy(loadingTrips = true) }
        tripsJob = viewModelScope.launch {
            when (val result = tripGateway.listTrips(status = null)) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        loadingTrips = false,
                        trips = result.data.items,
                    )
                }
                is ApiResult.Failure -> {
                    if (result.error is AppError.Forbidden) {
                        _state.update {
                            it.copy(
                                loading = false,
                                loadingTrips = false,
                                trips = emptyList(),
                                items = emptyList(),
                                permissionRevoked = true,
                                error = result.error.message,
                            )
                        }
                    } else {
                        _state.update { it.copy(loadingTrips = false) }
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(loadingTrips = false) }
            }
        }
    }

    private fun loadBookings() {
        loadJob?.cancel()
        val snapshot = _state.value
        _state.update { it.copy(loading = true, error = null, permissionRevoked = false) }

        loadJob = viewModelScope.launch {
            val apiStatus = snapshot.selectedStatus.apiStatus
            val trimmedQuery = snapshot.query.trim().takeIf { it.isNotBlank() }
            when (
                val result = requestGateway.listBookings(
                    tripId = snapshot.selectedTripId,
                    status = apiStatus,
                    query = trimmedQuery,
                )
            ) {
                is ApiResult.Success -> {
                    val filtered = if (snapshot.selectedStatus == StaffStatusFilter.REJECTED_OR_CANCELLED) {
                        result.data.items.filter { it.status in REJECTED_OR_CANCELLED_STATUSES }
                    } else {
                        result.data.items
                    }
                    _state.update {
                        it.copy(
                            loading = false,
                            items = filtered,
                            fetchedAt = result.data.fetchedAt,
                            error = null,
                            permissionRevoked = false,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    val isForbidden = result.error is AppError.Forbidden
                    _state.update {
                        it.copy(
                            loading = false,
                            items = if (isForbidden) emptyList() else it.items,
                            trips = if (isForbidden) emptyList() else it.trips,
                            permissionRevoked = isForbidden,
                            error = result.error.message,
                        )
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 300L
        private val REJECTED_OR_CANCELLED_STATUSES = setOf("REJECTED", "CANCELLED")
    }
}
