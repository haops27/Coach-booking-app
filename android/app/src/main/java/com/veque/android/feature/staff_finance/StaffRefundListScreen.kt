package com.veque.android.feature.staff_finance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.change.RefundPaymentDto
import com.veque.android.feature.change.refundObligationStatusPresentation
import java.time.Instant

@Composable
fun StaffRefundListScreen(
    state: StaffRefundUiState,
    onRefresh: () -> Unit,
    onSelectTrip: (String?) -> Unit,
    onSelectStatus: (String?) -> Unit,
    onResetFilters: () -> Unit,
    onOpenRecordRefund: (StaffRefundObligationItemDto) -> Unit,
    onDismissRecordRefund: () -> Unit,
    onRefundAmountChange: (String) -> Unit,
    onRefundMethodChange: (String) -> Unit,
    onRefundRecipientNameChange: (String) -> Unit,
    onRefundRecipientAccountChange: (String) -> Unit,
    onRefundReferenceChange: (String) -> Unit,
    onRefundPaidAtChange: (String) -> Unit,
    onSubmitRecordRefund: () -> Unit,
    onCheckPendingResult: () -> Unit,
    onSwitchToCustomerMode: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StaffRefundListContent(
            state = state,
            onRefresh = onRefresh,
            onSelectTrip = onSelectTrip,
            onSelectStatus = onSelectStatus,
            onResetFilters = onResetFilters,
            onOpenRecordRefund = onOpenRecordRefund,
            onDismissRecordRefund = onDismissRecordRefund,
            onRefundAmountChange = onRefundAmountChange,
            onRefundMethodChange = onRefundMethodChange,
            onRefundRecipientNameChange = onRefundRecipientNameChange,
            onRefundRecipientAccountChange = onRefundRecipientAccountChange,
            onRefundReferenceChange = onRefundReferenceChange,
            onRefundPaidAtChange = onRefundPaidAtChange,
            onSubmitRecordRefund = onSubmitRecordRefund,
            onCheckPendingResult = onCheckPendingResult,
            onSwitchToCustomerMode = onSwitchToCustomerMode,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StaffRefundListContent(
    state: StaffRefundUiState,
    onRefresh: () -> Unit,
    onSelectTrip: (String?) -> Unit,
    onSelectStatus: (String?) -> Unit,
    onResetFilters: () -> Unit,
    onOpenRecordRefund: (StaffRefundObligationItemDto) -> Unit,
    onDismissRecordRefund: () -> Unit,
    onRefundAmountChange: (String) -> Unit,
    onRefundMethodChange: (String) -> Unit,
    onRefundRecipientNameChange: (String) -> Unit,
    onRefundRecipientAccountChange: (String) -> Unit,
    onRefundReferenceChange: (String) -> Unit,
    onRefundPaidAtChange: (String) -> Unit,
    onSubmitRecordRefund: () -> Unit,
    onCheckPendingResult: () -> Unit,
    onSwitchToCustomerMode: () -> Unit = {},
) {
    RecordRefundDialog(
        state = state.refundDialog,
        sendState = state.sendState,
        isSubmitting = state.isSubmitting,
        onDismiss = onDismissRecordRefund,
        onAmountChange = onRefundAmountChange,
        onMethodChange = onRefundMethodChange,
        onRecipientNameChange = onRefundRecipientNameChange,
        onRecipientAccountChange = onRefundRecipientAccountChange,
        onReferenceTextChange = onRefundReferenceChange,
        onPaidAtChange = onRefundPaidAtChange,
        onSubmit = onSubmitRecordRefund,
        onCheckPendingResult = onCheckPendingResult,
    )

    if (state.isOffline) {
        OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
    }

    if (state.permissionRevoked) {
        ErrorBanner(message = state.error ?: "Bạn không còn quyền truy cập quản lý hoàn tiền.")
        OutlinedButton(
            onClick = onSwitchToCustomerMode,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text("Về chế độ hành khách")
        }
        return
    }

    if (!state.refundDialog.visible &&
        (state.pendingOperation != null || state.sendState == SendState.UNKNOWN)
    ) {
        SendStateBanner(
            sendState = if (state.isSubmitting) SendState.SENDING else SendState.UNKNOWN,
            errorMessage = state.actionError,
            onCheckResult = onCheckPendingResult,
            onRetry = null,
        )
    } else if (!state.refundDialog.visible && !state.actionError.isNullOrBlank()) {
        ErrorBanner(message = state.actionError)
    }

    // Filters card
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.trips.isNotEmpty()) {
                Text("Lọc theo chuyến", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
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

            Text("Trạng thái nghĩa vụ hoàn", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StaffRefundUiState.STATUS_FILTERS.forEach { status ->
                    FilterChip(
                        selected = state.selectedStatus == status,
                        onClick = { onSelectStatus(status) },
                        label = { Text(refundStatusFilterLabel(status)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
    }

    WarningBanner(
        message = "Hoàn tiền được thực hiện thủ công và tách riêng khỏi việc hủy đơn. Mỗi đợt chi hoàn phải đối chiếu mã tham chiếu thực tế.",
    )

    when {
        state.loading && state.items.isEmpty() -> {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator()
                Text("Đang tải danh sách nghĩa vụ hoàn tiền…", style = MaterialTheme.typography.bodyMedium)
            }
        }

        state.error != null && state.items.isEmpty() -> {
            ErrorBanner(message = state.error)
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Thử tải lại")
            }
        }

        state.items.isEmpty() -> {
            EmptyState(
                title = "Không có nghĩa vụ hoàn tiền phù hợp",
                description = if (state.hasActiveFilter) {
                    "Thử đặt lại bộ lọc chuyến hoặc trạng thái để xem toàn bộ nghĩa vụ hoàn tiền."
                } else {
                    "Hiện chưa phát sinh nghĩa vụ hoàn tiền nào trong phạm vi của bạn."
                },
            )
            if (state.hasActiveFilter) {
                OutlinedButton(
                    onClick = onResetFilters,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Đặt lại bộ lọc")
                }
            }
        }

        else -> {
            if (state.error != null && !state.isOffline) {
                ErrorBanner(message = state.error)
            }

            state.items.forEach { item ->
                StaffRefundObligationCard(
                    item = item,
                    canRecord = state.canRecordRefund(item),
                    onOpenRecordRefund = { onOpenRecordRefund(item) },
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StaffRefundObligationCard(
    item: StaffRefundObligationItemDto,
    canRecord: Boolean,
    onOpenRecordRefund: () -> Unit,
) {
    val (statusLabel, statusTone) = refundObligationStatusPresentation(item.status)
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
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = item.bookingCode,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusBadge(label = statusLabel, tone = statusTone)
            }

            Text(
                text = "${item.contactName} · ${item.contactPhone}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "${item.tripCode} · ${item.originName} → ${item.destinationName} · ${VeQueFormatters.formatIsoDateTimeVn(item.departureAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = item.reason,
                style = MaterialTheme.typography.bodySmall,
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = VeQueThemeTokens.semantic.surfaceSubtle,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    RefundFlowRow("Số phải hoàn", VeQueFormatters.formatVnd(item.authorizedVnd))
                    RefundFlowRow("Đã hoàn thực tế", VeQueFormatters.formatVnd(item.refundedVnd))
                    HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                    RefundFlowRow("Còn phải hoàn", VeQueFormatters.formatVnd(item.refundRemainingVnd), highlight = true)
                }
            }

            if (item.payments.isNotEmpty()) {
                Text(
                    text = "Lịch sử chi hoàn (${item.payments.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                item.payments.forEach { pay ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = VeQueThemeTokens.semantic.surfaceSubtle,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "+ ${VeQueFormatters.formatVnd(pay.amountVnd)}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = VeQueThemeTokens.semantic.successFg,
                                )
                                StatusBadge(
                                    label = if (pay.method == "CASH") "Tiền mặt" else "Chuyển khoản",
                                    tone = BadgeTone.INFO,
                                )
                            }
                            Text(
                                text = "Mã tham chiếu: ${pay.referenceText}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "Chi hoàn lúc ${VeQueFormatters.formatIsoDateTimeVn(pay.paidAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (item.status == "OPEN") {
                if (!item.myPermissions.canRefund) {
                    WarningBanner(
                        message = "Tài khoản chưa được cấp quyền ghi nhận chi hoàn.",
                    )
                }
                Button(
                    onClick = onOpenRecordRefund,
                    enabled = canRecord,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Ghi nhận hoàn tiền")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RefundFlowRow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun refundStatusFilterLabel(status: String?): String = when (status) {
    null -> "Tất cả"
    "OPEN" -> "Đang mở"
    "CLOSED" -> "Đã hoàn đủ"
    "VOID" -> "Đã hủy nghĩa vụ"
    else -> status
}

// ================= PREVIEWS (360dp · 100% & 150%) =================

internal fun previewStaffRefundState(): StaffRefundUiState = StaffRefundUiState(
    items = listOf(
        StaffRefundObligationItemDto(
            obligationId = "ob-1",
            bookingId = "b-1",
            bookingCode = "VQ-20270202-A1B2C3",
            bookingStatus = "CANCELLED",
            changeRequestId = "cr-1",
            tripId = "t-1",
            tripCode = "DEMO-TRIP-1",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            authorizedVnd = 300_000L,
            refundedVnd = 100_000L,
            refundRemainingVnd = 200_000L,
            status = "OPEN",
            reason = "Hủy đơn theo phương án v2",
            rowVersion = 1,
            payments = listOf(
                RefundPaymentDto(
                    refundPaymentId = "rp-1",
                    obligationId = "ob-1",
                    amountVnd = 100_000L,
                    method = "BANK_TRANSFER",
                    referenceText = "VCB HOAN TIEN 231226 001",
                    paidAt = "2026-12-23T12:00:00Z",
                    createdAt = "2026-12-23T12:01:00Z",
                ),
            ),
            myPermissions = StaffPermissionsDto(canRefund = true),
            createdAt = "2026-12-23T11:30:00Z",
        ),
        StaffRefundObligationItemDto(
            obligationId = "ob-2",
            bookingId = "b-2",
            bookingCode = "VQ-20270203-D4E5F6",
            bookingStatus = "CANCELLED",
            tripId = "t-2",
            tripCode = "DEMO-TRIP-2",
            originName = "TP Hồ Chí Minh",
            destinationName = "Thanh Hóa",
            departureAt = "2027-02-03T01:00:00Z",
            contactName = "Trần Văn Minh",
            contactPhone = "0987654321",
            authorizedVnd = 400_000L,
            refundedVnd = 400_000L,
            refundRemainingVnd = 0L,
            status = "CLOSED",
            reason = "Nhà xe hủy chuyến do sự cố kỹ thuật",
            rowVersion = 2,
            payments = emptyList(),
            myPermissions = StaffPermissionsDto(canRefund = true),
            createdAt = "2026-12-23T10:00:00Z",
        ),
    ),
    fetchedAt = Instant.parse("2026-12-23T12:15:00Z"),
)

@Preview(name = "StaffRefundList 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StaffRefundList 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StaffRefundListScreenPreview() {
    VeQueTheme {
        StaffRefundListScreen(
            state = previewStaffRefundState(),
            onRefresh = {},
            onSelectTrip = {},
            onSelectStatus = {},
            onResetFilters = {},
            onOpenRecordRefund = {},
            onDismissRecordRefund = {},
            onRefundAmountChange = {},
            onRefundMethodChange = {},
            onRefundRecipientNameChange = {},
            onRefundRecipientAccountChange = {},
            onRefundReferenceChange = {},
            onRefundPaidAtChange = {},
            onSubmitRecordRefund = {},
            onCheckPendingResult = {},
        )
    }
}
