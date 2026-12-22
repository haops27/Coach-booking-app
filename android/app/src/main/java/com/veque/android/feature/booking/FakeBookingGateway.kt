package com.veque.android.feature.booking

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.trips.TripStopDto
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-memory fake implementation of BookingGateway for parallel Phase 2.1 UI development & unit tests.
 * Covers all core customer scenarios: PENDING_REVIEW, WAITING_CUSTOMER (complete & incomplete quote),
 * WAITING_CONFIRMATION, CONFIRMED, COMPLETED, CANCELLED, plus Offline / Unknown / Error simulation.
 */
@Singleton
class FakeBookingGateway @Inject constructor() : BookingGateway {

    var simulateOffline: Boolean = false
    var simulateUnknownOnWrite: Boolean = false
    var simulatedError: AppError? = null
    var simulatedFetchedAtMillis: Long = DEFAULT_FETCHED_AT_MILLIS

    private val drafts = linkedMapOf<String, BookingFormDraft>()
    private val pendingOps = linkedMapOf<String, PendingOperationEntity>()
    private val pendingResolvedBookings = linkedMapOf<String, BookingDetailDto>()
    private val bookings = linkedMapOf<String, BookingDetailDto>()
    private var nextCodeSuffix = 100

    init {
        reset()
    }

    fun reset() {
        simulateOffline = false
        simulateUnknownOnWrite = false
        simulatedError = null
        simulatedFetchedAtMillis = DEFAULT_FETCHED_AT_MILLIS
        drafts.clear()
        pendingOps.clear()
        pendingResolvedBookings.clear()
        bookings.clear()
        seedDefaultFixtures().forEach { bookings[it.bookingId] = it }
    }

    fun seedUnknownPendingOperation(
        clientKey: String = "91000000-0000-4000-8000-000000000099",
        operationType: String = "CREATE_BOOKING",
        resolvedBookingId: String? = BOOKING_ID_PENDING,
        tripId: String? = DEMO_TRIP_ID_1,
        bookingId: String? = resolvedBookingId,
    ) {
        val payloadJson = when (operationType) {
            "CREATE_BOOKING" -> PendingOperationMatcher.tripPayloadJson(tripId ?: DEMO_TRIP_ID_1)
            else -> PendingOperationMatcher.bookingPayloadJson(bookingId ?: resolvedBookingId ?: BOOKING_ID_QUOTE_READY)
        }
        pendingOps[clientKey] = PendingOperationEntity(
            ownerAuthSubject = "demo-customer-1",
            clientKey = clientKey,
            operationType = operationType,
            payloadHash = "fake-hash-$clientKey",
            payloadJson = payloadJson,
            sendState = SendState.UNKNOWN.name,
            lastAttemptAt = simulatedFetchedAtMillis,
        )
        if (resolvedBookingId != null) {
            bookings[resolvedBookingId]?.let { pendingResolvedBookings[clientKey] = it }
        }
    }

    override suspend fun loadDraft(tripId: String): BookingFormDraft? = drafts[tripId]

    override suspend fun saveDraft(draft: BookingFormDraft) {
        drafts[draft.tripId] = draft
    }

    override suspend fun deleteDraft(tripId: String) {
        drafts.remove(tripId)
    }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> =
        pendingOps.values.toList()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<BookingDetailDto?> {
        simulatedError?.let { return OperationOutcome.Failed(it, pending.clientKey) }
        if (simulateOffline) {
            return OperationOutcome.UnknownOutcome(
                clientKey = pending.clientKey,
                operationType = pending.operationType,
                message = "Chưa có kết nối mạng để đối soát thao tác.",
            )
        }
        val resolved = pendingResolvedBookings.remove(pending.clientKey)
        pendingOps.remove(pending.clientKey)
        return OperationOutcome.Succeeded(resolved, pending.clientKey)
    }

    override suspend fun createBooking(request: CreateBookingRequest): OperationOutcome<BookingDetailDto> {
        val clientKey = UUID.randomUUID().toString()
        simulatedError?.let { return OperationOutcome.Failed(it, clientKey) }
        if (simulateUnknownOnWrite || simulateOffline) {
            pendingOps[clientKey] = PendingOperationEntity(
                ownerAuthSubject = "demo-customer-1",
                clientKey = clientKey,
                operationType = "CREATE_BOOKING",
                payloadHash = "fake-create-${request.tripId}",
                payloadJson = PendingOperationMatcher.tripPayloadJson(request.tripId),
                sendState = SendState.UNKNOWN.name,
                lastAttemptAt = simulatedFetchedAtMillis,
            )
            return OperationOutcome.UnknownOutcome(
                clientKey = clientKey,
                operationType = "CREATE_BOOKING",
                message = "Mất phản hồi sau khi gửi. Vui lòng kiểm tra lại kết quả.",
            )
        }

        val bookingId = UUID.randomUUID().toString()
        val revisionId = UUID.randomUUID().toString()
        val nowIso = Instant.ofEpochMilli(simulatedFetchedAtMillis).toString()
        val code = "VQ-20270202-NEW${nextCodeSuffix++}"

        val detail = BookingDetailDto(
            bookingId = bookingId,
            code = code,
            status = "PENDING_REVIEW",
            luggageStatus = if (request.luggageItems.isEmpty()) "NO_LUGGAGE" else "PENDING",
            quoteStatus = "NONE",
            confirmationCode = null,
            rowVersion = 1,
            trip = defaultTripSnapshot(request.tripId, request.expectedPolicyId ?: DEMO_POLICY_ID_1),
            currentRevision = BookingRevisionDto(
                revisionId = revisionId,
                revisionNo = 1,
                policyId = request.expectedPolicyId ?: DEMO_POLICY_ID_1,
                pickupStop = stopForId(request.pickupStopId, isPickup = true),
                dropoffStop = stopForId(request.dropoffStopId, isPickup = false),
                contactName = request.contactName,
                contactPhone = request.contactPhone,
                seatCount = request.seatCount,
                passengers = request.passengers.mapIndexed { idx, p ->
                    PassengerDto(
                        id = UUID.randomUUID().toString(),
                        sequenceNo = idx + 1,
                        displayName = p.displayName,
                        ageBand = p.ageBand,
                        isBooker = p.isBooker,
                    )
                },
                luggageItems = request.luggageItems.mapIndexed { idx, l ->
                    LuggageItemDto(
                        id = UUID.randomUUID().toString(),
                        itemNo = idx + 1,
                        pieceCount = l.pieceCount,
                        description = l.description,
                    )
                },
                submittedAt = nowIso,
            ),
            latestReview = null,
            currentQuote = null,
            quoteHistory = emptyList(),
            moneySummary = MoneySummaryDto(),
            nextStepText = "Yêu cầu đã được gửi cho nhà xe duyệt. Chưa phải vé và chưa giữ chỗ.",
            fetchedAt = nowIso,
        )
        bookings[bookingId] = detail
        drafts.remove(request.tripId)
        return OperationOutcome.Succeeded(detail, clientKey)
    }

    override suspend fun updateRevision(
        bookingId: String,
        request: UpdateBookingRevisionRequest,
    ): OperationOutcome<BookingDetailDto> {
        val clientKey = UUID.randomUUID().toString()
        simulatedError?.let { return OperationOutcome.Failed(it, clientKey) }
        val existing = bookings[bookingId]
            ?: return OperationOutcome.Failed(AppError.NotFound("Không tìm thấy yêu cầu."), clientKey)
        if (existing.rowVersion != request.expectedRowVersion) {
            return OperationOutcome.Failed(
                AppError.VersionConflict("Yêu cầu đã thay đổi, vui lòng tải phiên bản mới.", "VERSION_CONFLICT"),
                clientKey,
            )
        }
        if (existing.status !in EDITABLE_STATUSES) {
            return OperationOutcome.Failed(
                AppError.BusinessRule("Yêu cầu hiện không còn cho phép chỉnh sửa.", "BOOKING_NOT_EDITABLE"),
                clientKey,
            )
        }
        if (simulateUnknownOnWrite || simulateOffline) {
            pendingOps[clientKey] = PendingOperationEntity(
                ownerAuthSubject = "demo-customer-1",
                clientKey = clientKey,
                operationType = "UPDATE_BOOKING_REVISION",
                payloadHash = "fake-rev-$bookingId",
                payloadJson = PendingOperationMatcher.bookingPayloadJson(bookingId),
                sendState = SendState.UNKNOWN.name,
                lastAttemptAt = simulatedFetchedAtMillis,
            )
            return OperationOutcome.UnknownOutcome(
                clientKey = clientKey,
                operationType = "UPDATE_BOOKING_REVISION",
                message = "Chưa xác định kết quả cập nhật yêu cầu.",
            )
        }

        val nowIso = Instant.ofEpochMilli(simulatedFetchedAtMillis).toString()
        val updatedHistory = buildList {
            addAll(existing.quoteHistory)
            existing.currentQuote?.let { current ->
                if (none { it.quoteId == current.quoteId }) {
                    add(current.copy(status = "SUPERSEDED"))
                }
            }
        }
        val updated = existing.copy(
            status = "PENDING_REVIEW",
            luggageStatus = if (request.luggageItems.isEmpty()) "NO_LUGGAGE" else "PENDING",
            quoteStatus = if (updatedHistory.isEmpty()) "NONE" else "SUPERSEDED",
            rowVersion = existing.rowVersion + 1,
            currentRevision = BookingRevisionDto(
                revisionId = UUID.randomUUID().toString(),
                revisionNo = existing.currentRevision.revisionNo + 1,
                policyId = request.expectedPolicyId ?: existing.currentRevision.policyId,
                pickupStop = stopForId(request.pickupStopId, isPickup = true),
                dropoffStop = stopForId(request.dropoffStopId, isPickup = false),
                contactName = request.contactName,
                contactPhone = request.contactPhone,
                seatCount = request.seatCount,
                passengers = request.passengers.mapIndexed { idx, p ->
                    PassengerDto(
                        id = UUID.randomUUID().toString(),
                        sequenceNo = idx + 1,
                        displayName = p.displayName,
                        ageBand = p.ageBand,
                        isBooker = p.isBooker,
                    )
                },
                luggageItems = request.luggageItems.mapIndexed { idx, l ->
                    LuggageItemDto(
                        id = UUID.randomUUID().toString(),
                        itemNo = idx + 1,
                        pieceCount = l.pieceCount,
                        description = l.description,
                    )
                },
                submittedAt = nowIso,
            ),
            latestReview = null,
            currentQuote = null,
            quoteHistory = updatedHistory,
            nextStepText = "Đã gửi phiên bản chỉnh sửa. Nhà xe sẽ duyệt và báo giá lại.",
            fetchedAt = nowIso,
        )
        bookings[bookingId] = updated
        return OperationOutcome.Succeeded(updated, clientKey)
    }

    override suspend fun listMyBookings(
        bucket: String?,
        status: String?,
    ): Pair<ApiResult<CachedBookingData<List<BookingSummaryDto>>>, AppError?> {
        simulatedError?.let { return ApiResult.Failure(it) to it }
        val filtered = bookings.values
            .filter { detail ->
                val matchesStatus = status.isNullOrBlank() || detail.status == status
                val matchesBucket = when (bucket) {
                    "ACTIVE" -> detail.status in ACTIVE_BUCKET_STATUSES
                    "CONFIRMED" -> detail.status == "CONFIRMED"
                    "HISTORY" -> detail.status in HISTORY_BUCKET_STATUSES
                    else -> true
                }
                matchesStatus && matchesBucket
            }
            .map { it.toSummary() }
        val cached = CachedBookingData(
            data = filtered,
            fetchedAtMillis = simulatedFetchedAtMillis,
            isOffline = simulateOffline,
        )
        val offlineError = if (simulateOffline) {
            AppError.Connectivity("Đang hiển thị dữ liệu đã lưu trên máy.")
        } else {
            null
        }
        return ApiResult.Success(cached) to offlineError
    }

    override suspend fun getBookingDetail(
        bookingId: String,
    ): Pair<ApiResult<CachedBookingData<BookingDetailDto>>, AppError?> {
        simulatedError?.let { return ApiResult.Failure(it) to it }
        val found = bookings[bookingId]
            ?: return ApiResult.Failure(AppError.NotFound("Không tìm thấy yêu cầu đặt chỗ.")) to null
        val cached = CachedBookingData(
            data = found,
            fetchedAtMillis = simulatedFetchedAtMillis,
            isOffline = simulateOffline,
        )
        val offlineError = if (simulateOffline) {
            AppError.Connectivity("Đang hiển thị dữ liệu đã lưu trên máy.")
        } else {
            null
        }
        return ApiResult.Success(cached) to offlineError
    }

    override suspend fun respondToQuote(
        bookingId: String,
        request: QuoteResponseRequest,
    ): OperationOutcome<BookingDetailDto> {
        val clientKey = UUID.randomUUID().toString()
        simulatedError?.let { return OperationOutcome.Failed(it, clientKey) }
        val existing = bookings[bookingId]
            ?: return OperationOutcome.Failed(AppError.NotFound("Không tìm thấy yêu cầu."), clientKey)
        if (existing.rowVersion != request.expectedRowVersion) {
            return OperationOutcome.Failed(
                AppError.VersionConflict("Báo giá đã được cập nhật, vui lòng tải bản mới.", "VERSION_CONFLICT"),
                clientKey,
            )
        }
        val quote = existing.currentQuote
        if (existing.status != "WAITING_CUSTOMER" || quote == null || quote.quoteId != request.quoteId) {
            return OperationOutcome.Failed(
                AppError.VersionConflict("Phiên bản báo giá không còn hiện hành.", "VERSION_CONFLICT"),
                clientKey,
            )
        }
        if (quote.status != "OFFERED") {
            return OperationOutcome.Failed(
                AppError.BusinessRule("Báo giá hiện không ở trạng thái đang phát hành.", "QUOTE_NOT_OFFERED"),
                clientKey,
            )
        }
        val hasNullAmount = quote.totalVnd == null || quote.prepayVnd == null || quote.lines.any { it.amountVnd == null }
        if (request.action == "ACCEPT" && hasNullAmount) {
            return OperationOutcome.Failed(
                AppError.BusinessRule("Không thể đồng ý khi báo giá còn khoản phí chưa xác định.", "QUOTE_INCOMPLETE"),
                clientKey,
            )
        }
        if (request.action == "REQUEST_EDIT" && request.note.isNullOrBlank()) {
            return OperationOutcome.Failed(
                AppError.Validation("Vui lòng nhập nội dung cần điều chỉnh.", mapOf("note" to "Nội dung điều chỉnh là bắt buộc.")),
                clientKey,
            )
        }
        if (simulateUnknownOnWrite || simulateOffline) {
            pendingOps[clientKey] = PendingOperationEntity(
                ownerAuthSubject = "demo-customer-1",
                clientKey = clientKey,
                operationType = "RESPOND_QUOTE",
                payloadHash = "fake-quote-resp-$bookingId",
                payloadJson = PendingOperationMatcher.bookingPayloadJson(bookingId),
                sendState = SendState.UNKNOWN.name,
                lastAttemptAt = simulatedFetchedAtMillis,
            )
            return OperationOutcome.UnknownOutcome(
                clientKey = clientKey,
                operationType = "RESPOND_QUOTE",
                message = "Chưa xác định kết quả phản hồi báo giá.",
            )
        }

        val nowIso = Instant.ofEpochMilli(simulatedFetchedAtMillis).toString()
        val updated = if (request.action == "ACCEPT") {
            val total = requireNotNull(quote.totalVnd) { "Accepted quote must have non-null totalVnd" }
            existing.copy(
                status = "WAITING_CONFIRMATION",
                quoteStatus = "ACCEPTED",
                rowVersion = existing.rowVersion + 1,
                currentQuote = quote.copy(acceptedAt = nowIso),
                moneySummary = MoneySummaryDto(
                    dueVnd = total,
                    netFundsVnd = existing.moneySummary.netFundsVnd,
                    remainingVnd = (total - existing.moneySummary.netFundsVnd).coerceAtLeast(0L),
                    excessVnd = (existing.moneySummary.netFundsVnd - total).coerceAtLeast(0L),
                ),
                nextStepText = "Bạn đã đồng ý báo giá. Chờ nhà xe xác nhận chỗ theo chính sách chuyến.",
                fetchedAt = nowIso,
            )
        } else {
            existing.copy(
                status = "PENDING_REVIEW",
                quoteStatus = "REQUESTED_EDIT",
                rowVersion = existing.rowVersion + 1,
                nextStepText = "Đã gửi yêu cầu điều chỉnh báo giá. Chờ nhà xe phản hồi phiên bản mới.",
                fetchedAt = nowIso,
            )
        }
        bookings[bookingId] = updated
        return OperationOutcome.Succeeded(updated, clientKey)
    }

    private fun BookingDetailDto.toSummary(): BookingSummaryDto = BookingSummaryDto(
        bookingId = bookingId,
        code = code,
        status = status,
        luggageStatus = luggageStatus,
        quoteStatus = quoteStatus,
        confirmationCode = confirmationCode,
        rowVersion = rowVersion,
        tripCode = trip.code,
        operatorName = trip.operatorName,
        originName = trip.originName,
        destinationName = trip.destinationName,
        departureAt = trip.departureAt,
        seatCount = currentRevision.seatCount,
        passengerCount = currentRevision.passengers.size,
        moneySummary = moneySummary,
        nextStepText = nextStepText,
        updatedAt = fetchedAt,
    )

    private fun defaultTripSnapshot(tripId: String, policyId: String) = BookingTripSnapshotDto(
        tripId = tripId,
        code = "DEMO-TRIP-1",
        operatorName = "Nhà xe A",
        operatorPhone = "0000000011",
        originName = "TP Hồ Chí Minh",
        destinationName = "Nghệ An",
        departureAt = "2027-02-02T01:00:00Z",
        arrivalEstimateAt = null,
        tripStatus = "OPEN",
        policyId = policyId,
        childRules = "DEMO: trẻ dưới 6 tuổi có thể đi kèm theo đánh giá của nhà xe; vui lòng nhập đúng số chỗ cần ngồi.",
        luggageRules = "DEMO: tối đa 2 kiện hành lý tiêu chuẩn; thùng cồng kềnh cần nhà xe duyệt trước.",
        changeCancelRules = "DEMO: cần nhân viên nhà xe xem xét theo từng yêu cầu.",
    )

    private fun stopForId(stopId: String, isPickup: Boolean): TripStopDto = if (isPickup) {
        TripStopDto(
            id = stopId,
            sequenceNo = 1,
            name = "Bến xe Miền Đông mới",
            addressText = "501 Hoàng Hữu Nam, TP Thủ Đức",
            canPickup = true,
            canDropoff = false,
            plannedAt = null,
        )
    } else {
        TripStopDto(
            id = stopId,
            sequenceNo = 3,
            name = "Bến xe Bắc Vinh",
            addressText = "Đường Thăng Long, Nghi Kim, TP Vinh",
            canPickup = false,
            canDropoff = true,
            plannedAt = null,
        )
    }

    private fun seedDefaultFixtures(): List<BookingDetailDto> {
        val fetchedIso = Instant.ofEpochMilli(DEFAULT_FETCHED_AT_MILLIS).toString()
        val pickup = stopForId(DEMO_PICKUP_STOP_ID, isPickup = true)
        val dropoff = stopForId(DEMO_DROPOFF_STOP_ID, isPickup = false)
        val trip1 = defaultTripSnapshot(DEMO_TRIP_ID_1, DEMO_POLICY_ID_1)
        val terms = JsonObject(
            mapOf(
                "paymentMethods" to JsonArray(listOf(JsonPrimitive("BANK_TRANSFER"), JsonPrimitive("CASH"))),
                "payeeName" to JsonPrimitive("Nhà xe A (Demo)"),
                "payeeAccount" to JsonPrimitive("DEMO-ACC-001"),
                "changeCancelSummary" to JsonPrimitive("DEMO: cần nhân viên xem xét"),
            ),
        )

        val luggage1 = LuggageItemDto("lug-1", 1, 2, "Vali quần áo ~20kg")
        val luggage2 = LuggageItemDto("lug-2", 2, 2, "Thùng xốp đặc sản")
        val luggage3 = LuggageItemDto("lug-3", 3, 1, "Thùng quà Tết cồng kềnh")

        val quoteV1Superseded = QuoteDto(
            quoteId = "quote-v1-old",
            revisionId = "rev-quote-ready",
            reviewId = "review-quote-ready",
            versionNo = 1,
            status = "SUPERSEDED",
            totalVnd = 250_000L,
            prepayVnd = 100_000L,
            termsSnapshot = terms,
            lines = listOf(
                QuoteLineDto(1, "FARE", "Tiền vé 2 chỗ", 200_000L),
                QuoteLineDto(2, "SURCHARGE", "Phụ thu cao điểm Tết (demo)", 50_000L),
            ),
            acceptedAt = null,
            offeredAt = "2026-12-21T02:30:00Z",
        )
        val quoteV2Offered = QuoteDto(
            quoteId = "quote-v2-current",
            revisionId = "rev-quote-ready",
            reviewId = "review-quote-ready",
            versionNo = 2,
            status = "OFFERED",
            totalVnd = 280_000L,
            prepayVnd = 100_000L,
            termsSnapshot = terms,
            lines = listOf(
                QuoteLineDto(1, "FARE", "Tiền vé 2 chỗ", 200_000L),
                QuoteLineDto(2, "SURCHARGE", "Phụ thu cao điểm Tết (demo)", 50_000L),
                QuoteLineDto(3, "LUGGAGE", "Phí 3 kiện hành lý (demo)", 30_000L),
            ),
            acceptedAt = null,
            offeredAt = "2026-12-21T02:45:00Z",
        )

        val quoteIncomplete = QuoteDto(
            quoteId = "quote-incomplete-v1",
            revisionId = "rev-incomplete",
            reviewId = "review-incomplete",
            versionNo = 1,
            status = "OFFERED",
            totalVnd = null,
            prepayVnd = null,
            termsSnapshot = terms,
            lines = listOf(
                QuoteLineDto(1, "FARE", "Tiền vé 2 chỗ", 200_000L),
                QuoteLineDto(2, "SURCHARGE", "Phụ thu Tết (chưa chốt)", null),
            ),
            acceptedAt = null,
            offeredAt = "2026-12-21T02:50:00Z",
        )

        val pendingBooking = BookingDetailDto(
            bookingId = BOOKING_ID_PENDING,
            code = "VQ-20270204-D4E5F6",
            status = "PENDING_REVIEW",
            luggageStatus = "PENDING",
            quoteStatus = "NONE",
            confirmationCode = null,
            rowVersion = 1,
            trip = trip1.copy(code = "DEMO-TRIP-3", departureAt = "2027-02-04T01:00:00Z"),
            currentRevision = BookingRevisionDto(
                revisionId = "rev-pending-1",
                revisionNo = 1,
                policyId = DEMO_POLICY_ID_1,
                pickupStop = pickup,
                dropoffStop = dropoff,
                contactName = "Nguyễn Thị Hương",
                contactPhone = "0912345678",
                seatCount = 1,
                passengers = listOf(PassengerDto("pax-p1", 1, "Nguyễn Thị Hương", "ADULT", true)),
                luggageItems = listOf(LuggageItemDto("lug-p1", 1, 1, "Ba lô cá nhân")),
                submittedAt = "2026-12-21T02:00:00Z",
            ),
            latestReview = null,
            currentQuote = null,
            quoteHistory = emptyList(),
            moneySummary = MoneySummaryDto(),
            nextStepText = "Nhà xe đang xem xét yêu cầu và hành lý. Chưa phải vé và chưa giữ chỗ.",
            fetchedAt = fetchedIso,
        )

        val waitingCustomerComplete = BookingDetailDto(
            bookingId = BOOKING_ID_QUOTE_READY,
            code = "VQ-20270202-A1B2C3",
            status = "WAITING_CUSTOMER",
            luggageStatus = "PARTIAL",
            quoteStatus = "OFFERED",
            confirmationCode = null,
            rowVersion = 4,
            trip = trip1,
            currentRevision = BookingRevisionDto(
                revisionId = "rev-quote-ready",
                revisionNo = 1,
                policyId = DEMO_POLICY_ID_1,
                pickupStop = pickup,
                dropoffStop = dropoff,
                contactName = "Nguyễn Thị Hương",
                contactPhone = "0912345678",
                seatCount = 2,
                passengers = listOf(
                    PassengerDto("pax-1", 1, "Nguyễn Thị Hương", "ADULT", true),
                    PassengerDto("pax-2", 2, "Bé Minh", "CHILD_UNDER_6", false),
                    PassengerDto("pax-3", 3, "Bé An", "CHILD_6_11", false),
                ),
                luggageItems = listOf(luggage1, luggage2, luggage3),
                submittedAt = "2026-12-21T02:10:00Z",
            ),
            latestReview = BookingReviewDto(
                reviewId = "review-quote-ready",
                reviewNo = 1,
                revisionId = "rev-quote-ready",
                decision = "ACCEPTED",
                reason = "Nhận 3/5 kiện hành lý theo sức chứa khoang xe",
                luggageDecisions = listOf(
                    LuggageDecisionDto(luggage1.id, 2, "ACCEPTED", null),
                    LuggageDecisionDto(luggage2.id, 1, "PARTIAL", "Khoang gầm chỉ nhận tối đa 1 thùng xốp lớn"),
                    LuggageDecisionDto(luggage3.id, 0, "REJECTED", "Thùng quá cồng kềnh, vượt kích thước khoang"),
                ),
                createdAt = "2026-12-21T02:25:00Z",
            ),
            currentQuote = quoteV2Offered,
            quoteHistory = listOf(quoteV1Superseded),
            moneySummary = MoneySummaryDto(),
            nextStepText = "Xem kỹ báo giá v2 và chọn Đồng ý hoặc Yêu cầu điều chỉnh.",
            fetchedAt = fetchedIso,
        )

        val waitingCustomerIncomplete = BookingDetailDto(
            bookingId = BOOKING_ID_QUOTE_INCOMPLETE,
            code = "VQ-20270203-E7F8G9",
            status = "WAITING_CUSTOMER",
            luggageStatus = "ACCEPTED",
            quoteStatus = "OFFERED",
            confirmationCode = null,
            rowVersion = 3,
            trip = trip1.copy(departureAt = "2027-02-03T01:00:00Z"),
            currentRevision = BookingRevisionDto(
                revisionId = "rev-incomplete",
                revisionNo = 1,
                policyId = DEMO_POLICY_ID_1,
                pickupStop = pickup,
                dropoffStop = dropoff,
                contactName = "Nguyễn Thị Hương",
                contactPhone = "0912345678",
                seatCount = 2,
                passengers = listOf(
                    PassengerDto("pax-i1", 1, "Nguyễn Thị Hương", "ADULT", true),
                    PassengerDto("pax-i2", 2, "Trần Văn Bình", "ADULT", false),
                ),
                luggageItems = listOf(LuggageItemDto("lug-i1", 1, 2, "Vali cỡ vừa")),
                submittedAt = "2026-12-21T02:15:00Z",
            ),
            latestReview = BookingReviewDto(
                reviewId = "review-incomplete",
                reviewNo = 1,
                revisionId = "rev-incomplete",
                decision = "ACCEPTED",
                reason = null,
                luggageDecisions = listOf(LuggageDecisionDto("lug-i1", 2, "ACCEPTED", null)),
                createdAt = "2026-12-21T02:30:00Z",
            ),
            currentQuote = quoteIncomplete,
            quoteHistory = emptyList(),
            moneySummary = MoneySummaryDto(),
            nextStepText = "Báo giá còn khoản phí chưa xác định. Chưa thể bấm Đồng ý.",
            fetchedAt = fetchedIso,
        )

        val waitingConfirmation = BookingDetailDto(
            bookingId = BOOKING_ID_WAITING_CONFIRM,
            code = "VQ-20270205-H1J2K3",
            status = "WAITING_CONFIRMATION",
            luggageStatus = "ACCEPTED",
            quoteStatus = "ACCEPTED",
            confirmationCode = null,
            rowVersion = 5,
            trip = trip1.copy(departureAt = "2027-02-05T01:00:00Z"),
            currentRevision = BookingRevisionDto(
                revisionId = "rev-wc-1",
                revisionNo = 1,
                policyId = DEMO_POLICY_ID_1,
                pickupStop = pickup,
                dropoffStop = dropoff,
                contactName = "Nguyễn Thị Hương",
                contactPhone = "0912345678",
                seatCount = 2,
                passengers = listOf(
                    PassengerDto("pax-wc1", 1, "Nguyễn Thị Hương", "ADULT", true),
                    PassengerDto("pax-wc2", 2, "Nguyễn Văn An", "ADULT", false),
                ),
                luggageItems = emptyList(),
                submittedAt = "2026-12-20T09:00:00Z",
            ),
            latestReview = BookingReviewDto("revw-wc", 1, "rev-wc-1", "ACCEPTED", null, emptyList(), "2026-12-20T09:30:00Z"),
            currentQuote = quoteV1Superseded.copy(
                quoteId = "quote-wc-1",
                revisionId = "rev-wc-1",
                reviewId = "revw-wc",
                status = "OFFERED",
                acceptedAt = "2026-12-20T10:00:00Z",
            ),
            quoteHistory = emptyList(),
            moneySummary = MoneySummaryDto(dueVnd = 250_000L, netFundsVnd = 0L, remainingVnd = 250_000L, excessVnd = 0L),
            nextStepText = "Đã đồng ý báo giá. Chờ nhà xe xác nhận chỗ (chưa có mã vé).",
            fetchedAt = fetchedIso,
        )

        val confirmedBooking = BookingDetailDto(
            bookingId = BOOKING_ID_CONFIRMED,
            code = "VQ-20270206-L4M5N6",
            status = "CONFIRMED",
            luggageStatus = "ACCEPTED",
            quoteStatus = "ACCEPTED",
            confirmationCode = "VQ-CONF-8821",
            rowVersion = 6,
            trip = trip1.copy(departureAt = "2027-02-06T01:00:00Z"),
            currentRevision = BookingRevisionDto(
                revisionId = "rev-conf-1",
                revisionNo = 1,
                policyId = DEMO_POLICY_ID_1,
                pickupStop = pickup,
                dropoffStop = dropoff,
                contactName = "Nguyễn Thị Hương",
                contactPhone = "0912345678",
                seatCount = 2,
                passengers = listOf(
                    PassengerDto("pax-c1", 1, "Nguyễn Thị Hương", "ADULT", true),
                    PassengerDto("pax-c2", 2, "Nguyễn Văn An", "ADULT", false),
                ),
                luggageItems = listOf(LuggageItemDto("lug-c1", 1, 1, "Vali xách tay")),
                submittedAt = "2026-12-19T08:00:00Z",
            ),
            latestReview = BookingReviewDto("revw-conf", 1, "rev-conf-1", "ACCEPTED", null, listOf(LuggageDecisionDto("lug-c1", 1, "ACCEPTED", null)), "2026-12-19T08:20:00Z"),
            currentQuote = quoteV1Superseded.copy(
                quoteId = "quote-conf-1",
                revisionId = "rev-conf-1",
                reviewId = "revw-conf",
                status = "OFFERED",
                acceptedAt = "2026-12-19T09:00:00Z",
            ),
            quoteHistory = emptyList(),
            moneySummary = MoneySummaryDto(dueVnd = 250_000L, netFundsVnd = 0L, remainingVnd = 250_000L, excessVnd = 0L),
            nextStepText = "Chỗ đã xác nhận (mã VQ-CONF-8821). Còn phải trả khi lên xe: 250.000 đ.",
            fetchedAt = fetchedIso,
        )

        val completedBooking = confirmedBooking.copy(
            bookingId = BOOKING_ID_COMPLETED,
            code = "VQ-20270120-P7Q8R9",
            status = "COMPLETED",
            confirmationCode = "VQ-CONF-7701",
            trip = trip1.copy(departureAt = "2027-01-20T01:00:00Z", tripStatus = "COMPLETED"),
            moneySummary = MoneySummaryDto(dueVnd = 250_000L, netFundsVnd = 250_000L, remainingVnd = 0L, excessVnd = 0L),
            nextStepText = "Chuyến đi đã hoàn tất.",
        )

        val cancelledBooking = pendingBooking.copy(
            bookingId = BOOKING_ID_CANCELLED,
            code = "VQ-20270125-S1T2U3",
            status = "CANCELLED",
            luggageStatus = "NO_LUGGAGE",
            quoteStatus = "WITHDRAWN",
            nextStepText = "Yêu cầu đã hủy.",
        )

        return listOf(
            waitingCustomerComplete,
            pendingBooking,
            waitingCustomerIncomplete,
            waitingConfirmation,
            confirmedBooking,
            completedBooking,
            cancelledBooking,
        )
    }

    companion object {
        const val DEFAULT_FETCHED_AT_MILLIS = 1_797_822_900_000L
        const val DEMO_TRIP_ID_1 = "50000000-0000-0000-0000-000000000001"
        const val DEMO_POLICY_ID_1 = "51000000-0000-0000-0000-000000000001"
        const val DEMO_PICKUP_STOP_ID = "52000000-0000-0000-0000-000000000001"
        const val DEMO_DROPOFF_STOP_ID = "53000000-0000-0000-0000-000000000001"

        const val BOOKING_ID_PENDING = "booking-pending-1"
        const val BOOKING_ID_QUOTE_READY = "booking-quote-ready"
        const val BOOKING_ID_QUOTE_INCOMPLETE = "booking-quote-incomplete"
        const val BOOKING_ID_WAITING_CONFIRM = "booking-waiting-confirm"
        const val BOOKING_ID_CONFIRMED = "booking-confirmed"
        const val BOOKING_ID_COMPLETED = "booking-completed"
        const val BOOKING_ID_CANCELLED = "booking-cancelled"

        private val ACTIVE_BUCKET_STATUSES = setOf(
            "PENDING_REVIEW",
            "NEEDS_EDIT",
            "WAITING_CUSTOMER",
            "WAITING_CONFIRMATION",
        )
        private val HISTORY_BUCKET_STATUSES = setOf("REJECTED", "CANCELLED", "COMPLETED")
        private val EDITABLE_STATUSES = ACTIVE_BUCKET_STATUSES
    }
}
