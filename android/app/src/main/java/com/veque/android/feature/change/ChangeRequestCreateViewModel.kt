package com.veque.android.feature.change

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.feature.booking.BookingDetailDto
import com.veque.android.feature.booking.BookingGateway
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.trips.PublicTripSummaryDto
import com.veque.android.feature.trips.TripGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.util.Optional
import javax.inject.Inject

data class ChangeRequestCreateUiState(
    val bookingId: String = "",
    val loading: Boolean = false,
    val booking: BookingDetailDto? = null,
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val loadError: String? = null,
    val selectedKind: String = KIND_CANCEL, // Strictly CANCEL | CHANGE
    val reason: String = "",
    val reasonError: String? = null,
    val requestedTripId: String? = null,
    val requestedTripError: String? = null,
    val candidateDateIso: String = "",
    val baseDepartureDateIso: String = "",
    val loadingCandidates: Boolean = false,
    val candidateTrips: List<PublicTripSummaryDto> = emptyList(),
    val candidateError: String? = null,
    val sendState: SendState = SendState.NOT_SENT,
    val isSubmitting: Boolean = false,
    val submitError: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val createdChangeRequest: ChangeRequestDetailDto? = null,
    val notifyRefreshChangeRequestsEvent: Boolean = false,
    val notifyRefreshBookingsEvent: Boolean = false,
) {
    val isBookingEligible: Boolean
        get() {
            val b = booking ?: return false
            return b.status in ELIGIBLE_BOOKING_STATUSES && b.activeChangeRequest == null
        }

    val canSubmit: Boolean
        get() = booking != null &&
            isBookingEligible &&
            !isOffline &&
            !isSubmitting &&
            sendState != SendState.SENDING &&
            sendState != SendState.UNKNOWN

    val reasonTrimmedLength: Int
        get() = reason.trim().length

    companion object {
        const val KIND_CANCEL = "CANCEL"
        const val KIND_CHANGE = "CHANGE"
        const val MIN_REASON_LENGTH = 5
        const val MAX_REASON_LENGTH = 500
        const val OP_CREATE_CHANGE_REQUEST = "CREATE_CHANGE_REQUEST"

        val ALLOWED_CUSTOMER_KINDS: Set<String> = setOf(KIND_CANCEL, KIND_CHANGE)
        val ELIGIBLE_BOOKING_STATUSES: Set<String> = setOf("WAITING_CONFIRMATION", "CONFIRMED")
    }
}

@HiltViewModel
class ChangeRequestCreateViewModel internal constructor(
    private val bookingGateway: BookingGateway,
    private val tripGateway: TripGateway,
    private val changeGateway: ChangeGateway? = null,
) : ViewModel() {

    @Inject
    constructor(
        bookingGateway: BookingGateway,
        tripGateway: TripGateway,
        changeGateway: Optional<ChangeGateway>,
    ) : this(
        bookingGateway = bookingGateway,
        tripGateway = tripGateway,
        changeGateway = changeGateway.orElse(null),
    )

    private val _state = MutableStateFlow(ChangeRequestCreateUiState())
    val state: StateFlow<ChangeRequestCreateUiState> = _state.asStateFlow()

    private var sessionGeneration: Long = 0L
    private var loadJob: Job? = null
    private var candidatesJob: Job? = null
    private var submitJob: Job? = null
    private var resolvedOperatorId: String? = null

    fun load(bookingId: String) {
        if (bookingId.isBlank()) return
        loadJob?.cancel()
        candidatesJob?.cancel()
        val generation = sessionGeneration
        val preserveExistingForm = _state.value.bookingId == bookingId

        _state.update { current ->
            if (preserveExistingForm) {
                current.copy(loading = true, loadError = null)
            } else {
                ChangeRequestCreateUiState(bookingId = bookingId, loading = true)
            }
        }

        loadJob = viewModelScope.launch {
            val (result, fallbackError) = bookingGateway.getBookingDetail(bookingId)
            if (generation != sessionGeneration) return@launch

            when (result) {
                is ApiResult.Success -> {
                    val cached = result.data
                    val detail = cached.data
                    val departureDate = VeQueFormatters.parseIsoInstant(detail.trip.departureAt)
                        ?.atZone(VeQueFormatters.vietnamZone)
                        ?.toLocalDate()
                        ?: VeQueFormatters.todayVn()
                    val baseDateIso = departureDate.toString()

                    val pending = findPendingOperationForBooking(bookingId)
                    if (generation != sessionGeneration) return@launch

                    _state.update { current ->
                        val activeDate = current.candidateDateIso.ifBlank { baseDateIso }
                        val nextSendState = when {
                            pending != null -> SendState.UNKNOWN
                            current.sendState == SendState.UNKNOWN || current.sendState == SendState.FAILED -> SendState.NOT_SENT
                            else -> current.sendState
                        }
                        val nextSubmitError = when {
                            pending != null -> null
                            nextSendState == SendState.NOT_SENT -> null
                            else -> current.submitError
                        }
                        current.copy(
                            bookingId = bookingId,
                            loading = false,
                            booking = detail,
                            isOffline = cached.isOffline,
                            fetchedAt = Instant.ofEpochMilli(cached.fetchedAtMillis),
                            loadError = if (cached.isOffline) null else fallbackError?.message,
                            baseDepartureDateIso = baseDateIso,
                            candidateDateIso = activeDate,
                            pendingOperation = pending,
                            sendState = nextSendState,
                            submitError = nextSubmitError,
                        )
                    }
                    if (_state.value.selectedKind == ChangeRequestCreateUiState.KIND_CHANGE) {
                        loadCandidateTrips()
                    }
                }
                is ApiResult.Failure -> {
                    _state.update {
                        it.copy(
                            bookingId = bookingId,
                            loading = false,
                            isOffline = result.error is AppError.Connectivity,
                            loadError = result.error.message,
                        )
                    }
                }
                ApiResult.StaleSession -> {
                    _state.update { it.copy(loading = false) }
                }
            }
        }
    }

    fun retryLoad() {
        val id = _state.value.bookingId
        if (id.isNotBlank()) load(id)
    }

    fun selectKind(kind: String) {
        if (kind !in ChangeRequestCreateUiState.ALLOWED_CUSTOMER_KINDS) return
        val previousKind = _state.value.selectedKind
        _state.update { current ->
            current.copy(
                selectedKind = kind,
                requestedTripId = if (kind == ChangeRequestCreateUiState.KIND_CANCEL) null else current.requestedTripId,
                requestedTripError = null,
                submitError = null,
            )
        }
        if (kind == ChangeRequestCreateUiState.KIND_CHANGE && previousKind != ChangeRequestCreateUiState.KIND_CHANGE) {
            loadCandidateTrips()
        }
    }

    fun onReasonChange(value: String) {
        _state.update {
            it.copy(
                reason = value,
                reasonError = null,
                submitError = null,
            )
        }
    }

    fun selectRequestedTrip(tripId: String?) {
        _state.update {
            it.copy(
                requestedTripId = tripId?.takeIf { id -> id.isNotBlank() },
                requestedTripError = null,
                submitError = null,
            )
        }
    }

    fun selectCandidateDate(dateIso: String) {
        val valid = runCatching { LocalDate.parse(dateIso) }.isSuccess
        if (!valid) return
        _state.update {
            it.copy(
                candidateDateIso = dateIso,
                candidateError = null,
                requestedTripError = null,
            )
        }
        if (_state.value.selectedKind == ChangeRequestCreateUiState.KIND_CHANGE) {
            loadCandidateTrips()
        }
    }

    fun loadCandidateTrips() {
        val current = _state.value
        val detail = current.booking ?: return
        if (current.isOffline) return
        val dateIso = current.candidateDateIso.ifBlank {
            current.baseDepartureDateIso.ifBlank { VeQueFormatters.todayVn().toString() }
        }

        candidatesJob?.cancel()
        val generation = sessionGeneration
        _state.update { it.copy(loadingCandidates = true, candidateError = null) }

        candidatesJob = viewModelScope.launch {
            // Try resolving exact operatorId from current trip detail; fall back to operatorName if unavailable.
            if (resolvedOperatorId == null) {
                val (tripDetailRes, _) = tripGateway.getTripDetail(detail.trip.tripId)
                if (generation != sessionGeneration) return@launch
                if (tripDetailRes is ApiResult.Success) {
                    resolvedOperatorId = tripDetailRes.data.data.operator.id
                }
            }

            val (locRes, _) = tripGateway.getLocations()
            if (generation != sessionGeneration) return@launch

            val locations = (locRes as? ApiResult.Success)?.data?.data.orEmpty()
            val originId = locations.firstOrNull {
                it.name.trim().equals(detail.trip.originName.trim(), ignoreCase = true)
            }?.id
            val destinationId = locations.firstOrNull {
                it.name.trim().equals(detail.trip.destinationName.trim(), ignoreCase = true)
            }?.id

            if (originId == null || destinationId == null) {
                _state.update {
                    it.copy(
                        loadingCandidates = false,
                        candidateTrips = emptyList(),
                        candidateError = "Không tải được danh sách chuyến gợi ý. Bạn vẫn có thể gửi đề nghị đổi chuyến mà không cần chọn sẵn chuyến.",
                    )
                }
                return@launch
            }

            val (tripsRes, _) = tripGateway.searchTrips(originId, destinationId, dateIso)
            if (generation != sessionGeneration) return@launch

            when (tripsRes) {
                is ApiResult.Success -> {
                    val opId = resolvedOperatorId
                    val filtered = tripsRes.data.data.filter { trip ->
                        val isOpen = trip.status == "OPEN"
                        val isDifferentTrip = trip.tripId != detail.trip.tripId
                        val isSameOperator = if (!opId.isNullOrBlank()) {
                            trip.operatorId == opId
                        } else {
                            trip.operatorName.trim().equals(detail.trip.operatorName.trim(), ignoreCase = true)
                        }
                        isOpen && isDifferentTrip && isSameOperator
                    }
                    _state.update { stateNow ->
                        val keepSelected = stateNow.requestedTripId?.takeIf { sel ->
                            filtered.any { it.tripId == sel }
                        }
                        stateNow.copy(
                            loadingCandidates = false,
                            candidateTrips = filtered,
                            requestedTripId = keepSelected,
                            candidateError = null,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    _state.update {
                        it.copy(
                            loadingCandidates = false,
                            candidateTrips = emptyList(),
                            candidateError = tripsRes.error.message,
                        )
                    }
                }
                ApiResult.StaleSession -> {
                    _state.update { it.copy(loadingCandidates = false) }
                }
            }
        }
    }

    fun submit(): Boolean {
        val current = _state.value
        if (current.isSubmitting ||
            current.sendState == SendState.SENDING ||
            current.sendState == SendState.UNKNOWN
        ) {
            return false
        }
        val booking = current.booking ?: return false
        if (!current.isBookingEligible || current.isOffline) return false

        if (current.selectedKind !in ChangeRequestCreateUiState.ALLOWED_CUSTOMER_KINDS) {
            _state.update {
                it.copy(submitError = "Loại đề nghị không hợp lệ. Vui lòng chọn Hủy đơn hoặc Đổi chuyến.")
            }
            return false
        }

        val trimmedReason = current.reason.trim()
        val reasonError = when {
            trimmedReason.length < ChangeRequestCreateUiState.MIN_REASON_LENGTH ->
                "Vui lòng nhập lý do tối thiểu ${ChangeRequestCreateUiState.MIN_REASON_LENGTH} ký tự."
            trimmedReason.length > ChangeRequestCreateUiState.MAX_REASON_LENGTH ->
                "Lý do không được vượt quá ${ChangeRequestCreateUiState.MAX_REASON_LENGTH} ký tự."
            else -> null
        }
        if (reasonError != null) {
            _state.update { it.copy(reasonError = reasonError, submitError = null) }
            return false
        }

        val gw = changeGateway
        if (gw == null) {
            _state.update {
                it.copy(
                    sendState = SendState.FAILED,
                    submitError = "Chức năng gửi đề nghị đổi/hủy đang chờ hoàn thiện kết nối dữ liệu.",
                )
            }
            return false
        }

        val generation = sessionGeneration
        val request = CreateChangeRequestBody(
            kind = current.selectedKind,
            reason = trimmedReason,
            requestedTripId = if (current.selectedKind == ChangeRequestCreateUiState.KIND_CHANGE) {
                current.requestedTripId
            } else {
                null
            },
        )

        _state.update {
            it.copy(
                isSubmitting = true,
                sendState = SendState.SENDING,
                reasonError = null,
                requestedTripError = null,
                submitError = null,
            )
        }

        submitJob?.cancel()
        submitJob = viewModelScope.launch {
            val outcome = gw.createChangeRequest(booking.bookingId, request)
            if (generation != sessionGeneration) return@launch

            when (outcome) {
                is OperationOutcome.Succeeded -> {
                    _state.update {
                        it.copy(
                            isSubmitting = false,
                            sendState = SendState.SYNCED,
                            pendingOperation = null,
                            submitError = null,
                            createdChangeRequest = outcome.data,
                            notifyRefreshChangeRequestsEvent = true,
                            notifyRefreshBookingsEvent = true,
                        )
                    }
                }
                is OperationOutcome.UnknownOutcome -> {
                    val persisted = findPendingOperationForBooking(booking.bookingId)
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = outcome.operationType,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.bookingPayloadJson(booking.bookingId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    if (generation != sessionGeneration) return@launch
                    _state.update {
                        it.copy(
                            isSubmitting = false,
                            sendState = SendState.UNKNOWN,
                            pendingOperation = persisted,
                            submitError = null,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    applySubmissionError(outcome.error)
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
        val gw = changeGateway ?: return
        if (current.isSubmitting) return

        val generation = sessionGeneration
        _state.update { it.copy(isSubmitting = true, submitError = null) }

        submitJob?.cancel()
        submitJob = viewModelScope.launch {
            val outcome = gw.reconcilePendingOperation(pending)
            if (generation != sessionGeneration) return@launch

            when (outcome) {
                is OperationOutcome.Succeeded -> {
                    val resolved = outcome.data
                    if (resolved != null) {
                        _state.update {
                            it.copy(
                                isSubmitting = false,
                                sendState = SendState.SYNCED,
                                pendingOperation = null,
                                createdChangeRequest = resolved,
                                notifyRefreshChangeRequestsEvent = true,
                                notifyRefreshBookingsEvent = true,
                            )
                        }
                    } else {
                        // Server confirmed NOT_FOUND -> safe to let user submit again.
                        _state.update {
                            it.copy(
                                isSubmitting = false,
                                sendState = SendState.NOT_SENT,
                                pendingOperation = null,
                                submitError = "Máy chủ chưa ghi nhận đề nghị trước đó. Bạn có thể gửi lại đề nghị.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> {
                    _state.update {
                        it.copy(
                            isSubmitting = false,
                            sendState = SendState.UNKNOWN,
                            submitError = outcome.message,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    _state.update { it.copy(pendingOperation = null) }
                    applySubmissionError(outcome.error)
                }
                OperationOutcome.StaleSession -> {
                    _state.update { it.copy(isSubmitting = false) }
                }
            }
        }
    }

    fun consumeCreatedEvent() {
        _state.update {
            it.copy(
                createdChangeRequest = null,
                notifyRefreshChangeRequestsEvent = false,
                notifyRefreshBookingsEvent = false,
            )
        }
    }

    /** AT13 session isolation: cancels all coroutines and wipes in-memory state on account switch/logout. */
    fun clearForSessionChange() {
        sessionGeneration += 1L
        loadJob?.cancel()
        candidatesJob?.cancel()
        submitJob?.cancel()
        loadJob = null
        candidatesJob = null
        submitJob = null
        resolvedOperatorId = null
        _state.value = ChangeRequestCreateUiState()
    }

    private suspend fun findPendingOperationForBooking(bookingId: String): PendingOperationEntity? {
        val gw = changeGateway ?: return null
        return runCatching { gw.listPendingOperations() }
            .getOrDefault(emptyList())
            .firstOrNull { pending ->
                pending.operationType == ChangeRequestCreateUiState.OP_CREATE_CHANGE_REQUEST &&
                    pending.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesBookingId(pending, bookingId)
            }
    }

    private fun applySubmissionError(error: AppError) {
        _state.update { current ->
            when (error) {
                is AppError.Validation -> {
                    val reasonFieldErr = error.fields["reason"]
                    val tripFieldErr = error.fields["requestedTripId"]
                    current.copy(
                        isSubmitting = false,
                        sendState = SendState.FAILED,
                        reasonError = reasonFieldErr ?: current.reasonError,
                        requestedTripError = tripFieldErr ?: current.requestedTripError,
                        submitError = error.message,
                    )
                }
                is AppError.BusinessRule -> {
                    val (bannerMsg, tripErr) = when (error.code) {
                        "OPEN_CHANGE_REQUEST_EXISTS" ->
                            "Đơn này đã có một đề nghị đổi hoặc hủy đang mở. Vui lòng theo dõi đề nghị hiện tại trước khi tạo mới." to null
                        "CHANGE_REQUEST_NOT_ACTIONABLE" ->
                            "Trạng thái hiện tại của đơn không cho phép gửi đề nghị đổi hoặc hủy." to null
                        "CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED" ->
                            "Không hỗ trợ đổi sang chuyến của nhà xe khác. Vui lòng chọn chuyến cùng nhà xe hoặc bỏ trống." to
                                "Chuyến đã chọn thuộc nhà xe khác."
                        "TRIP_NOT_OPEN" ->
                            "Chuyến bạn chọn không còn mở bán. Vui lòng chọn chuyến khác hoặc bỏ trống." to
                                "Chuyến này không còn mở bán."
                        else -> error.message to null
                    }
                    current.copy(
                        isSubmitting = false,
                        sendState = SendState.FAILED,
                        requestedTripError = tripErr ?: current.requestedTripError,
                        submitError = bannerMsg,
                    )
                }
                else -> current.copy(
                    isSubmitting = false,
                    sendState = SendState.FAILED,
                    submitError = error.message,
                )
            }
        }
    }
}
