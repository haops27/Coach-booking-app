package com.veque.android

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.BookingDetailDto
import com.veque.android.feature.booking.BookingDetailScreen
import com.veque.android.feature.booking.BookingDetailUiState
import com.veque.android.feature.booking.BookingFormScreen
import com.veque.android.feature.booking.BookingFormUiState
import com.veque.android.feature.booking.BookingReviewDto
import com.veque.android.feature.booking.BookingRevisionDto
import com.veque.android.feature.booking.BookingTripSnapshotDto
import com.veque.android.feature.booking.EditablePassenger
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PassengerDto
import com.veque.android.feature.booking.QuoteDto
import com.veque.android.feature.booking.QuoteLineDto
import com.veque.android.feature.staff_requests.EditableLuggageDecision
import com.veque.android.feature.staff_requests.EditableQuoteLine
import com.veque.android.feature.staff_requests.LuggageReviewDialogContent
import com.veque.android.feature.staff_requests.QuoteBuilderScreen
import com.veque.android.feature.staff_requests.QuoteBuilderUiState
import com.veque.android.feature.staff_requests.QuoteBuilderViewModel
import com.veque.android.feature.staff_requests.ReviewDialogState
import com.veque.android.feature.staff_requests.StaffBookingDetailDto
import com.veque.android.feature.staff_requests.StaffRequestDetailScreen
import com.veque.android.feature.staff_requests.StaffRequestDetailUiState
import com.veque.android.feature.staff_requests.StaffRequestDetailViewModel
import com.veque.android.feature.trips.TripStopDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BookingAndQuoteUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun bookingFormStep2ShowsNotATicketBannerAndMin48dpSubmitButton() {
        val stops = listOf(
            TripStopDto("s1", 1, "Bến xe Miền Đông mới", "TP Thủ Đức", true, false),
            TripStopDto("s2", 2, "Bến xe Bắc Vinh", "TP Vinh", false, true),
        )
        compose.setContent {
            VeQueTheme {
                BookingFormScreen(
                    state = BookingFormUiState(
                        step = 2,
                        tripId = "trip-1",
                        tripCode = "DEMO-TRIP-1",
                        operatorName = "Nhà xe A",
                        originName = "TP Hồ Chí Minh",
                        destinationName = "Nghệ An",
                        departureAtIso = "2027-02-02T01:00:00Z",
                        allStops = stops,
                        selectedPickupStopId = "s1",
                        selectedDropoffStopId = "s2",
                        contactName = "Nguyễn Thị Hương",
                        contactPhone = "0912345678",
                        seatCount = 2,
                        passengers = listOf(EditablePassenger(1, "Nguyễn Thị Hương", "ADULT", true)),
                        noLuggage = true,
                    ),
                    onBack = {},
                    onRetryLoad = {},
                    onSelectPickup = {},
                    onSelectDropoff = {},
                    onContactNameChange = {},
                    onContactPhoneChange = {},
                    onDecrementSeats = {},
                    onIncrementSeats = {},
                    onAddPassenger = {},
                    onRemovePassenger = {},
                    onPassengerNameChange = { _, _ -> },
                    onPassengerAgeBandChange = { _, _ -> },
                    onPassengerIsBookerChange = { _, _ -> },
                    onToggleNoLuggage = {},
                    onAddLuggageItem = {},
                    onRemoveLuggageItem = {},
                    onLuggagePiecesChange = { _, _ -> },
                    onLuggageDescriptionChange = { _, _ -> },
                    onProceedToReview = {},
                    onBackToStep1 = {},
                    onSubmit = {},
                    onCheckPendingResult = {},
                    onNavigateToBooking = {},
                    onConsumeNavigation = {},
                )
            }
        }

        compose.onNodeWithText("Gửi yêu cầu chưa phải vé và chưa giữ chỗ", substring = true).assertExists()
        compose.onNode(hasText("Gửi yêu cầu") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()
    }

    @Test
    fun bookingDetailDisablesAcceptWhenQuoteHasNullAmountAndShowsUnknownWithoutZeroVnd() {
        val incompleteDetail = BookingDetailDto(
            bookingId = "b-inc",
            code = "VQ-20270203-E7F8G9",
            status = "WAITING_CUSTOMER",
            luggageStatus = "ACCEPTED",
            quoteStatus = "OFFERED",
            confirmationCode = null,
            rowVersion = 3,
            trip = BookingTripSnapshotDto(
                tripId = "trip-1",
                code = "DEMO-TRIP-1",
                operatorName = "Nhà xe A",
                operatorPhone = "0000000011",
                originName = "TP Hồ Chí Minh",
                destinationName = "Nghệ An",
                departureAt = "2027-02-03T01:00:00Z",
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
                pickupStop = TripStopDto("s1", 1, "Bến xe Miền Đông", "TP Thủ Đức", true, false),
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
                totalVnd = null,
                prepayVnd = null,
                lines = listOf(
                    QuoteLineDto(1, "FARE", "Tiền vé 2 chỗ", 200_000L),
                    QuoteLineDto(2, "SURCHARGE", "Phụ thu Tết (chưa chốt)", null),
                ),
            ),
            moneySummary = MoneySummaryDto(),
            nextStepText = "Báo giá còn khoản phí chưa xác định.",
            fetchedAt = "2026-12-22T04:00:00Z",
        )

        compose.setContent {
            VeQueTheme {
                BookingDetailScreen(
                    state = BookingDetailUiState(bookingId = "b-inc", detail = incompleteDetail),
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

        assertTrue(compose.onAllNodesWithText("Chưa xác định", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("0 đ").fetchSemanticsNodes().isEmpty())
        compose.onNode(hasText("Đồng ý báo giá v1") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsNotEnabled()
    }

    @Test
    fun quoteBuilderButtonsMeetMin48dpAndOfferDisabledWhenBlankLineExists() {
        val staffDetail = StaffBookingDetailDto(
            bookingId = "b-1",
            code = "VQ-20270202-001",
            status = "PENDING_REVIEW",
            luggageStatus = "ACCEPTED",
            quoteStatus = "NONE",
            rowVersion = 2,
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
            tripConfirmedSeats = 10,
            tripSellableCapacity = 40,
            myPermissions = StaffPermissionsDto(canReview = true),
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
                submittedAt = "2026-12-22T03:00:00Z",
            ),
            latestReview = BookingReviewDto("rv-1", 1, "rev-1", "ACCEPTED", null, emptyList(), "2026-12-22T03:10:00Z"),
            moneySummary = MoneySummaryDto(),
            fetchedAt = "2026-12-22T04:00:00Z",
        )

        compose.setContent {
            VeQueTheme {
                QuoteBuilderScreen(
                    state = QuoteBuilderUiState(
                        bookingId = "b-1",
                        detail = staffDetail,
                        lines = listOf(
                            EditableQuoteLine(1, QuoteBuilderViewModel.KIND_FARE, "Tiền vé 2 chỗ", "200000"),
                            EditableQuoteLine(2, QuoteBuilderViewModel.KIND_SURCHARGE, "Phụ thu chưa chốt", ""),
                        ),
                        prepayText = "",
                    ),
                    onBack = {},
                    onRetryLoad = {},
                    onSwitchToCustomerMode = {},
                    onAddLine = {},
                    onRemoveLine = {},
                    onUpdateLineKind = { _, _ -> },
                    onUpdateLineDescription = { _, _ -> },
                    onUpdateLineAmount = { _, _ -> },
                    onPrepayChange = {},
                    onToggleCashOnBoard = {},
                    onToggleBankTransfer = {},
                    onPayeeNameChange = {},
                    onPayeeAccountChange = {},
                    onChangeCancelSummaryChange = {},
                    onSaveDraft = {},
                    onSendOffer = {},
                    onCheckPendingResult = {},
                    onSavedAndBack = {},
                    onConsumeSavedNavigation = {},
                )
            }
        }

        compose.onNode(hasText("Lưu nháp", substring = true) and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()
        compose.onNode(hasText("OFFERED", substring = true) and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsNotEnabled()
    }

    @Test
    fun sendStateBannerUnknownShowsCheckButtonAndTriggersCallback() {
        var checkClicks = 0
        compose.setContent {
            VeQueTheme {
                SendStateBanner(
                    sendState = SendState.UNKNOWN,
                    onCheckResult = { checkClicks++ },
                )
            }
        }

        compose.onNodeWithText("Chưa xác định kết quả gửi").assertExists()
        compose.onNode(hasText("Kiểm tra lại kết quả") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsEnabled()
            .performClick()

        assertEquals(1, checkClicks)
    }

    @Test
    fun quoteBuilderWithoutAcceptedReviewShowsTwoWarningBannersAndDisablesDraftAndOffer() {
        val unreviewedDetail = StaffBookingDetailDto(
            bookingId = "b-unrev",
            code = "VQ-20270202-002",
            status = "PENDING_REVIEW",
            luggageStatus = "PENDING",
            quoteStatus = "NONE",
            rowVersion = 1,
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
            tripConfirmedSeats = 10,
            tripSellableCapacity = 40,
            myPermissions = StaffPermissionsDto(canReview = true),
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
                submittedAt = "2026-12-22T03:00:00Z",
            ),
            latestReview = null,
            moneySummary = MoneySummaryDto(),
            fetchedAt = "2026-12-22T04:00:00Z",
        )

        compose.setContent {
            VeQueTheme {
                QuoteBuilderScreen(
                    state = QuoteBuilderUiState(
                        bookingId = "b-unrev",
                        detail = unreviewedDetail,
                        lines = listOf(EditableQuoteLine(1, QuoteBuilderViewModel.KIND_FARE, "Tiền vé 2 chỗ", "200000")),
                        prepayText = "50000",
                    ),
                    onBack = {},
                    onRetryLoad = {},
                    onSwitchToCustomerMode = {},
                    onAddLine = {},
                    onRemoveLine = {},
                    onUpdateLineKind = { _, _ -> },
                    onUpdateLineDescription = { _, _ -> },
                    onUpdateLineAmount = { _, _ -> },
                    onPrepayChange = {},
                    onToggleCashOnBoard = {},
                    onToggleBankTransfer = {},
                    onPayeeNameChange = {},
                    onPayeeAccountChange = {},
                    onChangeCancelSummaryChange = {},
                    onSaveDraft = {},
                    onSendOffer = {},
                    onCheckPendingResult = {},
                    onSavedAndBack = {},
                    onConsumeSavedNavigation = {},
                )
            }
        }

        compose.onNodeWithText("Cần duyệt ACCEPTED cho phiên bản yêu cầu hiện tại (#1)", substring = true).assertExists()
        compose.onNodeWithText("Chưa thể lưu nháp (DRAFT) hoặc gửi cho khách (OFFERED)", substring = true).assertExists()
        compose.onNode(hasText("Lưu nháp", substring = true) and hasClickAction()).assertIsNotEnabled()
        compose.onNode(hasText("OFFERED", substring = true) and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun quoteBuilderDisplaysInlineKindError() {
        val staffDetail = StaffBookingDetailDto(
            bookingId = "b-kind",
            code = "VQ-20270202-003",
            status = "PENDING_REVIEW",
            luggageStatus = "ACCEPTED",
            quoteStatus = "NONE",
            rowVersion = 2,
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
            tripConfirmedSeats = 10,
            tripSellableCapacity = 40,
            myPermissions = StaffPermissionsDto(canReview = true),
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
                submittedAt = "2026-12-22T03:00:00Z",
            ),
            latestReview = BookingReviewDto("rv-1", 1, "rev-1", "ACCEPTED", null, emptyList(), "2026-12-22T03:10:00Z"),
            moneySummary = MoneySummaryDto(),
            fetchedAt = "2026-12-22T04:00:00Z",
        )

        compose.setContent {
            VeQueTheme {
                QuoteBuilderScreen(
                    state = QuoteBuilderUiState(
                        bookingId = "b-kind",
                        detail = staffDetail,
                        lines = listOf(EditableQuoteLine(1, QuoteBuilderViewModel.KIND_FARE, "Tiền vé 2 chỗ", "200000")),
                        lineErrors = mapOf(QuoteBuilderViewModel.kindErrorKey(1) to "Loại dòng phí không hợp lệ."),
                    ),
                    onBack = {},
                    onRetryLoad = {},
                    onSwitchToCustomerMode = {},
                    onAddLine = {},
                    onRemoveLine = {},
                    onUpdateLineKind = { _, _ -> },
                    onUpdateLineDescription = { _, _ -> },
                    onUpdateLineAmount = { _, _ -> },
                    onPrepayChange = {},
                    onToggleCashOnBoard = {},
                    onToggleBankTransfer = {},
                    onPayeeNameChange = {},
                    onPayeeAccountChange = {},
                    onChangeCancelSummaryChange = {},
                    onSaveDraft = {},
                    onSendOffer = {},
                    onCheckPendingResult = {},
                    onSavedAndBack = {},
                    onConsumeSavedNavigation = {},
                )
            }
        }

        compose.onNodeWithText("Loại dòng phí không hợp lệ.").assertExists()
    }

    @Test
    fun luggageReviewDialogDisplaysSubmitErrorAndInlineErrorOnAcceptedItem() {
        compose.setContent {
            VeQueTheme {
                LuggageReviewDialogContent(
                    state = ReviewDialogState(
                        visible = true,
                        decision = "ACCEPTED",
                        luggageDecisions = listOf(
                            EditableLuggageDecision(
                                luggageItemId = "lug-1",
                                description = "Vali quần áo",
                                totalPieces = 2,
                                decision = "ACCEPTED",
                                acceptedPiecesText = "2",
                            ),
                        ),
                        luggageErrors = mapOf(
                            StaffRequestDetailViewModel.piecesErrorKey("lug-1") to "Số kiện không khớp phiên bản đơn.",
                        ),
                        submitError = "Không thể lưu kết quả duyệt lúc này.",
                    ),
                    submitting = false,
                    stackButtons = false,
                    reasonRequired = false,
                    onSelectOverallDecision = {},
                    onReasonChange = {},
                    onSelectLuggageDecision = { _, _ -> },
                    onLuggagePiecesChange = { _, _ -> },
                    onLuggageNoteChange = { _, _ -> },
                    onSubmit = {},
                    onDismiss = {},
                )
            }
        }

        compose.onNodeWithText("Không thể lưu kết quả duyệt lúc này.").assertExists()
        compose.onNodeWithText("Số kiện không khớp phiên bản đơn.").assertExists()
    }

    @Test
    fun staffRequestDetailShowsAcceptedReviewWarningWhenNotYetReviewed() {
        val unreviewedDetail = StaffBookingDetailDto(
            bookingId = "b-detail",
            code = "VQ-20270202-004",
            status = "PENDING_REVIEW",
            luggageStatus = "PENDING",
            quoteStatus = "NONE",
            rowVersion = 1,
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
            tripConfirmedSeats = 12,
            tripSellableCapacity = 40,
            myPermissions = StaffPermissionsDto(canReview = true),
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
                submittedAt = "2026-12-22T03:00:00Z",
            ),
            latestReview = null,
            moneySummary = MoneySummaryDto(),
            fetchedAt = "2026-12-22T04:00:00Z",
        )

        compose.setContent {
            VeQueTheme {
                StaffRequestDetailScreen(
                    state = StaffRequestDetailUiState(bookingId = "b-detail", detail = unreviewedDetail),
                    onBack = {},
                    onRefresh = {},
                    onSwitchToCustomerMode = {},
                    onOpenReviewDialog = {},
                    onDismissReviewDialog = {},
                    onSelectOverallDecision = {},
                    onReviewReasonChange = {},
                    onSelectLuggageDecision = { _, _ -> },
                    onLuggagePiecesChange = { _, _ -> },
                    onLuggageNoteChange = { _, _ -> },
                    onSubmitReview = {},
                    onOpenQuoteBuilder = {},
                    onCheckPendingResult = {},
                )
            }
        }

        compose.onNodeWithText("Cần duyệt ACCEPTED cho phiên bản yêu cầu hiện tại trước khi lập hoặc sửa báo giá.").assertExists()
        compose.onNode(hasText("Lập / Sửa báo giá") and hasClickAction()).assertIsNotEnabled()
    }
}
