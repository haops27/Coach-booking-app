package com.veque.android.feature.staff_requests

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.staff_trips.StaffTripGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import javax.inject.Inject

data class EditableQuoteLine(
    val localId: Int,
    val kind: String, // FARE | SURCHARGE | LUGGAGE
    val description: String = "",
    val amountText: String = "",
) {
    val amountVnd: Long?
        get() = parseNonNegativeLongOrNull(amountText)
}

data class QuoteBuilderUiState(
    val bookingId: String = "",
    val loading: Boolean = false,
    val detail: StaffBookingDetailDto? = null,
    val error: String? = null,
    val permissionRevoked: Boolean = false,
    val loadedFromDraftVersion: Int? = null,
    val lines: List<EditableQuoteLine> = emptyList(),
    val prepayText: String = "",
    val allowCashOnBoard: Boolean = true,
    val allowBankTransfer: Boolean = true,
    val payeeName: String = "",
    val payeeAccount: String = "",
    val changeCancelSummary: String = "",
    val lineErrors: Map<String, String> = emptyMap(),
    val prepayError: String? = null,
    val sendState: SendState = SendState.NOT_SENT,
    val actionError: String? = null,
    val pendingOperation: PendingOperationEntity? = null,
    val savedNavigationEvent: Boolean = false,
) {
    val hasUnknownLine: Boolean
        get() = lines.isEmpty() || lines.any { it.amountVnd == null }

    val previewTotalVnd: Long?
        get() {
            if (hasUnknownLine) return null
            val values = lines.mapNotNull { it.amountVnd }
            if (values.size != lines.size || values.isEmpty()) return null
            var sum = 0L
            for (v in values) sum += v
            return sum
        }

    val prepayVnd: Long?
        get() = parseNonNegativeLongOrNull(prepayText)

    val isPrepayOutOfRange: Boolean
        get() {
            val total = previewTotalVnd ?: return false
            val prepay = prepayVnd ?: return false
            return prepay < 0L || prepay > total
        }

    val previewRemainingVnd: Long?
        get() {
            val total = previewTotalVnd ?: return null
            val prepay = prepayVnd ?: return null
            if (prepay < 0L || prepay > total) return null
            return total - prepay
        }

    val hasAcceptedReviewForCurrentRevision: Boolean
        get() {
            val d = detail ?: return false
            return d.latestReview?.revisionId == d.currentRevision.revisionId &&
                d.latestReview.decision == "ACCEPTED"
        }

    val canSaveDraft: Boolean
        get() {
            val d = detail ?: return false
            return d.myPermissions.canReview &&
                d.status in QUOTABLE_STATUSES &&
                hasAcceptedReviewForCurrentRevision &&
                lines.isNotEmpty() &&
                sendState != SendState.SENDING &&
                sendState != SendState.UNKNOWN
        }

    val offerDisabledReason: String?
        get() {
            val d = detail ?: return "Chưa tải được dữ liệu yêu cầu."
            if (!d.myPermissions.canReview) {
                return "Tài khoản không có quyền duyệt/báo giá (canReview = false)."
            }
            if (sendState == SendState.SENDING || sendState == SendState.UNKNOWN) {
                return "Đang chờ xử lý hoặc đối soát thao tác trước đó."
            }
            if (d.status !in QUOTABLE_STATUSES) {
                return "Trạng thái đơn hiện tại không cho phép phát hành báo giá."
            }
            if (!hasAcceptedReviewForCurrentRevision) {
                return "Cần duyệt yêu cầu (ACCEPTED) cho phiên bản hiện tại trước khi gửi báo giá."
            }
            if (hasUnknownLine) {
                return "Còn khoản phí chưa xác định. Hãy nhập đủ số tiền hoặc chọn Lưu nháp."
            }
            if (prepayVnd == null) {
                return "Cần nhập tiền trả trước (nhập 0 nếu không yêu cầu trả trước) trước khi gửi."
            }
            if (isPrepayOutOfRange) {
                return "Tiền trả trước không được vượt quá tổng tiền báo giá."
            }
            return null
        }

    val canSendOffer: Boolean
        get() = offerDisabledReason == null

    companion object {
        val QUOTABLE_STATUSES = setOf("PENDING_REVIEW", "WAITING_CUSTOMER", "WAITING_CONFIRMATION")
    }
}

internal fun parseNonNegativeLongOrNull(raw: String): Long? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val parsed = trimmed.toLongOrNull() ?: return null
    return parsed.takeIf { it >= 0L }
}

@HiltViewModel
class QuoteBuilderViewModel internal constructor(
    private val requestGateway: StaffRequestGateway,
    private val tripGateway: StaffTripGateway,
    private val listPendingOps: suspend () -> List<PendingOperationEntity>,
    private val reconcilePendingOp: suspend (PendingOperationEntity) -> OperationOutcome<StaffBookingDetailDto?>,
) : ViewModel() {

    @Inject
    constructor(
        requestGateway: StaffRequestGateway,
        tripGateway: StaffTripGateway,
        operationLookup: StaffOperationLookup,
    ) : this(
        requestGateway = requestGateway,
        tripGateway = tripGateway,
        listPendingOps = operationLookup::listPendingOperations,
        reconcilePendingOp = operationLookup::reconcileStaffDetail,
    )

    private val _state = MutableStateFlow(QuoteBuilderUiState())
    val state: StateFlow<QuoteBuilderUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var nextLineId = 1

    fun load(bookingId: String, preserveActionError: Boolean = false) {
        if (bookingId.isBlank()) return
        loadJob?.cancel()
        _state.update {
            it.copy(
                bookingId = bookingId,
                loading = true,
                error = null,
                permissionRevoked = false,
                actionError = if (preserveActionError) it.actionError else null,
            )
        }
        loadJob = viewModelScope.launch {
            val pending = listPendingOps().firstOrNull {
                it.operationType == OP_CREATE_QUOTE &&
                    it.sendState == SendState.UNKNOWN.name &&
                    PendingOperationMatcher.matchesBookingId(it, bookingId)
            }
            when (val detailRes = requestGateway.getBookingDetail(bookingId)) {
                is ApiResult.Success -> {
                    val detail = detailRes.data
                    val tripDetail = (tripGateway.getTripDetail(detail.trip.tripId) as? ApiResult.Success)?.data
                    val revId = detail.currentRevision.revisionId
                    val existingDraft = (listOfNotNull(detail.currentQuote) + detail.quoteHistory)
                        .filter { it.revisionId == revId && it.status == MODE_DRAFT }
                        .maxByOrNull { it.versionNo }
                    val existingOffered = detail.currentQuote
                        ?.takeIf { it.revisionId == revId && it.status == MODE_OFFERED }
                    val sourceQuote = existingDraft ?: existingOffered

                    val initialLines = if (sourceQuote != null && sourceQuote.lines.isNotEmpty()) {
                        sourceQuote.lines.sortedBy { it.lineNo }.map { line ->
                            EditableQuoteLine(
                                localId = nextLineId++,
                                kind = line.kind,
                                description = line.description,
                                amountText = line.amountVnd?.toString().orEmpty(),
                            )
                        }
                    } else {
                        val seatCount = detail.currentRevision.seatCount
                        val suggestedFare = tripDetail?.baseFareVnd?.let { it * seatCount.toLong() }
                        listOf(
                            EditableQuoteLine(
                                localId = nextLineId++,
                                kind = KIND_FARE,
                                description = "Tiền vé $seatCount chỗ",
                                amountText = suggestedFare?.toString().orEmpty(),
                            ),
                        )
                    }

                    val sourceTerms = sourceQuote?.termsSnapshot
                    val policy = tripDetail?.policy
                    val payeeSnap = policy?.payeeSnapshot

                    val paymentMethods = readPaymentMethods(sourceTerms)
                    val allowCash = if (paymentMethods != null) {
                        "CASH" in paymentMethods
                    } else {
                        policy?.allowCashOnBoard ?: true
                    }
                    val allowTransfer = if (paymentMethods != null) {
                        "BANK_TRANSFER" in paymentMethods
                    } else {
                        policy?.allowBankTransfer ?: true
                    }
                    val payeeName = readString(sourceTerms, "payeeName")
                        ?: readString(payeeSnap, "payeeName")
                        ?: readString(payeeSnap, "name")
                        ?: detail.trip.operatorName
                    val payeeAccount = readString(sourceTerms, "payeeAccount")
                        ?: readString(payeeSnap, "payeeAccount")
                        ?: readString(payeeSnap, "account")
                        ?: ""
                    val changeCancelSummary = readString(sourceTerms, "changeCancelSummary")
                        ?: policy?.changeCancelRules
                        ?: detail.trip.changeCancelRules

                    val prepayInit = sourceQuote?.prepayVnd?.toString().orEmpty()

                    _state.update { cur ->
                        val nextSendState = when {
                            pending != null -> SendState.UNKNOWN
                            preserveActionError && cur.actionError != null -> SendState.FAILED
                            else -> SendState.NOT_SENT
                        }
                        cur.copy(
                            loading = false,
                            detail = detail,
                            error = null,
                            permissionRevoked = false,
                            loadedFromDraftVersion = existingDraft?.versionNo,
                            lines = initialLines,
                            prepayText = prepayInit,
                            allowCashOnBoard = allowCash,
                            allowBankTransfer = allowTransfer,
                            payeeName = payeeName,
                            payeeAccount = payeeAccount,
                            changeCancelSummary = changeCancelSummary,
                            lineErrors = emptyMap(),
                            prepayError = null,
                            pendingOperation = pending,
                            sendState = nextSendState,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    val isForbidden = detailRes.error is AppError.Forbidden
                    _state.update {
                        it.copy(
                            loading = false,
                            detail = if (isForbidden) null else it.detail,
                            lines = if (isForbidden) emptyList() else it.lines,
                            permissionRevoked = isForbidden,
                            error = detailRes.error.message,
                            pendingOperation = if (isForbidden) null else pending,
                        )
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun clearForSessionChange() {
        loadJob?.cancel()
        _state.value = QuoteBuilderUiState()
    }

    fun addLine(kind: String) {
        if (kind !in VALID_LINE_KINDS) return
        val defaultDesc = when (kind) {
            KIND_SURCHARGE -> "Phụ thu cao điểm"
            KIND_LUGGAGE -> "Phí hành lý"
            else -> "Tiền vé"
        }
        _state.update { cur ->
            cur.copy(
                lines = cur.lines + EditableQuoteLine(
                    localId = nextLineId++,
                    kind = kind,
                    description = defaultDesc,
                    amountText = "",
                ),
            )
        }
    }

    fun removeLine(localId: Int) {
        _state.update { cur ->
            if (cur.lines.size <= 1) return@update cur
            cur.copy(
                lines = cur.lines.filterNot { it.localId == localId },
                lineErrors = cur.lineErrors - descErrorKey(localId) - amountErrorKey(localId) - kindErrorKey(localId),
            )
        }
    }

    fun updateLineKind(localId: Int, kind: String) {
        if (kind !in VALID_LINE_KINDS) return
        _state.update { cur ->
            cur.copy(
                lines = cur.lines.map { if (it.localId == localId) it.copy(kind = kind) else it },
                lineErrors = cur.lineErrors - kindErrorKey(localId),
            )
        }
    }

    fun updateLineDescription(localId: Int, description: String) {
        _state.update { cur ->
            cur.copy(
                lines = cur.lines.map { if (it.localId == localId) it.copy(description = description) else it },
                lineErrors = cur.lineErrors - descErrorKey(localId),
            )
        }
    }

    fun updateLineAmount(localId: Int, text: String) {
        val digitsOnly = text.filter { it.isDigit() }
        _state.update { cur ->
            cur.copy(
                lines = cur.lines.map { if (it.localId == localId) it.copy(amountText = digitsOnly) else it },
                lineErrors = cur.lineErrors - amountErrorKey(localId),
                prepayError = null,
            )
        }
    }

    fun onPrepayChange(text: String) {
        val digitsOnly = text.filter { it.isDigit() }
        _state.update { it.copy(prepayText = digitsOnly, prepayError = null) }
    }

    fun toggleCashOnBoard(enabled: Boolean) {
        _state.update { it.copy(allowCashOnBoard = enabled) }
    }

    fun toggleBankTransfer(enabled: Boolean) {
        _state.update { it.copy(allowBankTransfer = enabled) }
    }

    fun onPayeeNameChange(value: String) {
        _state.update { it.copy(payeeName = value) }
    }

    fun onPayeeAccountChange(value: String) {
        _state.update { it.copy(payeeAccount = value) }
    }

    fun onChangeCancelSummaryChange(value: String) {
        _state.update { it.copy(changeCancelSummary = value) }
    }

    fun saveDraft(): Boolean = submit(mode = MODE_DRAFT)

    fun sendOffer(): Boolean = submit(mode = MODE_OFFERED)

    private fun submit(mode: String): Boolean {
        val cur = _state.value
        val detail = cur.detail ?: return false
        if (mode == MODE_DRAFT && !cur.canSaveDraft) return false
        if (mode == MODE_OFFERED && !cur.canSendOffer) return false

        val lineErrors = linkedMapOf<String, String>()
        cur.lines.forEach { line ->
            if (line.description.trim().length !in 2..200) {
                lineErrors[descErrorKey(line.localId)] = "Mô tả dòng phí phải từ 2 đến 200 ký tự."
            }
            if (mode == MODE_OFFERED && line.amountVnd == null) {
                lineErrors[amountErrorKey(line.localId)] = "Cần nhập số tiền hợp lệ trước khi gửi khách."
            }
        }

        var prepayError: String? = null
        if (mode == MODE_OFFERED) {
            val total = cur.previewTotalVnd
            val prepay = cur.prepayVnd
            if (prepay == null) {
                prepayError = "Cần nhập số tiền trả trước."
            } else if (total != null && prepay > total) {
                prepayError = "Tiền trả trước không được lớn hơn tổng tiền."
            }
        } else if (cur.isPrepayOutOfRange) {
            prepayError = "Tiền trả trước không được lớn hơn tổng tiền."
        }

        if (lineErrors.isNotEmpty() || prepayError != null) {
            _state.update { it.copy(lineErrors = lineErrors, prepayError = prepayError) }
            return false
        }

        val methods = buildList {
            if (cur.allowBankTransfer) add(JsonPrimitive("BANK_TRANSFER"))
            if (cur.allowCashOnBoard) add(JsonPrimitive("CASH"))
        }.ifEmpty { listOf(JsonPrimitive("CASH")) }

        val termsMap = linkedMapOf<String, kotlinx.serialization.json.JsonElement>(
            "paymentMethods" to JsonArray(methods),
        )
        cur.payeeName.trim().takeIf { it.isNotEmpty() }?.let {
            termsMap["payeeName"] = JsonPrimitive(it)
        }
        cur.payeeAccount.trim().takeIf { it.isNotEmpty() }?.let {
            termsMap["payeeAccount"] = JsonPrimitive(it)
        }
        cur.changeCancelSummary.trim().takeIf { it.isNotEmpty() }?.let {
            termsMap["changeCancelSummary"] = JsonPrimitive(it)
        }

        val submittedLines = cur.lines
        val request = CreateQuoteRequest(
            expectedRevisionId = detail.currentRevision.revisionId,
            expectedRowVersion = detail.rowVersion,
            mode = mode,
            prepayVnd = cur.prepayVnd,
            termsSnapshot = JsonObject(termsMap),
            lines = submittedLines.map { line ->
                QuoteLineInputDto(
                    kind = line.kind,
                    description = line.description.trim(),
                    amountVnd = line.amountVnd,
                )
            },
        )

        _state.update { it.copy(sendState = SendState.SENDING, actionError = null) }
        viewModelScope.launch {
            when (val outcome = requestGateway.createQuote(detail.bookingId, request)) {
                is OperationOutcome.Succeeded -> _state.update {
                    it.copy(
                        detail = outcome.data,
                        sendState = SendState.SYNCED,
                        pendingOperation = null,
                        actionError = null,
                        savedNavigationEvent = true,
                    )
                }
                is OperationOutcome.UnknownOutcome -> {
                    val saved = listPendingOps()
                        .firstOrNull { it.clientKey == outcome.clientKey }
                        ?: PendingOperationEntity(
                            ownerAuthSubject = "",
                            clientKey = outcome.clientKey,
                            operationType = OP_CREATE_QUOTE,
                            payloadHash = "",
                            payloadJson = PendingOperationMatcher.bookingPayloadJson(detail.bookingId),
                            sendState = SendState.UNKNOWN.name,
                            lastAttemptAt = System.currentTimeMillis(),
                        )
                    _state.update {
                        it.copy(
                            sendState = SendState.UNKNOWN,
                            pendingOperation = saved,
                            actionError = outcome.message,
                        )
                    }
                }
                is OperationOutcome.Failed -> {
                    when (val err = outcome.error) {
                        is AppError.Forbidden -> _state.update {
                            it.copy(
                                detail = null,
                                lines = emptyList(),
                                permissionRevoked = true,
                                error = err.message,
                                sendState = SendState.FAILED,
                            )
                        }
                        is AppError.VersionConflict -> {
                            _state.update {
                                it.copy(
                                    sendState = SendState.FAILED,
                                    actionError = err.message,
                                )
                            }
                            if (err.code == "VERSION_CONFLICT") {
                                load(detail.bookingId, preserveActionError = true)
                            }
                        }
                        is AppError.Validation -> {
                            var mappedPrepayError: String? = null
                            val mappedLineErrors = linkedMapOf<String, String>()
                            val unmappedMessages = mutableListOf<String>()

                            err.fields.forEach { (key, message) ->
                                if (key == "prepayVnd") {
                                    mappedPrepayError = message
                                } else {
                                    val match = QUOTE_LINE_FIELD_REGEX.matchEntire(key)
                                    val idx = match?.groupValues?.get(1)?.toIntOrNull()
                                    val fieldName = match?.groupValues?.get(2)
                                    val line = idx?.let { submittedLines.getOrNull(it) }
                                    if (line != null && fieldName != null) {
                                        when (fieldName) {
                                            "amountVnd" -> mappedLineErrors[amountErrorKey(line.localId)] = message
                                            "description" -> mappedLineErrors[descErrorKey(line.localId)] = message
                                            "kind" -> mappedLineErrors[kindErrorKey(line.localId)] = message
                                            else -> unmappedMessages += message
                                        }
                                    } else {
                                        unmappedMessages += message
                                    }
                                }
                            }

                            val nextActionError = if (unmappedMessages.isNotEmpty()) {
                                unmappedMessages.joinToString("\n")
                            } else {
                                err.message
                            }

                            _state.update { curState ->
                                curState.copy(
                                    sendState = SendState.FAILED,
                                    lineErrors = mappedLineErrors,
                                    prepayError = mappedPrepayError,
                                    actionError = nextActionError,
                                )
                            }
                        }
                        else -> _state.update {
                            it.copy(
                                sendState = SendState.FAILED,
                                actionError = err.message,
                            )
                        }
                    }
                }
                OperationOutcome.StaleSession -> _state.update { it.copy(sendState = SendState.NOT_SENT) }
            }
        }
        return true
    }

    fun checkPendingResult() {
        val pending = _state.value.pendingOperation ?: return
        if (_state.value.sendState == SendState.SENDING) return

        _state.update { it.copy(sendState = SendState.SENDING, actionError = null) }
        viewModelScope.launch {
            when (val outcome = reconcilePendingOp(pending)) {
                is OperationOutcome.Succeeded -> {
                    if (outcome.data != null) {
                        _state.update {
                            it.copy(
                                detail = outcome.data,
                                sendState = SendState.SYNCED,
                                pendingOperation = null,
                                actionError = null,
                                savedNavigationEvent = true,
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                sendState = SendState.NOT_SENT,
                                pendingOperation = null,
                                actionError = "Máy chủ chưa ghi nhận báo giá trước đó. Bạn có thể gửi lại.",
                            )
                        }
                    }
                }
                is OperationOutcome.UnknownOutcome -> _state.update {
                    it.copy(sendState = SendState.UNKNOWN, actionError = outcome.message)
                }
                is OperationOutcome.Failed -> _state.update {
                    it.copy(sendState = SendState.FAILED, pendingOperation = null, actionError = outcome.error.message)
                }
                OperationOutcome.StaleSession -> _state.update { it.copy(sendState = SendState.NOT_SENT) }
            }
        }
    }

    fun consumeSavedNavigationEvent() {
        _state.update { it.copy(savedNavigationEvent = false) }
    }

    private fun readString(obj: JsonObject?, key: String): String? =
        (obj?.get(key) as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun readPaymentMethods(obj: JsonObject?): Set<String>? {
        val arr = obj?.get("paymentMethods") as? JsonArray ?: return null
        return arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
    }

    companion object {
        const val OP_CREATE_QUOTE = "CREATE_QUOTE"
        const val MODE_DRAFT = "DRAFT"
        const val MODE_OFFERED = "OFFERED"
        const val KIND_FARE = "FARE"
        const val KIND_SURCHARGE = "SURCHARGE"
        const val KIND_LUGGAGE = "LUGGAGE"

        private val VALID_LINE_KINDS = setOf(KIND_FARE, KIND_SURCHARGE, KIND_LUGGAGE)
        private val QUOTE_LINE_FIELD_REGEX = Regex("""^lines\[(\d+)]\.(.+)$""")

        fun descErrorKey(localId: Int) = "desc_$localId"
        fun amountErrorKey(localId: Int) = "amount_$localId"
        fun kindErrorKey(localId: Int) = "kind_$localId"
    }
}
