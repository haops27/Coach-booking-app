package com.veque.android.feature.booking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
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

enum class BookingBucketFilter(val apiValue: String, val label: String) {
    ACTIVE("ACTIVE", "Đang xử lý"),
    CONFIRMED("CONFIRMED", "Đã xác nhận"),
    HISTORY("HISTORY", "Đã kết thúc"),
}

data class MyBookingsUiState(
    val selectedBucket: BookingBucketFilter = BookingBucketFilter.ACTIVE,
    val loading: Boolean = false,
    val items: List<BookingSummaryDto> = emptyList(),
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
    val unknownOperations: List<PendingOperationEntity> = emptyList(),
    val reconcilingKey: String? = null,
    val reconcileMessage: String? = null,
    val openBookingIdEvent: String? = null,
)

@HiltViewModel
class MyBookingsViewModel @Inject constructor(
    private val bookingGateway: BookingGateway,
) : ViewModel() {

    private val _state = MutableStateFlow(MyBookingsUiState())
    val state: StateFlow<MyBookingsUiState> = _state.asStateFlow()

    fun load(bucket: BookingBucketFilter = _state.value.selectedBucket) {
        _state.update {
            it.copy(
                selectedBucket = bucket,
                loading = true,
                error = null,
            )
        }
        viewModelScope.launch {
            val pending = bookingGateway.listPendingOperations()
                .filter { it.sendState == SendState.UNKNOWN.name }
            val (result, fallbackErr) = bookingGateway.listMyBookings(bucket = bucket.apiValue)
            when (result) {
                is ApiResult.Success -> _state.update {
                    it.copy(
                        loading = false,
                        items = result.data.data,
                        isOffline = result.data.isOffline,
                        fetchedAt = Instant.ofEpochMilli(result.data.fetchedAtMillis),
                        error = fallbackErr?.message,
                        unknownOperations = pending,
                    )
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(
                        loading = false,
                        error = result.error.message,
                        isOffline = false,
                        unknownOperations = pending,
                    )
                }
                ApiResult.StaleSession -> _state.update {
                    it.copy(loading = false)
                }
            }
        }
    }

    fun selectBucket(bucket: BookingBucketFilter) {
        if (bucket == _state.value.selectedBucket && _state.value.items.isNotEmpty() && !_state.value.loading) {
            return
        }
        load(bucket)
    }

    fun refresh() = load(_state.value.selectedBucket)

    /** Clears all in-memory user data immediately on logout or account switch (AT13). */
    fun clearForSessionChange() {
        _state.value = MyBookingsUiState()
    }

    fun reconcileOperation(pending: PendingOperationEntity) {
        if (_state.value.reconcilingKey != null) return
        _state.update { it.copy(reconcilingKey = pending.clientKey, reconcileMessage = null) }
        viewModelScope.launch {
            when (val outcome = bookingGateway.reconcilePendingOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val remaining = bookingGateway.listPendingOperations()
                        .filter { it.sendState == SendState.UNKNOWN.name }
                    val detail = outcome.data
                    _state.update {
                        it.copy(
                            reconcilingKey = null,
                            unknownOperations = remaining,
                            reconcileMessage = if (detail != null) {
                                "Đã đối soát yêu cầu ${detail.code}."
                            } else {
                                "Máy chủ chưa ghi nhận thao tác trước đó. Bạn có thể gửi lại từ màn đặt chỗ."
                            },
                            openBookingIdEvent = detail?.bookingId,
                        )
                    }
                    load(_state.value.selectedBucket)
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(
                        reconcilingKey = null,
                        reconcileMessage = outcome.message,
                    )
                }
                is OperationOutcome.Failed -> _state.update {
                    it.copy(
                        reconcilingKey = null,
                        reconcileMessage = outcome.error.message,
                    )
                }
                OperationOutcome.StaleSession -> _state.update {
                    it.copy(reconcilingKey = null)
                }
            }
        }
    }

    fun consumeOpenBookingEvent() {
        _state.update { it.copy(openBookingIdEvent = null) }
    }
}
