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
import com.veque.android.feature.booking.LuggageItemDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PassengerDto
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.booking.QuoteDto
import com.veque.android.feature.payments.ConfirmationChecklistDto
import com.veque.android.feature.staff_finance.FakeStaffFinanceGateway
import com.veque.android.feature.staff_finance.StaffFinanceViewModel
import com.veque.android.feature.staff_requests.CreateQuoteRequest
import com.veque.android.feature.staff_requests.FakeStaffSeatConfirmGateway
import com.veque.android.feature.staff_requests.StaffBookingDetailDto
import com.veque.android.feature.staff_requests.StaffBookingsResponse
import com.veque.android.feature.staff_requests.StaffRequestDetailUiState
import com.veque.android.feature.staff_requests.StaffRequestDetailViewModel
import com.veque.android.feature.staff_requests.StaffRequestGateway
import com.veque.android.feature.staff_requests.SubmitReviewRequest
import com.veque.android.feature.trips.TripStopDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class DetailTestStaffGateway(
    var detailProvider: (String) -> ApiResult<StaffBookingDetailDto>,
) : StaffRequestGateway {
    var submitReviewHandler: (String, SubmitReviewRequest) -> OperationOutcome<StaffBookingDetailDto> =
        { _, _ -> OperationOutcome.Failed(AppError.ServerFailure("not configured"), "k1") }
    var lastSubmittedReview: SubmitReviewRequest? = null

    override suspend fun listBookings(tripId: String?, status: String?, query: String?): ApiResult<StaffBookingsResponse> =
        ApiResult.Success(StaffBookingsResponse("2026-12-22T04:00:00Z", emptyList()))

    override suspend fun getBookingDetail(bookingId: String): ApiResult<StaffBookingDetailDto> =
        detailProvider(bookingId)

    override suspend fun submitReview(bookingId: String, request: SubmitReviewRequest): OperationOutcome<StaffBookingDetailDto> {
        lastSubmittedReview = request
        return submitReviewHandler(bookingId, request)
    }

    override suspend fun createQuote(bookingId: String, request: CreateQuoteRequest): OperationOutcome<StaffBookingDetailDto> =
        OperationOutcome.Failed(AppError.ServerFailure("unused"), "k2")
}

@OptIn(ExperimentalCoroutinesApi::class)
class StaffRequestDetailViewModelTest {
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
        status: String = "PENDING_REVIEW",
        canReview: Boolean = true,
        rowVersion: Int = 1,
        latestReview: BookingReviewDto? = null,
        luggageItems: List<LuggageItemDto> = listOf(
            LuggageItemDto("lug-1", 1, 2, "Vali quần áo"),
            LuggageItemDto("lug-2", 2, 3, "Thùng xốp đặc sản"),
            LuggageItemDto("lug-3", 3, 1, "Thùng quà cồng kềnh"),
        ),
    ) = StaffBookingDetailDto(
        bookingId = bookingId,
        code = "VQ-20270202-001",
        status = status,
        luggageStatus = if (luggageItems.isEmpty()) "NO_LUGGAGE" else "PENDING",
        quoteStatus = "NONE",
        confirmationCode = null,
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
            childRules = "DEMO: mỗi người 1 chỗ",
            luggageRules = "DEMO: kiểm tra khoang",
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
            seatCount = 2,
            passengers = listOf(PassengerDto("p1", 1, "Nguyễn Thị Hương", "ADULT", true)),
            luggageItems = luggageItems,
            submittedAt = "2026-12-22T03:00:00Z",
        ),
        latestReview = latestReview,
        moneySummary = MoneySummaryDto(),
        fetchedAt = "2026-12-22T04:00:00Z",
    )

    @Test
    fun locksReviewAndQuoteButtonsWhenCanReviewIsFalse() = runTest {
        val gateway = DetailTestStaffGateway { ApiResult.Success(sampleDetail(canReview = false)) }
        val vm = StaffRequestDetailViewModel(gateway, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) })

        vm.load("b-1")
        advanceUntilIdle()

        assertFalse(vm.state.value.canOpenReview)
        assertFalse(vm.state.value.canOpenQuote)
        vm.openReviewDialog()
        assertFalse(vm.state.value.reviewDialog.visible)
    }

    @Test
    fun validatesReasonAndAllLuggageDecisionsBeforeSubmit() = runTest {
        val detail = sampleDetail()
        val gateway = DetailTestStaffGateway { ApiResult.Success(detail) }
        gateway.submitReviewHandler = { _, _ -> OperationOutcome.Succeeded(detail.copy(rowVersion = 2), "k-ok") }
        val vm = StaffRequestDetailViewModel(gateway, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) })

        vm.load("b-1")
        advanceUntilIdle()
        vm.openReviewDialog()
        assertTrue(vm.state.value.reviewDialog.visible)

        // NEEDS_EDIT requires reason 2..500
        vm.selectOverallDecision("NEEDS_EDIT")
        vm.onReviewReasonChange("a")
        assertFalse(vm.submitReview())
        assertNotNull(vm.state.value.reviewDialog.reasonError)
        assertTrue(vm.state.value.reviewDialog.visible)

        // PARTIAL requires 0 < accepted < total and note 2..300; REJECTED requires note 2..300
        vm.selectOverallDecision("ACCEPTED")
        vm.selectLuggageDecision("lug-2", "PARTIAL")
        vm.onLuggageAcceptedPiecesChange("lug-2", "3") // invalid: == totalPieces
        vm.onLuggageNoteChange("lug-2", "x") // invalid: < 2 chars
        vm.selectLuggageDecision("lug-3", "REJECTED")
        vm.onLuggageNoteChange("lug-3", "") // invalid: empty
        assertFalse(vm.submitReview())
        assertNotNull(vm.state.value.reviewDialog.luggageErrors[StaffRequestDetailViewModel.piecesErrorKey("lug-2")])
        assertNotNull(vm.state.value.reviewDialog.luggageErrors[StaffRequestDetailViewModel.noteErrorKey("lug-2")])
        assertNotNull(vm.state.value.reviewDialog.luggageErrors[StaffRequestDetailViewModel.noteErrorKey("lug-3")])

        // Fix all fields -> submit succeeds with 100% luggage coverage
        vm.onLuggageAcceptedPiecesChange("lug-2", "2")
        vm.onLuggageNoteChange("lug-2", "Khoang gầm chỉ nhận 2 thùng xốp.")
        vm.onLuggageNoteChange("lug-3", "Thùng quá cồng kềnh.")
        assertTrue(vm.submitReview())
        advanceUntilIdle()

        val req = gateway.lastSubmittedReview
        assertNotNull(req)
        assertEquals(3, req!!.luggageDecisions.size)
        assertEquals(2, req.luggageDecisions.first { it.luggageItemId == "lug-1" }.acceptedPieces)
        assertEquals(2, req.luggageDecisions.first { it.luggageItemId == "lug-2" }.acceptedPieces)
        assertEquals(0, req.luggageDecisions.first { it.luggageItemId == "lug-3" }.acceptedPieces)
        assertEquals(SendState.SYNCED, vm.state.value.sendState)
    }

    @Test
    fun allowsReviewWithEmptyLuggageList() = runTest {
        val detail = sampleDetail(luggageItems = emptyList())
        val gateway = DetailTestStaffGateway { ApiResult.Success(detail) }
        gateway.submitReviewHandler = { _, _ -> OperationOutcome.Succeeded(detail.copy(rowVersion = 2), "k-empty") }
        val vm = StaffRequestDetailViewModel(gateway, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) })

        vm.load("b-1")
        advanceUntilIdle()
        vm.openReviewDialog()
        assertTrue(vm.submitReview())
        advanceUntilIdle()

        assertTrue(gateway.lastSubmittedReview!!.luggageDecisions.isEmpty())
        assertEquals(SendState.SYNCED, vm.state.value.sendState)
    }

    @Test
    fun versionConflictReloadsLatestDetailAndPreservesActionError() = runTest {
        var calls = 0
        val gateway = DetailTestStaffGateway {
            calls++
            ApiResult.Success(sampleDetail(rowVersion = if (calls == 1) 1 else 2, luggageItems = emptyList()))
        }
        val conflictMsg = "Đơn vừa được khách cập nhật phiên bản mới."
        gateway.submitReviewHandler = { _, _ ->
            OperationOutcome.Failed(AppError.VersionConflict(conflictMsg, "VERSION_CONFLICT"), "k-conf")
        }
        val vm = StaffRequestDetailViewModel(gateway, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) })

        vm.load("b-1")
        advanceUntilIdle()
        assertEquals(1, vm.state.value.detail?.rowVersion)

        vm.openReviewDialog()
        assertTrue(vm.submitReview())
        advanceUntilIdle()

        assertEquals(2, calls)
        assertEquals(2, vm.state.value.detail?.rowVersion)
        assertEquals(conflictMsg, vm.state.value.actionError)
        assertEquals(SendState.FAILED, vm.state.value.sendState)
    }

    @Test
    fun unknownPendingReviewLocksOnlyMatchingBookingAndForbiddenClearsRam() = runTest {
        val pendingForB1 = PendingOperationEntity(
            ownerAuthSubject = "demo-staff-1",
            clientKey = "review-key-1",
            operationType = StaffRequestDetailViewModel.OP_REVIEW_BOOKING,
            payloadHash = "h1",
            payloadJson = PendingOperationMatcher.bookingPayloadJson("b-1"),
            sendState = SendState.UNKNOWN.name,
            lastAttemptAt = 1_797_822_900_000L,
        )
        var returnForbidden = false
        val gateway = DetailTestStaffGateway { id ->
            if (returnForbidden) ApiResult.Failure(AppError.Forbidden("Quyền nhân viên bị thu hồi."))
            else ApiResult.Success(sampleDetail(bookingId = id))
        }

        // Booking #2 must NOT be locked by b-1's UNKNOWN review
        val vmB2 = StaffRequestDetailViewModel(gateway, { listOf(pendingForB1) }, { OperationOutcome.Succeeded(null, it.clientKey) })
        vmB2.load("b-2")
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vmB2.state.value.sendState)
        assertNull(vmB2.state.value.pendingOperation)
        assertTrue(vmB2.state.value.canOpenReview)

        // Booking #1 MUST be locked
        val vmB1 = StaffRequestDetailViewModel(gateway, { listOf(pendingForB1) }, { OperationOutcome.Succeeded(null, it.clientKey) })
        vmB1.load("b-1")
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vmB1.state.value.sendState)
        assertEquals("review-key-1", vmB1.state.value.pendingOperation?.clientKey)
        assertFalse(vmB1.state.value.canOpenReview)

        // 403 FORBIDDEN clears detail in RAM
        returnForbidden = true
        vmB2.refresh()
        advanceUntilIdle()
        assertTrue(vmB2.state.value.permissionRevoked)
        assertNull(vmB2.state.value.detail)
    }

    @Test
    fun matchesPendingOperationByTargetBookingIdFallback() = runTest {
        val pendingWithTargetKey = PendingOperationEntity(
            ownerAuthSubject = "demo-staff-1",
            clientKey = "review-target-key-1",
            operationType = StaffRequestDetailViewModel.OP_REVIEW_BOOKING,
            payloadHash = "h-target",
            payloadJson = """{"targetBookingId":"b-1","expectedRowVersion":1}""",
            sendState = SendState.UNKNOWN.name,
            lastAttemptAt = 1_797_822_900_000L,
        )
        assertTrue(PendingOperationMatcher.matchesBookingId(pendingWithTargetKey, "b-1"))
        assertFalse(PendingOperationMatcher.matchesBookingId(pendingWithTargetKey, "b-2"))

        val gateway = DetailTestStaffGateway { id -> ApiResult.Success(sampleDetail(bookingId = id)) }
        val vm = StaffRequestDetailViewModel(
            gateway,
            { listOf(pendingWithTargetKey) },
            { OperationOutcome.Succeeded(null, it.clientKey) },
        )

        vm.load("b-1")
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)
        assertEquals("review-target-key-1", vm.state.value.pendingOperation?.clientKey)
        assertFalse(vm.state.value.canOpenReview)
    }

    @Test
    fun submitReviewValidationAndConnectivityErrorsKeepDialogOpenAndMapFields() = runTest {
        val detail = sampleDetail()
        val gateway = DetailTestStaffGateway { ApiResult.Success(detail) }
        gateway.submitReviewHandler = { _, _ ->
            OperationOutcome.Failed(
                AppError.Validation(
                    message = "Dữ liệu duyệt chưa hợp lệ.",
                    fields = mapOf(
                        "reason" to "Lý do không đúng định dạng máy chủ.",
                        "luggageDecisions[1].acceptedPieces" to "Số kiện không hợp lệ với khoang xe.",
                        "luggageDecisions[2].note" to "Ghi chú từ chối cần rõ ràng hơn.",
                        "expectedRevisionId" to "Phiên bản yêu cầu không khớp.",
                    ),
                ),
                "k-val",
            )
        }
        val vm = StaffRequestDetailViewModel(gateway, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) })

        vm.load("b-1")
        advanceUntilIdle()
        vm.openReviewDialog()
        vm.selectOverallDecision("ACCEPTED")
        vm.onReviewReasonChange("Ghi chú nhân viên giữ lại")
        vm.selectLuggageDecision("lug-2", "PARTIAL")
        vm.onLuggageAcceptedPiecesChange("lug-2", "2")
        vm.onLuggageNoteChange("lug-2", "Khoang gầm chỉ nhận 2 kiện")
        vm.selectLuggageDecision("lug-3", "REJECTED")
        vm.onLuggageNoteChange("lug-3", "Thùng quá khổ quy định")

        assertTrue(vm.submitReview())
        advanceUntilIdle()

        val dialogAfterValidation = vm.state.value.reviewDialog
        assertTrue(dialogAfterValidation.visible)
        assertEquals("Ghi chú nhân viên giữ lại", dialogAfterValidation.reason)
        assertEquals("2", dialogAfterValidation.luggageDecisions.first { it.luggageItemId == "lug-2" }.acceptedPiecesText)
        assertEquals("Lý do không đúng định dạng máy chủ.", dialogAfterValidation.reasonError)
        assertEquals(
            "Số kiện không hợp lệ với khoang xe.",
            dialogAfterValidation.luggageErrors[StaffRequestDetailViewModel.piecesErrorKey("lug-2")],
        )
        assertEquals(
            "Ghi chú từ chối cần rõ ràng hơn.",
            dialogAfterValidation.luggageErrors[StaffRequestDetailViewModel.noteErrorKey("lug-3")],
        )
        assertEquals("Phiên bản yêu cầu không khớp.", dialogAfterValidation.submitError)

        // Changing input clears submitError
        vm.onReviewReasonChange("Ghi chú nhân viên đã sửa")
        assertNull(vm.state.value.reviewDialog.submitError)

        // Connectivity error also keeps dialog open with entered data and displays submitError
        gateway.submitReviewHandler = { _, _ ->
            OperationOutcome.Failed(AppError.Connectivity("Mất kết nối mạng tạm thời."), "k-net")
        }
        assertTrue(vm.submitReview())
        advanceUntilIdle()

        val dialogAfterNet = vm.state.value.reviewDialog
        assertTrue(dialogAfterNet.visible)
        assertEquals("Ghi chú nhân viên đã sửa", dialogAfterNet.reason)
        assertEquals("Mất kết nối mạng tạm thời.", dialogAfterNet.submitError)
    }

    @Test
    fun canOpenQuoteRequiresAcceptedReviewForCurrentRevision() = runTest {
        // No review yet -> canOpenQuote is false even when canReview=true and status is quotable
        val gatewayNoReview = DetailTestStaffGateway { ApiResult.Success(sampleDetail(latestReview = null)) }
        val vmNoReview = StaffRequestDetailViewModel(gatewayNoReview, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) })
        vmNoReview.load("b-1")
        advanceUntilIdle()
        assertFalse(vmNoReview.state.value.hasAcceptedReviewForCurrentRevision)
        assertFalse(vmNoReview.state.value.canOpenQuote)

        // Review for stale revision or non-ACCEPTED decision -> still false
        val staleReview = BookingReviewDto("rv-old", 1, "rev-0", "ACCEPTED", null, emptyList(), "2026-12-22T03:05:00Z")
        val gatewayStale = DetailTestStaffGateway { ApiResult.Success(sampleDetail(latestReview = staleReview)) }
        val vmStale = StaffRequestDetailViewModel(gatewayStale, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) })
        vmStale.load("b-1")
        advanceUntilIdle()
        assertFalse(vmStale.state.value.hasAcceptedReviewForCurrentRevision)
        assertFalse(vmStale.state.value.canOpenQuote)

        // ACCEPTED review for current revision -> true
        val acceptedReview = BookingReviewDto("rv-1", 1, "rev-1", "ACCEPTED", null, emptyList(), "2026-12-22T03:10:00Z")
        val gatewayAccepted = DetailTestStaffGateway { ApiResult.Success(sampleDetail(latestReview = acceptedReview)) }
        val vmAccepted = StaffRequestDetailViewModel(gatewayAccepted, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) })
        vmAccepted.load("b-1")
        advanceUntilIdle()
        assertTrue(vmAccepted.state.value.hasAcceptedReviewForCurrentRevision)
        assertTrue(vmAccepted.state.value.canOpenQuote)
    }

    private fun confirmableDetail(
        bookingId: String = "b-confirm-1",
        status: String = "WAITING_CONFIRMATION",
        canConfirmSeats: Boolean = true,
        rowVersion: Int = 4,
        netFundsVnd: Long = 100_000L,
        confirmationCode: String? = null,
        tripConfirmedSeats: Int = 12,
    ): StaffBookingDetailDto = sampleDetail(
        bookingId = bookingId,
        status = status,
        canReview = true,
        rowVersion = rowVersion,
        luggageItems = emptyList(),
    ).copy(
        confirmationCode = confirmationCode,
        tripConfirmedSeats = tripConfirmedSeats,
        myPermissions = StaffPermissionsDto(canReview = true, canConfirmSeats = canConfirmSeats),
        currentQuote = QuoteDto(
            quoteId = "quote-1",
            revisionId = "rev-1",
            reviewId = "rv-1",
            versionNo = 1,
            status = "OFFERED",
            totalVnd = 200_000L,
            prepayVnd = 100_000L,
        ),
        moneySummary = MoneySummaryDto(
            dueVnd = 200_000L,
            netFundsVnd = netFundsVnd,
            remainingVnd = (200_000L - netFundsVnd).coerceAtLeast(0L),
            excessVnd = 0L,
            pendingClaimVnd = 0L,
        ),
        confirmationChecklist = ConfirmationChecklistDto(
            tripOpen = true,
            bookingWaitingConfirmation = status == "WAITING_CONFIRMATION",
            luggageFullyAccepted = true,
            quoteAccepted = true,
            paymentConditionMet = netFundsVnd >= 100_000L,
            capacityAvailable = true,
            requiredPrepayVnd = 100_000L,
            netFundsVnd = netFundsVnd,
            availableSeats = 40 - tripConfirmedSeats,
            requestedSeats = 2,
            blockingReasons = emptyList(),
        ),
    )

    @Test
    fun locksConfirmSeatsWhenMissingPermissionOrNotWaitingConfirmation() = runTest {
        val seatGw = FakeStaffSeatConfirmGateway()

        // canConfirmSeats = false -> locked
        val gwNoPerm = DetailTestStaffGateway { ApiResult.Success(confirmableDetail(canConfirmSeats = false)) }
        val vmNoPerm = StaffRequestDetailViewModel(gwNoPerm, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) }, seatGw)
        vmNoPerm.load("b-confirm-1")
        advanceUntilIdle()
        assertFalse(vmNoPerm.state.value.canOpenConfirmSeats)
        vmNoPerm.openConfirmSeatsDialog()
        assertFalse(vmNoPerm.state.value.showConfirmSeatsDialog)

        // status != WAITING_CONFIRMATION -> locked even with canConfirmSeats = true
        val gwWrongStatus = DetailTestStaffGateway { ApiResult.Success(confirmableDetail(status = "WAITING_CUSTOMER", canConfirmSeats = true)) }
        val vmWrongStatus = StaffRequestDetailViewModel(gwWrongStatus, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) }, seatGw)
        vmWrongStatus.load("b-confirm-1")
        advanceUntilIdle()
        assertFalse(vmWrongStatus.state.value.canOpenConfirmSeats)
    }

    @Test
    fun confirmSeatsHandlesInsufficientCapacityPrepayAndLuggageErrors() = runTest {
        val seatGw = FakeStaffSeatConfirmGateway()
        val detail = confirmableDetail(netFundsVnd = 100_000L)
        val gw = DetailTestStaffGateway { ApiResult.Success(detail) }
        val vm = StaffRequestDetailViewModel(gw, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) }, seatGw)

        vm.load("b-confirm-1")
        advanceUntilIdle()
        assertTrue(vm.state.value.canOpenConfirmSeats)

        // 1. 409 INSUFFICIENT_CAPACITY with netFundsVnd > 0 preserves money message
        seatGw.confirmHandler = { _, _ ->
            OperationOutcome.Failed(AppError.BusinessRule("Chuyến chỉ còn 1 chỗ.", "INSUFFICIENT_CAPACITY"), "k-cap")
        }
        vm.openConfirmSeatsDialog()
        assertTrue(vm.state.value.showConfirmSeatsDialog)
        vm.confirmSeats()
        advanceUntilIdle()

        assertEquals(SendState.FAILED, vm.state.value.confirmSendState)
        assertEquals("INSUFFICIENT_CAPACITY", vm.state.value.confirmErrorCode)
        assertTrue(vm.state.value.confirmError!!.contains("100.000 đ"))
        assertTrue(vm.state.value.confirmError!!.contains("giữ nguyên"))
        assertNotNull(vm.state.value.detail)

        // 2. 409 PREPAY_NOT_MET
        seatGw.confirmHandler = { _, _ ->
            OperationOutcome.Failed(AppError.BusinessRule("Thiếu cọc.", "PREPAY_NOT_MET"), "k-pre")
        }
        vm.confirmSeats()
        advanceUntilIdle()
        assertEquals("PREPAY_NOT_MET", vm.state.value.confirmErrorCode)
        assertTrue(vm.state.value.confirmError!!.contains("trả trước"))

        // 3. 409 LUGGAGE_NOT_ACCEPTED
        seatGw.confirmHandler = { _, _ ->
            OperationOutcome.Failed(AppError.BusinessRule("Hành lý chưa đạt.", "LUGGAGE_NOT_ACCEPTED"), "k-lug")
        }
        vm.confirmSeats()
        advanceUntilIdle()
        assertEquals("LUGGAGE_NOT_ACCEPTED", vm.state.value.confirmErrorCode)
        assertTrue(vm.state.value.confirmError!!.contains("100%"))
    }

    @Test
    fun confirmSeatsVersionConflictReloadsAndForbiddenClearsRam() = runTest {
        val seatGw = FakeStaffSeatConfirmGateway()
        var detailCalls = 0
        val gw = DetailTestStaffGateway {
            detailCalls++
            ApiResult.Success(confirmableDetail(rowVersion = if (detailCalls == 1) 4 else 5))
        }
        val vm = StaffRequestDetailViewModel(gw, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) }, seatGw)

        vm.load("b-confirm-1")
        advanceUntilIdle()
        assertEquals(4, vm.state.value.detail?.rowVersion)

        // 409 VERSION_CONFLICT -> reloads detail & preserves confirmError
        seatGw.confirmHandler = { _, _ ->
            OperationOutcome.Failed(AppError.VersionConflict("Đơn vừa thay đổi phiên bản.", "VERSION_CONFLICT"), "k-ver")
        }
        vm.confirmSeats()
        advanceUntilIdle()
        assertEquals(2, detailCalls)
        assertEquals(5, vm.state.value.detail?.rowVersion)
        assertEquals("Đơn vừa thay đổi phiên bản.", vm.state.value.confirmError)
        assertEquals(SendState.FAILED, vm.state.value.confirmSendState)

        // 403 FORBIDDEN -> clears RAM detail & marks permissionRevoked
        seatGw.confirmHandler = { _, _ ->
            OperationOutcome.Failed(AppError.Forbidden("Quyền xác nhận chỗ đã bị thu hồi."), "k-403")
        }
        vm.confirmSeats()
        advanceUntilIdle()
        assertTrue(vm.state.value.permissionRevoked)
        assertNull(vm.state.value.detail)
        assertFalse(vm.state.value.showConfirmSeatsDialog)
    }

    @Test
    fun unknownConfirmSeatsIsIsolatedByBookingIdAndReconciles() = runTest {
        val seatGw = FakeStaffSeatConfirmGateway()
        val key = "confirm-unknown-key-1"
        seatGw.seedUnknownConfirmOperation(clientKey = key, bookingId = "b-confirm-1")

        var confirmed = false
        val gw = DetailTestStaffGateway { id ->
            ApiResult.Success(
                confirmableDetail(
                    bookingId = id,
                    status = if (confirmed) "CONFIRMED" else "WAITING_CONFIRMATION",
                    confirmationCode = if (confirmed) "CF-20270202-8K2P9Q" else null,
                    tripConfirmedSeats = if (confirmed) 14 else 12,
                ),
            )
        }

        // Other booking must NOT be locked
        val vmOther = StaffRequestDetailViewModel(gw, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) }, seatGw)
        vmOther.load("b-confirm-2")
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vmOther.state.value.confirmSendState)
        assertNull(vmOther.state.value.pendingConfirmOperation)
        assertTrue(vmOther.state.value.canOpenConfirmSeats)

        // Matching booking MUST be locked
        val vmSame = StaffRequestDetailViewModel(gw, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) }, seatGw)
        vmSame.load("b-confirm-1")
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vmSame.state.value.confirmSendState)
        assertEquals(key, vmSame.state.value.pendingConfirmOperation?.clientKey)
        assertFalse(vmSame.state.value.canOpenConfirmSeats)

        // Reconcile -> transitions to CONFIRMED + emits refresh_staff_requests event
        seatGw.reconcileHandler = { pending ->
            confirmed = true
            seatGw.pendingOperations.removeAll { it.clientKey == pending.clientKey }
            OperationOutcome.Succeeded(
                confirmableDetail(
                    bookingId = "b-confirm-1",
                    status = "CONFIRMED",
                    confirmationCode = "CF-20270202-8K2P9Q",
                    tripConfirmedSeats = 14,
                ),
                pending.clientKey,
            )
        }
        vmSame.checkPendingConfirmResult()
        advanceUntilIdle()

        assertEquals(listOf(key), seatGw.reconciledKeys)
        assertEquals("CONFIRMED", vmSame.state.value.detail?.status)
        assertEquals("CF-20270202-8K2P9Q", vmSame.state.value.detail?.confirmationCode)
        assertEquals(14, vmSame.state.value.detail?.tripConfirmedSeats)
        assertTrue(vmSame.state.value.notifyRefreshStaffRequestsEvent)
    }

    @Test
    fun clearForSessionChangeCancelsInFlightConfirmAndWipesDialogState() = runTest {
        val gate = CompletableDeferred<Unit>()
        val seatGw = FakeStaffSeatConfirmGateway()
        seatGw.confirmHandler = { _, _ ->
            gate.await()
            OperationOutcome.Succeeded(confirmableDetail(status = "CONFIRMED", confirmationCode = "CF-LATE"), "k-late")
        }
        val gw = DetailTestStaffGateway { ApiResult.Success(confirmableDetail()) }
        val vm = StaffRequestDetailViewModel(gw, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) }, seatGw)

        vm.load("b-confirm-1")
        advanceUntilIdle()
        vm.openConfirmSeatsDialog()
        assertTrue(vm.state.value.showConfirmSeatsDialog)

        vm.confirmSeats()
        vm.clearForSessionChange()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals("", vm.state.value.bookingId)
        assertNull(vm.state.value.detail)
        assertFalse(vm.state.value.showConfirmSeatsDialog)
        assertEquals(SendState.NOT_SENT, vm.state.value.confirmSendState)
        assertNull(vm.state.value.pendingConfirmOperation)
    }

    @Test
    fun canOpenQuoteIsFalseWhenConfirmSendStateIsSendingOrUnknown() {
        val acceptedReview = BookingReviewDto("rv-1", 1, "rev-1", "ACCEPTED", null, emptyList(), "2026-12-22T03:10:00Z")
        val detail = confirmableDetail().copy(latestReview = acceptedReview)

        val baseState = StaffRequestDetailUiState(
            bookingId = detail.bookingId,
            detail = detail,
            sendState = SendState.NOT_SENT,
            confirmSendState = SendState.NOT_SENT,
        )
        assertTrue(baseState.canOpenQuote)
        assertFalse(baseState.copy(confirmSendState = SendState.SENDING).canOpenQuote)
        assertFalse(baseState.copy(confirmSendState = SendState.UNKNOWN).canOpenQuote)
    }

    @Test
    fun loadRestoresUnknownDirectReceiptByBookingIdAndKeepsBannerWhenDialogDismissed() = runTest {
        val financeGw = FakeStaffFinanceGateway()
        val key = "receipt-unknown-restore-1"
        financeGw.seedUnknownOperation(
            clientKey = key,
            operationType = StaffFinanceViewModel.OP_RECORD_PAYMENT_RECEIPT,
            bookingId = "b-confirm-1",
        )
        val gw = DetailTestStaffGateway { id ->
            ApiResult.Success(
                confirmableDetail(bookingId = id).copy(
                    myPermissions = StaffPermissionsDto(canReview = true, canConfirmSeats = true, canReceiveMoney = true),
                ),
            )
        }

        // Other booking must NOT be locked by b-confirm-1's pending receipt
        val vmOther = StaffRequestDetailViewModel(gw, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) }, null, financeGw)
        vmOther.load("b-confirm-2")
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vmOther.state.value.receiptDialog.sendState)
        assertNull(vmOther.state.value.receiptDialog.pendingOperation)

        // Matching booking MUST restore SendState.UNKNOWN and retain pendingOperation after closing dialog
        val vmSame = StaffRequestDetailViewModel(gw, { emptyList() }, { OperationOutcome.Succeeded(null, it.clientKey) }, null, financeGw)
        vmSame.load("b-confirm-1")
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vmSame.state.value.receiptDialog.sendState)
        assertEquals(key, vmSame.state.value.receiptDialog.pendingOperation?.clientKey)
        assertFalse(vmSame.state.value.receiptDialog.visible)

        // Opening then dismissing dialog keeps pendingOperation so screen continues showing SendStateBanner
        vmSame.openDirectReceiptDialog()
        assertTrue(vmSame.state.value.receiptDialog.visible)
        assertEquals(SendState.UNKNOWN, vmSame.state.value.receiptDialog.sendState)
        vmSame.dismissDirectReceiptDialog()
        assertFalse(vmSame.state.value.receiptDialog.visible)
        assertEquals(key, vmSame.state.value.receiptDialog.pendingOperation?.clientKey)
        assertEquals(SendState.UNKNOWN, vmSame.state.value.receiptDialog.sendState)

        // Reconciling when server returns 403 FORBIDDEN clears detail & sets permissionRevoked
        financeGw.reconcileReceiptHandler = {
            OperationOutcome.Failed(AppError.Forbidden("Quyền thu tiền đã bị thu hồi."), key)
        }
        vmSame.checkPendingDirectReceiptResult()
        advanceUntilIdle()
        assertTrue(vmSame.state.value.permissionRevoked)
        assertNull(vmSame.state.value.detail)
        assertFalse(vmSame.state.value.receiptDialog.visible)
        assertNull(vmSame.state.value.receiptDialog.pendingOperation)
    }
}
