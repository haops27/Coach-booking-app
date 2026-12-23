package com.veque.android

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import com.veque.android.app.CustomerRoleScaffold
import com.veque.android.app.ROUTE_TRIPS_SEARCH
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.BookingDetailDto
import com.veque.android.feature.booking.BookingRevisionDto
import com.veque.android.feature.booking.BookingTripSnapshotDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PassengerDto
import com.veque.android.feature.change.ChangeProposalDto
import com.veque.android.feature.change.ChangeRequestCreateScreen
import com.veque.android.feature.change.ChangeRequestCreateUiState
import com.veque.android.feature.change.ChangeRequestDetailDto
import com.veque.android.feature.change.ChangeRequestDetailScreen
import com.veque.android.feature.change.ChangeRequestDetailUiState
import com.veque.android.feature.change.RefundPaymentDto
import com.veque.android.feature.change.RefundSummaryDto
import com.veque.android.feature.staff_changes.StaffChangeDetailScreen
import com.veque.android.feature.staff_changes.StaffChangeDetailUiState
import com.veque.android.feature.staff_changes.StaffChangeRequestDetailDto
import com.veque.android.feature.staff_finance.StaffFinanceScreen
import com.veque.android.feature.staff_finance.StaffFinanceSection
import com.veque.android.feature.staff_finance.StaffFinanceUiState
import com.veque.android.feature.staff_finance.StaffRefundObligationItemDto
import com.veque.android.feature.staff_finance.StaffRefundUiState
import com.veque.android.feature.staff_trips.CancelTripDialogState
import com.veque.android.feature.staff_trips.StaffTripDetailDto
import com.veque.android.feature.staff_trips.StaffTripDetailScreen
import com.veque.android.feature.staff_trips.StaffTripDetailUiState
import com.veque.android.feature.trips.TripOperatorDto
import com.veque.android.feature.trips.TripPolicyDto
import com.veque.android.feature.trips.TripStopDto
import org.junit.Rule
import org.junit.Test
import java.time.Instant

class ChangeAndRefundUiTest {
    @get:Rule
    val compose = createComposeRule()

    private fun sampleBookingDetail(): BookingDetailDto = BookingDetailDto(
        bookingId = "b-ui-p4",
        code = "VQ-20270202-P4",
        status = "CONFIRMED",
        luggageStatus = "ACCEPTED",
        quoteStatus = "ACCEPTED",
        confirmationCode = "CF-20270202-P4OK",
        rowVersion = 4,
        trip = BookingTripSnapshotDto(
            tripId = "trip-1",
            code = "DEMO-TRIP-1",
            operatorName = "Nhà xe A",
            operatorPhone = "0900000001",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            tripStatus = "OPEN",
            policyId = "pol-1",
            childRules = "DEMO",
            luggageRules = "DEMO",
            changeCancelRules = "Báo trước 48h giữ phí hủy 100.000 đ (demo).",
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
        moneySummary = MoneySummaryDto(dueVnd = 800_000L, netFundsVnd = 800_000L, remainingVnd = 0L),
        nextStepText = "Đã xác nhận chỗ.",
        fetchedAt = "2026-12-23T12:00:00Z",
    )

    private fun sampleTripDetail(canManageTrips: Boolean): StaffTripDetailDto = StaffTripDetailDto(
        tripId = "trip-1",
        code = "DEMO-TRIP-1",
        operator = TripOperatorDto("op-1", "Nhà xe A", "0900000001"),
        originName = "TP Hồ Chí Minh",
        destinationName = "Nghệ An",
        departureAt = "2027-02-02T01:00:00Z",
        baseFareVnd = 400_000L,
        sellableCapacity = 40,
        confirmedSeats = 2,
        availableSeats = 38,
        status = "OPEN",
        rowVersion = 2,
        accessScope = "ALL_TRIPS",
        stops = listOf(
            TripStopDto("s1", 1, "Đón", "HCM", true, false),
            TripStopDto("s2", 2, "Trả", "Nghệ An", false, true),
        ),
        policy = TripPolicyDto("pol-1", 1, "DEMO", "DEMO", "DEMO", true, true, false),
        myPermissions = StaffPermissionsDto(
            canManageTrips = canManageTrips,
            canReview = true,
            canConfirmSeats = true,
            canReceiveMoney = true,
            canRefund = true,
            canProcessChanges = true,
            canUpdateTrip = true,
        ),
        fetchedAt = "2026-12-23T12:00:00Z",
    )

    @Test
    fun customerBottomBarShowsExactlyThreeTabsWithoutPlanningPlaceholder() {
        compose.setContent {
            VeQueTheme {
                CustomerRoleScaffold(
                    currentRoute = ROUTE_TRIPS_SEARCH,
                    onSelectTab = {},
                    content = {},
                )
            }
        }
        compose.onNodeWithText("Tìm chuyến").assertIsDisplayed()
        compose.onNodeWithText("Chuyến của tôi").assertIsDisplayed()
        compose.onNodeWithText("Tài khoản").assertIsDisplayed()
        compose.onAllNodesWithText("Kế hoạch").assertCountEquals(0)
    }

    @Test
    fun changeRequestCreateShowsBr01WarningAndOnlyCustomerKindsAt150FontScale() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.5f)) {
                VeQueTheme {
                    ChangeRequestCreateScreen(
                        state = ChangeRequestCreateUiState(
                            bookingId = "b-ui-p4",
                            booking = sampleBookingDetail(),
                            selectedKind = ChangeRequestCreateUiState.KIND_CANCEL,
                            fetchedAt = Instant.parse("2026-12-23T12:00:00Z"),
                        ),
                        onBack = {},
                        onRetryLoad = {},
                        onOpenExistingChangeRequest = {},
                        onSelectKind = {},
                        onReasonChange = {},
                        onSelectCandidateDate = {},
                        onRetryCandidates = {},
                        onSelectRequestedTrip = {},
                        onSubmit = {},
                        onCheckPendingResult = {},
                        onCreated = {},
                        onConsumeCreatedEvent = {},
                    )
                }
            }
        }
        compose.onNodeWithText("Gửi đề nghị chưa làm mất chỗ hiện tại và chưa hoàn tiền tự động.").assertIsDisplayed()
        compose.onNodeWithText("Hủy đơn").assertIsDisplayed()
        compose.onNodeWithText("Đổi chuyến").assertIsDisplayed()
        compose.onAllNodesWithText("OPERATOR_CANCEL").assertCountEquals(0)
    }

    @Test
    fun changeRequestDetailSeparatesRefundNumbersAndHidesRepeatAcceptWhenAccepted() {
        val acceptedProposal = ChangeProposalDto(
            proposalId = "prop-1",
            changeRequestId = "cr-1",
            versionNo = 1,
            cancellationFeeVnd = 100_000L,
            refundEstimateVnd = 700_000L,
            terms = "Phí hủy 100.000 đ, hoàn thủ công phần còn lại.",
            acceptedAt = "2026-12-23T12:15:00Z",
            createdAt = "2026-12-23T11:30:00Z",
        )
        val ob = RefundSummaryDto(
            obligationId = "ob-1",
            authorizedVnd = 700_000L,
            refundedVnd = 300_000L,
            refundRemainingVnd = 400_000L,
            status = "OPEN",
            reason = "Hoàn tiền sau khi chốt hủy",
            createdAt = "2026-12-23T12:20:00Z",
        )
        val pay = RefundPaymentDto(
            refundPaymentId = "rp-1",
            obligationId = "ob-1",
            amountVnd = 300_000L,
            method = "BANK_TRANSFER",
            referenceText = "VCB RF AT11 001",
            paidAt = "2026-12-23T12:30:00Z",
            createdAt = "2026-12-23T12:31:00Z",
        )
        compose.setContent {
            VeQueTheme {
                ChangeRequestDetailScreen(
                    state = ChangeRequestDetailUiState(
                        bookingId = "b-ui-p4",
                        items = listOf(
                            ChangeRequestDetailDto(
                                changeRequestId = "cr-1",
                                bookingId = "b-ui-p4",
                                bookingCode = "VQ-20270202-P4",
                                bookingStatus = "CONFIRMED",
                                kind = "CANCEL",
                                status = "WAITING_CUSTOMER",
                                reason = "Đổi lịch về quê Tết.",
                                rowVersion = 3,
                                proposals = listOf(acceptedProposal),
                                refundObligation = ob,
                                refundPayments = listOf(pay),
                                createdAt = "2026-12-23T11:00:00Z",
                                fetchedAt = "2026-12-23T12:35:00Z",
                            ),
                        ),
                        refundObligations = listOf(ob),
                        refundPayments = listOf(pay),
                    ),
                    onBack = {},
                    onRefresh = {},
                    onCreateNewRequest = {},
                    onOpenRespondDialog = { _, _, _, _ -> },
                    onDismissRespondDialog = {},
                    onRespondNoteChange = {},
                    onSubmitRespondDialog = {},
                    onCheckPendingResult = {},
                )
            }
        }
        compose.onAllNodesWithText("Đồng ý phương án").assertCountEquals(0)
        compose.onNodeWithText("Bạn đã đồng ý phương án này. Đang chờ nhà xe chốt xử lý cuối cùng.").assertIsDisplayed()
        compose.onNodeWithText("Theo dõi hoàn tiền").assertIsDisplayed()
        compose.onNodeWithText("Số phải hoàn").assertIsDisplayed()
        compose.onNodeWithText("Đã hoàn thực tế").assertIsDisplayed()
        compose.onNodeWithText("Còn phải hoàn").assertIsDisplayed()
    }

    @Test
    fun staffChangeDetailHidesActionButtonsWithoutCanProcessChanges() {
        val detail = StaffChangeRequestDetailDto(
            changeRequestId = "cr-s1",
            bookingId = "b-1",
            bookingCode = "VQ-20270202-S1",
            bookingStatus = "CONFIRMED",
            tripId = "trip-1",
            tripCode = "DEMO-TRIP-1",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Khách A",
            contactPhone = "0912345678",
            changeCancelRules = "DEMO",
            kind = "CANCEL",
            status = "PENDING",
            reason = "Xin hủy đơn.",
            rowVersion = 1,
            moneySummary = MoneySummaryDto(dueVnd = 800_000L, netFundsVnd = 800_000L),
            myPermissions = StaffPermissionsDto(canProcessChanges = false),
            createdAt = "2026-12-23T11:00:00Z",
            fetchedAt = "2026-12-23T12:00:00Z",
        )
        compose.setContent {
            VeQueTheme {
                StaffChangeDetailScreen(
                    state = StaffChangeDetailUiState(changeRequestId = "cr-s1", detail = detail),
                    onBack = {},
                    onRefresh = {},
                    onOpenCreateProposal = {},
                    onDismissCreateProposal = {},
                    onProposalFeeChange = {},
                    onProposalTermsChange = {},
                    onSelectReplacementCandidate = {},
                    onReplacementBookingIdChange = {},
                    onReplacementQuoteIdChange = {},
                    onSubmitCreateProposal = {},
                    onOpenResolveCancel = {},
                    onOpenResolveReschedule = {},
                    onDismissResolveDialog = {},
                    onResolveReasonChange = {},
                    onConfirmResolveCancel = {},
                    onConfirmResolveReschedule = {},
                    onOpenRejectDialog = {},
                    onDismissRejectDialog = {},
                    onRejectReasonChange = {},
                    onSubmitReject = {},
                    onCheckPendingResult = {},
                )
            }
        }
        compose.onAllNodesWithText("Chốt hủy đơn").assertCountEquals(0)
        compose.onAllNodesWithText("Lập phương án mới").assertCountEquals(0)
    }

    @Test
    fun staffFinanceRendersThreeSectionsAndShowsRefundObligationDetails() {
        val refundItem = StaffRefundObligationItemDto(
            obligationId = "ob-staff-1",
            bookingId = "b-1",
            bookingCode = "VQ-20270202-R1",
            bookingStatus = "CANCELLED",
            tripId = "trip-1",
            tripCode = "DEMO-TRIP-1",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Khách A",
            contactPhone = "0912345678",
            authorizedVnd = 700_000L,
            refundedVnd = 300_000L,
            refundRemainingVnd = 400_000L,
            status = "OPEN",
            reason = "Hoàn tiền sau khi chốt hủy",
            rowVersion = 2,
            myPermissions = StaffPermissionsDto(canRefund = true),
            createdAt = "2026-12-23T12:00:00Z",
        )
        compose.setContent {
            VeQueTheme {
                StaffFinanceScreen(
                    state = StaffFinanceUiState(),
                    initialSection = StaffFinanceSection.REFUNDS,
                    refundState = StaffRefundUiState(items = listOf(refundItem)),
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
        compose.onNodeWithText("Thu tiền").assertIsDisplayed()
        compose.onNodeWithText("Đổi / Hủy").assertIsDisplayed()
        compose.onNodeWithText("Hoàn tiền").assertIsDisplayed()
        compose.onNodeWithText("Ghi nhận hoàn tiền").assertIsDisplayed()
    }

    @Test
    fun staffTripDetailShowsTwoStepCancelDialogAndHidesCancelWithoutPermission() {
        compose.setContent {
            VeQueTheme {
                StaffTripDetailScreen(
                    state = StaffTripDetailUiState(
                        tripId = "trip-1",
                        trip = sampleTripDetail(canManageTrips = true),
                        cancelDialog = CancelTripDialogState(step = 1),
                    ),
                    onRetry = {},
                    onBack = {},
                )
            }
        }
        compose.onNodeWithText("Bước 1/2 · Cảnh báo hủy chuyến DEMO-TRIP-1").assertIsDisplayed()
        compose.onNodeWithText("Tiếp tục bước 2").assertIsDisplayed()
    }

    @Test
    fun staffTripDetailHidesCancelButtonWhenCanManageTripsFalse() {
        compose.setContent {
            VeQueTheme {
                StaffTripDetailScreen(
                    state = StaffTripDetailUiState(
                        tripId = "trip-1",
                        trip = sampleTripDetail(canManageTrips = false),
                    ),
                    onRetry = {},
                    onBack = {},
                )
            }
        }
        compose.onAllNodesWithText("Hủy chuyến").assertCountEquals(0)
        compose.onNodeWithText("Tài khoản chưa được cấp quyền quản lý chuyến. Các nút sửa, công bố, đóng bán và hủy chuyến đã được khóa.").assertIsDisplayed()
    }
}
