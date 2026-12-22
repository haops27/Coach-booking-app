package com.veque.android.feature.booking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.auth.AuthGateway
import com.veque.android.feature.auth.UserProfileDto
import com.veque.android.feature.trips.TripGateway
import com.veque.android.feature.trips.TripStopDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

enum class BookingFormMode {
    CREATE,
    EDIT,
}

data class BookingFormNavigationEvent(
    val bookingId: String,
    val isEdit: Boolean,
)

data class EditablePassenger(
    val localId: Int,
    val displayName: String = "",
    val ageBand: String? = "ADULT",
    val isBooker: Boolean = false,
)

data class EditableLuggageItem(
    val localId: Int,
    val pieceCountText: String = "1",
    val description: String = "",
)

data class BookingFormUiState(
    val mode: BookingFormMode = BookingFormMode.CREATE,
    val tripId: String = "",
    val bookingId: String? = null,
    val expectedRowVersion: Int? = null,
    val expectedPolicyId: String? = null,
    val step: Int = 1,
    val loading: Boolean = false,
    val loadError: String? = null,
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val tripCode: String = "",
    val operatorName: String = "",
    val originName: String = "",
    val destinationName: String = "",
    val departureAtIso: String? = null,
    val baseFareVnd: Long? = null,
    val childRules: String = "",
    val luggageRules: String = "",
    val allStops: List<TripStopDto> = emptyList(),
    val selectedPickupStopId: String? = null,
    val selectedDropoffStopId: String? = null,
    val dropoffResetNotice: String? = null,
    val contactName: String = "",
    val contactPhone: String = "",
    val seatCount: Int = 1,
    val passengers: List<EditablePassenger> = listOf(EditablePassenger(localId = 1, isBooker = true)),
    val noLuggage: Boolean = false,
    val luggageItems: List<EditableLuggageItem> = emptyList(),
    val fieldErrors: Map<String, String> = emptyMap(),
    val submitError: String? = null,
    val sendState: SendState = SendState.NOT_SENT,
    val pendingOperation: PendingOperationEntity? = null,
    val showEditInvalidationWarning: Boolean = false,
    val draftRestoredNotice: Boolean = false,
    val navigationEvent: BookingFormNavigationEvent? = null,
) {
    val pickupStops: List<TripStopDto>
        get() = allStops.filter { it.canPickup }.sortedBy { it.sequenceNo }

    val selectedPickupStop: TripStopDto?
        get() = pickupStops.firstOrNull { it.id == selectedPickupStopId }

    val availableDropoffStops: List<TripStopDto>
        get() {
            val pickupSeq = selectedPickupStop?.sequenceNo ?: return emptyList()
            return allStops
                .filter { it.canDropoff && it.sequenceNo > pickupSeq }
                .sortedBy { it.sequenceNo }
        }

    val selectedDropoffStop: TripStopDto?
        get() = availableDropoffStops.firstOrNull { it.id == selectedDropoffStopId }

    val seatMismatchWithPassengers: Boolean
        get() = seatCount != passengers.size
}

@HiltViewModel
class BookingFormViewModel @Inject constructor(
    private val bookingGateway: BookingGateway,
    private val tripGateway: TripGateway,
    private val authGateway: AuthGateway,
) : ViewModel() {

    private val _state = MutableStateFlow(BookingFormUiState())
    val state: StateFlow<BookingFormUiState> = _state.asStateFlow()

    private var nextPassengerId = 2
    private var nextLuggageId = 1
    private var initializedKey: String? = null

    fun initCreate(tripId: String, forceReload: Boolean = false) {
        val key = "CREATE:$tripId"
        if (!forceReload && initializedKey == key) return
        initializedKey = key
        _state.update {
            BookingFormUiState(
                mode = BookingFormMode.CREATE,
                tripId = tripId,
                loading = true,
            )
        }
        viewModelScope.launch {
            val (tripResult, tripFallbackErr) = tripGateway.getTripDetail(tripId)
            val profile = resolveProfile()
            val draft = bookingGateway.loadDraft(tripId)
            val pending = bookingGateway.listPendingOperations()
                .firstOrNull {
                    it.operationType == "CREATE_BOOKING" &&
                        it.sendState == SendState.UNKNOWN.name &&
                        PendingOperationMatcher.matchesTripId(it, tripId)
                }

            when (tripResult) {
                is ApiResult.Success -> {
                    val trip = tripResult.data.data
                    val stops = trip.stops.sortedBy { it.sequenceNo }
                    val defaultPickup = stops.firstOrNull { it.canPickup }
                    val defaultDropoff = defaultPickup?.let { p ->
                        stops.firstOrNull { it.canDropoff && it.sequenceNo > p.sequenceNo }
                    }

                    val initialContactName = draft?.contactName?.takeIf { it.isNotBlank() }
                        ?: profile?.displayName.orEmpty()
                    val initialContactPhone = draft?.contactPhone?.takeIf { it.isNotBlank() }
                        ?: profile?.phone.orEmpty()

                    val restoredPassengers = if (draft != null && draft.passengers.isNotEmpty()) {
                        draft.passengers.map { p ->
                            EditablePassenger(
                                localId = nextPassengerId++,
                                displayName = p.displayName,
                                ageBand = p.ageBand,
                                isBooker = p.isBooker,
                            )
                        }
                    } else {
                        listOf(
                            EditablePassenger(
                                localId = nextPassengerId++,
                                displayName = profile?.displayName.orEmpty(),
                                ageBand = "ADULT",
                                isBooker = true,
                            ),
                        )
                    }

                    val restoredLuggage = draft?.luggageItems?.map { item ->
                        EditableLuggageItem(
                            localId = nextLuggageId++,
                            pieceCountText = item.pieceCount.toString(),
                            description = item.description,
                        )
                    }.orEmpty()

                    val pickupId = draft?.pickupStopId
                        ?.takeIf { id -> stops.any { it.id == id && it.canPickup } }
                        ?: defaultPickup?.id
                    val pickupSeq = stops.firstOrNull { it.id == pickupId }?.sequenceNo
                    val dropoffId = draft?.dropoffStopId
                        ?.takeIf { id ->
                            pickupSeq != null && stops.any { it.id == id && it.canDropoff && it.sequenceNo > pickupSeq }
                        }
                        ?: defaultDropoff?.id

                    _state.update {
                        it.copy(
                            loading = false,
                            loadError = tripFallbackErr?.message,
                            isOffline = tripResult.data.isOffline,
                            fetchedAt = Instant.ofEpochMilli(tripResult.data.fetchedAtMillis),
                            expectedPolicyId = trip.policy.id,
                            tripCode = trip.code,
                            operatorName = trip.operator.name,
                            originName = trip.originName,
                            destinationName = trip.destinationName,
                            departureAtIso = trip.departureAt,
                            baseFareVnd = trip.baseFareVnd,
                            childRules = trip.policy.childRules,
                            luggageRules = trip.policy.luggageRules,
                            allStops = stops,
                            selectedPickupStopId = pickupId,
                            selectedDropoffStopId = dropoffId,
                            contactName = initialContactName,
                            contactPhone = initialContactPhone,
                            seatCount = (draft?.seatCount ?: 1).coerceAtLeast(1),
                            passengers = restoredPassengers,
                            noLuggage = false,
                            luggageItems = restoredLuggage,
                            draftRestoredNotice = draft != null,
                            pendingOperation = pending,
                            sendState = if (pending != null) SendState.UNKNOWN else SendState.NOT_SENT,
                            showEditInvalidationWarning = false,
                        )
                    }
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(loading = false, loadError = tripResult.error.message)
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun initEdit(bookingId: String, forceReload: Boolean = false) {
        val key = "EDIT:$bookingId"
        if (!forceReload && initializedKey == key) return
        initializedKey = key
        _state.update {
            BookingFormUiState(
                mode = BookingFormMode.EDIT,
                bookingId = bookingId,
                loading = true,
                showEditInvalidationWarning = true,
            )
        }
        viewModelScope.launch {
            val (bookingResult, bookingFallbackErr) = bookingGateway.getBookingDetail(bookingId)
            val pending = bookingGateway.listPendingOperations()
                .firstOrNull {
                    it.operationType == "UPDATE_BOOKING_REVISION" &&
                        it.sendState == SendState.UNKNOWN.name &&
                        PendingOperationMatcher.matchesBookingId(it, bookingId)
                }

            when (bookingResult) {
                is ApiResult.Success -> {
                    val detail = bookingResult.data.data
                    val rev = detail.currentRevision
                    val (tripResult, _) = tripGateway.getTripDetail(detail.trip.tripId)
                    val tripDetail = (tripResult as? ApiResult.Success)?.data?.data

                    val stops = tripDetail?.stops?.sortedBy { it.sequenceNo }
                        ?: listOf(rev.pickupStop, rev.dropoffStop).distinctBy { it.id }.sortedBy { it.sequenceNo }
                    val passengers = rev.passengers.map { p ->
                        EditablePassenger(
                            localId = nextPassengerId++,
                            displayName = p.displayName,
                            ageBand = p.ageBand,
                            isBooker = p.isBooker,
                        )
                    }.ifEmpty {
                        listOf(EditablePassenger(localId = nextPassengerId++, displayName = rev.contactName, isBooker = true))
                    }
                    val luggage = rev.luggageItems.map { item ->
                        EditableLuggageItem(
                            localId = nextLuggageId++,
                            pieceCountText = item.pieceCount.toString(),
                            description = item.description,
                        )
                    }

                    _state.update {
                        it.copy(
                            mode = BookingFormMode.EDIT,
                            tripId = detail.trip.tripId,
                            bookingId = detail.bookingId,
                            expectedRowVersion = detail.rowVersion,
                            expectedPolicyId = tripDetail?.policy?.id ?: rev.policyId,
                            loading = false,
                            loadError = bookingFallbackErr?.message,
                            isOffline = bookingResult.data.isOffline,
                            fetchedAt = Instant.ofEpochMilli(bookingResult.data.fetchedAtMillis),
                            tripCode = detail.trip.code,
                            operatorName = detail.trip.operatorName,
                            originName = detail.trip.originName,
                            destinationName = detail.trip.destinationName,
                            departureAtIso = detail.trip.departureAt,
                            baseFareVnd = tripDetail?.baseFareVnd,
                            childRules = tripDetail?.policy?.childRules ?: detail.trip.childRules,
                            luggageRules = tripDetail?.policy?.luggageRules ?: detail.trip.luggageRules,
                            allStops = stops,
                            selectedPickupStopId = rev.pickupStop.id,
                            selectedDropoffStopId = rev.dropoffStop.id,
                            contactName = rev.contactName,
                            contactPhone = rev.contactPhone,
                            seatCount = rev.seatCount.coerceAtLeast(1),
                            passengers = passengers,
                            noLuggage = luggage.isEmpty(),
                            luggageItems = luggage,
                            showEditInvalidationWarning = true,
                            pendingOperation = pending,
                            sendState = if (pending != null) SendState.UNKNOWN else SendState.NOT_SENT,
                        )
                    }
                }
                is ApiResult.Failure -> _state.update {
                    it.copy(loading = false, loadError = bookingResult.error.message)
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun retryLoad() {
        val cur = _state.value
        if (cur.mode == BookingFormMode.EDIT && !cur.bookingId.isNullOrBlank()) {
            initEdit(cur.bookingId, forceReload = true)
        } else if (cur.tripId.isNotBlank()) {
            initCreate(cur.tripId, forceReload = true)
        }
    }

    fun selectPickupStop(stopId: String) {
        _state.update { cur ->
            val newPickup = cur.allStops.firstOrNull { it.id == stopId && it.canPickup } ?: return@update cur
            val validDropoffs = cur.allStops.filter { it.canDropoff && it.sequenceNo > newPickup.sequenceNo }
            val currentDropoffStillValid = cur.selectedDropoffStopId != null &&
                    validDropoffs.any { it.id == cur.selectedDropoffStopId }
            val resetNotice = if (cur.selectedDropoffStopId != null && !currentDropoffStillValid) {
                "Điểm trả đã chọn nằm trước hoặc trùng điểm đón mới. Vui lòng chọn lại điểm trả."
            } else {
                null
            }
            cur.copy(
                selectedPickupStopId = stopId,
                selectedDropoffStopId = if (currentDropoffStillValid) cur.selectedDropoffStopId else null,
                dropoffResetNotice = resetNotice,
                fieldErrors = cur.fieldErrors - FIELD_PICKUP - FIELD_DROPOFF,
            )
        }
        persistDraft()
    }

    fun selectDropoffStop(stopId: String) {
        _state.update { cur ->
            val valid = cur.availableDropoffStops.any { it.id == stopId }
            if (!valid) return@update cur
            cur.copy(
                selectedDropoffStopId = stopId,
                dropoffResetNotice = null,
                fieldErrors = cur.fieldErrors - FIELD_DROPOFF,
            )
        }
        persistDraft()
    }

    fun onContactNameChange(value: String) {
        _state.update {
            it.copy(
                contactName = value,
                fieldErrors = it.fieldErrors - FIELD_CONTACT_NAME,
            )
        }
        persistDraft()
    }

    fun onContactPhoneChange(value: String) {
        _state.update {
            it.copy(
                contactPhone = value,
                fieldErrors = it.fieldErrors - FIELD_CONTACT_PHONE,
            )
        }
        persistDraft()
    }

    fun incrementSeatCount() {
        _state.update {
            it.copy(
                seatCount = (it.seatCount + 1).coerceAtMost(50),
                fieldErrors = it.fieldErrors - FIELD_SEAT_COUNT,
            )
        }
        persistDraft()
    }

    fun decrementSeatCount() {
        _state.update {
            it.copy(
                seatCount = (it.seatCount - 1).coerceAtLeast(1),
                fieldErrors = it.fieldErrors - FIELD_SEAT_COUNT,
            )
        }
        persistDraft()
    }

    fun addPassenger() {
        _state.update { cur ->
            cur.copy(
                passengers = cur.passengers + EditablePassenger(localId = nextPassengerId++),
                fieldErrors = cur.fieldErrors - FIELD_PASSENGERS,
            )
        }
        persistDraft()
    }

    fun removePassenger(localId: Int) {
        _state.update { cur ->
            if (cur.passengers.size <= 1) return@update cur
            cur.copy(
                passengers = cur.passengers.filterNot { it.localId == localId },
                fieldErrors = cur.fieldErrors - passengerFieldKey(localId),
            )
        }
        persistDraft()
    }

    fun updatePassengerName(localId: Int, name: String) {
        _state.update { cur ->
            cur.copy(
                passengers = cur.passengers.map {
                    if (it.localId == localId) it.copy(displayName = name) else it
                },
                fieldErrors = cur.fieldErrors - passengerFieldKey(localId),
            )
        }
        persistDraft()
    }

    fun updatePassengerAgeBand(localId: Int, ageBand: String?) {
        _state.update { cur ->
            cur.copy(
                passengers = cur.passengers.map {
                    if (it.localId == localId) it.copy(ageBand = ageBand) else it
                },
            )
        }
        persistDraft()
    }

    fun updatePassengerIsBooker(localId: Int, isBooker: Boolean) {
        _state.update { cur ->
            cur.copy(
                passengers = cur.passengers.map {
                    if (it.localId == localId) it.copy(isBooker = isBooker) else it
                },
            )
        }
        persistDraft()
    }

    fun setNoLuggage(enabled: Boolean) {
        _state.update { cur ->
            val cleanedErrors = cur.fieldErrors.filterKeys { !it.startsWith("luggage_") }
            cur.copy(
                noLuggage = enabled,
                luggageItems = if (enabled) emptyList() else cur.luggageItems,
                fieldErrors = cleanedErrors,
            )
        }
        persistDraft()
    }

    fun addLuggageItem() {
        _state.update { cur ->
            cur.copy(
                noLuggage = false,
                luggageItems = cur.luggageItems + EditableLuggageItem(localId = nextLuggageId++),
            )
        }
        persistDraft()
    }

    fun removeLuggageItem(localId: Int) {
        _state.update { cur ->
            cur.copy(
                luggageItems = cur.luggageItems.filterNot { it.localId == localId },
                fieldErrors = cur.fieldErrors - luggagePiecesKey(localId) - luggageDescKey(localId),
            )
        }
        persistDraft()
    }

    fun updateLuggagePieces(localId: Int, text: String) {
        val digitsOnly = text.filter { it.isDigit() }
        _state.update { cur ->
            cur.copy(
                luggageItems = cur.luggageItems.map {
                    if (it.localId == localId) it.copy(pieceCountText = digitsOnly) else it
                },
                fieldErrors = cur.fieldErrors - luggagePiecesKey(localId),
            )
        }
        persistDraft()
    }

    fun updateLuggageDescription(localId: Int, description: String) {
        _state.update { cur ->
            cur.copy(
                luggageItems = cur.luggageItems.map {
                    if (it.localId == localId) it.copy(description = description) else it
                },
                fieldErrors = cur.fieldErrors - luggageDescKey(localId),
            )
        }
        persistDraft()
    }

    fun proceedToReview(): Boolean {
        val errors = validateStep1(_state.value)
        if (errors.isNotEmpty()) {
            _state.update { it.copy(fieldErrors = errors, step = 1) }
            return false
        }
        _state.update { it.copy(fieldErrors = emptyMap(), submitError = null, step = 2) }
        return true
    }

    fun backToEditStep() {
        _state.update { it.copy(step = 1, submitError = null) }
    }

    fun submit() {
        val cur = _state.value
        if (cur.sendState == SendState.SENDING || cur.sendState == SendState.UNKNOWN) return

        val errors = validateStep1(cur)
        if (errors.isNotEmpty()) {
            _state.update { it.copy(fieldErrors = errors, step = 1) }
            return
        }

        val pickupId = cur.selectedPickupStopId ?: return
        val dropoffId = cur.selectedDropoffStopId ?: return
        val normalizedPhone = normalizePhone(cur.contactPhone)
        val passengerInputs = cur.passengers.map {
            PassengerInputDto(
                displayName = it.displayName.trim(),
                ageBand = it.ageBand,
                isBooker = it.isBooker,
            )
        }
        val luggageInputs = if (cur.noLuggage) {
            emptyList()
        } else {
            cur.luggageItems.map {
                LuggageItemInputDto(
                    pieceCount = it.pieceCountText.toIntOrNull() ?: 1,
                    description = it.description.trim(),
                )
            }
        }

        _state.update { it.copy(sendState = SendState.SENDING, submitError = null) }

        viewModelScope.launch {
            val outcome = if (cur.mode == BookingFormMode.EDIT && !cur.bookingId.isNullOrBlank()) {
                bookingGateway.updateRevision(
                    bookingId = cur.bookingId,
                    request = UpdateBookingRevisionRequest(
                        expectedRowVersion = cur.expectedRowVersion ?: 1,
                        expectedPolicyId = cur.expectedPolicyId,
                        pickupStopId = pickupId,
                        dropoffStopId = dropoffId,
                        contactName = cur.contactName.trim(),
                        contactPhone = normalizedPhone,
                        seatCount = cur.seatCount,
                        passengers = passengerInputs,
                        luggageItems = luggageInputs,
                    ),
                )
            } else {
                bookingGateway.createBooking(
                    CreateBookingRequest(
                        tripId = cur.tripId,
                        expectedPolicyId = cur.expectedPolicyId,
                        pickupStopId = pickupId,
                        dropoffStopId = dropoffId,
                        contactName = cur.contactName.trim(),
                        contactPhone = normalizedPhone,
                        seatCount = cur.seatCount,
                        passengers = passengerInputs,
                        luggageItems = luggageInputs,
                    ),
                )
            }

            when (outcome) {
                is OperationOutcome.Succeeded -> {
                    if (cur.mode == BookingFormMode.CREATE && cur.tripId.isNotBlank()) {
                        bookingGateway.deleteDraft(cur.tripId)
                    }
                    _state.update {
                        it.copy(
                            sendState = SendState.SYNCED,
                            pendingOperation = null,
                            submitError = null,
                            navigationEvent = BookingFormNavigationEvent(
                                bookingId = outcome.data.bookingId,
                                isEdit = cur.mode == BookingFormMode.EDIT,
                            ),
                        )
                    }
                }
                is OperationOutcome.UnknownOutcome -> {
                    val fallbackPayload = if (cur.mode == BookingFormMode.EDIT && !cur.bookingId.isNullOrBlank()) {
                        PendingOperationMatcher.bookingPayloadJson(cur.bookingId)
                    } else {
                        PendingOperationMatcher.tripPayloadJson(cur.tripId)
                    }
                    val savedPending = bookingGateway.listPendingOperations()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = outcome.operationType,
                            payloadHash = "",
                            payloadJson = fallbackPayload,
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    _state.update {
                        it.copy(
                            sendState = SendState.UNKNOWN,
                            pendingOperation = savedPending,
                            submitError = outcome.message,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    val serverFieldErrors = (outcome.error as? AppError.Validation)?.fields.orEmpty()
                    val mappedErrors = if (serverFieldErrors.isNotEmpty()) {
                        mapServerFieldErrors(serverFieldErrors, _state.value)
                    } else {
                        emptyMap()
                    }
                    _state.update {
                        it.copy(
                            sendState = SendState.FAILED,
                            submitError = outcome.error.message,
                            fieldErrors = if (mappedErrors.isNotEmpty()) mappedErrors else it.fieldErrors,
                            step = if (mappedErrors.isNotEmpty()) 1 else it.step,
                        )
                    }
                }
                OperationOutcome.StaleSession -> {
                    _state.update { it.copy(sendState = SendState.NOT_SENT) }
                }
            }
        }
    }

    fun checkPendingResult() {
        val cur = _state.value
        val pending = cur.pendingOperation ?: return
        if (cur.sendState == SendState.SENDING) return

        _state.update { it.copy(sendState = SendState.SENDING, submitError = null) }
        viewModelScope.launch {
            when (val result = bookingGateway.reconcilePendingOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val detail = result.data
                    if (detail != null) {
                        if (cur.mode == BookingFormMode.CREATE && cur.tripId.isNotBlank()) {
                            bookingGateway.deleteDraft(cur.tripId)
                        }
                        _state.update {
                            it.copy(
                                sendState = SendState.SYNCED,
                                pendingOperation = null,
                                submitError = null,
                                navigationEvent = BookingFormNavigationEvent(
                                    bookingId = detail.bookingId,
                                    isEdit = cur.mode == BookingFormMode.EDIT,
                                ),
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                sendState = SendState.NOT_SENT,
                                pendingOperation = null,
                                submitError = "Máy chủ chưa ghi nhận thao tác trước đó. Bạn có thể bấm gửi lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> {
                    _state.update {
                        it.copy(
                            sendState = SendState.UNKNOWN,
                            pendingOperation = pending,
                            submitError = result.message,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    _state.update {
                        it.copy(
                            sendState = SendState.FAILED,
                            pendingOperation = null,
                            submitError = result.error.message,
                        )
                    }
                }
                OperationOutcome.StaleSession -> {
                    _state.update { it.copy(sendState = SendState.NOT_SENT) }
                }
            }
        }
    }

    fun consumeNavigationEvent() {
        _state.update { it.copy(navigationEvent = null) }
    }

    private suspend fun resolveProfile(): UserProfileDto? {
        authGateway.currentProfile.value?.let { return it }
        authGateway.cachedProfile()?.profile?.let { return it }
        return (authGateway.refreshProfile() as? ApiResult.Success)?.data
    }

    private fun persistDraft() {
        val cur = _state.value
        if (cur.mode != BookingFormMode.CREATE || cur.tripId.isBlank() || cur.loading) return
        val draft = BookingFormDraft(
            tripId = cur.tripId,
            bookingId = cur.bookingId,
            expectedPolicyId = cur.expectedPolicyId,
            pickupStopId = cur.selectedPickupStopId,
            dropoffStopId = cur.selectedDropoffStopId,
            contactName = cur.contactName,
            contactPhone = cur.contactPhone,
            seatCount = cur.seatCount,
            passengers = cur.passengers.map {
                PassengerInputDto(
                    displayName = it.displayName,
                    ageBand = it.ageBand,
                    isBooker = it.isBooker,
                )
            },
            luggageItems = if (cur.noLuggage) {
                emptyList()
            } else {
                cur.luggageItems.map {
                    LuggageItemInputDto(
                        pieceCount = it.pieceCountText.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                        description = it.description,
                    )
                }
            },
        )
        viewModelScope.launch {
            bookingGateway.saveDraft(draft)
        }
    }

    private fun validateStep1(cur: BookingFormUiState): Map<String, String> {
        val errors = linkedMapOf<String, String>()
        val pickup = cur.selectedPickupStop
        val dropoff = cur.selectedDropoffStop
        if (pickup == null) {
            errors[FIELD_PICKUP] = "Vui lòng chọn điểm đón."
        }
        if (dropoff == null || (pickup != null && dropoff.sequenceNo <= pickup.sequenceNo)) {
            errors[FIELD_DROPOFF] = "Vui lòng chọn điểm trả sau điểm đón."
        }
        val nameTrim = cur.contactName.trim()
        if (nameTrim.length !in 2..100) {
            errors[FIELD_CONTACT_NAME] = "Tên người liên hệ phải từ 2 đến 100 ký tự."
        }
        val phoneNormalized = normalizePhone(cur.contactPhone)
        if (!PHONE_REGEX.matches(phoneNormalized)) {
            errors[FIELD_CONTACT_PHONE] = "Số điện thoại phải gồm 10–11 chữ số bắt đầu bằng 0."
        }
        if (cur.seatCount < 1) {
            errors[FIELD_SEAT_COUNT] = "Số chỗ phải lớn hơn hoặc bằng 1."
        }
        if (cur.passengers.isEmpty()) {
            errors[FIELD_PASSENGERS] = "Cần ít nhất 1 hành khách."
        } else {
            cur.passengers.forEach { p ->
                if (p.displayName.trim().length !in 2..100) {
                    errors[passengerFieldKey(p.localId)] = "Nhập tên hành khách (2–100 ký tự)."
                }
            }
        }
        if (!cur.noLuggage) {
            cur.luggageItems.forEach { item ->
                val count = item.pieceCountText.toIntOrNull()
                if (count == null || count <= 0) {
                    errors[luggagePiecesKey(item.localId)] = "Số kiện phải lớn hơn 0."
                }
                if (item.description.trim().length !in 2..200) {
                    errors[luggageDescKey(item.localId)] = "Nhập mô tả hành lý (2–200 ký tự)."
                }
            }
        }
        return errors
    }

    companion object {
        const val FIELD_PICKUP = "pickupStopId"
        const val FIELD_DROPOFF = "dropoffStopId"
        const val FIELD_CONTACT_NAME = "contactName"
        const val FIELD_CONTACT_PHONE = "contactPhone"
        const val FIELD_SEAT_COUNT = "seatCount"
        const val FIELD_PASSENGERS = "passengers"

        fun passengerFieldKey(localId: Int) = "passenger_$localId"
        fun luggagePiecesKey(localId: Int) = "luggage_pieces_$localId"
        fun luggageDescKey(localId: Int) = "luggage_desc_$localId"

        private val PHONE_REGEX = Regex("^0[0-9]{9,10}$")
        private val PASSENGER_FIELD_REGEX = Regex("^passengers\\[(\\d+)](?:\\..+)?$")
        private val LUGGAGE_PIECES_REGEX = Regex("^luggageItems\\[(\\d+)]\\.pieceCount$")
        private val LUGGAGE_DESC_REGEX = Regex("^luggageItems\\[(\\d+)]\\.description$")

        internal fun mapServerFieldErrors(
            serverFields: Map<String, String>,
            cur: BookingFormUiState,
        ): Map<String, String> = buildMap {
            serverFields.forEach { (rawKey, message) ->
                val passengerMatch = PASSENGER_FIELD_REGEX.matchEntire(rawKey)
                val luggagePiecesMatch = LUGGAGE_PIECES_REGEX.matchEntire(rawKey)
                val luggageDescMatch = LUGGAGE_DESC_REGEX.matchEntire(rawKey)

                when {
                    passengerMatch != null -> {
                        val idx = passengerMatch.groupValues[1].toIntOrNull()
                        if (idx != null && idx in cur.passengers.indices) {
                            put(passengerFieldKey(cur.passengers[idx].localId), message)
                        } else {
                            put(FIELD_PASSENGERS, message)
                        }
                    }
                    luggagePiecesMatch != null -> {
                        val idx = luggagePiecesMatch.groupValues[1].toIntOrNull()
                        if (idx != null && idx in cur.luggageItems.indices) {
                            put(luggagePiecesKey(cur.luggageItems[idx].localId), message)
                        }
                    }
                    luggageDescMatch != null -> {
                        val idx = luggageDescMatch.groupValues[1].toIntOrNull()
                        if (idx != null && idx in cur.luggageItems.indices) {
                            put(luggageDescKey(cur.luggageItems[idx].localId), message)
                        }
                    }
                    else -> put(rawKey, message)
                }
            }
        }

        private fun normalizePhone(raw: String): String =
            raw.trim().replace(" ", "").replace("-", "")
    }
}