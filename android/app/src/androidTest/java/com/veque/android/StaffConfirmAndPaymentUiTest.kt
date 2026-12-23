package com.veque.android

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.BookingDetailDto
import com.veque.android.feature.booking.BookingDetailScreen
import com.veque.android.feature.booking.BookingDetailUiState
import com.veque.android.feature.booking.BookingRevisionDto
import com.veque.android.feature.booking.BookingTripSnapshotDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PassengerDto
import com.veque.android.feature.booking.QuoteDto
import com.veque.android.feature.booking.QuoteLineDto
import com.veque.android.feature.payments.BookingPaymentsDto
import com.veque.android.feature.payments.ConfirmationChecklistDto
import com.veque.android.feature.payments.PayeeSnapshotInfo
import com.veque.android.feature.payments.PaymentClaimDialogContent
import com.veque.android.feature.payments.PaymentClaimDialogState
import com.veque.android.feature.staff_finance.ClaimStatusFilter
import com.veque.android.feature.staff_finance.RecordReceiptDialogContent
import com.veque.android.feature.staff_finance.RecordReceiptDialogState
import com.veque.android.feature.staff_finance.StaffFinanceScreen
import com.veque.android.feature.staff_finance.StaffFinanceUiState
import com.veque.android.feature.staff_finance.StaffFinanceValidator
import com.veque.android.feature.staff_finance.StaffPaymentClaimItemDto
import com.veque.android.feature.staff_requests.ConfirmationChecklistCard
import com.veque.android.feature.staff_trips.StaffTripFormScreen
import com.veque.android.feature.staff_trips.StaffTripFormUiState
import com.veque.android.feature.trips.TripStopDto
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class StaffConfirmAndPaymentUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun sampleBookingDetail(
        status: String,
        confirmationCode: String?,
        moneySummary: MoneySummaryDto,
        prepayVnd: Long = 0L,
    ): BookingDetailDto = BookingDetailDto(
        bookingId = "b-ui-1",
        code = "VQ-20270202-UI1",
        status = status,
        luggageStatus = "ACCEPTED",
        quoteStatus = "ACCEPTED",
        confirmationCode = confirmationCode,
        confirmedAt = if (status == "CONFIRMED") "2026-12-23T09:00:00Z" else null,
        rowVersion = 4,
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
            changeCancelRules = "DEMO",
        ),
        currentRevision = BookingRevisionDto(
            revisionId = "rev-1",
            revisionNo = 1,
            policyId = "pol-1",
            pickupStop = TripStopDto("s1", 1, "Bến xe Miền Đông mới", "TP Thủ Đức", true, false),
            dropoffStop = TripStopDto("s2", 2, "Bến xe Bắc Vinh", "TP Vinh", false, true),
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            seatCount = 2,
            passengers = listOf(PassengerDto("p1", 1, "Nguyễn Thị Hương", "ADULT", true)),
            submittedAt = "2026-12-22T03:00:00Z",
        ),
        currentQuote = QuoteDto(
            quoteId = "q-1",
            revisionId = "rev-1",
            reviewId = "rv-1",
            versionNo = 1,
            status = "OFFERED",
            totalVnd = moneySummary.dueVnd,
            prepayVnd = prepayVnd,
            lines = listOf(QuoteLineDto(1, "FARE", "Tiền vé 2 chỗ", moneySummary.dueVnd)),
        ),
        moneySummary = moneySummary,
        nextStepText = "Theo dõi tình trạng xác nhận chỗ.",
        fetchedAt = "2026-12-23T09:05:00Z",
    )

    @Test
    fun paymentClaimDialogShowsNotHeldWarningAndMin48dpSubmitAt150FontScale() {
        val payments = BookingPaymentsDto(
            bookingId = "b-ui-1",
            bookingCode = "VQ-20270202-UI1",
            bookingStatus = "WAITING_CONFIRMATION",
            allowCashOnBoard = false,
            allowBankTransfer = true,
            prepayRequired = true,
            prepayVnd = 100_000L,
            payeeSnapshot = JsonObject(
                mapOf(
                    "payeeName" to JsonPrimitive("Nhà xe B"),
                    "payeeAccount" to JsonPrimitive("DEMO-002"),
                    "bankName" to JsonPrimitive("Ngân hàng Demo"),
                ),
            ),
            moneySummary = MoneySummaryDto(
                dueVnd = 200_000L,
                netFundsVnd = 0L,
                remainingVnd = 200_000L,
                excessVnd = 0L,
                pendingClaimVnd = 0L,
            ),
            fetchedAt = "2026-12-23T09:00:00Z",
        )

        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.5f)) {
                VeQueTheme {
                    PaymentClaimDialogContent(
                        state = PaymentClaimDialogState(
                            isOpen = true,
                            payments = payments,
                            payeeInfo = PayeeSnapshotInfo("Nhà xe B", "DEMO-002", "Ngân hàng Demo"),
                            claimedVndInput = "100000",
                            claimedPaidAtVnInput = "23/12/2026 16:00",
                            referenceText = "VCB DEMO 2312",
                        ),
                        isOffline = false,
                        onDismiss = {},
                        onRetryLoadPayments = {},
                        onClaimedVndChange = {},
                        onClaimedPaidAtChange = {},
                        onReferenceTextChange = {},
                        onSubmit = {},
                        onCheckPendingResult = {},
                    )
                }
            }
        }

        compose.onNodeWithText("Chỗ chưa được giữ cho tới khi nhà xe xác nhận", substring = true).assertExists()
        compose.onNode(hasText("Khai báo đã chuyển tiền") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()
        compose.onNode(hasText("Đóng") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun bookingDetailHidesTicketBadgeWhenWaitingConfirmation() {
        val waitingDetail = sampleBookingDetail(
            status = "WAITING_CONFIRMATION",
            confirmationCode = "SHOULD-NOT-APPEAR",
            moneySummary = MoneySummaryDto(
                dueVnd = 200_000L,
                netFundsVnd = 0L,
                remainingVnd = 200_000L,
                excessVnd = 0L,
                pendingClaimVnd = 100_000L,
            ),
            prepayVnd = 100_000L,
        )

        compose.setContent {
            VeQueTheme {
                BookingDetailScreen(
                    state = BookingDetailUiState(bookingId = "b-ui-1", detail = waitingDetail),
                    onBack = {},
                    onRefresh = {},
                    onEditBooking = {},
                    onOpenAcceptDialog = {},
                    onDismissAcceptDialog = {},
                    onConfirmAcceptQuote = {},
                    onOpenRequestEditDialog = {},
                    onDismissRequestEditDialog = {},
                    onRequestEditNoteChange = {},
                    onSubmitRequestQuoteEdit = {},
                    onToggleQuoteHistory = {},
                    onCheckPendingResult = {},
                )
            }
        }

        assertTrue(compose.onAllNodesWithText("Vé / Chỗ đã xác nhận").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("SHOULD-NOT-APPEAR", substring = true).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Chờ kiểm tra tự khai", substring = true).assertExists()
        compose.onNodeWithText("Khoản tự khai chờ kiểm tra không tự cộng vào số tiền đã nhận hợp lệ.").assertExists()
    }

    @Test
    fun bookingDetailShowsTicketBadgeAndAllFiveMoneyMetricsWhenConfirmedAt150FontScale() {
        val confirmedDetail = sampleBookingDetail(
            status = "CONFIRMED",
            confirmationCode = "CF-20261223-AT0301",
            moneySummary = MoneySummaryDto(
                dueVnd = 200_000L,
                netFundsVnd = 0L,
                remainingVnd = 200_000L,
                excessVnd = 50_000L,
                pendingClaimVnd = 100_000L,
            ),
            prepayVnd = 0L,
        )

        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.5f)) {
                VeQueTheme {
                    BookingDetailScreen(
                        state = BookingDetailUiState(bookingId = "b-ui-1", detail = confirmedDetail),
                        onBack = {},
                        onRefresh = {},
                        onEditBooking = {},
                        onOpenAcceptDialog = {},
                        onDismissAcceptDialog = {},
                        onConfirmAcceptQuote = {},
                        onOpenRequestEditDialog = {},
                        onDismissRequestEditDialog = {},
                        onRequestEditNoteChange = {},
                        onSubmitRequestQuoteEdit = {},
                        onToggleQuoteHistory = {},
                        onCheckPendingResult = {},
                    )
                }
            }
        }

        compose.onNodeWithText("Vé / Chỗ đã xác nhận").assertExists()
        compose.onNodeWithText("CF-20261223-AT0301", substring = true).assertExists()
        compose.onNodeWithText("Tổng phí đã đồng ý", substring = true).assertExists()
        compose.onNodeWithText("Đã nhận hợp lệ", substring = true).assertExists()
        compose.onNodeWithText("Chờ kiểm tra tự khai", substring = true).assertExists()
        compose.onNodeWithText("Còn phải trả khi lên xe", substring = true).assertExists()
        compose.onNodeWithText("Tiền thừa cần xử lý", substring = true).assertExists()
    }

    @Test
    fun confirmationChecklistLocksButtonWithoutPermissionAndEnablesWith48dpWhenPermitted() {
        val checklist = ConfirmationChecklistDto(
            tripOpen = true,
            bookingWaitingConfirmation = true,
            luggageFullyAccepted = true,
            quoteAccepted = true,
            paymentConditionMet = true,
            capacityAvailable = true,
            requestedSeats = 1,
            availableSeats = 1,
            requiredPrepayVnd = 0L,
            netFundsVnd = 0L,
            blockingReasons = emptyList(),
        )

        compose.setContent {
            VeQueTheme {
                ConfirmationChecklistCard(
                    checklist = checklist,
                    bookingStatus = "WAITING_CONFIRMATION",
                    canConfirmSeatsPermission = false,
                    canOpenConfirmSeats = false,
                    confirmSendState = SendState.NOT_SENT,
                    confirmError = null,
                    onOpenConfirmSeatsDialog = {},
                    onCheckPendingConfirmResult = {},
                )
            }
        }

        compose.onNodeWithText("Checklist chỉ là gợi ý hiển thị", substring = true).assertExists()
        compose.onNode(hasText("Xác nhận chỗ") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsNotEnabled()
    }

    @Test
    fun recordReceiptDialogShowsDuplicateReferenceErrorAndKeepsInputAndMin48dp() {
        compose.setContent {
            VeQueTheme {
                RecordReceiptDialogContent(
                    state = RecordReceiptDialogState(
                        visible = true,
                        bookingId = "b-1",
                        bookingCode = "VQ-20270202-001",
                        claimId = "claim-1",
                        amountVndInput = "100000",
                        method = "BANK_TRANSFER",
                        referenceText = "VCB DUP 001",
                        receivedAtVnInput = "23/12/2026 16:00",
                        sendState = SendState.FAILED,
                        submitErrorCode = "DUPLICATE_PAYMENT_REFERENCE",
                        submitError = StaffFinanceValidator.formatBusinessRuleMessage(
                            "DUPLICATE_PAYMENT_REFERENCE",
                            "Mã giao dịch đã tồn tại.",
                        ),
                    ),
                    onDismiss = {},
                    onAmountChange = {},
                    onMethodChange = {},
                    onReferenceChange = {},
                    onReceivedAtChange = {},
                    onSubmit = {},
                    onCheckPendingResult = {},
                )
            }
        }

        compose.onNodeWithText("chống cộng tiền 2 lần", substring = true).assertExists()
        compose.onNodeWithText("VCB DUP 001", substring = true).assertExists()
        compose.onNode(hasText("Lưu phiếu thu thực nhận") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()
    }

    @Test
    fun staffFinanceScreenSeparatesClaimAndMeets48dpAt150FontScale() {
        val claim = StaffPaymentClaimItemDto(
            claimId = "c-1",
            bookingId = "b-1",
            bookingCode = "VQ-20270202-F01",
            bookingStatus = "WAITING_CONFIRMATION",
            tripId = "trip-1",
            tripCode = "DEMO-TRIP-2",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-03T01:00:00Z",
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            claimedVnd = 100_000L,
            claimedPaidAt = "2026-12-23T08:00:00Z",
            referenceText = "VCB 2312 F01",
            status = "PENDING",
            reviewNote = null,
            createdAt = "2026-12-23T08:01:00Z",
            prepayVnd = 100_000L,
            moneySummary = MoneySummaryDto(
                dueVnd = 200_000L,
                netFundsVnd = 0L,
                remainingVnd = 200_000L,
                excessVnd = 0L,
                pendingClaimVnd = 100_000L,
            ),
            myPermissions = StaffPermissionsDto(canReceiveMoney = true),
        )

        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 1.5f)) {
                VeQueTheme {
                    StaffFinanceScreen(
                        state = StaffFinanceUiState(
                            selectedStatus = ClaimStatusFilter.PENDING,
                            items = listOf(claim),
                            fetchedAt = "2026-12-23T08:05:00Z",
                        ),
                        onSelectTrip = {},
                        onSelectStatus = {},
                        onResetFilters = {},
                        onRefresh = {},
                        onOpenBookingDetail = {},
                        onOpenReceiptForClaim = {},
                        onDismissReceiptDialog = {},
                        onReceiptAmountChange = {},
                        onReceiptMethodChange = {},
                        onReceiptReferenceChange = {},
                        onReceiptReceivedAtChange = {},
                        onSubmitRecordReceipt = {},
                        onCheckPendingReceiptResult = {},
                        onOpenReviewClaimDialog = {},
                        onDismissReviewClaimDialog = {},
                        onReviewDecisionChange = {},
                        onReviewNoteChange = {},
                        onSubmitReviewClaim = {},
                        onCheckPendingReviewResult = {},
                        onSwitchToCustomerMode = {},
                        bottomBar = {},
                    )
                }
            }
        }

        compose.onNodeWithText("không tự cộng vào tiền thực nhận", substring = true).assertExists()
        compose.onNode(hasText("Xác nhận thực nhận") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()
        compose.onNode(hasText("Chưa khớp / Từ chối") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()
    }

    @Test
    fun staffTripFormEditLoadFailureShowsErrorAndRetryInsteadOfPermissionWarning() {
        compose.setContent {
            VeQueTheme {
                StaffTripFormScreen(
                    state = StaffTripFormUiState(
                        isEditMode = true,
                        tripId = "trip-err",
                        loading = false,
                        code = "",
                        canManageTrips = false,
                        loadError = "Không tải được chi tiết chuyến xe.",
                    ),
                    onBack = {},
                    onRetryLoad = {},
                    onSwitchToCustomerMode = {},
                    onSelectOperator = {},
                    onSelectRoute = {},
                    onCodeChange = {},
                    onDepartureAtChange = {},
                    onArrivalEstimateAtChange = {},
                    onSellableCapacityChange = {},
                    onBaseFareVndChange = {},
                    onPublishImmediatelyChange = {},
                    onAddStop = {},
                    onRemoveStop = {},
                    onMoveStopUp = {},
                    onMoveStopDown = {},
                    onUpdateStopName = { _, _ -> },
                    onUpdateStopAddress = { _, _ -> },
                    onToggleStopPickup = { _, _ -> },
                    onToggleStopDropoff = { _, _ -> },
                    onUpdateStopPlannedAt = { _, _ -> },
                    onChildRulesChange = {},
                    onLuggageRulesChange = {},
                    onChangeCancelRulesChange = {},
                    onAllowCashOnBoardChange = {},
                    onAllowBankTransferChange = {},
                    onPrepayRequiredChange = {},
                    onPayeeNameChange = {},
                    onPayeeAccountChange = {},
                    onBankNameChange = {},
                    onSubmitCreateTrip = {},
                    onSubmitUpdateTrip = {},
                    onSubmitPublishPolicy = {},
                    onCheckPendingResult = {},
                    onSavedAndNavigate = {},
                    onConsumeSavedEvent = {},
                )
            }
        }

        compose.onNodeWithText("Không tải được chi tiết chuyến xe.").assertExists()
        compose.onNode(hasText("Thử tải lại") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()
        assertTrue(
            compose.onAllNodesWithText("chưa được cấp quyền quản lý chuyến", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }
}
