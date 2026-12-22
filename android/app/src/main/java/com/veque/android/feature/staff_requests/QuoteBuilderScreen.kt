package com.veque.android.feature.staff_requests

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import com.veque.android.core.ui.quoteLineKindLabel
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.BookingReviewDto
import com.veque.android.feature.booking.BookingRevisionDto
import com.veque.android.feature.booking.BookingTripSnapshotDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PassengerDto
import com.veque.android.feature.trips.TripStopDto

private val LINE_KIND_CHOICES = listOf(
    QuoteBuilderViewModel.KIND_FARE to "Tiền vé",
    QuoteBuilderViewModel.KIND_SURCHARGE to "Phụ thu",
    QuoteBuilderViewModel.KIND_LUGGAGE to "Hành lý",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuoteBuilderScreen(
    state: QuoteBuilderUiState,
    onBack: () -> Unit,
    onRetryLoad: () -> Unit,
    onSwitchToCustomerMode: () -> Unit,
    onAddLine: (String) -> Unit,
    onRemoveLine: (Int) -> Unit,
    onUpdateLineKind: (Int, String) -> Unit,
    onUpdateLineDescription: (Int, String) -> Unit,
    onUpdateLineAmount: (Int, String) -> Unit,
    onPrepayChange: (String) -> Unit,
    onToggleCashOnBoard: (Boolean) -> Unit,
    onToggleBankTransfer: (Boolean) -> Unit,
    onPayeeNameChange: (String) -> Unit,
    onPayeeAccountChange: (String) -> Unit,
    onChangeCancelSummaryChange: (String) -> Unit,
    onSaveDraft: () -> Unit,
    onSendOffer: () -> Unit,
    onCheckPendingResult: () -> Unit,
    onSavedAndBack: () -> Unit,
    onConsumeSavedNavigation: () -> Unit,
) {
    LaunchedEffect(state.savedNavigationEvent) {
        if (state.savedNavigationEvent) {
            onConsumeSavedNavigation()
            onSavedAndBack()
        }
    }

    val stackVertically = LocalDensity.current.fontScale >= 1.3f

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Lập báo giá (N04)") },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("‹ Quay lại")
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
                ErrorBanner(state.error ?: "Quyền nhân viên đã bị thu hồi (403 FORBIDDEN).")
                EmptyState(
                    title = "Không có quyền lập báo giá",
                    description = "Dữ liệu đơn đã được xóa khỏi bộ nhớ. Hãy liên hệ quản trị nhà xe hoặc chuyển về chế độ Hành khách.",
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
                Text("Đang tải dữ liệu đơn để lập báo giá…", style = MaterialTheme.typography.bodyMedium)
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
                ErrorBanner(state.error ?: "Không tải được thông tin đơn.")
                Button(
                    onClick = onRetryLoad,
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
            // Compact booking summary bar
            QuoteCard(title = "Đơn ${detail.code}") {
                Text(
                    text = "Khách: ${detail.currentRevision.contactName} · ${detail.currentRevision.seatCount} chỗ · Revision #${detail.currentRevision.revisionNo}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                val reviewLabel = if (state.hasAcceptedReviewForCurrentRevision) {
                    "Đã duyệt ACCEPTED cho revision #${detail.currentRevision.revisionNo}"
                } else {
                    "Chưa có kết quả duyệt ACCEPTED cho revision hiện hành"
                }
                StatusBadge(
                    label = reviewLabel,
                    tone = if (state.hasAcceptedReviewForCurrentRevision) BadgeTone.SUCCESS else BadgeTone.WARNING,
                )
                state.loadedFromDraftVersion?.let { ver ->
                    InfoBanner("Đang chỉnh tiếp từ bản nháp nội bộ v$ver (khách chưa nhìn thấy).")
                }
            }

            if (!state.hasAcceptedReviewForCurrentRevision) {
                WarningBanner(
                    "Cần duyệt ACCEPTED cho phiên bản yêu cầu hiện tại (#${detail.currentRevision.revisionNo}) trước khi lưu nháp hoặc gửi báo giá. Cả hai nút Lưu nháp (DRAFT) và Gửi cho khách (OFFERED) đều tạm khóa.",
                )
            }

            if (state.sendState != SendState.NOT_SENT || state.pendingOperation != null) {
                SendStateBanner(
                    sendState = state.sendState,
                    errorMessage = state.actionError,
                    onCheckResult = if (state.sendState == SendState.UNKNOWN) onCheckPendingResult else null,
                    onRetry = null,
                )
            }

            // Dynamic quote lines
            QuoteCard(title = "1. Các dòng phí báo giá") {
                state.lines.forEachIndexed { idx, line ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = VeQueThemeTokens.semantic.surfaceSubtle,
                        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Dòng #${idx + 1} · ${quoteLineKindLabel(line.kind)}", style = MaterialTheme.typography.titleSmall)
                                if (state.lines.size > 1) {
                                    TextButton(
                                        onClick = { onRemoveLine(line.localId) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text("Xóa", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LINE_KIND_CHOICES.forEach { (kindCode, kindLabel) ->
                                    FilterChip(
                                        selected = line.kind == kindCode,
                                        onClick = { onUpdateLineKind(line.localId, kindCode) },
                                        label = { Text(kindLabel) },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    )
                                }
                            }

                            state.lineErrors[QuoteBuilderViewModel.kindErrorKey(line.localId)]?.let { kindErr ->
                                Text(
                                    text = kindErr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }

                            VeQueTextField(
                                value = line.description,
                                onValueChange = { onUpdateLineDescription(line.localId, it) },
                                label = "Mô tả khoản phí",
                                errorText = state.lineErrors[QuoteBuilderViewModel.descErrorKey(line.localId)],
                            )

                            val amountHelper = line.amountVnd?.let { VeQueFormatters.formatVnd(it) } ?: "Chưa xác định"
                            VeQueTextField(
                                value = line.amountText,
                                onValueChange = { onUpdateLineAmount(line.localId, it) },
                                label = "Số tiền (VND nguyên · bỏ trống khi lưu nháp)",
                                errorText = state.lineErrors[QuoteBuilderViewModel.amountErrorKey(line.localId)],
                                helperText = "Hiển thị: $amountHelper",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onAddLine(QuoteBuilderViewModel.KIND_SURCHARGE) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("+ Thêm phụ thu")
                    }
                    OutlinedButton(
                        onClick = { onAddLine(QuoteBuilderViewModel.KIND_LUGGAGE) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("+ Thêm phí hành lý")
                    }
                }
            }

            // Prepay & TermsSnapshot
            QuoteCard(title = "2. Tiền trả trước & Điều khoản thanh toán") {
                val prepayDisplay = state.prepayVnd?.let(VeQueFormatters::formatVnd) ?: "Chưa xác định"
                VeQueTextField(
                    value = state.prepayText,
                    onValueChange = onPrepayChange,
                    label = "Tiền cọc / trả trước — prepayVnd (VND nguyên)",
                    errorText = state.prepayError,
                    helperText = "Hiển thị: $prepayDisplay",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = state.allowBankTransfer,
                            role = Role.Checkbox,
                            onValueChange = onToggleBankTransfer,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = state.allowBankTransfer, onCheckedChange = null)
                    Spacer(Modifier.widthIn(min = 8.dp))
                    Text("Cho phép chuyển khoản ngân hàng", style = MaterialTheme.typography.bodyMedium)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = state.allowCashOnBoard,
                            role = Role.Checkbox,
                            onValueChange = onToggleCashOnBoard,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = state.allowCashOnBoard, onCheckedChange = null)
                    Spacer(Modifier.widthIn(min = 8.dp))
                    Text("Cho phép trả tiền mặt khi lên xe", style = MaterialTheme.typography.bodyMedium)
                }

                VeQueTextField(
                    value = state.payeeName,
                    onValueChange = onPayeeNameChange,
                    label = "Tên người / nhà xe nhận tiền",
                )
                VeQueTextField(
                    value = state.payeeAccount,
                    onValueChange = onPayeeAccountChange,
                    label = "Thông tin tài khoản nhận (giả lập)",
                )
                VeQueTextField(
                    value = state.changeCancelSummary,
                    onValueChange = onChangeCancelSummaryChange,
                    label = "Tóm tắt điều khoản đổi / hủy",
                    singleLine = false,
                )
            }

            // Live Long-only Preview
            QuoteCard(title = "3. Xem trước tổng hợp báo giá") {
                PreviewAmountRow(
                    stackVertically = stackVertically,
                    label = "Tổng cộng",
                    value = state.previewTotalVnd?.let(VeQueFormatters::formatVnd) ?: "Chưa xác định",
                    emphasize = true,
                )
                PreviewAmountRow(
                    stackVertically = stackVertically,
                    label = "Tiền trả trước",
                    value = state.prepayVnd?.let(VeQueFormatters::formatVnd) ?: "Chưa xác định",
                    emphasize = false,
                )
                HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                PreviewAmountRow(
                    stackVertically = stackVertically,
                    label = "Còn lại",
                    value = state.previewRemainingVnd?.let(VeQueFormatters::formatVnd) ?: "Chưa xác định",
                    emphasize = false,
                )
            }

            if (!state.hasAcceptedReviewForCurrentRevision) {
                WarningBanner("Chưa thể lưu nháp (DRAFT) hoặc gửi cho khách (OFFERED): Cần duyệt yêu cầu (ACCEPTED) cho phiên bản hiện tại trước.")
            } else {
                state.offerDisabledReason?.let { reason ->
                    WarningBanner("Chưa thể gửi cho khách (OFFERED): $reason")
                }
            }

            val isBusy = state.sendState == SendState.SENDING
            if (stackVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LoadingButton(
                        label = "Gửi báo giá cho khách (OFFERED)",
                        loading = isBusy,
                        loadingLabel = "Đang gửi báo giá…",
                        enabled = state.canSendOffer,
                        onClick = onSendOffer,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedButton(
                        onClick = onSaveDraft,
                        enabled = state.canSaveDraft,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Lưu nháp nội bộ (DRAFT)")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onSaveDraft,
                        enabled = state.canSaveDraft,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Lưu nháp (DRAFT)")
                    }
                    LoadingButton(
                        label = "Gửi cho khách (OFFERED)",
                        loading = isBusy,
                        loadingLabel = "Đang gửi…",
                        enabled = state.canSendOffer,
                        onClick = onSendOffer,
                        modifier = Modifier.weight(1.2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuoteCard(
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun PreviewAmountRow(
    stackVertically: Boolean,
    label: String,
    value: String,
    emphasize: Boolean,
) {
    val valueColor = if (value == "Chưa xác định") {
        VeQueThemeTokens.semantic.warningFg
    } else if (emphasize) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val valueStyle = if (emphasize) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall

    if (stackVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = valueStyle, fontWeight = FontWeight.SemiBold, color = valueColor)
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = valueStyle, fontWeight = FontWeight.SemiBold, color = valueColor)
        }
    }
}

@Preview(name = "QuoteBuilder Draft 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "QuoteBuilder Draft 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun QuoteBuilderDraftScreenPreview() {
    VeQueTheme {
        QuoteBuilderScreen(
            state = QuoteBuilderUiState(
                bookingId = "b-1",
                detail = StaffBookingDetailDto(
                    bookingId = "b-1",
                    code = "VQ-20270202-A1B2C3",
                    status = "PENDING_REVIEW",
                    luggageStatus = "PARTIAL",
                    quoteStatus = "DRAFT_INTERNAL",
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
                        changeCancelRules = "DEMO: nhân viên xem xét",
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
                    latestReview = BookingReviewDto("rv-1", 1, "rev-1", "ACCEPTED", null, emptyList(), "2026-12-22T03:10:00Z"),
                    moneySummary = MoneySummaryDto(),
                    fetchedAt = "2026-12-22T03:30:00Z",
                ),
                loadedFromDraftVersion = 1,
                lines = listOf(
                    EditableQuoteLine(1, QuoteBuilderViewModel.KIND_FARE, "Tiền vé 2 chỗ", "200000"),
                    EditableQuoteLine(2, QuoteBuilderViewModel.KIND_SURCHARGE, "Phụ thu cao điểm Tết (chưa chốt)", ""),
                ),
                prepayText = "",
                payeeName = "Nhà xe A (Demo)",
                payeeAccount = "DEMO-ACC-001",
                changeCancelSummary = "DEMO: nhân viên xem xét",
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
