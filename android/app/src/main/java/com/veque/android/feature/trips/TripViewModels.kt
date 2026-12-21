package com.veque.android.feature.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.network.ApiResult
import com.veque.android.core.ui.VeQueFormatters
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

data class TripSearchUiState(
    val loadingLocations: Boolean = false,
    val locations: List<LocationDto> = emptyList(),
    val selectedOriginId: String? = null,
    val selectedDestinationId: String? = null,
    val selectedDate: LocalDate = VeQueFormatters.todayVn(),
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
    val validationError: String? = null,
)

data class TripListUiState(
    val loading: Boolean = false,
    val originId: String = "",
    val destinationId: String = "",
    val dateIso: String = "",
    val items: List<PublicTripSummaryDto> = emptyList(),
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
)

data class TripDetailUiState(
    val loading: Boolean = false,
    val trip: PublicTripDetailDto? = null,
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
)

@HiltViewModel
class TripSearchViewModel @Inject constructor(
    private val tripRepository: TripGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(TripSearchUiState())
    val state: StateFlow<TripSearchUiState> = _state.asStateFlow()

    init {
        loadLocations()
    }

    fun loadLocations() {
        if (_state.value.loadingLocations) return
        _state.update { it.copy(loadingLocations = true, error = null) }
        viewModelScope.launch {
            val (result, fallbackErr) = tripRepository.getLocations()
            when (result) {
                is ApiResult.Success -> {
                    val locs = result.data.data
                    _state.update { cur ->
                        val origin = cur.selectedOriginId?.takeIf { id -> locs.any { it.id == id } }
                            ?: locs.firstOrNull { it.name.contains("Hồ Chí Minh", ignoreCase = true) }?.id
                            ?: locs.firstOrNull()?.id
                        val dest = cur.selectedDestinationId?.takeIf { id -> locs.any { it.id == id } && id != origin }
                            ?: locs.firstOrNull { it.id != origin }?.id
                        cur.copy(
                            loadingLocations = false,
                            locations = locs,
                            selectedOriginId = origin,
                            selectedDestinationId = dest,
                            isOffline = result.data.isOffline,
                            fetchedAt = Instant.ofEpochMilli(result.data.fetchedAtMillis),
                            error = fallbackErr?.message,
                        )
                    }
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(loadingLocations = false, error = result.error.message)
                }
                ApiResult.StaleSession -> _state.update { it.copy(loadingLocations = false) }
            }
        }
    }

    fun selectOrigin(id: String) {
        _state.update { it.copy(selectedOriginId = id, validationError = null) }
    }

    fun selectDestination(id: String) {
        _state.update { it.copy(selectedDestinationId = id, validationError = null) }
    }

    fun swapRoute() {
        _state.update {
            it.copy(
                selectedOriginId = it.selectedDestinationId,
                selectedDestinationId = it.selectedOriginId,
                validationError = null,
            )
        }
    }

    fun selectDate(date: LocalDate): Boolean {
        if (date.isBefore(VeQueFormatters.todayVn())) {
            _state.update { it.copy(validationError = "Không thể chọn ngày khởi hành đã qua.") }
            return false
        }
        _state.update { it.copy(selectedDate = date, validationError = null) }
        return true
    }

    fun validateForSearch(): Triple<String, String, String>? {
        val cur = _state.value
        val origin = cur.selectedOriginId
        val dest = cur.selectedDestinationId
        if (origin.isNullOrBlank() || dest.isNullOrBlank()) {
            _state.update { it.copy(validationError = "Vui lòng chọn đầy đủ nơi đi và nơi đến.") }
            return null
        }
        if (origin == dest) {
            _state.update { it.copy(validationError = "Nơi đến phải khác nơi đi.") }
            return null
        }
        if (cur.selectedDate.isBefore(VeQueFormatters.todayVn())) {
            _state.update { it.copy(validationError = "Không thể chọn ngày khởi hành đã qua.") }
            return null
        }
        return Triple(origin, dest, cur.selectedDate.toString())
    }
}

@HiltViewModel
class TripListViewModel @Inject constructor(
    private val tripRepository: TripGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(TripListUiState())
    val state: StateFlow<TripListUiState> = _state.asStateFlow()

    fun search(originId: String, destinationId: String, dateIso: String) {
        if (_state.value.loading) return
        _state.update {
            it.copy(loading = true, originId = originId, destinationId = destinationId, dateIso = dateIso, error = null)
        }
        viewModelScope.launch {
            val (result, fallbackErr) = tripRepository.searchTrips(originId, destinationId, dateIso)
            when (result) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        loading = false,
                        items = result.data.data,
                        isOffline = result.data.isOffline,
                        fetchedAt = Instant.ofEpochMilli(result.data.fetchedAtMillis),
                        error = fallbackErr?.message,
                    )
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(loading = false, error = result.error.message, isOffline = false)
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }
}

@HiltViewModel
class TripDetailViewModel @Inject constructor(
    private val tripRepository: TripGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(TripDetailUiState())
    val state: StateFlow<TripDetailUiState> = _state.asStateFlow()

    fun load(tripId: String) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val (result, fallbackErr) = tripRepository.getTripDetail(tripId)
            when (result) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        loading = false,
                        trip = result.data.data,
                        isOffline = result.data.isOffline,
                        fetchedAt = Instant.ofEpochMilli(result.data.fetchedAtMillis),
                        error = fallbackErr?.message,
                    )
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(loading = false, error = result.error.message)
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }
}
