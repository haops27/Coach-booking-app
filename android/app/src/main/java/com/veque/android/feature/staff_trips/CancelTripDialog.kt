package com.veque.android.feature.staff_trips

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner

data class CancelTripDialogState(
    val step: Int = 0, // 0 = closed, 1 = warning impact, 2 = mandatory reason & final confirm
    val reason: String = "",
    val reasonError: String? = null,
    val submitError: String? = null,
) {
    val visible: Boolean get() = step > 0
}

@Composable
fun CancelTripDialog(
    tripCode: String,
    confirmedSeats: Int,
    state: CancelTripDialogState,
    sendState: SendState,
    onDismiss: () -> Unit,
    onProceedStep2: () -> Unit,
    onBackStep1: () -> Unit,
    onReasonChange: (String) -> Unit,
    onConfirmCancel: () -> Unit,
    onCheckPendingResult: () -> Unit,
) {
    if (!state.visible) return
    val isSending = sendState == SendState.SENDING
    val isLocked = isSending || sendState == SendState.UNKNOWN

    if (state.step == 1) {
        AlertDialog(
            onDismissRequest = { if (!isSending) onDismiss() },
            title = { Text("Bước 1/2 · Cảnh báo hủy chuyến $tripCode") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ErrorBanner(
                        message = "Chuyến này hiện có $confirmedSeats chỗ đã xác nhận đang bị ảnh hưởng. Thao tác hủy chuyến không thể hoàn tác.",
                    )
                    WarningBanner(
                        message = "• Toàn bộ đơn chưa kết thúc sẽ chuyển sang Đã hủy và giải phóng chỗ một lần duy nhất.\n" +
                            "• Hệ thống tự tạo đề nghị hủy từ nhà xe và mở sẵn nghĩa vụ hoàn tiền ở trạng thái Đang mở cho các đơn đã thu tiền.\n" +
                            "• Hệ thống KHÔNG tự đánh dấu đã hoàn tiền — nhân viên phải ghi nhận chi hoàn thủ công ở mục Hoàn tiền.",
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onProceedStep2,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Tiếp tục bước 2")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Đóng")
                }
            },
        )
    } else {
        AlertDialog(
            onDismissRequest = { if (!isSending) onDismiss() },
            title = { Text("Bước 2/2 · Xác nhận hủy chuyến $tripCode") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Nhập lý do hủy chuyến gửi tới hành khách bị ảnh hưởng ($confirmedSeats chỗ đã xác nhận).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (sendState == SendState.UNKNOWN || sendState == SendState.SENDING) {
                        SendStateBanner(
                            sendState = sendState,
                            errorMessage = state.submitError,
                            onCheckResult = if (sendState == SendState.UNKNOWN) onCheckPendingResult else null,
                            onRetry = null,
                        )
                    } else if (!state.submitError.isNullOrBlank()) {
                        ErrorBanner(message = state.submitError)
                    }

                    VeQueTextField(
                        value = state.reason,
                        onValueChange = onReasonChange,
                        label = "Lý do hủy chuyến (bắt buộc 5–300 ký tự)",
                        enabled = !isLocked,
                        errorText = state.reasonError,
                        helperText = "Đã nhập ${state.reason.trim().length}/${StaffTripDetailUiState.MAX_CANCEL_REASON_LENGTH} ký tự.",
                        singleLine = false,
                    )
                }
            },
            confirmButton = {
                LoadingButton(
                    label = "Xác nhận hủy chuyến",
                    loading = isSending,
                    loadingLabel = "Đang hủy chuyến…",
                    enabled = !isLocked,
                    onClick = onConfirmCancel,
                )
            },
            dismissButton = {
                if (sendState == SendState.UNKNOWN) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Đóng")
                    }
                } else {
                    TextButton(
                        onClick = onBackStep1,
                        enabled = !isLocked,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("‹ Bước 1")
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CancelTripSummaryCard(
    summary: CancelTripResponse,
    onOpenChanges: () -> Unit,
    onOpenRefunds: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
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
                    text = "Đã hủy chuyến ${summary.tripCode}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                )
                StatusBadge(label = "Đã hủy chuyến", tone = BadgeTone.ERROR)
            }
            Text(
                text = "Thời điểm hủy: ${VeQueFormatters.formatIsoDateTimeVn(summary.cancelledAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
            SummaryMetricFlow("Số đơn bị ảnh hưởng", "${summary.affectedBookingCount} đơn")
            SummaryMetricFlow("Số chỗ đã giải phóng", "${summary.releasedSeatCount} chỗ")
            SummaryMetricFlow("Nghĩa vụ hoàn tiền đã mở", "${summary.createdRefundObligationCount} nghĩa vụ")
            SummaryMetricFlow(
                label = "Tổng số tiền phải hoàn",
                value = VeQueFormatters.formatVnd(summary.totalAuthorizedRefundVnd),
                highlight = true,
            )
            WarningBanner(
                message = "Các nghĩa vụ hoàn tiền đang ở trạng thái Đang mở. Vui lòng thực hiện chi hoàn thủ công ở mục Hoàn tiền.",
            )
            OutlinedButton(
                onClick = onOpenRefunds,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Mở mục Hoàn tiền")
            }
            OutlinedButton(
                onClick = onOpenChanges,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Xem hồ sơ hủy chuyến")
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Ẩn thông báo tóm tắt")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryMetricFlow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Preview(name = "CancelTripStep2 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "CancelTripStep2 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun CancelTripDialogPreview() {
    VeQueTheme {
        CancelTripDialog(
            tripCode = "DEMO-TRIP-1",
            confirmedSeats = 12,
            state = CancelTripDialogState(
                step = 2,
                reason = "Xe gặp sự cố kỹ thuật đột xuất, nhà xe chủ động hủy chuyến.",
            ),
            sendState = SendState.NOT_SENT,
            onDismiss = {},
            onProceedStep2 = {},
            onBackStep1 = {},
            onReasonChange = {},
            onConfirmCancel = {},
            onCheckPendingResult = {},
        )
    }
}

@Preview(name = "CancelTripSummary 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "CancelTripSummary 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun CancelTripSummaryCardPreview() {
    VeQueTheme {
        Column(Modifier.padding(12.dp)) {
            CancelTripSummaryCard(
                summary = CancelTripResponse(
                    tripId = "trip-1",
                    tripCode = "DEMO-TRIP-1",
                    status = "CANCELLED",
                    rowVersion = 3,
                    affectedBookingCount = 4,
                    releasedSeatCount = 12,
                    createdOperatorCancelCount = 4,
                    createdRefundObligationCount = 3,
                    totalAuthorizedRefundVnd = 1_200_000L,
                    cancelledAt = "2026-12-23T12:05:00Z",
                ),
                onOpenChanges = {},
                onOpenRefunds = {},
                onDismiss = {},
            )
        }
    }
}
