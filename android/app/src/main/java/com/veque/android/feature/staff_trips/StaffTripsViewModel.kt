package com.veque.android.feature.staff_trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import dagger.hilt.android.lifecycle.HiltViewModel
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
)

data class StaffTripDetailUiState(
    val loading: Boolean = false,
    val trip: StaffTripDetailDto? = null,
    val error: String? = null,
    val isForbidden: Boolean = false,
)

@HiltViewModel
class StaffTripListViewModel @Inject constructor(
    private val repository: StaffTripGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(StaffTripListUiState())
    val state: StateFlow<StaffTripListUiState> = _state.asStateFlow()

    init {
        loadTrips(null)
    }

    fun selectStatus(status: String?) {
        if (_state.value.selectedStatus == status && !_state.value.loading && _state.value.error == null) return
        loadTrips(status)
    }

    fun refresh() {
        loadTrips(_state.value.selectedStatus)
    }

    private fun loadTrips(status: String?) {
        _state.update { it.copy(loading = true, selectedStatus = status, error = null, isForbidden = false) }
        viewModelScope.launch {
            when (val result = repository.listTrips(status)) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        loading = false,
                        items = result.data.items,
                        fetchedAt = result.data.fetchedAt,
                        error = null,
                        isForbidden = false,
                    )
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(
                        loading = false,
                        items = if (result.error is AppError.Forbidden) emptyList() else it.items,
                        error = result.error.message,
                        isForbidden = result.error is AppError.Forbidden,
                    )
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }
}

@HiltViewModel
class StaffTripDetailViewModel @Inject constructor(
    private val repository: StaffTripGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(StaffTripDetailUiState())
    val state: StateFlow<StaffTripDetailUiState> = _state.asStateFlow()

    fun load(tripId: String) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null, isForbidden = false) }
        viewModelScope.launch {
            when (val result = repository.getTripDetail(tripId)) {
                is ApiResult.Success -> _state.update {
                    it.copy(loading = false, trip = result.data, error = null, isForbidden = false)
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(
                        loading = false,
                        trip = if (result.error is AppError.Forbidden) null else it.trip,
                        error = result.error.message,
                        isForbidden = result.error is AppError.Forbidden,
                    )
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }
}
