package com.veque.android.feature.staff_requests

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.FourStatusPanel
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.MoneyBreakdownCard
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import com.veque.android.core.ui.bookingStatusPresentation
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.BookingRevisionDto
import com.veque.android.feature.booking.BookingTripSnapshotDto
import com.veque.android.feature.booking.LuggageItemDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PassengerDto
import com.veque.android.feature.staff_finance.RecordReceiptDialog
import com.veque.android.feature.trips.TripStopDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffRequestDetailScreen(
    state: StaffRequestDetailUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenReviewDialog: () -> Unit,
    onDismissReviewDialog: () -> Unit,
    onSelectOverallDecision: (String) -> Unit,
    onReviewReasonChange: (String) -> Unit,
    onSelectLuggageDecision: (String, String) -> Unit,
    onLuggagePiecesChange: (String, String) -> Unit,
    onLuggageNoteChange: (String, String) -> Unit,
    onSubmitReview: () -> Unit,
    onOpenQuoteBuilder: (String) -> Unit,
    onCheckPendingResult: () -> Unit,
    onOpenConfirmSeatsDialog: () -> Unit = {},
    onDismissConfirmSeatsDialog: () -> Unit = {},
    onConfirmSeats: () -> Unit = {},
    onCheckPendingConfirmResult: () -> Unit = {},
    onOpenDirectReceiptDialog: () -> Unit = {},
    onDismissDirectReceiptDialog: () -> Unit = {},
    onDirectReceiptAmountChange: (String) -> Unit = {},
    onDirectReceiptMethodChange: (String) -> Unit = {},
    onDirectReceiptReferenceChange: (String) -> Unit = {},
    onDirectReceiptReceivedAtChange: (String) -> Unit = {},
    onSubmitDirectReceipt: () -> Unit = {},
    onCheckPendingDirectReceiptResult: () -> Unit = {},
    onOpenAcceptDecision: () -> Unit = {},
    onOpenRejectDecision: () -> Unit = {},
    onDismissDecisionDialog: () -> Unit = {},
    onDecisionReasonChange: (String) -> Unit = {},
    onSubmitDecision: () -> Unit = {},
    onCheckPendingDecisionResult: () -> Unit = {},
) {
    if (state.decisionDialog.visible && state.detail != null) {
        val d = state.detail
        val isAccept = state.decisionDialog.decision == "ACCEPT"
        val availableSeats = (d.tripSellableCapacity - d.tripConfirmedSeats).coerceAtLeast(0)
        val totalFare = d.totalFareVnd.takeIf { it > 0L }
            ?: (d.trip.baseFareVnd * d.currentRevision.seatCount)
        AlertDialog(
            onDismissRequest = onDismissDecisionDialog,
            title = {
                Text(if (isAccept) "Chấp nhận yêu cầu ${d.code}?" else "Từ chối yêu cầu ${d.code}?")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.decisionDialog.submitError?.let { ErrorBanner(it) }
                    if (isAccept) {
                        Text(
                            text = "Xác nhận cấp ${d.currentRevision.seatCount} chỗ cho ${d.currentRevision.contactName} (chuyến hiện còn $availableSeats/${d.tripSellableCapacity} chỗ).",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (totalFare > 0L) {
                            Text(
                                text = "Tổng giá vé công khai: ${VeQueFormatters.formatVnd(totalFare)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else {
                        Text(
                            text = "Nhập lý do từ chối gửi tới khách hàng. Yêu cầu sẽ không chiếm chỗ.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        VeQueTextField(
                            value = state.decisionDialog.reason,
                            onValueChange = onDecisionReasonChange,
                            label = "Lý do từ chối",
                            errorText = state.decisionDialog.reasonError,
                            singleLine = false,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onSubmitDecision,
                    enabled = state.decisionSendState != SendState.SENDING,
                    colors = if (isAccept) {
                        ButtonDefaults.buttonColors()
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        when {
                            state.decisionSendState == SendState.SENDING -> "Đang xử lý…"
                            isAccept -> "Chấp nhận"
                            else -> "Từ chối"
                        },
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissDecisionDialog,
                    enabled = state.decisionSendState != SendState.SENDING,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Đóng")
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.detail?.code ?: "Chi tiết yêu cầu") },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("‹ Quay lại")
                    }
                },
                actions = {
                    if (!state.permissionRevoked) {
                        TextButton(onClick = onRefresh, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Tải lại")
                        }
                    }
                },
            )
        },
    ) { padding ->
        if (state.permissionRevoked) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ErrorBanner(
                    state.error ?: "Quyền nhân viên đã bị thu hồi hoặc đơn nằm ngoài phạm vi truy cập (403 FORBIDDEN).",
                )
                EmptyState(
                    title = "Không có quyền xem yêu cầu này",
                    description = "Dữ liệu chi tiết đã được xóa khỏi bộ nhớ. Hãy liên hệ quản trị nhà xe.",
                )
            }
            return@Scaffold
        }

        val detail = state.detail
        if (state.loading && detail == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                CircularProgressIndicator()
                Text("Đang tải chi tiết yêu cầu…", style = MaterialTheme.typography.bodyMedium)
            }
            return@Scaffold
        }

        if (detail == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ErrorBanner(state.error ?: "Không tải được chi tiết yêu cầu.")
                Button(
                    onClick = onRefresh,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Thử tải lại")
                }
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.error != null) {
                ErrorBanner(state.error)
            }

            if (state.decisionSendState != SendState.NOT_SENT || state.pendingDecisionOperation != null) {
                SendStateBanner(
                    sendState = state.decisionSendState,
                    errorMessage = state.decisionError,
                    onCheckResult = if (state.decisionSendState == SendState.UNKNOWN) onCheckPendingDecisionResult else null,
                    onRetry = null,
                )
            }

            if (detail.status == "CONFIRMED") {
                val semantic = VeQueThemeTokens.semantic
                val availableAfterConfirm = (detail.tripSellableCapacity - detail.tripConfirmedSeats).coerceAtLeast(0)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = semantic.successBg,
                    border = BorderStroke(2.dp, semantic.successFg),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusBadge(label = "Đã chấp nhận & xác nhận chỗ", tone = BadgeTone.SUCCESS)
                        detail.confirmationCode?.takeIf { it.isNotBlank() }?.let { code ->
                            Text(
                                text = "Mã xác nhận chỗ: $code",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = semantic.successFg,
                            )
                        }
                        detail.confirmedAt?.takeIf { it.isNotBlank() }?.let { confirmedAt ->
                            Text(
                                text = "Xác nhận lúc: ${VeQueFormatters.formatIsoDateTimeVn(confirmedAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.successFg,
                            )
                        }
                        Text(
                            text = "Sức chứa chuyến: ${detail.tripConfirmedSeats}/${detail.tripSellableCapacity} chỗ đã xác nhận (còn $availableAfterConfirm chỗ).",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = semantic.successFg,
                        )
                    }
                }
            } else {
                val pres = bookingStatusPresentation(detail.status, null)
                StaffDetailCard(title = "Trạng thái yêu cầu") {
                    StatusBadge(label = pres.label, tone = pres.tone)
                    if (detail.status == "REJECTED") {
                        detail.latestReview?.reason?.takeIf { it.isNotBlank() }?.let { reason ->
                            ErrorBanner("Lý do từ chối: $reason")
                        }
                    } else {
                        Text(
                            text = "Yêu cầu chưa giữ chỗ cho đến khi nhà xe bấm Chấp nhận.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Trip capacity & customer contact
            StaffDetailCard(title = "Chuyến xe, Sức chứa & Liên hệ khách") {
                Text(
                    text = "${detail.trip.code} · ${detail.trip.originName} → ${detail.trip.destinationName}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(detail.trip.departureAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val availableSeats = (detail.tripSellableCapacity - detail.tripConfirmedSeats).coerceAtLeast(0)
                val ratio = if (detail.tripSellableCapacity > 0) {
                    (detail.tripConfirmedSeats.toFloat() / detail.tripSellableCapacity.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                Text(
                    text = "Sức chứa hiện tại: Đã xác nhận ${detail.tripConfirmedSeats} / ${detail.tripSellableCapacity} chỗ (còn $availableSeats chỗ)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                LinearProgressIndicator(
                    progress = { ratio },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = VeQueThemeTokens.semantic.surfaceSubtle,
                )
                HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                Text(
                    text = "Khách liên hệ: ${detail.currentRevision.contactName} · ${detail.currentRevision.contactPhone}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Điểm đón (#${detail.currentRevision.pickupStop.sequenceNo}): ${detail.currentRevision.pickupStop.name}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = "Điểm trả (#${detail.currentRevision.dropoffStop.sequenceNo}): ${detail.currentRevision.dropoffStop.name}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            // Passengers & published fare
            val totalFareVnd = detail.totalFareVnd.takeIf { it > 0L }
                ?: (detail.trip.baseFareVnd * detail.currentRevision.seatCount)
            StaffDetailCard(title = "Hành khách (${detail.currentRevision.seatCount} người)") {
                detail.currentRevision.passengers.forEach { pax ->
                    val booker = if (pax.isBooker) " · Người đặt" else ""
                    Text(
                        text = "• ${pax.sequenceNo}. ${pax.displayName}$booker",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (totalFareVnd > 0L) {
                    HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                    Text(
                        text = "Tổng giá vé công khai: ${VeQueFormatters.formatVnd(totalFareVnd)}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Primary direct actions: Accept or Reject
            if (detail.status in StaffRequestDetailUiState.ACTIONABLE_STATUSES) {
                Button(
                    onClick = onOpenAcceptDecision,
                    enabled = state.canAcceptDirect,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Chấp nhận yêu cầu")
                }
                OutlinedButton(
                    onClick = onOpenRejectDecision,
                    enabled = state.canRejectDirect,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Từ chối yêu cầu", color = MaterialTheme.colorScheme.error)
                }
                if (!detail.myPermissions.canConfirmSeats && !detail.myPermissions.canReview) {
                    WarningBanner("Tài khoản nhân viên hiện chưa được cấp quyền duyệt hoặc xác nhận chỗ.")
                }
            }
        }
    }
}

@Composable
private fun StaffDetailCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Preview(name = "StaffRequestDetail 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StaffRequestDetail 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StaffRequestDetailScreenPreview() {
    VeQueTheme {
        StaffRequestDetailScreen(
            state = StaffRequestDetailUiState(
                bookingId = "b-1",
                detail = StaffBookingDetailDto(
                    bookingId = "b-1",
                    code = "VQ-20270202-A1B2C3",
                    status = "PENDING_REVIEW",
                    luggageStatus = "PENDING",
                    quoteStatus = "NONE",
                    confirmationCode = null,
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
                        childRules = "DEMO: mỗi hành khách dùng một chỗ",
                        luggageRules = "DEMO: duyệt theo kích thước khoang",
                        changeCancelRules = "DEMO: nhân viên xem xét",
                    ),
                    tripConfirmedSeats = 12,
                    tripSellableCapacity = 40,
                    myPermissions = StaffPermissionsDto(canReview = true),
                    currentRevision = BookingRevisionDto(
                        revisionId = "rev-1",
                        revisionNo = 1,
                        policyId = "pol-1",
                        pickupStop = TripStopDto("s1", 1, "Bến xe Miền Đông mới", "TP Thủ Đức", true, false),
                        dropoffStop = TripStopDto("s2", 2, "Bến xe Bắc Vinh", "TP Vinh", false, true),
                        contactName = "Nguyễn Thị Hương",
                        contactPhone = "0912345678",
                        seatCount = 2,
                        passengers = listOf(
                            PassengerDto("p1", 1, "Nguyễn Thị Hương", "ADULT", true),
                            PassengerDto("p2", 2, "Bé Minh", "CHILD_UNDER_6", false),
                        ),
                        luggageItems = listOf(
                            LuggageItemDto("l1", 1, 2, "Vali quần áo ~20kg"),
                            LuggageItemDto("l2", 2, 2, "Thùng xốp đặc sản"),
                        ),
                        submittedAt = "2026-12-22T03:00:00Z",
                    ),
                    moneySummary = MoneySummaryDto(),
                    fetchedAt = "2026-12-22T03:30:00Z",
                ),
            ),
            onBack = {},
            onRefresh = {},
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
