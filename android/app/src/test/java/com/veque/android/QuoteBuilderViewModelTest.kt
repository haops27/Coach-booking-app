package com.veque.android

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.BookingReviewDto
import com.veque.android.feature.booking.BookingRevisionDto
import com.veque.android.feature.booking.BookingTripSnapshotDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PassengerDto
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.booking.QuoteDto
import com.veque.android.feature.booking.QuoteLineDto
import com.veque.android.feature.staff_requests.CreateQuoteRequest
import com.veque.android.feature.staff_requests.QuoteBuilderUiState
import com.veque.android.feature.staff_requests.QuoteBuilderViewModel
import com.veque.android.feature.staff_requests.StaffBookingDetailDto
import com.veque.android.feature.staff_requests.StaffBookingsResponse
import com.veque.android.feature.staff_requests.StaffRequestGateway
import com.veque.android.feature.staff_requests.SubmitReviewRequest
import com.veque.android.feature.staff_trips.StaffTripDetailDto
import com.veque.android.feature.staff_trips.StaffTripGateway
import com.veque.android.feature.staff_trips.StaffTripsResponse
import com.veque.android.feature.trips.TripOperatorDto
import com.veque.android.feature.trips.TripPolicyDto
import com.veque.android.feature.trips.TripStopDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class QuoteTestStaffGateway(
    var detailProvider: suspend (String) -> ApiResult<StaffBookingDetailDto>,
) : StaffRequestGateway {
    var createQuoteHandler: suspend (String, CreateQuoteRequest) -> OperationOutcome<StaffBookingDetailDto> =
        { _, _ -> OperationOutcome.Failed(AppError.ServerFailure("not configured"), "q-key") }
    var lastQuoteRequest: CreateQuoteRequest? = null

    override suspend fun listBookings(tripId: String?, status: String?, query: String?): ApiResult<StaffBookingsResponse> =
        ApiResult.Success(StaffBookingsResponse("2026-12-22T04:00:00Z", emptyList()))

    override suspend fun getBookingDetail(bookingId: String): ApiResult<StaffBookingDetailDto> =
        detailProvider(bookingId)

    override suspend fun submitReview(bookingId: String, request: SubmitReviewRequest): OperationOutcome<StaffBookingDetailDto> =
        OperationOutcome.Failed(AppError.ServerFailure("unused"), "r-key")

    override suspend fun createQuote(bookingId: String, request: CreateQuoteRequest): OperationOutcome<StaffBookingDetailDto> {
        lastQuoteRequest = request
        return createQuoteHandler(bookingId, request)
    }
}

private class QuoteTestStaffTripGateway(
    private val baseFareVnd: Long = 625_000L,
) : StaffTripGateway {
    override suspend fun listTrips(status: String?): ApiResult<StaffTripsResponse> =
        ApiResult.Success(StaffTripsResponse("2026-12-22T04:00:00Z", emptyList()))

    override suspend fun getTripDetail(tripId: String): ApiResult<StaffTripDetailDto> =
        ApiResult.Success(
            StaffTripDetailDto(
                tripId = tripId,
                code = "DEMO-TRIP-1",
                operator = TripOperatorDto("op-1", "Nhà xe A", "0000000011"),
                originName = "TP Hồ Chí Minh",
                destinationName = "Nghệ An",
                departureAt = "2027-02-02T01:00:00Z",
                baseFareVnd = baseFareVnd,
                sellableCapacity = 40,
                confirmedSeats = 12,
                availableSeats = 28,
                status = "OPEN",
                rowVersion = 1,
                accessScope = "ALL_TRIPS",
                policy = TripPolicyDto(
                    id = "pol-1",
                    versionNo = 1,
                    childRules = "DEMO",
                    luggageRules = "DEMO",
                    changeCancelRules = "DEMO: nhân viên xem xét",
                    allowCashOnBoard = true,
                    allowBankTransfer = true,
                    prepayRequired = false,
                ),
                myPermissions = StaffPermissionsDto(canReview = true),
                fetchedAt = "2026-12-22T04:00:00Z",
            ),
        )
}

@OptIn(ExperimentalCoroutinesApi::class)
class QuoteBuilderViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleDetail(
        bookingId: String = "b-1",
        rowVersion: Int = 2,
        canReview: Boolean = true,
        hasAcceptedReview: Boolean = true,
        seatCount: Int = 2,
        currentQuote: QuoteDto? = null,
        quoteHistory: List<QuoteDto> = emptyList(),
    ) = StaffBookingDetailDto(
        bookingId = bookingId,
        code = "VQ-20270202-001",
        status = "PENDING_REVIEW",
        luggageStatus = "ACCEPTED",
        quoteStatus = "NONE",
        rowVersion = rowVersion,
        trip = BookingTripSnapshotDto(
            tripId = "trip-1",
            code = "DEMO-TRIP-1",
            operatorName = "Nhà xe A",
            operatorPhone = "0000000011",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            tripStatus = "OPEN",
            policyId = "pol-1",
            childRules = "DEMO",
            luggageRules = "DEMO",
            changeCancelRules = "DEMO: nhân viên xem xét",
        ),
        tripConfirmedSeats = 12,
        tripSellableCapacity = 40,
        myPermissions = StaffPermissionsDto(canReview = canReview),
        currentRevision = BookingRevisionDto(
            revisionId = "rev-1",
            revisionNo = 1,
            policyId = "pol-1",
            pickupStop = TripStopDto("s1", 1, "Bến xe Miền Đông", "TP Thủ Đức", true, false),
            dropoffStop = TripStopDto("s2", 2, "Bến xe Bắc Vinh", "TP Vinh", false, true),
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            seatCount = seatCount,
            passengers = listOf(PassengerDto("p1", 1, "Nguyễn Thị Hương", "ADULT", true)),
            submittedAt = "2026-12-22T03:00:00Z",
        ),
        latestReview = if (hasAcceptedReview) {
            BookingReviewDto("rv-1", 1, "rev-1", "ACCEPTED", null, emptyList(), "2026-12-22T03:10:00Z")
        } else {
            null
        },
        currentQuote = currentQuote,
        quoteHistory = quoteHistory,
        moneySummary = MoneySummaryDto(),
        fetchedAt = "2026-12-22T04:00:00Z",
    )

    @Test
    fun calculatesExactLongVndTotalsAndRemainingWithoutFloat() = runTest {
        val gateway = QuoteTestStaffGateway { ApiResult.Success(sampleDetail()) }
        val vm = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(baseFareVnd = 625_000L),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )

        vm.load("b-1")
        advanceUntilIdle()

        // Suggested FARE = 625_000L * 2 = 1_250_000L
        assertEquals(1_250_000L, vm.state.value.lines.first().amountVnd)

        vm.addLine(QuoteBuilderViewModel.KIND_SURCHARGE)
        vm.addLine(QuoteBuilderViewModel.KIND_LUGGAGE)
        val lines = vm.state.value.lines
        vm.updateLineAmount(lines[1].localId, "75500")
        vm.updateLineAmount(lines[2].localId, "120000")
        vm.onPrepayChange("350000")

        assertFalse(vm.state.value.hasUnknownLine)
        assertEquals(1_445_500L, vm.state.value.previewTotalVnd)
        assertEquals(350_000L, vm.state.value.prepayVnd)
        assertEquals(1_095_500L, vm.state.value.previewRemainingVnd)
    }

    @Test
    fun allowsSavingDraftWithNullLineAmountWithoutReplacingWithZero() = runTest {
        val detail = sampleDetail()
        val gateway = QuoteTestStaffGateway { ApiResult.Success(detail) }
        gateway.createQuoteHandler = { _, _ -> OperationOutcome.Succeeded(detail, "draft-key") }
        val vm = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(baseFareVnd = 100_000L),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )

        vm.load("b-1")
        advanceUntilIdle()

        vm.addLine(QuoteBuilderViewModel.KIND_SURCHARGE)
        // Leave surcharge blank -> amountVnd must be null
        assertTrue(vm.state.value.hasUnknownLine)
        assertNull(vm.state.value.previewTotalVnd)
        assertTrue(vm.state.value.canSaveDraft)
        assertFalse(vm.state.value.canSendOffer)

        assertTrue(vm.saveDraft())
        advanceUntilIdle()

        val sent = gateway.lastQuoteRequest
        assertNotNull(sent)
        assertEquals(QuoteBuilderViewModel.MODE_DRAFT, sent!!.mode)
        assertEquals(200_000L, sent.lines[0].amountVnd)
        assertNull(sent.lines[1].amountVnd)
        assertNull(sent.prepayVnd)
        assertTrue(vm.state.value.savedNavigationEvent)
    }

    @Test
    fun blocksOfferedQuoteForMissingReviewNullLineNullPrepayAndOverPrepay() = runTest {
        // Case 1: Missing ACCEPTED review
        val noReviewGateway = QuoteTestStaffGateway { ApiResult.Success(sampleDetail(hasAcceptedReview = false)) }
        val vmNoReview = QuoteBuilderViewModel(
            requestGateway = noReviewGateway,
            tripGateway = QuoteTestStaffTripGateway(baseFareVnd = 100_000L),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )
        vmNoReview.load("b-1")
        advanceUntilIdle()
        vmNoReview.onPrepayChange("50000")
        assertFalse(vmNoReview.state.value.canSendOffer)
        assertTrue(vmNoReview.state.value.offerDisabledReason.orEmpty().contains("ACCEPTED"))

        // Case 2..4: Review ACCEPTED present
        val gateway = QuoteTestStaffGateway { ApiResult.Success(sampleDetail(hasAcceptedReview = true)) }
        val vm = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(baseFareVnd = 100_000L),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )
        vm.load("b-1")
        advanceUntilIdle()

        // Blank prepay -> blocked
        assertFalse(vm.state.value.canSendOffer)
        assertNotNull(vm.state.value.offerDisabledReason)

        // Blank surcharge line -> blocked
        vm.onPrepayChange("50000")
        vm.addLine(QuoteBuilderViewModel.KIND_SURCHARGE)
        assertFalse(vm.state.value.canSendOffer)
        assertTrue(vm.state.value.offerDisabledReason.orEmpty().contains("chưa xác định"))

        // Fill surcharge (200_000 + 50_000 = 250_000) then set prepay > total -> blocked
        val surchargeId = vm.state.value.lines[1].localId
        vm.updateLineAmount(surchargeId, "50000")
        vm.onPrepayChange("300000")
        assertTrue(vm.state.value.isPrepayOutOfRange)
        assertFalse(vm.state.value.canSendOffer)
        assertNull(vm.state.value.previewRemainingVnd)

        // Valid prepay <= total -> allowed
        vm.onPrepayChange("100000")
        assertTrue(vm.state.value.canSendOffer)
        assertNull(vm.state.value.offerDisabledReason)
        assertEquals(150_000L, vm.state.value.previewRemainingVnd)
    }

    @Test
    fun versionConflictReloadsLatestDetailAndPreservesConflictMessage() = runTest {
        var detailCalls = 0
        val gateway = QuoteTestStaffGateway {
            detailCalls++
            ApiResult.Success(sampleDetail(rowVersion = if (detailCalls == 1) 2 else 3))
        }
        val conflictMsg = "Đơn đã thay đổi phiên bản. Vui lòng kiểm tra trước khi gửi báo giá."
        gateway.createQuoteHandler = { _, _ ->
            OperationOutcome.Failed(AppError.VersionConflict(conflictMsg, "VERSION_CONFLICT"), "k-conf")
        }
        val vm = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(baseFareVnd = 100_000L),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )

        vm.load("b-1")
        advanceUntilIdle()
        vm.onPrepayChange("100000")
        assertTrue(vm.sendOffer())
        advanceUntilIdle()

        assertEquals(2, detailCalls)
        assertEquals(3, vm.state.value.detail?.rowVersion)
        assertEquals(conflictMsg, vm.state.value.actionError)
        assertEquals(SendState.FAILED, vm.state.value.sendState)
    }

    @Test
    fun unknownCreateQuoteIsolatesByBookingIdAndForbiddenClearsRam() = runTest {
        val pendingB1 = PendingOperationEntity(
            ownerAuthSubject = "demo-staff-1",
            clientKey = "quote-key-1",
            operationType = QuoteBuilderViewModel.OP_CREATE_QUOTE,
            payloadHash = "h1",
            payloadJson = PendingOperationMatcher.bookingPayloadJson("b-1"),
            sendState = SendState.UNKNOWN.name,
            lastAttemptAt = 1_797_822_900_000L,
        )
        var returnForbidden = false
        val gateway = QuoteTestStaffGateway { id ->
            if (returnForbidden) ApiResult.Failure(AppError.Forbidden("Quyền đã bị thu hồi."))
            else ApiResult.Success(sampleDetail(bookingId = id))
        }

        // Booking #2 is NOT locked by b-1's UNKNOWN quote op
        val vmB2 = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(),
            listPendingOps = { listOf(pendingB1) },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )
        vmB2.load("b-2")
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vmB2.state.value.sendState)
        assertNull(vmB2.state.value.pendingOperation)

        // Booking #1 IS locked
        val vmB1 = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(),
            listPendingOps = { listOf(pendingB1) },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )
        vmB1.load("b-1")
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vmB1.state.value.sendState)
        assertEquals("quote-key-1", vmB1.state.value.pendingOperation?.clientKey)
        assertFalse(vmB1.state.value.canSaveDraft)
        assertFalse(vmB1.state.value.canSendOffer)

        // 403 FORBIDDEN clears detail & lines in RAM
        returnForbidden = true
        vmB2.load("b-2")
        advanceUntilIdle()
        assertTrue(vmB2.state.value.permissionRevoked)
        assertNull(vmB2.state.value.detail)
        assertTrue(vmB2.state.value.lines.isEmpty())
    }

    @Test
    fun canSaveDraftIsFalseWithoutAcceptedReviewForCurrentRevision() = runTest {
        val gateway = QuoteTestStaffGateway { ApiResult.Success(sampleDetail(hasAcceptedReview = false)) }
        val vm = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(baseFareVnd = 100_000L),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )

        vm.load("b-1")
        advanceUntilIdle()

        assertFalse(vm.state.value.hasAcceptedReviewForCurrentRevision)
        assertFalse(vm.state.value.canSaveDraft)
        assertFalse(vm.saveDraft())
        assertNull(gateway.lastQuoteRequest)
    }

    @Test
    fun prefillsFromHighestDraftVersionOrFallsBackToOfferedOnSameRevision() = runTest {
        val draftV1Terms = JsonObject(
            mapOf(
                "paymentMethods" to JsonArray(listOf(JsonPrimitive("CASH"))),
                "payeeName" to JsonPrimitive("Nháp cũ"),
            ),
        )
        val draftV3Terms = JsonObject(
            mapOf(
                "paymentMethods" to JsonArray(listOf(JsonPrimitive("BANK_TRANSFER"))),
                "payeeName" to JsonPrimitive("Nhà xe Draft v3"),
                "payeeAccount" to JsonPrimitive("ACC-DRAFT-3"),
                "changeCancelSummary" to JsonPrimitive("Điều khoản draft v3"),
            ),
        )
        val draftV1 = QuoteDto(
            quoteId = "q-d1",
            revisionId = "rev-1",
            reviewId = "rv-1",
            versionNo = 1,
            status = QuoteBuilderViewModel.MODE_DRAFT,
            prepayVnd = 50_000L,
            termsSnapshot = draftV1Terms,
            lines = listOf(QuoteLineDto(1, QuoteBuilderViewModel.KIND_FARE, "Vé v1", 100_000L)),
        )
        val draftV3 = QuoteDto(
            quoteId = "q-d3",
            revisionId = "rev-1",
            reviewId = "rv-1",
            versionNo = 3,
            status = QuoteBuilderViewModel.MODE_DRAFT,
            prepayVnd = 120_000L,
            termsSnapshot = draftV3Terms,
            lines = listOf(
                QuoteLineDto(1, QuoteBuilderViewModel.KIND_FARE, "Vé v3", 220_000L),
                QuoteLineDto(2, QuoteBuilderViewModel.KIND_SURCHARGE, "Phụ thu v3", null),
            ),
        )
        val offeredV2Terms = JsonObject(
            mapOf(
                "paymentMethods" to JsonArray(listOf(JsonPrimitive("CASH"), JsonPrimitive("BANK_TRANSFER"))),
                "payeeName" to JsonPrimitive("Nhà xe Offered v2"),
                "payeeAccount" to JsonPrimitive("ACC-OFFER-2"),
                "changeCancelSummary" to JsonPrimitive("Điều khoản offered v2"),
            ),
        )
        val offeredV2 = QuoteDto(
            quoteId = "q-o2",
            revisionId = "rev-1",
            reviewId = "rv-1",
            versionNo = 2,
            status = QuoteBuilderViewModel.MODE_OFFERED,
            totalVnd = 280_000L,
            prepayVnd = 90_000L,
            termsSnapshot = offeredV2Terms,
            lines = listOf(
                QuoteLineDto(1, QuoteBuilderViewModel.KIND_FARE, "Vé offered", 200_000L),
                QuoteLineDto(2, QuoteBuilderViewModel.KIND_LUGGAGE, "Hành lý offered", 80_000L),
            ),
        )

        // 1. Prefers highest versionNo DRAFT (v3) over DRAFT v1 and OFFERED v2
        val draftGateway = QuoteTestStaffGateway {
            ApiResult.Success(sampleDetail(currentQuote = offeredV2, quoteHistory = listOf(draftV1, draftV3)))
        }
        val vmDraft = QuoteBuilderViewModel(
            requestGateway = draftGateway,
            tripGateway = QuoteTestStaffTripGateway(),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )
        vmDraft.load("b-1")
        advanceUntilIdle()

        assertEquals(3, vmDraft.state.value.loadedFromDraftVersion)
        assertEquals(listOf("Vé v3", "Phụ thu v3"), vmDraft.state.value.lines.map { it.description })
        assertEquals("120000", vmDraft.state.value.prepayText)
        assertFalse(vmDraft.state.value.allowCashOnBoard)
        assertTrue(vmDraft.state.value.allowBankTransfer)
        assertEquals("Nhà xe Draft v3", vmDraft.state.value.payeeName)
        assertEquals("ACC-DRAFT-3", vmDraft.state.value.payeeAccount)
        assertEquals("Điều khoản draft v3", vmDraft.state.value.changeCancelSummary)

        // 2. Falls back to OFFERED on same revisionId when no DRAFT exists
        val offeredGateway = QuoteTestStaffGateway {
            ApiResult.Success(sampleDetail(currentQuote = offeredV2, quoteHistory = emptyList()))
        }
        val vmOffered = QuoteBuilderViewModel(
            requestGateway = offeredGateway,
            tripGateway = QuoteTestStaffTripGateway(),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )
        vmOffered.load("b-1")
        advanceUntilIdle()

        assertNull(vmOffered.state.value.loadedFromDraftVersion)
        assertEquals(listOf("Vé offered", "Hành lý offered"), vmOffered.state.value.lines.map { it.description })
        assertEquals("90000", vmOffered.state.value.prepayText)
        assertTrue(vmOffered.state.value.allowCashOnBoard)
        assertTrue(vmOffered.state.value.allowBankTransfer)
        assertEquals("Nhà xe Offered v2", vmOffered.state.value.payeeName)
        assertEquals("ACC-OFFER-2", vmOffered.state.value.payeeAccount)
        assertEquals("Điều khoản offered v2", vmOffered.state.value.changeCancelSummary)
    }

    @Test
    fun validationMapsKindErrorClearsOnUpdateAndRemoveJoinsUnmappedAndUsesSubmittedSnapshot() = runTest {
        val gate = CompletableDeferred<OperationOutcome<StaffBookingDetailDto>>()
        val gateway = QuoteTestStaffGateway { ApiResult.Success(sampleDetail()) }
        gateway.createQuoteHandler = { _, _ -> gate.await() }
        val vm = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(baseFareVnd = 100_000L),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )

        vm.load("b-1")
        advanceUntilIdle()
        vm.addLine(QuoteBuilderViewModel.KIND_SURCHARGE)
        val line0Id = vm.state.value.lines[0].localId
        val line1Id = vm.state.value.lines[1].localId
        vm.updateLineAmount(line1Id, "50000")
        vm.onPrepayChange("100000")

        assertTrue(vm.sendOffer())
        runCurrent()

        // Mutate state while request is in flight: add a third line so live indices/list differ
        vm.addLine(QuoteBuilderViewModel.KIND_LUGGAGE)

        gate.complete(
            OperationOutcome.Failed(
                AppError.Validation(
                    message = "Lỗi kiểm tra dữ liệu.",
                    fields = linkedMapOf(
                        "lines[0].kind" to "Loại dòng 0 không hợp lệ.",
                        "lines[1].kind" to "Loại dòng 1 không hợp lệ.",
                        "termsSnapshot" to "Điều khoản không được để trống.",
                        "lines[9].amountVnd" to "Chỉ số dòng vượt phạm vi.",
                    ),
                ),
                "val-key",
            ),
        )
        advanceUntilIdle()

        assertEquals(SendState.FAILED, vm.state.value.sendState)
        assertEquals("Loại dòng 0 không hợp lệ.", vm.state.value.lineErrors[QuoteBuilderViewModel.kindErrorKey(line0Id)])
        assertEquals("Loại dòng 1 không hợp lệ.", vm.state.value.lineErrors[QuoteBuilderViewModel.kindErrorKey(line1Id)])
        assertEquals("Điều khoản không được để trống.\nChỉ số dòng vượt phạm vi.", vm.state.value.actionError)

        // updateLineKind clears kindErrorKey
        vm.updateLineKind(line0Id, QuoteBuilderViewModel.KIND_FARE)
        assertNull(vm.state.value.lineErrors[QuoteBuilderViewModel.kindErrorKey(line0Id)])

        // removeLine clears kindErrorKey
        vm.removeLine(line1Id)
        assertNull(vm.state.value.lineErrors[QuoteBuilderViewModel.kindErrorKey(line1Id)])
    }

    @Test
    fun versionConflictWithNonVersionConflictCodeDoesNotReload() = runTest {
        var detailCalls = 0
        val gateway = QuoteTestStaffGateway {
            detailCalls++
            ApiResult.Success(sampleDetail(rowVersion = 2))
        }
        val keyConflictMsg = "Mã thao tác đã dùng cho nội dung khác."
        gateway.createQuoteHandler = { _, _ ->
            OperationOutcome.Failed(AppError.VersionConflict(keyConflictMsg, "KEY_PAYLOAD_CONFLICT"), "k-payload")
        }
        val vm = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(baseFareVnd = 100_000L),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )

        vm.load("b-1")
        advanceUntilIdle()
        vm.onPrepayChange("100000")
        assertTrue(vm.sendOffer())
        advanceUntilIdle()

        assertEquals(1, detailCalls)
        assertEquals(SendState.FAILED, vm.state.value.sendState)
        assertEquals(keyConflictMsg, vm.state.value.actionError)
    }

    @Test
    fun clearForSessionChangeCancelsInFlightLoadJob() = runTest {
        val gate = CompletableDeferred<ApiResult<StaffBookingDetailDto>>()
        val gateway = QuoteTestStaffGateway { gate.await() }
        val vm = QuoteBuilderViewModel(
            requestGateway = gateway,
            tripGateway = QuoteTestStaffTripGateway(),
            listPendingOps = { emptyList() },
            reconcilePendingOp = { OperationOutcome.Succeeded(null, it.clientKey) },
        )

        vm.load("b-1")
        runCurrent()
        assertTrue(vm.state.value.loading)

        vm.clearForSessionChange()
        gate.complete(ApiResult.Success(sampleDetail(bookingId = "b-1")))
        advanceUntilIdle()

        assertEquals(QuoteBuilderUiState(), vm.state.value)
        assertNull(vm.state.value.detail)
    }
}
