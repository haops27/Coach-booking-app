package com.veque.android.feature.staff_changes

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import com.veque.android.core.ui.bookingStatusPresentation
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.change.ChangeProposalDto
import com.veque.android.feature.change.RefundPaymentDto
import com.veque.android.feature.change.RefundSummaryDto
import com.veque.android.feature.change.RefundTrackingCard
import com.veque.android.feature.change.ReplacementBookingSummaryDto
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StaffChangeDetailScreen(
    state: StaffChangeDetailUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenCreateProposal: () -> Unit,
    onDismissCreateProposal: () -> Unit,
    onProposalFeeChange: (String) -> Unit,
    onProposalTermsChange: (String) -> Unit,
    onSelectReplacementCandidate: (ReplacementBookingCandidate) -> Unit,
    onReplacementBookingIdChange: (String) -> Unit,
    onReplacementQuoteIdChange: (String) -> Unit,
    onSubmitCreateProposal: () -> Unit,
    onOpenResolveCancel: () -> Unit,
    onOpenResolveReschedule: () -> Unit,
    onDismissResolveDialog: () -> Unit,
    onResolveReasonChange: (String) -> Unit,
    onConfirmResolveCancel: () -> Unit,
    onConfirmResolveReschedule: () -> Unit,
    onOpenRejectDialog: () -> Unit,
    onDismissRejectDialog: () -> Unit,
    onRejectReasonChange: (String) -> Unit,
    onSubmitReject: () -> Unit,
    onCheckPendingResult: () -> Unit,
    onSwitchToCustomerMode: () -> Unit = {},
) {
    if (state.proposalDialog.visible) {
        CreateProposalDialog(
            state = state.proposalDialog,
            isSubmitting = state.isSubmitting,
            canSubmit = state.canCreateProposal,
            onDismiss = onDismissCreateProposal,
            onFeeChange = onProposalFeeChange,
            onTermsChange = onProposalTermsChange,
            onSelectCandidate = onSelectReplacementCandidate,
            onReplacementBookingIdChange = onReplacementBookingIdChange,
            onReplacementQuoteIdChange = onReplacementQuoteIdChange,
            onSubmit = onSubmitCreateProposal,
        )
    }

    if (state.rejectDialog.visible) {
        AlertDialog(
            onDismissRequest = { if (!state.isSubmitting) onDismissRejectDialog() },
            title = { Text("Từ chối đề nghị đổi / hủy") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!state.rejectDialog.submitError.isNullOrBlank()) {
                        ErrorBanner(message = state.rejectDialog.submitError)
                    }
                    Text(
                        text = "Chỗ và khoản tiền hiện tại của khách trên đơn gốc sẽ được giữ nguyên.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    VeQueTextField(
                        value = state.rejectDialog.reason,
                        onValueChange = onRejectReasonChange,
                        label = "Lý do từ chối (bắt buộc 5–300 ký tự)",
                        errorText = state.rejectDialog.reasonError,
                        helperText = "${state.rejectDialog.reason.trim().length}/${StaffChangeDetailUiState.MAX_REJECT_REASON_LENGTH} ký tự",
                        singleLine = false,
                        enabled = !state.isSubmitting,
                    )
                }
            },
            confirmButton = {
                LoadingButton(
                    label = "Xác nhận từ chối",
                    loading = state.isSubmitting,
                    loadingLabel = "Đang gửi…",
                    enabled = state.canReject,
                    onClick = onSubmitReject,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissRejectDialog,
                    enabled = !state.isSubmitting,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Quay lại")
                }
            },
        )
    }

    if (state.resolveDialog.visible) {
        val isReschedule = state.resolveDialog.mode == ResolveConfirmDialogState.MODE_RESCHEDULE
        AlertDialog(
            onDismissRequest = { if (!state.isSubmitting) onDismissResolveDialog() },
            title = { Text(if (isReschedule) "Chốt đổi chuyến nguyên tử" else "Chốt hủy đơn nguyên tử") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    WarningBanner(
                        message = if (isReschedule) {
                            "Hệ thống sẽ đồng thời giải phóng chỗ đơn cũ, cấp chỗ cho đơn mới, chuyển tối đa phần tiền còn thiếu sang đơn mới và mở nghĩa vụ hoàn riêng nếu còn dư. Nếu bất kỳ bước nào không đạt, chỗ cũ và tiền cũ được giữ nguyên vẹn."
                        } else {
                            "Hệ thống sẽ giải phóng chỗ đơn gốc một lần duy nhất và mở (hoặc tái sử dụng) nghĩa vụ hoàn tiền. Chưa phát sinh giao dịch chi hoàn."
                        },
                    )
                    VeQueTextField(
                        value = state.resolveDialog.reason,
                        onValueChange = onResolveReasonChange,
                        label = "Ghi chú chốt xử lý (tùy chọn)",
                        singleLine = false,
                        enabled = !state.isSubmitting,
                    )
                }
            },
            confirmButton = {
                LoadingButton(
                    label = if (isReschedule) "Xác nhận chốt đổi" else "Xác nhận chốt hủy",
                    loading = state.isSubmitting,
                    loadingLabel = "Đang xử lý…",
                    onClick = if (isReschedule) onConfirmResolveReschedule else onConfirmResolveCancel,
                )
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissResolveDialog,
                    enabled = !state.isSubmitting,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Quay lại")
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.detail?.bookingCode ?: "Chi tiết đổi / hủy") },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("‹ Quay lại")
                    }
                },
                actions = {
                    TextButton(onClick = onRefresh, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Tải lại")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.isOffline) {
                OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
            }

            if (state.permissionRevoked) {
                ErrorBanner(
                    message = state.error ?: "Bạn không còn quyền truy cập hoặc xử lý đề nghị đổi/hủy này.",
                )
                OutlinedButton(
                    onClick = onSwitchToCustomerMode,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Về chế độ hành khách")
                }
                return@Scaffold
            }

            when {
                state.loading && state.detail == null -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text("Đang tải chi tiết đề nghị đổi / hủy…", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                state.detail == null -> {
                    ErrorBanner(message = state.error ?: "Không tìm thấy đề nghị đổi / hủy.")
                    OutlinedButton(
                        onClick = onRefresh,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Thử tải lại")
                    }
                }

                else -> {
                    val detail = state.detail

                    if (state.sendState == SendState.SENDING ||
                        state.sendState == SendState.UNKNOWN ||
                        state.sendState == SendState.FAILED
                    ) {
                        SendStateBanner(
                            sendState = state.sendState,
                            errorMessage = state.actionError,
                            onCheckResult = if (state.sendState == SendState.UNKNOWN) onCheckPendingResult else null,
                            onRetry = null,
                        )
                    } else if (!state.actionError.isNullOrBlank()) {
                        ErrorBanner(message = state.actionError)
                    }

                    if (!state.hasProcessPermission) {
                        WarningBanner(
                            message = "Tài khoản của bạn chưa được cấp quyền xử lý đổi / hủy. Bạn chỉ có thể xem thông tin chi tiết.",
                        )
                    }

                    // 1. Original booking & policy summary
                    StaffChangeOverviewCard(detail = detail)

                    // 2. Proposals history (sorted versionNo DESC)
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
                                text = "Lịch sử phương án (${detail.proposals.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (detail.proposals.isEmpty()) {
                                InfoBanner(
                                    message = if (detail.kind == "OPERATOR_CANCEL") {
                                        "Nhà xe hủy chuyến (hoàn 100% không thu phí). Bạn có thể chốt đóng đề nghị trực tiếp hoặc lập phương án ghi chú."
                                    } else {
                                        "Chưa có phương án nào được lập. Hãy lập phương án gửi khách xác nhận trước khi chốt xử lý."
                                    },
                                )
                            } else {
                                val latestId = state.latestProposal?.proposalId
                                detail.proposals.forEach { proposal ->
                                    StaffProposalItemCard(
                                        proposal = proposal,
                                        isLatest = proposal.proposalId == latestId,
                                    )
                                }
                            }
                        }
                    }

                    // 3. Refund tracking if obligation or payments exist
                    val obligations = listOfNotNull(detail.refundObligation)
                    if (obligations.isNotEmpty() || detail.refundPayments.isNotEmpty()) {
                        RefundTrackingCard(
                            obligations = obligations,
                            payments = detail.refundPayments,
                        )
                    }

                    // 4. Staff actions card (gated by canProcessChanges)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderStrong),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Thao tác xử lý nhà xe",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )

                            OutlinedButton(
                                onClick = onOpenCreateProposal,
                                enabled = state.canCreateProposal,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Lập phương án mới")
                            }

                            if (detail.kind == "CHANGE") {
                                Button(
                                    onClick = onOpenResolveReschedule,
                                    enabled = state.canResolveReschedule,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("Chốt đổi chuyến")
                                }
                            } else {
                                Button(
                                    onClick = onOpenResolveCancel,
                                    enabled = state.canResolveCancel,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("Chốt hủy đơn")
                                }
                            }

                            OutlinedButton(
                                onClick = onOpenRejectDialog,
                                enabled = state.canReject,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            ) {
                                Text("Từ chối đề nghị")
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StaffChangeOverviewCard(detail: StaffChangeRequestDetailDto) {
    val (statusLabel, statusTone) = staffChangeStatusPresentation(detail.status)
    val bookingPres = bookingStatusPresentation(detail.bookingStatus, detail.confirmationCode)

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
                    text = "${staffChangeKindLabel(detail.kind)} · ${detail.bookingCode}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusBadge(label = statusLabel, tone = statusTone)
                StatusBadge(label = bookingPres.label, tone = bookingPres.tone)
            }

            Text(
                text = "Khách: ${detail.contactName} · ${detail.contactPhone}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "${detail.tripCode} · ${detail.originName} → ${detail.destinationName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(detail.departureAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = VeQueThemeTokens.semantic.surfaceSubtle,
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Lý do đề nghị", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(detail.reason, style = MaterialTheme.typography.bodyMedium)
                }
            }

            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

            Text(
                text = "Sổ tiền đơn gốc",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            StaffKeyValueFlow("Tổng phí hiện tại", VeQueFormatters.formatVnd(detail.moneySummary.dueVnd))
            StaffKeyValueFlow("Đã nhận thực", VeQueFormatters.formatVnd(detail.moneySummary.netFundsVnd))
            StaffKeyValueFlow("Còn phải trả", VeQueFormatters.formatVnd(detail.moneySummary.remainingVnd))
            if (detail.moneySummary.excessVnd > 0L) {
                StaffKeyValueFlow("Số tiền dư", VeQueFormatters.formatVnd(detail.moneySummary.excessVnd))
            }

            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

            Text(
                text = "Chính sách đổi / hủy đã chốt",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = detail.changeCancelRules.ifBlank { "Không có ghi chú chính sách." },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StaffProposalItemCard(
    proposal: ChangeProposalDto,
    isLatest: Boolean,
) {
    val borderColor = if (isLatest) MaterialTheme.colorScheme.primary else VeQueThemeTokens.semantic.borderDefault
    val (tagLabel, tagTone) = when {
        proposal.acceptedAt != null -> "Khách đã đồng ý" to BadgeTone.SUCCESS
        isLatest -> "Phiên bản mới nhất" to BadgeTone.INFO
        else -> "Phiên bản cũ" to BadgeTone.NEUTRAL
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = VeQueThemeTokens.semantic.surfaceSubtle,
        border = BorderStroke(if (isLatest) 1.5.dp else 1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Phương án phiên bản ${proposal.versionNo}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusBadge(label = tagLabel, tone = tagTone)
            }

            StaffKeyValueFlow("Phí giữ lại", VeQueFormatters.formatVnd(proposal.cancellationFeeVnd))
            StaffKeyValueFlow("Dự kiến hoàn lại", VeQueFormatters.formatVnd(proposal.refundEstimateVnd))

            Text(
                text = "Điều khoản: ${proposal.terms}",
                style = MaterialTheme.typography.bodySmall,
            )

            proposal.replacementBooking?.let { repl ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Đơn thay thế: ${repl.bookingCode} · ${repl.tripCode}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "${repl.originName} → ${repl.destinationName} · ${VeQueFormatters.formatIsoDateTimeVn(repl.departureAt)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Số chỗ: ${repl.seatCount} · Chuyến mới còn trống: ${repl.tripAvailableSeats} chỗ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Báo giá mới: ${VeQueFormatters.formatVnd(repl.quoteTotalVnd)} (trả trước ${VeQueFormatters.formatVnd(repl.quotePrepayVnd)}) · ${if (repl.quoteAccepted) "Khách đã đồng ý" else "Chưa đồng ý"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Text(
                text = "Phát hành lúc ${VeQueFormatters.formatIsoDateTimeVn(proposal.createdAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StaffKeyValueFlow(
    label: String,
    value: String,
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
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

// ================= PREVIEWS (360dp · 100% & 150%) =================

private fun previewStaffChangeDetailState(): StaffChangeDetailUiState = StaffChangeDetailUiState(
    changeRequestId = "cr-1",
    detail = StaffChangeRequestDetailDto(
        changeRequestId = "cr-1",
        bookingId = "b-1",
        bookingCode = "VQ-20270202-A1B2C3",
        bookingStatus = "CONFIRMED",
        confirmationCode = "CF-20270202-8K2P9Q",
        tripId = "t-1",
        tripCode = "DEMO-TRIP-1",
        originName = "TP Hồ Chí Minh",
        destinationName = "Nghệ An",
        departureAt = "2027-02-02T01:00:00Z",
        contactName = "Nguyễn Thị Hương",
        contactPhone = "0912345678",
        changeCancelRules = "Báo trước 48 giờ: hỗ trợ đổi chuyến cùng nhà xe hoặc hủy đơn giữ phí 100.000 đ (dữ liệu demo).",
        kind = "CHANGE",
        status = "WAITING_CUSTOMER",
        reason = "Gia đình đổi lịch về quê muộn hơn 1 ngày.",
        rowVersion = 2,
        moneySummary = MoneySummaryDto(dueVnd = 1_000_000L, netFundsVnd = 1_000_000L),
        proposals = listOf(
            ChangeProposalDto(
                proposalId = "prop-1",
                changeRequestId = "cr-1",
                versionNo = 1,
                replacementBookingId = "b-repl-1",
                replacementQuoteId = "q-repl-1",
                replacementBooking = ReplacementBookingSummaryDto(
                    bookingId = "b-repl-1",
                    bookingCode = "VQ-20270203-M9N8P7",
                    bookingStatus = "WAITING_CONFIRMATION",
                    tripId = "t-2",
                    tripCode = "DEMO-TRIP-2",
                    originName = "TP Hồ Chí Minh",
                    destinationName = "Nghệ An",
                    departureAt = "2027-02-03T01:00:00Z",
                    seatCount = 2,
                    tripAvailableSeats = 8,
                    luggageStatus = "ACCEPTED",
                    quoteId = "q-repl-1",
                    quoteTotalVnd = 1_000_000L,
                    quotePrepayVnd = 300_000L,
                    quoteAccepted = true,
                ),
                cancellationFeeVnd = 100_000L,
                refundEstimateVnd = 500_000L,
                terms = "Giữ phí đổi 100.000 đ, chuyển phần còn thiếu sang đơn thay thế và mở nghĩa vụ hoàn phần dư.",
                acceptedAt = "2026-12-23T11:30:00Z",
                createdAt = "2026-12-23T11:00:00Z",
            ),
        ),
        refundObligation = RefundSummaryDto(
            obligationId = "ob-1",
            authorizedVnd = 500_000L,
            refundedVnd = 0L,
            refundRemainingVnd = 500_000L,
            status = "OPEN",
            reason = "Phần dư sau khi chuyển tiền sang đơn thay thế",
            createdAt = "2026-12-23T11:40:00Z",
        ),
        refundPayments = listOf(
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
        myPermissions = StaffPermissionsDto(canProcessChanges = true),
        createdAt = "2026-12-23T10:00:00Z",
        fetchedAt = "2026-12-23T12:05:00Z",
    ),
    fetchedAt = Instant.parse("2026-12-23T12:05:00Z"),
)

@Preview(name = "StaffChangeDetail 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StaffChangeDetail 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StaffChangeDetailScreenPreview() {
    VeQueTheme {
        StaffChangeDetailScreen(
            state = previewStaffChangeDetailState(),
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
