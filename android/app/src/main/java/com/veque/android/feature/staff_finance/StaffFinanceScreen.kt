package com.veque.android.feature.staff_finance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.MoneySummaryDto

enum class StaffFinanceSection(val label: String) {
    RECEIPTS("Thu tiền"),
    CHANGES("Đổi / Hủy"),
    REFUNDS("Hoàn tiền"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StaffFinanceScreen(
    state: StaffFinanceUiState,
    onSelectTrip: (String?) -> Unit,
    onSelectStatus: (ClaimStatusFilter) -> Unit,
    onResetFilters: () -> Unit,
    onRefresh: () -> Unit,
    onOpenBookingDetail: (String) -> Unit,
    onOpenReceiptForClaim: (StaffPaymentClaimItemDto) -> Unit,
    onDismissReceiptDialog: () -> Unit,
    onReceiptAmountChange: (String) -> Unit,
    onReceiptMethodChange: (String) -> Unit,
    onReceiptReferenceChange: (String) -> Unit,
    onReceiptReceivedAtChange: (String) -> Unit,
    onSubmitRecordReceipt: () -> Unit,
    onCheckPendingReceiptResult: () -> Unit,
    onOpenReviewClaimDialog: (StaffPaymentClaimItemDto) -> Unit,
    onDismissReviewClaimDialog: () -> Unit,
    onReviewDecisionChange: (String) -> Unit,
    onReviewNoteChange: (String) -> Unit,
    onSubmitReviewClaim: () -> Unit,
    onCheckPendingReviewResult: () -> Unit,
    onSwitchToCustomerMode: () -> Unit,
    bottomBar: @Composable () -> Unit,
    initialSection: StaffFinanceSection = StaffFinanceSection.RECEIPTS,
    requestedSection: StaffFinanceSection? = null,
    onConsumeRequestedSection: () -> Unit = {},
    onOpenChangeRequests: () -> Unit = {},
    refundState: StaffRefundUiState = StaffRefundUiState(),
    onRefreshRefunds: () -> Unit = {},
    onSelectRefundTrip: (String?) -> Unit = {},
    onSelectRefundStatus: (String?) -> Unit = {},
    onResetRefundFilters: () -> Unit = {},
    onOpenRecordRefund: (StaffRefundObligationItemDto) -> Unit = {},
    onDismissRecordRefund: () -> Unit = {},
    onRefundAmountChange: (String) -> Unit = {},
    onRefundMethodChange: (String) -> Unit = {},
    onRefundRecipientNameChange: (String) -> Unit = {},
    onRefundRecipientAccountChange: (String) -> Unit = {},
    onRefundReferenceChange: (String) -> Unit = {},
    onRefundPaidAtChange: (String) -> Unit = {},
    onSubmitRecordRefund: () -> Unit = {},
    onCheckPendingRefundResult: () -> Unit = {},
) {
    var activeSection by rememberSaveable { mutableStateOf(initialSection) }
    LaunchedEffect(requestedSection) {
        if (requestedSection != null) {
            activeSection = requestedSection
            onConsumeRequestedSection()
        }
    }
    RecordReceiptDialog(
        state = state.receiptDialog,
        onDismiss = onDismissReceiptDialog,
        onAmountChange = onReceiptAmountChange,
        onMethodChange = onReceiptMethodChange,
        onReferenceChange = onReceiptReferenceChange,
        onReceivedAtChange = onReceiptReceivedAtChange,
        onSubmit = onSubmitRecordReceipt,
        onCheckPendingResult = onCheckPendingReceiptResult,
    )

    if (state.reviewDialog.visible) {
        ReviewClaimDialog(
            state = state.reviewDialog,
            onDecisionChange = onReviewDecisionChange,
            onNoteChange = onReviewNoteChange,
            onSubmit = onSubmitReviewClaim,
            onCheckPendingResult = onCheckPendingReviewResult,
            onDismiss = onDismissReviewClaimDialog,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tài chính & Đối soát") },
                actions = {
                    if (!state.permissionRevoked && activeSection != StaffFinanceSection.CHANGES) {
                        TextButton(
                            onClick = {
                                if (activeSection == StaffFinanceSection.REFUNDS) onRefreshRefunds() else onRefresh()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Tải lại")
                        }
                    }
                },
            )
        },
        bottomBar = bottomBar,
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
                    state.error ?: "Quyền nhân viên đã bị thu hồi hoặc ngoài phạm vi truy cập (403 FORBIDDEN).",
                )
                EmptyState(
                    title = "Không có quyền truy cập Tài chính nhà xe",
                    description = "Dữ liệu tài chính đã được xóa khỏi bộ nhớ. Liên hệ quản trị nhà xe hoặc chuyển về chế độ Hành khách.",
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Phase 4: 3 clear finance & after-sales sections (N05 · N09 · N10)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StaffFinanceSection.entries.forEach { section ->
                    FilterChip(
                        selected = activeSection == section,
                        onClick = { activeSection = section },
                        label = { Text(section.label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            when (activeSection) {
                StaffFinanceSection.CHANGES -> {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Hàng đợi đề nghị đổi chuyến / hủy đơn",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Xem toàn bộ đề nghị đổi chuyến, hủy đơn từ khách và hồ sơ hủy chuyến từ nhà xe để lập phương án hoặc chốt xử lý nguyên tử.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = onOpenChangeRequests,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Mở hàng đợi đổi / hủy")
                            }
                        }
                    }
                }

                StaffFinanceSection.REFUNDS -> {
                    StaffRefundListContent(
                        state = refundState,
                        onRefresh = onRefreshRefunds,
                        onSelectTrip = onSelectRefundTrip,
                        onSelectStatus = onSelectRefundStatus,
                        onResetFilters = onResetRefundFilters,
                        onOpenRecordRefund = onOpenRecordRefund,
                        onDismissRecordRefund = onDismissRecordRefund,
                        onRefundAmountChange = onRefundAmountChange,
                        onRefundMethodChange = onRefundMethodChange,
                        onRefundRecipientNameChange = onRefundRecipientNameChange,
                        onRefundRecipientAccountChange = onRefundRecipientAccountChange,
                        onRefundReferenceChange = onRefundReferenceChange,
                        onRefundPaidAtChange = onRefundPaidAtChange,
                        onSubmitRecordRefund = onSubmitRecordRefund,
                        onCheckPendingResult = onCheckPendingRefundResult,
                        onSwitchToCustomerMode = onSwitchToCustomerMode,
                    )
                }

                StaffFinanceSection.RECEIPTS -> {
            if (state.isOffline) {
                OfflineFreshnessBanner(fetchedAt = VeQueFormatters.parseIsoInstant(state.fetchedAt))
            } else if (state.fetchedAt != null) {
                Text(
                    text = "Cập nhật từ máy chủ lúc ${VeQueFormatters.formatIsoDateTimeVn(state.fetchedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state.infoMessage?.let { InfoBanner(it) }

            if (state.pendingReceiptOp != null && !state.receiptDialog.visible) {
                SendStateBanner(
                    sendState = if (state.reconcilingKey == state.pendingReceiptOp.clientKey) SendState.SENDING else SendState.UNKNOWN,
                    onCheckResult = onCheckPendingReceiptResult,
                )
            }

            if (state.pendingReviewOp != null && !state.reviewDialog.visible) {
                SendStateBanner(
                    sendState = if (state.reconcilingKey == state.pendingReviewOp.clientKey) SendState.SENDING else SendState.UNKNOWN,
                    onCheckResult = onCheckPendingReviewResult,
                )
            }

            if (state.error != null && !state.isOffline) {
                ErrorBanner(state.error)
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Thử tải lại")
                }
            }

            // Trip filter row
            if (state.trips.isNotEmpty()) {
                Text("Lọc theo chuyến", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.selectedTripId == null,
                        onClick = { onSelectTrip(null) },
                        label = { Text("Tất cả chuyến") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    state.trips.forEach { trip ->
                        FilterChip(
                            selected = state.selectedTripId == trip.tripId,
                            onClick = { onSelectTrip(trip.tripId) },
                            label = { Text(trip.code) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }

            // 5 claim status filter chips
            Text("Trạng thái khai báo", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ClaimStatusFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.selectedStatus == filter,
                        onClick = { onSelectStatus(filter) },
                        label = { Text(filter.label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            InfoBanner(
                message = "Số tiền khách tự khai không tự cộng vào tiền thực nhận. Chỉ khi nhân viên có quyền thu tiền xác nhận thực nhận, sổ tiền mới ghi nhận.",
            )

            when {
                state.loading && state.items.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator()
                        Text("Đang tải hàng đợi đối soát…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                state.items.isEmpty() -> {
                    EmptyState(
                        title = "Không có khai báo chuyển tiền khớp bộ lọc",
                        description = "Thử chuyển sang trạng thái \"Tất cả\" hoặc chọn chuyến khác.",
                    )
                    OutlinedButton(
                        onClick = onResetFilters,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Đặt lại bộ lọc")
                    }
                }
                else -> {
                    state.items.forEach { claim ->
                        StaffClaimCard(
                            claim = claim,
                            isOffline = state.isOffline,
                            onOpenBookingDetail = { onOpenBookingDetail(claim.bookingId) },
                            onOpenReceipt = { onOpenReceiptForClaim(claim) },
                            onOpenReview = { onOpenReviewClaimDialog(claim) },
                        )
                    }
                }
            }
                }
            }
        }
    }
}

@Composable
private fun StaffClaimCard(
    claim: StaffPaymentClaimItemDto,
    isOffline: Boolean,
    onOpenBookingDetail: () -> Unit,
    onOpenReceipt: () -> Unit,
    onOpenReview: () -> Unit,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    val semantic = VeQueThemeTokens.semantic
    val (statusLabel, statusTone) = when (claim.status) {
        "PENDING" -> "Chờ kiểm tra" to BadgeTone.WARNING
        "NEEDS_REVIEW" -> "Cần bổ sung" to BadgeTone.INFO
        "MATCHED" -> "Đã đối soát" to BadgeTone.SUCCESS
        "REJECTED" -> "Từ chối" to BadgeTone.ERROR
        else -> claim.status to BadgeTone.NEUTRAL
    }
    val canAct = claim.myPermissions.canReceiveMoney &&
        claim.status in StaffFinanceViewModel.REVIEWABLE_CLAIM_STATUSES &&
        !isOffline

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantic.borderDefault),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (stackVertically) {
                Text(claim.bookingCode, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                StatusBadge(label = statusLabel, tone = statusTone)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(claim.bookingCode, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    StatusBadge(label = statusLabel, tone = statusTone)
                }
            }

            Text(
                text = "${claim.contactName} · ${claim.contactPhone}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "${claim.tripCode} · ${claim.originName} → ${claim.destinationName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = semantic.surfaceSubtle,
                border = BorderStroke(1.dp, semantic.borderDefault),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Khách tự khai: ${VeQueFormatters.formatVnd(claim.claimedVnd.coerceAtLeast(0L))} (chưa cộng vào thực nhận)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = semantic.warningFg,
                    )
                    Text(
                        text = "Tham chiếu: ${claim.referenceText}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = "Giờ báo chuyển: ${VeQueFormatters.formatIsoDateTimeVn(claim.claimedPaidAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            HorizontalDivider(color = semantic.borderDefault)

            val m = claim.moneySummary
            Text(
                text = "Tổng phí: ${VeQueFormatters.formatVnd(m.dueVnd.coerceAtLeast(0L))} · Thực nhận: ${VeQueFormatters.formatVnd(m.netFundsVnd.coerceAtLeast(0L))} · Còn phải trả: ${VeQueFormatters.formatVnd(m.remainingVnd.coerceAtLeast(0L))}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            claim.reviewNote?.takeIf { it.isNotBlank() }?.let { note ->
                Text(
                    text = "Ghi chú đối soát: $note",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (claim.status == "REJECTED") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!claim.myPermissions.canReceiveMoney && claim.status in StaffFinanceViewModel.REVIEWABLE_CLAIM_STATUSES) {
                WarningBanner("Tài khoản chưa được cấp quyền thu tiền.")
            }

            if (claim.status in StaffFinanceViewModel.REVIEWABLE_CLAIM_STATUSES) {
                Button(
                    onClick = onOpenReceipt,
                    enabled = canAct,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Xác nhận thực nhận")
                }
                OutlinedButton(
                    onClick = onOpenReview,
                    enabled = canAct,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Chưa khớp / Từ chối")
                }
            }

            TextButton(
                onClick = onOpenBookingDetail,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Mở chi tiết đơn & Checklist N07 →")
            }
        }
    }
}

@Composable
private fun ReviewClaimDialog(
    state: ReviewClaimDialogState,
    onDecisionChange: (String) -> Unit,
    onNoteChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onCheckPendingResult: () -> Unit,
    onDismiss: () -> Unit,
) {
    val inputsEnabled = state.sendState != SendState.SENDING && state.sendState != SendState.UNKNOWN
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chưa khớp / Từ chối · ${state.bookingCode}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InfoBanner("Thao tác này chỉ cập nhật trạng thái khai báo của khách, không cộng tiền vào sổ.")

                if (state.sendState == SendState.UNKNOWN) {
                    SendStateBanner(
                        sendState = SendState.UNKNOWN,
                        errorMessage = state.submitError,
                        onCheckResult = onCheckPendingResult,
                    )
                } else if (!state.submitError.isNullOrBlank()) {
                    ErrorBanner(state.submitError)
                }

                state.infoMessage?.let { InfoBanner(it) }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                    RadioButton(
                        selected = state.decision == "NEEDS_REVIEW",
                        onClick = { if (inputsEnabled) onDecisionChange("NEEDS_REVIEW") },
                        enabled = inputsEnabled,
                    )
                    Text("Cần bổ sung thông tin")
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                    RadioButton(
                        selected = state.decision == "REJECTED",
                        onClick = { if (inputsEnabled) onDecisionChange("REJECTED") },
                        enabled = inputsEnabled,
                    )
                    Text("Từ chối khai báo")
                }

                VeQueTextField(
                    value = state.reviewNote,
                    onValueChange = onNoteChange,
                    label = "Ghi chú phản hồi (2–300 ký tự)",
                    singleLine = false,
                    errorText = state.noteError,
                    helperText = "${state.reviewNote.trim().length} / ${StaffFinanceValidator.REVIEW_NOTE_MAX_LENGTH} ký tự.",
                    enabled = inputsEnabled,
                )
            }
        },
        confirmButton = {
            LoadingButton(
                label = "Lưu kết quả đối soát",
                loading = state.sendState == SendState.SENDING,
                loadingLabel = "Đang lưu…",
                enabled = state.canSubmit,
                onClick = onSubmit,
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Hủy")
            }
        },
    )
}

@Preview(name = "StaffFinanceScreen 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StaffFinanceScreen 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StaffFinanceScreenPreview() {
    VeQueTheme {
        StaffFinanceScreen(
            state = StaffFinanceUiState(
                fetchedAt = "2026-12-22T15:35:00Z",
                selectedStatus = ClaimStatusFilter.PENDING,
                items = listOf(
                    StaffPaymentClaimItemDto(
                        claimId = "c-1",
                        bookingId = "b-1",
                        bookingCode = "VQ-20270202-A1B2C3",
                        bookingStatus = "WAITING_CONFIRMATION",
                        tripId = "trip-1",
                        tripCode = "DEMO-TRIP-1",
                        originName = "TP Hồ Chí Minh",
                        destinationName = "Nghệ An",
                        departureAt = "2027-02-02T01:00:00Z",
                        contactName = "Nguyễn Thị Hương",
                        contactPhone = "0912345678",
                        claimedVnd = 100_000L,
                        claimedPaidAt = "2026-12-22T15:30:00Z",
                        referenceText = "VCB 221226 100K VQ-A1B2C3",
                        status = "PENDING",
                        reviewNote = null,
                        createdAt = "2026-12-22T15:31:00Z",
                        prepayVnd = 100_000L,
                        moneySummary = MoneySummaryDto(
                            dueVnd = 200_000L,
                            netFundsVnd = 0L,
                            remainingVnd = 200_000L,
                            excessVnd = 0L,
                            pendingClaimVnd = 100_000L,
                        ),
                        myPermissions = StaffPermissionsDto(canReceiveMoney = true),
                    ),
                ),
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
            refundState = previewStaffRefundState(),
        )
    }
}

@Preview(name = "StaffFinanceScreen RefundsTab 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StaffFinanceScreen RefundsTab 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StaffFinanceScreenRefundsPreview() {
    VeQueTheme {
        StaffFinanceScreen(
            state = StaffFinanceUiState(),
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
            initialSection = StaffFinanceSection.REFUNDS,
            refundState = previewStaffRefundState(),
        )
    }
}
