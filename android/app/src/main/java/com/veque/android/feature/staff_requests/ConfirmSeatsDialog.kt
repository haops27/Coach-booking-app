package com.veque.android.feature.staff_requests

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.payments.ConfirmationChecklistDto
import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Allows StaffRequestDetailViewModel to inject Optional<StaffSeatConfirmGateway> cleanly
 * in Stage 3.1 before Dev B binds the real repository in Phase3DataModule (Stage 3.2).
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class StaffSeatConfirmOptionalBindingModule {
    @BindsOptionalOf
    abstract fun bindOptionalStaffSeatConfirmGateway(): StaffSeatConfirmGateway
}

@Composable
fun ConfirmSeatsDialog(
    detail: StaffBookingDetailDto,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    val money = detail.moneySummary
    val dueVnd = money.dueVnd.coerceAtLeast(0L)
    val netFundsVnd = money.netFundsVnd.coerceAtLeast(0L)
    val remainingVnd = money.remainingVnd.coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Xác nhận chỗ cho đơn ${detail.code}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WarningBanner(
                    message = "Khi máy chủ xác nhận, ${detail.currentRevision.seatCount} chỗ sẽ được trừ khỏi sức chứa chuyến ${detail.trip.code} và cấp mã xác nhận chỗ cho khách.",
                )
                ConfirmSummaryRow("Khách liên hệ", "${detail.currentRevision.contactName} (${detail.currentRevision.contactPhone})", stackVertically)
                ConfirmSummaryRow("Mã chuyến", "${detail.trip.code} · ${VeQueFormatters.formatIsoDateTimeVn(detail.trip.departureAt)}", stackVertically)
                ConfirmSummaryRow("Số chỗ xác nhận", "${detail.currentRevision.seatCount} chỗ", stackVertically)
                HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                ConfirmSummaryRow("Tổng phí đã đồng ý", VeQueFormatters.formatVnd(dueVnd), stackVertically)
                ConfirmSummaryRow("Đã nhận hợp lệ", VeQueFormatters.formatVnd(netFundsVnd), stackVertically)
                ConfirmSummaryRow("Số tiền còn lại", VeQueFormatters.formatVnd(remainingVnd), stackVertically)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Xác nhận chỗ")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Hủy")
            }
        },
    )
}

@Composable
fun ConfirmationChecklistCard(
    checklist: ConfirmationChecklistDto?,
    bookingStatus: String,
    canConfirmSeatsPermission: Boolean,
    canOpenConfirmSeats: Boolean,
    confirmSendState: SendState,
    confirmError: String?,
    onOpenConfirmSeatsDialog: () -> Unit,
    onCheckPendingConfirmResult: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    val semantic = VeQueThemeTokens.semantic

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, semantic.borderStrong),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (stackVertically) {
                Text("Checklist điều kiện xác nhận (N07)", style = MaterialTheme.typography.titleMedium)
                StatusBadge(label = "Gợi ý hiển thị", tone = BadgeTone.INFO)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Checklist điều kiện xác nhận (N07)",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    StatusBadge(label = "Gợi ý hiển thị", tone = BadgeTone.INFO)
                }
            }

            InfoBanner(
                message = "Checklist chỉ là gợi ý hiển thị — máy chủ luôn kiểm tra lại nguyên tử trong 1 transaction PostgreSQL.",
            )

            if (confirmSendState == SendState.UNKNOWN) {
                SendStateBanner(
                    sendState = SendState.UNKNOWN,
                    errorMessage = confirmError,
                    onCheckResult = onCheckPendingConfirmResult,
                )
            } else if (!confirmError.isNullOrBlank()) {
                ErrorBanner(confirmError)
            }

            if (!canConfirmSeatsPermission && bookingStatus == "WAITING_CONFIRMATION") {
                WarningBanner(
                    message = "Tài khoản nhân viên hiện không có quyền xác nhận chỗ (canConfirmSeats = false).",
                )
            }

            if (checklist != null) {
                val rows = listOf(
                    ChecklistRowModel(
                        passed = checklist.tripOpen,
                        title = "1. Chuyến đang mở bán",
                        detail = if (checklist.tripOpen) "Chuyến ở trạng thái OPEN." else "Chuyến không ở trạng thái OPEN.",
                    ),
                    ChecklistRowModel(
                        passed = checklist.bookingWaitingConfirmation,
                        title = "2. Đơn đang chờ xác nhận chỗ",
                        detail = if (checklist.bookingWaitingConfirmation) {
                            "Trạng thái đơn là WAITING_CONFIRMATION."
                        } else {
                            "Đơn chưa ở trạng thái WAITING_CONFIRMATION."
                        },
                    ),
                    ChecklistRowModel(
                        passed = checklist.luggageFullyAccepted,
                        title = "3. 100% hành lý được chấp nhận",
                        detail = if (checklist.luggageFullyAccepted) {
                            "Tất cả kiện hành lý đã ở trạng thái ACCEPTED (hoặc đơn không có hành lý)."
                        } else {
                            "Còn kiện hành lý chưa được duyệt ACCEPTED."
                        },
                    ),
                    ChecklistRowModel(
                        passed = checklist.quoteAccepted,
                        title = "4. Khách đã đồng ý báo giá hiện hành",
                        detail = if (checklist.quoteAccepted) {
                            "Đã ghi nhận đồng ý báo giá hiệu lực."
                        } else {
                            "Khách chưa đồng ý báo giá hiện hành."
                        },
                    ),
                    ChecklistRowModel(
                        passed = checklist.paymentConditionMet,
                        title = "5. Đạt điều kiện tiền trả trước",
                        detail = "Thực nhận ${VeQueFormatters.formatVnd(checklist.netFundsVnd.coerceAtLeast(0L))} / Yêu cầu trả trước ${VeQueFormatters.formatVnd(checklist.requiredPrepayVnd.coerceAtLeast(0L))}.",
                    ),
                    ChecklistRowModel(
                        passed = checklist.capacityAvailable,
                        title = "6. Còn đủ sức chứa trên chuyến",
                        detail = "Cần ${checklist.requestedSeats} chỗ · Còn trống ${checklist.availableSeats} chỗ.",
                    ),
                )

                rows.forEach { item ->
                    ChecklistItemRow(item = item, stackVertically = stackVertically)
                }

                if (checklist.blockingReasons.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Lý do chưa đạt điều kiện:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            checklist.blockingReasons.forEach { reason ->
                                Text(
                                    text = "• $reason",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "Chưa có dữ liệu checklist N07 từ máy chủ. Bạn vẫn có thể tải lại để cập nhật.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (bookingStatus == "WAITING_CONFIRMATION") {
                LoadingButton(
                    label = "Xác nhận chỗ",
                    loading = confirmSendState == SendState.SENDING,
                    loadingLabel = "Đang xác nhận chỗ…",
                    enabled = canOpenConfirmSeats,
                    onClick = onOpenConfirmSeatsDialog,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private data class ChecklistRowModel(
    val passed: Boolean,
    val title: String,
    val detail: String,
)

@Composable
private fun ChecklistItemRow(
    item: ChecklistRowModel,
    stackVertically: Boolean,
) {
    val semantic = VeQueThemeTokens.semantic
    val bg = if (item.passed) semantic.successBg else MaterialTheme.colorScheme.errorContainer
    val border = if (item.passed) semantic.successFg else MaterialTheme.colorScheme.error
    val fg = if (item.passed) semantic.successFg else MaterialTheme.colorScheme.onErrorContainer

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (stackVertically) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                )
                StatusBadge(
                    label = if (item.passed) "Đạt" else "Chưa đạt",
                    tone = if (item.passed) BadgeTone.SUCCESS else BadgeTone.ERROR,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    StatusBadge(
                        label = if (item.passed) "Đạt" else "Chưa đạt",
                        tone = if (item.passed) BadgeTone.SUCCESS else BadgeTone.ERROR,
                    )
                }
            }
            Text(
                text = item.detail,
                style = MaterialTheme.typography.bodySmall,
                color = fg,
            )
        }
    }
}

@Composable
private fun ConfirmSummaryRow(
    label: String,
    value: String,
    stackVertically: Boolean,
) {
    if (stackVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Preview(name = "Checklist N07 Ready 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "Checklist N07 Ready 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun ChecklistN07ReadyPreview() {
    VeQueTheme {
        Column(Modifier.padding(12.dp)) {
            ConfirmationChecklistCard(
                checklist = ConfirmationChecklistDto(
                    tripOpen = true,
                    bookingWaitingConfirmation = true,
                    luggageFullyAccepted = true,
                    quoteAccepted = true,
                    paymentConditionMet = true,
                    capacityAvailable = true,
                    requiredPrepayVnd = 100_000L,
                    netFundsVnd = 100_000L,
                    availableSeats = 14,
                    requestedSeats = 2,
                    blockingReasons = emptyList(),
                ),
                bookingStatus = "WAITING_CONFIRMATION",
                canConfirmSeatsPermission = true,
                canOpenConfirmSeats = true,
                confirmSendState = SendState.NOT_SENT,
                confirmError = null,
                onOpenConfirmSeatsDialog = {},
                onCheckPendingConfirmResult = {},
            )
        }
    }
}

@Preview(name = "Checklist N07 Insufficient Capacity 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "Checklist N07 Insufficient Capacity 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun ChecklistN07InsufficientCapacityPreview() {
    VeQueTheme {
        Column(Modifier.padding(12.dp)) {
            ConfirmationChecklistCard(
                checklist = ConfirmationChecklistDto(
                    tripOpen = true,
                    bookingWaitingConfirmation = true,
                    luggageFullyAccepted = true,
                    quoteAccepted = true,
                    paymentConditionMet = true,
                    capacityAvailable = false,
                    requiredPrepayVnd = 100_000L,
                    netFundsVnd = 100_000L,
                    availableSeats = 1,
                    requestedSeats = 2,
                    blockingReasons = listOf("Chuyến chỉ còn 1 chỗ trống, không đủ cho yêu cầu 2 chỗ."),
                ),
                bookingStatus = "WAITING_CONFIRMATION",
                canConfirmSeatsPermission = true,
                canOpenConfirmSeats = true,
                confirmSendState = SendState.FAILED,
                confirmError = "Chuyến đã hết chỗ trống (Chuyến không đủ sức chứa). Khoản tiền đã thu hợp lệ (100.000 đ) vẫn được giữ nguyên trên sổ tiền để xử lý đổi chuyến hoặc hoàn tiền (Phase 6).",
                onOpenConfirmSeatsDialog = {},
                onCheckPendingConfirmResult = {},
            )
        }
    }
}
