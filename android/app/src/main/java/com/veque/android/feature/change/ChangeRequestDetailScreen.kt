package com.veque.android.feature.change

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangeRequestDetailScreen(
    state: ChangeRequestDetailUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onCreateNewRequest: () -> Unit,
    onOpenRespondDialog: (changeRequestId: String, proposalId: String, proposalVersionNo: Int, action: String) -> Unit,
    onDismissRespondDialog: () -> Unit,
    onRespondNoteChange: (String) -> Unit,
    onSubmitRespondDialog: () -> Unit,
    onCheckPendingResult: () -> Unit,
) {
    val dialog = state.respondDialog
    if (dialog != null) {
        val (title, description, confirmLabel) = when (dialog.action) {
            ChangeRequestDetailUiState.ACTION_ACCEPT -> Triple(
                "Xác nhận đồng ý phương án v${dialog.proposalVersionNo}",
                "Sau khi bạn đồng ý, nhà xe sẽ thực hiện bước chốt xử lý cuối cùng. Khoản hoàn tiền (nếu có) sẽ được mở theo dõi riêng.",
                "Đồng ý phương án",
            )
            ChangeRequestDetailUiState.ACTION_REJECT -> Triple(
                "Từ chối phương án v${dialog.proposalVersionNo}",
                "Đề nghị sẽ quay lại trạng thái chờ nhà xe lập phương án phiên bản mới. Chỗ hiện tại của bạn vẫn giữ nguyên.",
                "Từ chối phương án",
            )
            else -> Triple(
                "Rút đề nghị đổi / hủy",
                "Bạn sẽ rút đề nghị này và giữ nguyên đơn, chỗ và khoản tiền hiện tại.",
                "Rút đề nghị",
            )
        }

        AlertDialog(
            onDismissRequest = onDismissRespondDialog,
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(description, style = MaterialTheme.typography.bodySmall)
                    VeQueTextField(
                        value = dialog.note,
                        onValueChange = onRespondNoteChange,
                        label = "Ghi chú gửi nhà xe (tùy chọn)",
                        errorText = dialog.noteError,
                        helperText = "${dialog.note.trim().length}/${ChangeRequestDetailUiState.MAX_NOTE_LENGTH} ký tự",
                        singleLine = false,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onSubmitRespondDialog,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(confirmLabel)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissRespondDialog,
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
                title = { Text("Đổi / hủy & Hoàn tiền") },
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

            when {
                state.loading && state.items.isEmpty() && state.refundObligations.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Đang tải lịch sử đổi / hủy và hoàn tiền…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                state.error != null && state.items.isEmpty() && state.refundObligations.isEmpty() -> {
                    ErrorBanner(message = state.error)
                    OutlinedButton(
                        onClick = onRefresh,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Thử tải lại")
                    }
                }

                state.items.isEmpty() && state.refundObligations.isEmpty() -> {
                    EmptyState(
                        title = "Chưa có đề nghị đổi hoặc hủy",
                        description = "Đơn này chưa có đề nghị đổi chuyến, hủy đơn hay nghĩa vụ hoàn tiền nào.",
                    )
                    Button(
                        onClick = onCreateNewRequest,
                        enabled = !state.isOffline,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Tạo đề nghị đổi / hủy")
                    }
                }

                else -> {
                    if (state.error != null && !state.isOffline) {
                        ErrorBanner(message = state.error)
                    }

                    state.items.forEach { request ->
                        ChangeRequestCard(
                            request = request,
                            state = state,
                            onOpenRespondDialog = onOpenRespondDialog,
                        )
                    }

                    if (state.refundObligations.isNotEmpty() || state.refundPayments.isNotEmpty()) {
                        RefundTrackingCard(
                            obligations = state.refundObligations,
                            payments = state.refundPayments,
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun ChangeRequestCard(
    request: ChangeRequestDetailDto,
    state: ChangeRequestDetailUiState,
    onOpenRespondDialog: (String, String, Int, String) -> Unit,
) {
    val (statusLabel, statusTone) = changeRequestStatusPresentation(request.status)
    val kindLabel = changeRequestKindLabel(request.kind)
    val latestProposal = state.latestProposalFor(request)
    val stackVertically = LocalDensity.current.fontScale >= 1.3f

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
            if (stackVertically) {
                Text(
                    text = "$kindLabel · ${request.bookingCode}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                StatusBadge(label = statusLabel, tone = statusTone)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$kindLabel · ${request.bookingCode}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    StatusBadge(label = statusLabel, tone = statusTone)
                }
            }

            Text(
                text = "Mã theo dõi: ${request.changeRequestId.take(8).uppercase()} · Gửi lúc ${VeQueFormatters.formatIsoDateTimeVn(request.createdAt)}",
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
                    Text(
                        text = "Lý do",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = request.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

            Text(
                text = "Lịch sử phương án từ nhà xe",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )

            if (request.proposals.isEmpty()) {
                InfoBanner(
                    message = if (request.kind == "OPERATOR_CANCEL") {
                        "Nhà xe đã chủ động hủy chuyến. Bạn có thể theo dõi nghĩa vụ hoàn tiền ở mục bên dưới."
                    } else {
                        "Nhà xe đang xem xét đề nghị của bạn và chưa phát hành phương án mới. Chỗ hiện tại vẫn được giữ nguyên."
                    },
                )
            } else {
                request.proposals.forEach { proposal ->
                    val isLatest = latestProposal?.proposalId == proposal.proposalId
                    val canRespond = state.canRespondToProposal(request, proposal)
                    ProposalItemCard(
                        proposal = proposal,
                        isLatest = isLatest,
                        canRespond = canRespond,
                        requestStatus = request.status,
                        onAccept = {
                            onOpenRespondDialog(
                                request.changeRequestId,
                                proposal.proposalId,
                                proposal.versionNo,
                                ChangeRequestDetailUiState.ACTION_ACCEPT,
                            )
                        },
                        onReject = {
                            onOpenRespondDialog(
                                request.changeRequestId,
                                proposal.proposalId,
                                proposal.versionNo,
                                ChangeRequestDetailUiState.ACTION_REJECT,
                            )
                        },
                        onWithdraw = {
                            onOpenRespondDialog(
                                request.changeRequestId,
                                proposal.proposalId,
                                proposal.versionNo,
                                ChangeRequestDetailUiState.ACTION_WITHDRAW,
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProposalItemCard(
    proposal: ChangeProposalDto,
    isLatest: Boolean,
    canRespond: Boolean,
    requestStatus: String,
    onAccept: () -> Unit,
    onReject: () -> Unit,
    onWithdraw: () -> Unit,
) {
    val borderColor = if (isLatest) MaterialTheme.colorScheme.primary else VeQueThemeTokens.semantic.borderDefault
    val (tagLabel, tagTone) = when {
        proposal.acceptedAt != null -> "Bạn đã đồng ý" to BadgeTone.SUCCESS
        isLatest && requestStatus == "WAITING_CUSTOMER" -> "Mới nhất · Chờ bạn phản hồi" to BadgeTone.INFO
        isLatest -> "Phiên bản mới nhất" to BadgeTone.NEUTRAL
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Phương án phiên bản ${proposal.versionNo}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                StatusBadge(label = tagLabel, tone = tagTone)
            }

            ChangeMoneyRow("Phí hủy / đổi giữ lại", VeQueFormatters.formatVnd(proposal.cancellationFeeVnd))
            ChangeMoneyRow("Dự kiến hoàn lại", VeQueFormatters.formatVnd(proposal.refundEstimateVnd))

            Text(
                text = "Điều khoản: ${proposal.terms}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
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
                            text = "${repl.originName} → ${repl.destinationName}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(repl.departureAt)} · ${repl.seatCount} chỗ (còn trống ${repl.tripAvailableSeats} chỗ)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Báo giá mới: ${VeQueFormatters.formatVnd(repl.quoteTotalVnd)} (trả trước ${VeQueFormatters.formatVnd(repl.quotePrepayVnd)})",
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

            if (canRespond) {
                HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                Button(
                    onClick = onAccept,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Đồng ý phương án")
                }
                OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Từ chối phương án")
                }
                OutlinedButton(
                    onClick = onWithdraw,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Rút đề nghị")
                }
            }
        }
    }
}

@Composable
fun RefundTrackingCard(
    obligations: List<RefundSummaryDto>,
    payments: List<RefundPaymentDto>,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderStrong),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Theo dõi hoàn tiền",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            WarningBanner(
                message = "Trạng thái hoàn tiền tách riêng với trạng thái hủy đơn. Nhà xe chi hoàn thủ công theo từng đợt.",
            )

            obligations.forEachIndexed { idx, ob ->
                val (obLabel, obTone) = refundObligationStatusPresentation(ob.status)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = VeQueThemeTokens.semantic.surfaceSubtle,
                    border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (obligations.size > 1) "Nghĩa vụ hoàn #${idx + 1}" else "Nghĩa vụ hoàn tiền",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                            StatusBadge(label = obLabel, tone = obTone)
                        }
                        Text(
                            text = ob.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ChangeMoneyRow("Số phải hoàn", VeQueFormatters.formatVnd(ob.authorizedVnd))
                        ChangeMoneyRow("Đã hoàn thực tế", VeQueFormatters.formatVnd(ob.refundedVnd))
                        HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                        ChangeMoneyRow("Còn phải hoàn", VeQueFormatters.formatVnd(ob.refundRemainingVnd), highlight = true)
                        Text(
                            text = "Tạo lúc ${VeQueFormatters.formatIsoDateTimeVn(ob.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

            Text(
                text = "Lịch sử chi hoàn thực tế",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )

            if (payments.isEmpty()) {
                Text(
                    text = "Chưa có đợt chi hoàn nào được ghi nhận.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                payments.forEach { pay ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = VeQueThemeTokens.semantic.surfaceSubtle,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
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
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Thời điểm chi hoàn: ${VeQueFormatters.formatIsoDateTimeVn(pay.paidAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangeMoneyRow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    if (stackVertically) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = if (highlight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            Text(
                text = value,
                style = if (highlight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

fun changeRequestKindLabel(kind: String): String = when (kind) {
    "CHANGE" -> "Đề nghị đổi chuyến"
    "CANCEL" -> "Đề nghị hủy đơn"
    "OPERATOR_CANCEL" -> "Nhà xe hủy chuyến"
    else -> "Đề nghị thay đổi"
}

fun changeRequestStatusPresentation(status: String): Pair<String, BadgeTone> = when (status) {
    "PENDING" -> "Chờ nhà xe xử lý" to BadgeTone.WARNING
    "WAITING_CUSTOMER" -> "Chờ bạn phản hồi" to BadgeTone.INFO
    "ACCEPTED" -> "Đã chốt xử lý" to BadgeTone.SUCCESS
    "REJECTED" -> "Nhà xe từ chối" to BadgeTone.ERROR
    "WITHDRAWN" -> "Đã rút đề nghị" to BadgeTone.NEUTRAL
    else -> "Chưa xác định" to BadgeTone.NEUTRAL
}

fun refundObligationStatusPresentation(status: String): Pair<String, BadgeTone> = when (status) {
    "OPEN" -> "Đang mở · Chờ hoàn" to BadgeTone.WARNING
    "CLOSED" -> "Đã hoàn đủ" to BadgeTone.SUCCESS
    "VOID" -> "Đã hủy nghĩa vụ" to BadgeTone.NEUTRAL
    else -> "Chưa xác định" to BadgeTone.NEUTRAL
}

// ================= PREVIEWS (360dp · 100% & 150%) =================

private fun previewDetailState(): ChangeRequestDetailUiState {
    val proposalV2 = ChangeProposalDto(
        proposalId = "prop-2",
        changeRequestId = "cr-12345678",
        versionNo = 2,
        cancellationFeeVnd = 100_000L,
        refundEstimateVnd = 300_000L,
        terms = "Giữ phí hủy 100.000 đ theo chính sách đã chốt, hoàn thủ công phần còn lại qua chuyển khoản.",
        acceptedAt = null,
        createdAt = "2026-12-23T11:45:00Z",
    )
    val proposalV1 = ChangeProposalDto(
        proposalId = "prop-1",
        changeRequestId = "cr-12345678",
        versionNo = 1,
        cancellationFeeVnd = 150_000L,
        refundEstimateVnd = 250_000L,
        terms = "Phương án ban đầu giữ phí 150.000 đ.",
        acceptedAt = null,
        createdAt = "2026-12-23T11:10:00Z",
    )
    val obMain = RefundSummaryDto(
        obligationId = "ob-1",
        authorizedVnd = 300_000L,
        refundedVnd = 100_000L,
        refundRemainingVnd = 200_000L,
        status = "OPEN",
        reason = "Hoàn tiền sau khi chốt hủy đơn theo phương án v2",
        createdAt = "2026-12-23T11:50:00Z",
    )
    val pay1 = RefundPaymentDto(
        refundPaymentId = "rp-1",
        obligationId = "ob-1",
        amountVnd = 100_000L,
        method = "BANK_TRANSFER",
        referenceText = "VCB HOAN TIEN 231226 001",
        paidAt = "2026-12-23T12:05:00Z",
        createdAt = "2026-12-23T12:06:00Z",
    )
    return ChangeRequestDetailUiState(
        bookingId = "booking-1",
        items = listOf(
            ChangeRequestDetailDto(
                changeRequestId = "cr-12345678",
                bookingId = "booking-1",
                bookingCode = "VQ-20270202-A1B2C3",
                bookingStatus = "CONFIRMED",
                kind = "CANCEL",
                status = "WAITING_CUSTOMER",
                reason = "Gia đình thay đổi lịch về quê dịp Tết.",
                rowVersion = 2,
                proposals = listOf(proposalV2, proposalV1),
                refundObligation = obMain,
                refundPayments = listOf(pay1),
                createdAt = "2026-12-23T11:00:00Z",
                fetchedAt = "2026-12-23T12:10:00Z",
            ),
        ),
        refundObligations = listOf(obMain),
        refundPayments = listOf(pay1),
        fetchedAt = Instant.parse("2026-12-23T12:10:00Z"),
    )
}

@Preview(name = "ChangeRequestDetail 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "ChangeRequestDetail 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun ChangeRequestDetailScreenPreview() {
    VeQueTheme {
        ChangeRequestDetailScreen(
            state = previewDetailState(),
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
