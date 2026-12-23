package com.veque.android.feature.staff_trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.feature.booking.PendingOperationMatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class EditableTripStop(
    val localId: String = UUID.randomUUID().toString(),
    val id: String? = null,
    val name: String = "",
    val addressText: String = "",
    val canPickup: Boolean = false,
    val canDropoff: Boolean = false,
    val plannedAtVn: String = "",
)

data class StaffTripSavedEvent(
    val tripId: String,
    val isCreate: Boolean,
)

data class StaffTripFormUiState(
    val isEditMode: Boolean = false,
    val tripId: String? = null,
    val rowVersion: Int = 1,
    val confirmedSeats: Int = 0,
    val currentTripStatus: String? = null,
    val policyVersionNo: Int? = null,
    val loading: Boolean = false,
    val loadError: String? = null,
    val permissionRevoked: Boolean = false,
    val canManageTrips: Boolean = false,
    val operators: List<StaffOperatorOptionDto> = emptyList(),
    val routes: List<StaffRouteOptionDto> = emptyList(),
    val selectedOperatorId: String = "",
    val selectedRouteId: String = "",
    val operatorDisplayLabel: String = "",
    val routeDisplayLabel: String = "",
    val code: String = "",
    val departureAtVn: String = "",
    val arrivalEstimateAtVn: String = "",
    val sellableCapacityInput: String = "36",
    val baseFareVndInput: String = "",
    val publishImmediately: Boolean = true,
    val stops: List<EditableTripStop> = defaultInitialStops(),
    val childRules: String = "",
    val luggageRules: String = "",
    val changeCancelRules: String = "",
    val allowCashOnBoard: Boolean = true,
    val allowBankTransfer: Boolean = true,
    val prepayRequired: Boolean = false,
    val payeeName: String = "",
    val payeeAccount: String = "",
    val bankName: String = "",
    val fieldErrors: Map<String, String> = emptyMap(),
    val sendState: SendState = SendState.NOT_SENT,
    val actionError: String? = null,
    val actionErrorCode: String? = null,
    val actionInfoMessage: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val savedEvent: StaffTripSavedEvent? = null,
) {
    val canSubmit: Boolean
        get() = canManageTrips &&
            !loading &&
            !permissionRevoked &&
            sendState != SendState.SENDING &&
            sendState != SendState.UNKNOWN

    companion object {
        fun defaultInitialStops(): List<EditableTripStop> = listOf(
            EditableTripStop(localId = "init-stop-1", canPickup = true, canDropoff = false),
            EditableTripStop(localId = "init-stop-2", canPickup = false, canDropoff = true),
        )
    }
}

object StaffTripFormDateTime {
    private val vnInputFormatter: DateTimeFormatter = DateTimeFormatter
        .ofPattern("dd/MM/uuuu HH:mm", Locale.forLanguageTag("vi-VN"))
        .withResolverStyle(ResolverStyle.STRICT)

    fun formatInstantToVnInput(isoUtc: String?): String {
        val instant = VeQueFormatters.parseIsoInstant(isoUtc) ?: return ""
        return vnInputFormatter.format(instant.atZone(VeQueFormatters.vietnamZone))
    }

    fun parseVnInputToInstant(raw: String): Instant? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val local = runCatching { LocalDateTime.parse(trimmed, vnInputFormatter) }.getOrNull() ?: return null
        return local.atZone(VeQueFormatters.vietnamZone).toInstant()
    }
}

@HiltViewModel
class StaffTripFormViewModel internal constructor(
    private val tripGateway: StaffTripGateway,
    private val managementGateway: StaffTripManagementGateway,
    private val nowProvider: () -> Instant = { Instant.now() },
) : ViewModel() {

    @Inject
    constructor(
        tripGateway: StaffTripGateway,
        managementGateway: StaffTripManagementGateway,
    ) : this(
        tripGateway = tripGateway,
        managementGateway = managementGateway,
        nowProvider = { Instant.now() },
    )

    private val _state = MutableStateFlow(StaffTripFormUiState())
    val state: StateFlow<StaffTripFormUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var submitJob: Job? = null

    /** Cancels all active coroutines and wipes all RAM state on logout / account switch (AT13). */
    fun clearForSessionChange() {
        loadJob?.cancel()
        submitJob?.cancel()
        loadJob = null
        submitJob = null
        _state.value = StaffTripFormUiState()
    }

    fun initCreate() {
        loadJob?.cancel()
        _state.value = StaffTripFormUiState(isEditMode = false, loading = true)
        loadJob = viewModelScope.launch {
            val pendingCreate = managementGateway.listPendingOperations().firstOrNull {
                it.operationType == OP_CREATE_TRIP && it.sendState == SendState.UNKNOWN.name
            }
            when (val res = managementGateway.getTripCreationMetadata()) {
                is ApiResult.Success -> {
                    val eligibleOperators = res.data.operators.filter {
                        it.canManageTrips && it.scope == "ALL_TRIPS"
                    }
                    val canManage = eligibleOperators.isNotEmpty()
                    _state.update { cur ->
                        cur.copy(
                            loading = false,
                            loadError = null,
                            permissionRevoked = false,
                            canManageTrips = canManage,
                            operators = eligibleOperators,
                            routes = res.data.routes,
                            selectedOperatorId = eligibleOperators.firstOrNull()?.operatorId.orEmpty(),
                            selectedRouteId = res.data.routes.firstOrNull()?.routeId.orEmpty(),
                            pendingOperation = pendingCreate,
                            sendState = if (pendingCreate != null) SendState.UNKNOWN else SendState.NOT_SENT,
                        )
                    }
                }
                is ApiResult.Failure -> handleLoadFailure(res.error, pendingCreate)
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun initEdit(tripId: String, preserveActionError: Boolean = false) {
        if (tripId.isBlank()) return
        loadJob?.cancel()
        _state.update { cur ->
            cur.copy(
                isEditMode = true,
                tripId = tripId,
                loading = true,
                loadError = null,
                permissionRevoked = false,
                actionError = if (preserveActionError) cur.actionError else null,
                actionErrorCode = if (preserveActionError) cur.actionErrorCode else null,
                actionInfoMessage = null,
            )
        }
        loadJob = viewModelScope.launch {
            val pendingEdit = managementGateway.listPendingOperations().firstOrNull {
                (it.operationType == OP_UPDATE_TRIP || it.operationType == OP_PUBLISH_TRIP_POLICY) &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesTripId(it, tripId)
            }
            when (val res = tripGateway.getTripDetail(tripId)) {
                is ApiResult.Success -> {
                    val trip = res.data
                    val policy = trip.policy
                    val payee = policy?.payeeSnapshot ?: JsonObject(emptyMap())
                    val mappedStops = if (trip.stops.isNotEmpty()) {
                        trip.stops.sortedBy { it.sequenceNo }.map { stop ->
                            EditableTripStop(
                                localId = stop.id,
                                id = stop.id,
                                name = stop.name,
                                addressText = stop.addressText,
                                canPickup = stop.canPickup,
                                canDropoff = stop.canDropoff,
                                plannedAtVn = StaffTripFormDateTime.formatInstantToVnInput(stop.plannedAt),
                            )
                        }
                    } else {
                        StaffTripFormUiState.defaultInitialStops()
                    }
                    _state.update { cur ->
                        val nextSendState = when {
                            pendingEdit != null -> SendState.UNKNOWN
                            preserveActionError && cur.actionError != null -> SendState.FAILED
                            else -> SendState.NOT_SENT
                        }
                        cur.copy(
                            isEditMode = true,
                            tripId = trip.tripId,
                            rowVersion = trip.rowVersion,
                            confirmedSeats = trip.confirmedSeats,
                            currentTripStatus = trip.status,
                            policyVersionNo = policy?.versionNo,
                            loading = false,
                            loadError = null,
                            permissionRevoked = false,
                            canManageTrips = trip.myPermissions.canManageTrips,
                            operatorDisplayLabel = "${trip.operator.name} (${trip.operator.contactPhone})",
                            routeDisplayLabel = "${trip.originName} → ${trip.destinationName}",
                            code = trip.code,
                            departureAtVn = StaffTripFormDateTime.formatInstantToVnInput(trip.departureAt),
                            arrivalEstimateAtVn = StaffTripFormDateTime.formatInstantToVnInput(trip.arrivalEstimateAt),
                            sellableCapacityInput = trip.sellableCapacity.toString(),
                            baseFareVndInput = trip.baseFareVnd.toString(),
                            stops = mappedStops,
                            childRules = policy?.childRules.orEmpty(),
                            luggageRules = policy?.luggageRules.orEmpty(),
                            changeCancelRules = policy?.changeCancelRules.orEmpty(),
                            allowCashOnBoard = policy?.allowCashOnBoard ?: true,
                            allowBankTransfer = policy?.allowBankTransfer ?: true,
                            prepayRequired = policy?.prepayRequired ?: false,
                            payeeName = (payee["payeeName"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            payeeAccount = (payee["payeeAccount"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            bankName = (payee["bankName"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            fieldErrors = emptyMap(),
                            pendingOperation = pendingEdit,
                            sendState = nextSendState,
                        )
                    }
                }
                is ApiResult.Failure -> handleLoadFailure(res.error, pendingEdit)
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun retryLoad() {
        val cur = _state.value
        if (cur.isEditMode && !cur.tripId.isNullOrBlank()) {
            initEdit(cur.tripId)
        } else {
            initCreate()
        }
    }

    fun consumeSavedEvent() {
        _state.update { it.copy(savedEvent = null) }
    }

    // ================= FORM FIELD HANDLERS =================

    fun selectOperator(operatorId: String) {
        _state.update { it.copy(selectedOperatorId = operatorId, fieldErrors = it.fieldErrors - "operatorId") }
    }

    fun selectRoute(routeId: String) {
        _state.update { it.copy(selectedRouteId = routeId, fieldErrors = it.fieldErrors - "routeId") }
    }

    fun onCodeChange(value: String) {
        _state.update { it.copy(code = value.uppercase(), fieldErrors = it.fieldErrors - "code", actionError = null) }
    }

    fun onDepartureAtChange(value: String) {
        _state.update { it.copy(departureAtVn = value, fieldErrors = it.fieldErrors - "departureAt", actionError = null) }
    }

    fun onArrivalEstimateAtChange(value: String) {
        _state.update { it.copy(arrivalEstimateAtVn = value, fieldErrors = it.fieldErrors - "arrivalEstimateAt", actionError = null) }
    }

    fun onSellableCapacityChange(value: String) {
        _state.update {
            it.copy(
                sellableCapacityInput = value.filter(Char::isDigit),
                fieldErrors = it.fieldErrors - "sellableCapacity",
                actionError = null,
            )
        }
    }

    fun onBaseFareVndChange(value: String) {
        _state.update {
            it.copy(
                baseFareVndInput = value.filter(Char::isDigit),
                fieldErrors = it.fieldErrors - "baseFareVnd",
                actionError = null,
            )
        }
    }

    fun onPublishImmediatelyChange(value: Boolean) {
        _state.update { it.copy(publishImmediately = value) }
    }

    fun addStop() {
        _state.update {
            it.copy(
                stops = it.stops + EditableTripStop(canPickup = true, canDropoff = true),
                fieldErrors = it.fieldErrors - "stops",
            )
        }
    }

    fun removeStop(localId: String) {
        _state.update { cur ->
            if (cur.stops.size <= 1) return@update cur
            cur.copy(
                stops = cur.stops.filterNot { it.localId == localId },
                fieldErrors = cur.fieldErrors - "stops",
            )
        }
    }

    fun moveStopUp(index: Int) {
        _state.update { cur ->
            if (index <= 0 || index >= cur.stops.size) return@update cur
            val mutable = cur.stops.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(index - 1, item)
            cur.copy(stops = mutable, fieldErrors = cur.fieldErrors - "stops")
        }
    }

    fun moveStopDown(index: Int) {
        _state.update { cur ->
            if (index < 0 || index >= cur.stops.lastIndex) return@update cur
            val mutable = cur.stops.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(index + 1, item)
            cur.copy(stops = mutable, fieldErrors = cur.fieldErrors - "stops")
        }
    }

    fun updateStopName(localId: String, value: String) {
        updateStop(localId) { it.copy(name = value) }
    }

    fun updateStopAddress(localId: String, value: String) {
        updateStop(localId) { it.copy(addressText = value) }
    }

    fun toggleStopPickup(localId: String, value: Boolean) {
        updateStop(localId) { it.copy(canPickup = value) }
    }

    fun toggleStopDropoff(localId: String, value: Boolean) {
        updateStop(localId) { it.copy(canDropoff = value) }
    }

    fun updateStopPlannedAt(localId: String, value: String) {
        updateStop(localId) { it.copy(plannedAtVn = value) }
    }

    private fun updateStop(localId: String, transform: (EditableTripStop) -> EditableTripStop) {
        _state.update { cur ->
            cur.copy(
                stops = cur.stops.map { if (it.localId == localId) transform(it) else it },
                fieldErrors = cur.fieldErrors - "stops",
                actionError = null,
            )
        }
    }

    fun onChildRulesChange(value: String) {
        _state.update { it.copy(childRules = value, fieldErrors = it.fieldErrors - "policy.childRules", actionError = null) }
    }

    fun onLuggageRulesChange(value: String) {
        _state.update { it.copy(luggageRules = value, fieldErrors = it.fieldErrors - "policy.luggageRules", actionError = null) }
    }

    fun onChangeCancelRulesChange(value: String) {
        _state.update { it.copy(changeCancelRules = value, fieldErrors = it.fieldErrors - "policy.changeCancelRules", actionError = null) }
    }

    fun onAllowCashOnBoardChange(value: Boolean) {
        _state.update { it.copy(allowCashOnBoard = value, fieldErrors = it.fieldErrors - "policy.paymentMethods", actionError = null) }
    }

    fun onAllowBankTransferChange(value: Boolean) {
        _state.update {
            it.copy(
                allowBankTransfer = value,
                prepayRequired = if (!value) false else it.prepayRequired,
                fieldErrors = it.fieldErrors - "policy.paymentMethods" - "policy.prepayRequired",
                actionError = null,
            )
        }
    }

    fun onPrepayRequiredChange(value: Boolean) {
        _state.update {
            it.copy(
                prepayRequired = value,
                fieldErrors = it.fieldErrors - "policy.prepayRequired",
                actionError = null,
            )
        }
    }

    fun onPayeeNameChange(value: String) {
        _state.update { it.copy(payeeName = value, actionError = null) }
    }

    fun onPayeeAccountChange(value: String) {
        _state.update { it.copy(payeeAccount = value, actionError = null) }
    }

    fun onBankNameChange(value: String) {
        _state.update { it.copy(bankName = value, actionError = null) }
    }

    // ================= SUBMIT ACTIONS =================

    fun submitCreateTrip(): Boolean {
        val cur = _state.value
        if (cur.isEditMode || !cur.canSubmit) return false

        val errors = linkedMapOf<String, String>()
        if (cur.selectedOperatorId.isBlank()) {
            errors["operatorId"] = "Vui lòng chọn nhà xe."
        }
        if (cur.selectedRouteId.isBlank()) {
            errors["routeId"] = "Vui lòng chọn tuyến đường."
        }
        val normalizedCode = cur.code.trim().uppercase()
        if (normalizedCode.length !in 3..40 || !TRIP_CODE_REGEX.matches(normalizedCode)) {
            errors["code"] = "Mã chuyến phải dài 3–40 ký tự, chỉ gồm chữ hoa, số, '-' hoặc '_'."
        }

        val tripValidation = validateCoreTripFields(cur, requireFutureDeparture = true, errors = errors)
        val policyInput = validatePolicyInput(cur, errors)

        if (errors.isNotEmpty() || tripValidation == null || policyInput == null) {
            _state.update { it.copy(fieldErrors = errors) }
            return false
        }

        val request = CreateStaffTripRequest(
            operatorId = cur.selectedOperatorId,
            routeId = cur.selectedRouteId,
            code = normalizedCode,
            departureAt = tripValidation.departureIso,
            arrivalEstimateAt = tripValidation.arrivalIso,
            sellableCapacity = tripValidation.capacity,
            baseFareVnd = tripValidation.baseFareVnd,
            publishImmediately = cur.publishImmediately,
            stops = tripValidation.stops,
            policy = policyInput,
        )

        _state.update {
            it.copy(
                fieldErrors = emptyMap(),
                sendState = SendState.SENDING,
                actionError = null,
                actionErrorCode = null,
                actionInfoMessage = null,
            )
        }
        submitJob?.cancel()
        submitJob = viewModelScope.launch {
            handleWriteOutcome(
                outcome = managementGateway.createTrip(request),
                operationType = OP_CREATE_TRIP,
                tripId = null,
                isCreate = true,
            )
        }
        return true
    }

    fun submitUpdateTrip(): Boolean {
        val cur = _state.value
        val tripId = cur.tripId ?: return false
        if (!cur.isEditMode || !cur.canSubmit) return false

        val errors = linkedMapOf<String, String>()
        val tripValidation = validateCoreTripFields(cur, requireFutureDeparture = false, errors = errors)
        if (errors.isNotEmpty() || tripValidation == null) {
            _state.update { it.copy(fieldErrors = errors) }
            return false
        }

        val request = UpdateStaffTripRequest(
            expectedRowVersion = cur.rowVersion,
            departureAt = tripValidation.departureIso,
            arrivalEstimateAt = tripValidation.arrivalIso,
            sellableCapacity = tripValidation.capacity,
            baseFareVnd = tripValidation.baseFareVnd,
            stops = tripValidation.stops,
        )

        _state.update {
            it.copy(
                fieldErrors = emptyMap(),
                sendState = SendState.SENDING,
                actionError = null,
                actionErrorCode = null,
                actionInfoMessage = null,
            )
        }
        submitJob?.cancel()
        submitJob = viewModelScope.launch {
            handleWriteOutcome(
                outcome = managementGateway.updateTrip(tripId, request),
                operationType = OP_UPDATE_TRIP,
                tripId = tripId,
                isCreate = false,
            )
        }
        return true
    }

    fun submitPublishPolicy(): Boolean {
        val cur = _state.value
        val tripId = cur.tripId ?: return false
        if (!cur.isEditMode || !cur.canSubmit) return false

        val errors = linkedMapOf<String, String>()
        val policyInput = validatePolicyInput(cur, errors)
        if (errors.isNotEmpty() || policyInput == null) {
            _state.update { it.copy(fieldErrors = errors) }
            return false
        }

        val request = PublishTripPolicyRequest(
            expectedRowVersion = cur.rowVersion,
            policy = policyInput,
        )

        _state.update {
            it.copy(
                fieldErrors = emptyMap(),
                sendState = SendState.SENDING,
                actionError = null,
                actionErrorCode = null,
                actionInfoMessage = null,
            )
        }
        submitJob?.cancel()
        submitJob = viewModelScope.launch {
            handleWriteOutcome(
                outcome = managementGateway.publishPolicy(tripId, request),
                operationType = OP_PUBLISH_TRIP_POLICY,
                tripId = tripId,
                isCreate = false,
            )
        }
        return true
    }

    fun checkPendingResult() {
        val pending = _state.value.pendingOperation ?: return
        if (_state.value.sendState == SendState.SENDING) return

        _state.update { it.copy(sendState = SendState.SENDING, actionError = null, actionInfoMessage = null) }
        submitJob?.cancel()
        submitJob = viewModelScope.launch {
            when (val outcome = managementGateway.reconcilePendingOperation(pending)) {
                is OperationOutcome.Succeeded -> {
                    val savedTrip = outcome.data
                    if (savedTrip != null) {
                        _state.update { cur ->
                            cur.copy(
                                rowVersion = savedTrip.rowVersion,
                                confirmedSeats = savedTrip.confirmedSeats,
                                policyVersionNo = savedTrip.policy?.versionNo ?: cur.policyVersionNo,
                                sendState = SendState.SYNCED,
                                pendingOperation = null,
                                actionError = null,
                                savedEvent = StaffTripSavedEvent(savedTrip.tripId, isCreate = !cur.isEditMode),
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                sendState = SendState.NOT_SENT,
                                pendingOperation = null,
                                actionInfoMessage = "Máy chủ chưa ghi nhận thao tác trước đó. Bạn có thể kiểm tra lại và gửi lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(sendState = SendState.UNKNOWN, actionError = outcome.message)
                }
                is OperationOutcome.Failed -> {
                    if (outcome.error is AppError.Forbidden) {
                        clearRamOnForbidden(outcome.error.message)
                    } else {
                        _state.update {
                            it.copy(
                                sendState = SendState.FAILED,
                                pendingOperation = null,
                                actionError = outcome.error.message,
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update { it.copy(sendState = SendState.NOT_SENT) }
            }
        }
    }

    // ================= VALIDATION & OUTCOME HELPERS =================

    private data class ValidatedCoreTrip(
        val departureIso: String,
        val arrivalIso: String?,
        val capacity: Int,
        val baseFareVnd: Long,
        val stops: List<TripStopInputDto>,
    )

    private fun validateCoreTripFields(
        cur: StaffTripFormUiState,
        requireFutureDeparture: Boolean,
        errors: MutableMap<String, String>,
    ): ValidatedCoreTrip? {
        val now = nowProvider()
        val departInstant = StaffTripFormDateTime.parseVnInputToInstant(cur.departureAtVn)
        if (departInstant == null) {
            errors["departureAt"] = "Nhập giờ khởi hành theo định dạng dd/MM/yyyy HH:mm (24h giờ VN)."
        } else if (requireFutureDeparture && !departInstant.isAfter(now)) {
            errors["departureAt"] = "Giờ khởi hành cho chuyến mới phải ở tương lai."
        }

        var arrivalInstant: Instant? = null
        if (cur.arrivalEstimateAtVn.isNotBlank()) {
            arrivalInstant = StaffTripFormDateTime.parseVnInputToInstant(cur.arrivalEstimateAtVn)
            if (arrivalInstant == null) {
                errors["arrivalEstimateAt"] = "Định dạng giờ dự kiến đến không hợp lệ (dd/MM/yyyy HH:mm)."
            } else if (departInstant != null && arrivalInstant.isBefore(departInstant)) {
                errors["arrivalEstimateAt"] = "Giờ dự kiến đến không được trước giờ khởi hành."
            }
        }

        val capacity = cur.sellableCapacityInput.trim().toIntOrNull()
        if (capacity == null || capacity !in 1..100) {
            errors["sellableCapacity"] = "Sức chứa bán phải là số nguyên từ 1 đến 100 chỗ."
        } else if (cur.isEditMode && capacity < cur.confirmedSeats) {
            errors["sellableCapacity"] =
                "Không thể giảm sức chứa xuống dưới ${cur.confirmedSeats} chỗ đã xác nhận."
        }

        val baseFare = cur.baseFareVndInput.trim().toLongOrNull()
        if (baseFare == null || baseFare < 0L) {
            errors["baseFareVnd"] = "Giá cơ sở phải là số nguyên VND không âm."
        }

        val validatedStops = mutableListOf<TripStopInputDto>()
        if (cur.stops.size < 2) {
            errors["stops"] = "Cần tối thiểu 2 điểm dừng (ít nhất 1 điểm đón và 1 điểm trả)."
        } else {
            var hasStopFieldErr = false
            cur.stops.forEachIndexed { idx, stop ->
                val trimmedName = stop.name.trim()
                val trimmedAddr = stop.addressText.trim()
                if (trimmedName.length !in 2..120 || trimmedAddr.length !in 2..200) {
                    hasStopFieldErr = true
                    errors["stops"] = "Mỗi điểm dừng cần tên (2–120 ký tự) và địa chỉ đầy đủ (2–200 ký tự)."
                }
                if (!stop.canPickup && !stop.canDropoff) {
                    hasStopFieldErr = true
                    errors["stops"] = "Mỗi điểm dừng phải cho phép đón hoặc trả (hoặc cả hai)."
                }
                val plannedIso = if (stop.plannedAtVn.isNotBlank()) {
                    val parsed = StaffTripFormDateTime.parseVnInputToInstant(stop.plannedAtVn)
                    if (parsed == null) {
                        hasStopFieldErr = true
                        errors["stops"] = "Giờ dự kiến tại điểm #${idx + 1} không hợp lệ (dd/MM/yyyy HH:mm)."
                        null
                    } else {
                        parsed.toString()
                    }
                } else {
                    null
                }
                if (!hasStopFieldErr) {
                    validatedStops += TripStopInputDto(
                        id = stop.id,
                        sequenceNo = idx + 1,
                        name = trimmedName,
                        addressText = trimmedAddr,
                        canPickup = stop.canPickup,
                        canDropoff = stop.canDropoff,
                        plannedAt = plannedIso,
                    )
                }
            }
            if (!hasStopFieldErr) {
                val firstPickupIdx = cur.stops.indexOfFirst { it.canPickup }
                val lastDropoffIdx = cur.stops.indexOfLast { it.canDropoff }
                if (firstPickupIdx == -1 || lastDropoffIdx == -1 || firstPickupIdx >= lastDropoffIdx) {
                    errors["stops"] = "Phải có ít nhất 1 điểm đón đứng trước 1 điểm trả theo thứ tự tuyến."
                }
            }
        }

        if (errors.isNotEmpty() || departInstant == null || capacity == null || baseFare == null) {
            return null
        }
        return ValidatedCoreTrip(
            departureIso = departInstant.toString(),
            arrivalIso = arrivalInstant?.toString(),
            capacity = capacity,
            baseFareVnd = baseFare,
            stops = validatedStops,
        )
    }

    private fun validatePolicyInput(
        cur: StaffTripFormUiState,
        errors: MutableMap<String, String>,
    ): TripPolicyInputDto? {
        val child = cur.childRules.trim()
        val luggage = cur.luggageRules.trim()
        val changeCancel = cur.changeCancelRules.trim()

        if (child.length !in 2..1000) {
            errors["policy.childRules"] = "Quy tắc trẻ em phải từ 2 đến 1000 ký tự."
        }
        if (luggage.length !in 2..1000) {
            errors["policy.luggageRules"] = "Quy tắc hành lý phải từ 2 đến 1000 ký tự."
        }
        if (changeCancel.length !in 2..1000) {
            errors["policy.changeCancelRules"] = "Quy tắc đổi/hủy phải từ 2 đến 1000 ký tự."
        }
        if (!cur.allowCashOnBoard && !cur.allowBankTransfer) {
            errors["policy.paymentMethods"] =
                "Phải bật ít nhất một phương thức thanh toán (tiền mặt khi lên xe hoặc chuyển khoản)."
        }
        if (cur.prepayRequired && !cur.allowBankTransfer) {
            errors["policy.prepayRequired"] = "Yêu cầu trả trước bắt buộc phải cho phép chuyển khoản."
        }

        if (errors.isNotEmpty()) return null

        val payeeMap = buildMap<String, JsonPrimitive> {
            cur.payeeName.trim().takeIf { it.isNotEmpty() }?.let { put("payeeName", JsonPrimitive(it)) }
            cur.payeeAccount.trim().takeIf { it.isNotEmpty() }?.let { put("payeeAccount", JsonPrimitive(it)) }
            cur.bankName.trim().takeIf { it.isNotEmpty() }?.let { put("bankName", JsonPrimitive(it)) }
        }
        return TripPolicyInputDto(
            childRules = child,
            luggageRules = luggage,
            changeCancelRules = changeCancel,
            allowCashOnBoard = cur.allowCashOnBoard,
            allowBankTransfer = cur.allowBankTransfer,
            prepayRequired = cur.prepayRequired,
            payeeSnapshot = JsonObject(payeeMap),
        )
    }

    private suspend fun handleWriteOutcome(
        outcome: OperationOutcome<StaffTripDetailDto>,
        operationType: String,
        tripId: String?,
        isCreate: Boolean,
    ) {
        when (outcome) {
            is OperationOutcome.Succeeded -> {
                val saved = outcome.data
                _state.update { cur ->
                    cur.copy(
                        tripId = saved.tripId,
                        rowVersion = saved.rowVersion,
                        confirmedSeats = saved.confirmedSeats,
                        currentTripStatus = saved.status,
                        policyVersionNo = saved.policy?.versionNo ?: cur.policyVersionNo,
                        sendState = SendState.SYNCED,
                        pendingOperation = null,
                        actionError = null,
                        actionErrorCode = null,
                        savedEvent = StaffTripSavedEvent(saved.tripId, isCreate = isCreate),
                    )
                }
            }
            is OperationOutcome.UnknownOutcome -> {
                val savedPending = managementGateway.listPendingOperations()
                    .firstOrNull { it.clientKey == outcome.clientKey }
                    ?: PendingOperationEntity(
                        ownerAuthSubject = "",
                        clientKey = outcome.clientKey,
                        operationType = operationType,
                        payloadHash = "",
                        payloadJson = if (tripId != null) PendingOperationMatcher.tripPayloadJson(tripId) else "{}",
                        sendState = SendState.UNKNOWN.name,
                        lastAttemptAt = nowProvider().toEpochMilli(),
                    )
                _state.update {
                    it.copy(
                        sendState = SendState.UNKNOWN,
                        pendingOperation = savedPending,
                        actionError = outcome.message,
                    )
                }
            }
            is OperationOutcome.Failed -> {
                when (val err = outcome.error) {
                    is AppError.Forbidden -> clearRamOnForbidden(err.message)
                    is AppError.Validation -> {
                        val mappedErrors = linkedMapOf<String, String>()
                        val unmapped = mutableListOf<String>()
                        err.fields.forEach { (key, msg) ->
                            val normalizedKey = normalizeServerFieldKey(key)
                            if (normalizedKey != null) {
                                mappedErrors[normalizedKey] = msg
                            } else {
                                unmapped += msg
                            }
                        }
                        val generalMsg = when {
                            unmapped.isNotEmpty() -> unmapped.joinToString("\n")
                            mappedErrors.isEmpty() -> err.message
                            else -> null
                        }
                        _state.update {
                            it.copy(
                                sendState = SendState.FAILED,
                                fieldErrors = mappedErrors,
                                actionError = generalMsg,
                                actionErrorCode = "VALIDATION_ERROR",
                            )
                        }
                    }
                    is AppError.VersionConflict -> {
                        _state.update {
                            it.copy(
                                sendState = SendState.FAILED,
                                actionError = err.message,
                                actionErrorCode = err.code,
                            )
                        }
                        if (err.code == "VERSION_CONFLICT" && !tripId.isNullOrBlank()) {
                            initEdit(tripId, preserveActionError = true)
                        }
                    }
                    is AppError.BusinessRule -> {
                        val extraFieldErrors = if (err.code == "CAPACITY_BELOW_CONFIRMED") {
                            mapOf("sellableCapacity" to err.message)
                        } else {
                            emptyMap()
                        }
                        _state.update {
                            it.copy(
                                sendState = SendState.FAILED,
                                fieldErrors = it.fieldErrors + extraFieldErrors,
                                actionError = err.message,
                                actionErrorCode = err.code,
                            )
                        }
                    }
                    else -> _state.update {
                        it.copy(
                            sendState = SendState.FAILED,
                            actionError = err.message,
                            actionErrorCode = null,
                        )
                    }
                }
            }
            OperationOutcome.StaleSession -> _state.update { it.copy(sendState = SendState.NOT_SENT) }
        }
    }

    private fun handleLoadFailure(error: AppError, pendingOp: PendingOperationEntity?) {
        if (error is AppError.Forbidden) {
            clearRamOnForbidden(error.message)
        } else {
            _state.update {
                it.copy(
                    loading = false,
                    loadError = error.message,
                    pendingOperation = pendingOp,
                    sendState = if (pendingOp != null) SendState.UNKNOWN else it.sendState,
                )
            }
        }
    }

    private fun clearRamOnForbidden(message: String) {
        _state.value = StaffTripFormUiState(
            permissionRevoked = true,
            loadError = message,
            actionError = message,
            stops = emptyList(),
        )
    }

    private fun normalizeServerFieldKey(rawKey: String): String? = when {
        rawKey in KNOWN_FIELD_KEYS -> rawKey
        rawKey.startsWith("stops") -> "stops"
        rawKey == "policy.allowCashOnBoard" || rawKey == "policy.allowBankTransfer" -> "policy.paymentMethods"
        else -> null
    }

    companion object {
        const val OP_CREATE_TRIP = "CREATE_TRIP"
        const val OP_UPDATE_TRIP = "UPDATE_TRIP"
        const val OP_PUBLISH_TRIP_POLICY = "PUBLISH_TRIP_POLICY"
        private val TRIP_CODE_REGEX = Regex("^[A-Z0-9_-]+$")
        private val KNOWN_FIELD_KEYS = setOf(
            "operatorId",
            "routeId",
            "code",
            "departureAt",
            "arrivalEstimateAt",
            "sellableCapacity",
            "baseFareVnd",
            "stops",
            "policy.childRules",
            "policy.luggageRules",
            "policy.changeCancelRules",
            "policy.paymentMethods",
            "policy.prepayRequired",
        )
    }
}
