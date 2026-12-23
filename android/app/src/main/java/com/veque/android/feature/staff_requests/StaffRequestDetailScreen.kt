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
import androidx.compose.material3.Button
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
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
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
    onSwitchToCustomerMode: () -> Unit,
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
) {
    LuggageReviewDialog(
        state = state.reviewDialog,
        submitting = state.sendState == SendState.SENDING,
        onSelectOverallDecision = onSelectOverallDecision,
        onReasonChange = onReviewReasonChange,
        onSelectLuggageDecision = onSelectLuggageDecision,
        onLuggagePiecesChange = onLuggagePiecesChange,
        onLuggageNoteChange = onLuggageNoteChange,
        onSubmit = onSubmitReview,
        onDismiss = onDismissReviewDialog,
    )

    if (state.showConfirmSeatsDialog && state.detail != null) {
        ConfirmSeatsDialog(
            detail = state.detail,
            onConfirm = onConfirmSeats,
            onDismiss = onDismissConfirmSeatsDialog,
        )
    }

    RecordReceiptDialog(
        state = state.receiptDialog,
        onDismiss = onDismissDirectReceiptDialog,
        onAmountChange = onDirectReceiptAmountChange,
        onMethodChange = onDirectReceiptMethodChange,
        onReferenceChange = onDirectReceiptReferenceChange,
        onReceivedAtChange = onDirectReceiptReceivedAtChange,
        onSubmit = onSubmitDirectReceipt,
        onCheckPendingResult = onCheckPendingDirectReceiptResult,
    )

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
                    description = "Dữ liệu chi tiết đã được xóa khỏi bộ nhớ. Hãy liên hệ quản trị nhà xe hoặc chuyển về chế độ Hành khách.",
                )
                Button(
                    onClick = onSwitchToCustomerMode,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Chuyển về chế độ Hành khách")
                }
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

            if (state.sendState != SendState.NOT_SENT || state.pendingOperation != null) {
                SendStateBanner(
                    sendState = state.sendState,
                    errorMessage = state.actionError,
                    onCheckResult = if (state.sendState == SendState.UNKNOWN) onCheckPendingResult else null,
                    onRetry = null,
                )
            }

            if (!state.receiptDialog.visible &&
                (state.receiptDialog.sendState == SendState.UNKNOWN || state.receiptDialog.pendingOperation != null)
            ) {
                SendStateBanner(
                    sendState = state.receiptDialog.sendState,
                    errorMessage = state.receiptDialog.submitError,
                    onCheckResult = onCheckPendingDirectReceiptResult,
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
                        StatusBadge(label = "Đã xác nhận chỗ (CONFIRMED)", tone = BadgeTone.SUCCESS)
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
                            text = "Sức chứa chuyến cập nhật: ${detail.tripConfirmedSeats}/${detail.tripSellableCapacity} chỗ đã xác nhận (còn $availableAfterConfirm chỗ).",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = semantic.successFg,
                        )
                    }
                }
            } else {
                InfoBanner("Duyệt ở bước này chưa phân bổ chỗ. Sức chứa chuyến chỉ giảm khi xác nhận chỗ nguyên tử ở bước N06/N07.")
            }

            if (!detail.myPermissions.canReview) {
                WarningBanner("Tài khoản nhân viên hiện chưa được cấp quyền duyệt yêu cầu và lập báo giá.")
            }

            FourStatusPanel(
                bookingStatus = detail.status,
                luggageStatus = detail.luggageStatus,
                quoteStatus = detail.quoteStatus,
                moneySummary = detail.moneySummary,
                isOffline = false,
                fetchedAtMillis = VeQueFormatters.parseIsoInstant(detail.fetchedAt)?.toEpochMilli(),
                hasPendingReconcile = state.pendingOperation != null ||
                    state.pendingConfirmOperation != null ||
                    state.receiptDialog.pendingOperation != null,
                confirmationCode = if (detail.status == "CONFIRMED") detail.confirmationCode else null,
            )

            // Checklist N07 & atomic seat confirmation (N06, N07, SD11)
            if (detail.status == "WAITING_CONFIRMATION" ||
                detail.confirmationChecklist != null ||
                state.confirmError != null ||
                state.pendingConfirmOperation != null
            ) {
                ConfirmationChecklistCard(
                    checklist = detail.confirmationChecklist,
                    bookingStatus = detail.status,
                    canConfirmSeatsPermission = detail.myPermissions.canConfirmSeats,
                    canOpenConfirmSeats = state.canOpenConfirmSeats,
                    confirmSendState = state.confirmSendState,
                    confirmError = state.confirmError,
                    onOpenConfirmSeatsDialog = onOpenConfirmSeatsDialog,
                    onCheckPendingConfirmResult = onCheckPendingConfirmResult,
                )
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

            // Passengers & seats
            StaffDetailCard(title = "Hành khách & Số chỗ (${detail.currentRevision.seatCount} chỗ)") {
                Text(
                    text = "Phiên bản yêu cầu #${detail.currentRevision.revisionNo} · ${detail.currentRevision.passengers.size} hành khách",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                detail.currentRevision.passengers.forEach { pax ->
                    val booker = if (pax.isBooker) " · Người đặt" else ""
                    Text(
                        text = "• ${pax.sequenceNo}. ${pax.displayName}$booker",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            // Luggage + latest review decisions
            StaffDetailCard(title = "Hành lý & Kết quả duyệt gần nhất") {
                val decisionsById = detail.latestReview?.luggageDecisions
                    ?.associateBy { it.luggageItemId }
                    .orEmpty()
                if (detail.currentRevision.luggageItems.isEmpty()) {
                    Text(
                        text = "Đơn này không có hành lý ký gửi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    detail.currentRevision.luggageItems.forEach { item ->
                        val dec = decisionsById[item.id]
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = VeQueThemeTokens.semantic.surfaceSubtle,
                            border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "${item.description} (${item.pieceCount} kiện)",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                when (dec?.decision) {
                                    "ACCEPTED" -> StatusBadge("Chấp nhận đủ (${dec.acceptedPieces}/${item.pieceCount} kiện)", tone = BadgeTone.SUCCESS)
                                    "PARTIAL" -> {
                                        StatusBadge("Một phần (${dec.acceptedPieces}/${item.pieceCount} kiện)", tone = BadgeTone.WARNING)
                                        dec.note?.let { Text("Ghi chú: $it", style = MaterialTheme.typography.bodySmall) }
                                    }
                                    "REJECTED" -> {
                                        StatusBadge("Từ chối (0/${item.pieceCount} kiện)", tone = BadgeTone.ERROR)
                                        dec.note?.let { Text("Lý do: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                                    }
                                    else -> StatusBadge("Chờ duyệt", tone = BadgeTone.NEUTRAL)
                                }
                            }
                        }
                    }
                }
            }

            if (detail.myPermissions.canReceiveMoney) {
                OutlinedButton(
                    onClick = onOpenDirectReceiptDialog,
                    enabled = state.canOpenDirectReceipt,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Ghi thu tiền trực tiếp")
                }
            }

            // Primary actions
            Button(
                onClick = onOpenReviewDialog,
                enabled = state.canOpenReview,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Duyệt chỗ & hành lý")
            }

            OutlinedButton(
                onClick = { onOpenQuoteBuilder(detail.bookingId) },
                enabled = state.canOpenQuote,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Lập / Sửa báo giá")
            }

            if (
                detail.myPermissions.canReview &&
                detail.status in StaffRequestDetailUiState.QUOTABLE_STATUSES &&
                !state.hasAcceptedReviewForCurrentRevision
            ) {
                Text(
                    text = "Cần duyệt ACCEPTED cho phiên bản yêu cầu hiện tại trước khi lập hoặc sửa báo giá.",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeQueThemeTokens.semantic.warningFg,
                )
            }

            // History: quotes (including DRAFT internal), revisions, reviews
            val allQuotes = buildList {
                detail.currentQuote?.let { add(it) }
                detail.quoteHistory.forEach { q ->
                    if (none { it.quoteId == q.quoteId }) add(q)
                }
            }.sortedByDescending { it.versionNo }

            if (allQuotes.isNotEmpty()) {
                StaffDetailCard(title = "Báo giá & Lịch sử báo giá (${allQuotes.size})") {
                    allQuotes.forEach { quote ->
                        if (quote.status == "DRAFT") {
                            StatusBadge(
                                label = "Bản nháp nội bộ — chưa gửi khách",
                                tone = BadgeTone.WARNING,
                            )
                        }
                        MoneyBreakdownCard(
                            lines = quote.lines,
                            totalVnd = quote.totalVnd,
                            prepayVnd = quote.prepayVnd,
                            title = if (quote.status == "DRAFT") "Báo giá nháp nội bộ" else "Báo giá",
                            versionNo = quote.versionNo,
                            quoteStatus = quote.status,
                        )
                    }
                }
            }

            if (detail.revisionHistory.isNotEmpty() || detail.reviewHistory.isNotEmpty()) {
                StaffDetailCard(title = "Lịch sử phiên bản & duyệt") {
                    detail.revisionHistory.forEach { rev ->
                        Text(
                            text = "• Revision #${rev.revisionNo}: ${rev.seatCount} chỗ, ${rev.passengers.size} người, ${rev.luggageItems.size} nhóm đồ (${VeQueFormatters.formatIsoDateTimeVn(rev.submittedAt)})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    detail.reviewHistory.forEach { revw ->
                        val reasonPart = revw.reason?.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()
                        Text(
                            text = "• Review #${revw.reviewNo}: ${revw.decision}$reasonPart (${VeQueFormatters.formatIsoDateTimeVn(revw.createdAt)})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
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
