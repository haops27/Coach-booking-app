package com.veque.android.feature.booking

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.FourStatusPanel
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.MoneyBreakdownCard
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import com.veque.android.feature.change.ChangeRequestSummaryDto
import com.veque.android.feature.change.RefundSummaryDto
import com.veque.android.feature.change.changeRequestKindLabel
import com.veque.android.feature.change.changeRequestStatusPresentation
import com.veque.android.feature.change.refundObligationStatusPresentation
import com.veque.android.feature.payments.BookingPaymentsDto
import com.veque.android.feature.payments.PaymentClaimDialog
import com.veque.android.feature.payments.PaymentClaimDto
import com.veque.android.feature.payments.PaymentReceiptDto
import com.veque.android.feature.trips.TripStopDto
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookingDetailScreen(
    state: BookingDetailUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onEditBooking: (String) -> Unit,
    onOpenAcceptDialog: () -> Unit,
    onDismissAcceptDialog: () -> Unit,
    onConfirmAcceptQuote: () -> Unit,
    onOpenRequestEditDialog: () -> Unit,
    onDismissRequestEditDialog: () -> Unit,
    onRequestEditNoteChange: (String) -> Unit,
    onSubmitRequestQuoteEdit: () -> Unit,
    onToggleQuoteHistory: () -> Unit,
    onCheckPendingResult: () -> Unit,
    onOpenPaymentClaimDialog: () -> Unit = {},
    onDismissPaymentClaimDialog: () -> Unit = {},
    onRetryLoadPayments: () -> Unit = {},
    onPaymentClaimAmountChange: (String) -> Unit = {},
    onPaymentClaimPaidAtChange: (String) -> Unit = {},
    onPaymentClaimReferenceChange: (String) -> Unit = {},
    onSubmitPaymentClaim: () -> Unit = {},
    onCheckPendingPaymentClaim: () -> Unit = {},
    onCreateChangeRequest: (String) -> Unit = {},
    onOpenChangeRequestDetail: (String) -> Unit = {},
) {
    val detail = state.detail

    if (state.paymentClaim.isOpen) {
        PaymentClaimDialog(
            state = state.paymentClaim,
            isOffline = state.isOffline,
            onDismiss = onDismissPaymentClaimDialog,
            onRetryLoadPayments = onRetryLoadPayments,
            onClaimedVndChange = onPaymentClaimAmountChange,
            onClaimedPaidAtChange = onPaymentClaimPaidAtChange,
            onReferenceTextChange = onPaymentClaimReferenceChange,
            onSubmit = onSubmitPaymentClaim,
            onCheckPendingResult = onCheckPendingPaymentClaim,
        )
    }

    if (state.showAcceptDialog && detail?.currentQuote != null) {
        val quote = detail.currentQuote
        AlertDialog(
            onDismissRequest = onDismissAcceptDialog,
            title = { Text("Xác nhận đồng ý báo giá v${quote.versionNo}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tổng tiền: ${quote.totalVnd?.let(VeQueFormatters::formatVnd) ?: "Chưa xác định"}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Tiền cọc / trả trước: ${quote.prepayVnd?.let(VeQueFormatters::formatVnd) ?: "Chưa xác định"}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Đồng ý báo giá sẽ chốt thỏa thuận phiên bản v${quote.versionNo} và chuyển yêu cầu sang Chờ xác nhận chỗ. Bước này chưa phân bổ chỗ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmAcceptQuote,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Đồng ý v${quote.versionNo}")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissAcceptDialog,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Xem lại")
                }
            },
        )
    }

    if (state.showRequestEditDialog) {
        AlertDialog(
            onDismissRequest = onDismissRequestEditDialog,
            title = { Text("Yêu cầu điều chỉnh báo giá") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Nhập nội dung cần nhà xe làm rõ hoặc điều chỉnh (2–500 ký tự).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    VeQueTextField(
                        value = state.requestEditNote,
                        onValueChange = onRequestEditNoteChange,
                        label = "Nội dung phản hồi",
                        singleLine = false,
                        errorText = state.requestEditNoteError,
                        helperText = "${state.requestEditNote.trim().length} / 500 ký tự",
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onSubmitRequestQuoteEdit,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Gửi yêu cầu điều chỉnh")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissRequestEditDialog,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Hủy")
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(detail?.code ?: "Chi tiết yêu cầu") },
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
                ErrorBanner(state.error ?: "Không tìm thấy yêu cầu đặt chỗ.")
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
            if (state.isOffline) {
                OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
            }

            if (state.error != null && !state.isOffline) {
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

            if (!state.paymentClaim.isOpen &&
                (state.paymentClaim.sendState == SendState.UNKNOWN || state.paymentClaim.pendingOperation != null)
            ) {
                SendStateBanner(
                    sendState = state.paymentClaim.sendState,
                    errorMessage = state.paymentClaim.submitError,
                    onCheckResult = onCheckPendingPaymentClaim,
                    onRetry = null,
                )
            }

            // 0a. Prominent banner when operator cancelled the trip (OPERATOR_CANCEL / SD16)
            if (detail.trip.tripStatus == "CANCELLED") {
                OperatorCancelledTripBanner(
                    reason = detail.tripCancellationReason,
                    onOpenChangeDetail = { onOpenChangeRequestDetail(detail.bookingId) },
                )
            }

            // 0b. Active change/cancel request banner (U13)
            detail.activeChangeRequest?.let { activeChange ->
                ActiveChangeRequestBanner(
                    summary = activeChange,
                    onOpenChangeDetail = { onOpenChangeRequestDetail(detail.bookingId) },
                )
            }

            // 0. Confirmed ticket card — STRICTLY shown only when status == CONFIRMED (U12, AND02, AT03, AT04)
            if (detail.status == "CONFIRMED") {
                ConfirmedTicketCard(detail = detail)
            }

            // 1. 4 independent statuses
            FourStatusPanel(
                bookingStatus = detail.status,
                luggageStatus = detail.luggageStatus,
                quoteStatus = detail.quoteStatus,
                moneySummary = detail.moneySummary,
                isOffline = state.isOffline,
                fetchedAtMillis = state.fetchedAt?.toEpochMilli(),
                hasPendingReconcile = state.pendingOperation != null || state.paymentClaim.pendingOperation != null,
                confirmationCode = if (detail.status == "CONFIRMED") detail.confirmationCode else null,
            )

            // Banner for WAITING_CONFIRMATION — explicitly NOT a ticket yet
            if (detail.status == "WAITING_CONFIRMATION") {
                InfoBanner(
                    "Đã đồng ý báo giá — chưa phải vé và chưa giữ chỗ. Chờ nhà xe kiểm tra điều kiện và xác nhận chỗ.",
                )
            }

            // 1b. 5-metric Money Summary + Payment Claims + Verified Receipts (U11, U12, AT03, AT04)
            val showMoneySection = detail.moneySummary.dueVnd > 0L ||
                detail.moneySummary.netFundsVnd > 0L ||
                detail.moneySummary.pendingClaimVnd > 0L ||
                detail.paymentClaims.isNotEmpty() ||
                detail.paymentReceipts.isNotEmpty() ||
                detail.status in BookingDetailUiState.PAYMENT_CLAIM_ELIGIBLE_STATUSES
            if (showMoneySection) {
                MoneySummaryFiveCard(
                    moneySummary = detail.moneySummary,
                    remainingLabel = resolveRemainingMoneyLabel(detail, state.paymentClaim.payments),
                    showClaimAction = detail.status in BookingDetailUiState.PAYMENT_CLAIM_ELIGIBLE_STATUSES,
                    canOpenClaimAction = state.canOpenPaymentClaim,
                    onOpenPaymentClaimDialog = onOpenPaymentClaimDialog,
                )
                PaymentClaimsSection(claims = detail.paymentClaims)
                PaymentReceiptsSection(receipts = detail.paymentReceipts)
            }

            // 1c. Separated Refund Summary card (BR09)
            detail.refundSummary?.let { refund ->
                RefundSummarySectionCard(
                    summary = refund,
                    onOpenChangeDetail = { onOpenChangeRequestDetail(detail.bookingId) },
                )
            }

            // 1d. Entry action to create a change/cancel request (U13)
            if (detail.status in BookingDetailUiState.PAYMENT_CLAIM_ELIGIBLE_STATUSES &&
                detail.activeChangeRequest == null &&
                detail.trip.tripStatus != "CANCELLED"
            ) {
                ChangeRequestActionCard(
                    enabled = !state.isOffline,
                    onCreateChangeRequest = { onCreateChangeRequest(detail.bookingId) },
                )
            }

            // 1e. Shortcut to view resolved change/cancel history for zero-refund CANCELLED bookings
            if (detail.status == "CANCELLED" &&
                detail.refundSummary == null &&
                detail.activeChangeRequest == null &&
                detail.trip.tripStatus == "OPEN"
            ) {
                OutlinedButton(
                    onClick = { onOpenChangeRequestDetail(detail.bookingId) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Xem lịch sử đổi / hủy")
                }
            }

            // 2. Trip, stops & passengers
            DetailCard(title = "Hành trình, Điểm đón / trả & Hành khách") {
                Text(
                    text = "${detail.trip.originName} → ${detail.trip.destinationName}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "${detail.trip.operatorName} · ${detail.trip.code} · ${VeQueFormatters.formatIsoDateTimeVn(detail.trip.departureAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                Text(
                    text = "Điểm đón (#${detail.currentRevision.pickupStop.sequenceNo}): ${detail.currentRevision.pickupStop.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = detail.currentRevision.pickupStop.addressText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Điểm trả (#${detail.currentRevision.dropoffStop.sequenceNo}): ${detail.currentRevision.dropoffStop.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = detail.currentRevision.dropoffStop.addressText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                Text(
                    text = "Liên hệ: ${detail.currentRevision.contactName} · ${detail.currentRevision.contactPhone}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Số chỗ yêu cầu: ${detail.currentRevision.seatCount} chỗ · ${detail.currentRevision.passengers.size} hành khách (Phiên bản đơn #${detail.currentRevision.revisionNo})",
                    style = MaterialTheme.typography.bodyMedium,
                )
                detail.currentRevision.passengers.forEach { pax ->
                    val booker = if (pax.isBooker) " · Người đặt" else ""
                    Text(
                        text = "• ${pax.sequenceNo}. ${pax.displayName}$booker",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 3. Luggage & per-group review decisions
            DetailCard(title = "Hành lý & Kết quả duyệt") {
                val decisionsByItemId = detail.latestReview?.luggageDecisions
                    ?.associateBy { it.luggageItemId }
                    .orEmpty()
                if (detail.currentRevision.luggageItems.isEmpty()) {
                    Text(
                        text = "Không có hành lý khai báo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    detail.currentRevision.luggageItems.forEach { item ->
                        val dec = decisionsByItemId[item.id]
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
                                    "ACCEPTED" -> StatusBadge(
                                        label = "Chấp nhận đủ (${dec.acceptedPieces}/${item.pieceCount} kiện)",
                                        tone = BadgeTone.SUCCESS,
                                    )
                                    "PARTIAL" -> {
                                        StatusBadge(
                                            label = "Chấp nhận một phần (${dec.acceptedPieces}/${item.pieceCount} kiện)",
                                            tone = BadgeTone.WARNING,
                                        )
                                        dec.note?.takeIf { it.isNotBlank() }?.let { note ->
                                            Text(
                                                text = "Ghi chú nhà xe: $note",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    "REJECTED" -> {
                                        StatusBadge(
                                            label = "Từ chối (0/${item.pieceCount} kiện)",
                                            tone = BadgeTone.ERROR,
                                        )
                                        dec.note?.takeIf { it.isNotBlank() }?.let { note ->
                                            Text(
                                                text = "Lý do từ chối: $note",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                    else -> StatusBadge(label = "Chờ nhà xe duyệt", tone = BadgeTone.NEUTRAL)
                                }
                            }
                        }
                    }
                }
                detail.latestReview?.reason?.takeIf { it.isNotBlank() }?.let { reason ->
                    Text(
                        text = "Nhận xét chung của nhà xe: $reason",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 4. Current Quote + termsSnapshot + superseded history
            val quote = detail.currentQuote
            if (quote != null) {
                MoneyBreakdownCard(
                    lines = quote.lines,
                    totalVnd = quote.totalVnd,
                    prepayVnd = quote.prepayVnd,
                    title = "Báo giá hiện hành",
                    versionNo = quote.versionNo,
                    quoteStatus = quote.status,
                )

                val termsText = formatTermsSummary(quote.termsSnapshot)
                if (termsText.isNotEmpty()) {
                    DetailCard(title = "Điều khoản & Thông tin thanh toán (báo giá v${quote.versionNo})") {
                        termsText.forEach { line ->
                            Text(
                                text = "• $line",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (state.hasIncompleteQuote && detail.status == "WAITING_CUSTOMER") {
                    WarningBanner(
                        "Báo giá hiện còn khoản phí chưa xác định. Nút Đồng ý bị vô hiệu hóa cho đến khi nhà xe điền đủ mọi khoản.",
                    )
                }
            } else {
                InfoBanner("Chưa có báo giá được phát hành cho phiên bản yêu cầu hiện tại.")
            }

            // Superseded quote history
            val oldQuotes = detail.quoteHistory.filter { it.quoteId != quote?.quoteId }
            if (oldQuotes.isNotEmpty()) {
                OutlinedButton(
                    onClick = onToggleQuoteHistory,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        if (state.showQuoteHistory) {
                            "Ẩn lịch sử báo giá cũ (${oldQuotes.size})"
                        } else {
                            "Xem lịch sử báo giá cũ (${oldQuotes.size})"
                        },
                    )
                }
                if (state.showQuoteHistory) {
                    oldQuotes.forEach { oldQ ->
                        MoneyBreakdownCard(
                            lines = oldQ.lines,
                            totalVnd = oldQ.totalVnd,
                            prepayVnd = oldQ.prepayVnd,
                            title = "Báo giá cũ",
                            versionNo = oldQ.versionNo,
                            quoteStatus = oldQ.status,
                        )
                    }
                }
            }

            // 5. Action buttons
            if (detail.status == "WAITING_CUSTOMER" && quote != null) {
                LoadingButton(
                    label = "Đồng ý báo giá v${quote.versionNo}",
                    loading = state.sendState == SendState.SENDING,
                    loadingLabel = "Đang gửi phản hồi…",
                    enabled = state.canAcceptQuote,
                    onClick = onOpenAcceptDialog,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = onOpenRequestEditDialog,
                    enabled = state.canRequestQuoteEdit,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Yêu cầu điều chỉnh báo giá")
                }
            }

            if (state.canEditBooking) {
                OutlinedButton(
                    onClick = { onEditBooking(detail.bookingId) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Sửa yêu cầu (R03)")
                }
            }
        }
    }
}

@Composable
private fun DetailCard(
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

internal fun resolveRemainingMoneyLabel(
    detail: BookingDetailDto,
    payments: BookingPaymentsDto?,
): String {
    val quoteAllowsCash = (detail.currentQuote?.termsSnapshot?.get("paymentMethods") as? JsonArray)
        ?.any { (it as? JsonPrimitive)?.contentOrNull == "CASH" } == true
    val allowCash = payments?.allowCashOnBoard ?: quoteAllowsCash
    val prepayZero = detail.currentQuote?.prepayVnd == 0L || payments?.prepayVnd == 0L
    val remaining = detail.moneySummary.remainingVnd.coerceAtLeast(0L)
    return if (remaining > 0L && allowCash && (detail.status == "CONFIRMED" || prepayZero)) {
        "Còn phải trả khi lên xe"
    } else {
        "Còn phải trả"
    }
}

@Composable
internal fun ConfirmedTicketCard(
    detail: BookingDetailDto,
    modifier: Modifier = Modifier,
) {
    val semantic = VeQueThemeTokens.semantic
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = semantic.successBg,
        border = BorderStroke(2.dp, semantic.successFg),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusBadge(label = "Vé / Chỗ đã xác nhận", tone = BadgeTone.SUCCESS)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, semantic.successFg),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "Mã xác nhận chỗ",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = detail.confirmationCode?.takeIf { it.isNotBlank() } ?: "Đã phân bổ chỗ",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = semantic.successFg,
                    )
                }
            }
            detail.confirmedAt?.takeIf { it.isNotBlank() }?.let { confirmedAt ->
                Text(
                    text = "Xác nhận lúc: ${VeQueFormatters.formatIsoDateTimeVn(confirmedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = semantic.successFg,
                )
            }
            Text(
                text = "${detail.currentRevision.seatCount} chỗ · Chuyến ${detail.trip.code} · Khởi hành ${VeQueFormatters.formatIsoDateTimeVn(detail.trip.departureAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.successFg,
            )
        }
    }
}

@Composable
internal fun MoneySummaryFiveCard(
    moneySummary: MoneySummaryDto,
    remainingLabel: String,
    showClaimAction: Boolean,
    canOpenClaimAction: Boolean,
    onOpenPaymentClaimDialog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    val semantic = VeQueThemeTokens.semantic
    val dueVnd = moneySummary.dueVnd.coerceAtLeast(0L)
    val netFundsVnd = moneySummary.netFundsVnd.coerceAtLeast(0L)
    val pendingClaimVnd = moneySummary.pendingClaimVnd.coerceAtLeast(0L)
    val remainingVnd = moneySummary.remainingVnd.coerceAtLeast(0L)
    val excessVnd = moneySummary.excessVnd.coerceAtLeast(0L)

    DetailCard(title = "Tóm tắt tiền (VND nguyên)") {
        MoneySummaryRow(
            label = "Tổng phí đã đồng ý",
            value = VeQueFormatters.formatVnd(dueVnd),
            stackVertically = stackVertically,
        )
        MoneySummaryRow(
            label = "Đã nhận hợp lệ",
            value = VeQueFormatters.formatVnd(netFundsVnd),
            valueColor = semantic.successFg,
            stackVertically = stackVertically,
        )
        MoneySummaryRow(
            label = "Chờ kiểm tra tự khai",
            value = VeQueFormatters.formatVnd(pendingClaimVnd),
            valueColor = semantic.warningFg,
            stackVertically = stackVertically,
        )
        Text(
            text = "Khoản tự khai chờ kiểm tra không tự cộng vào số tiền đã nhận hợp lệ.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        HorizontalDivider(color = semantic.borderDefault)
        MoneySummaryRow(
            label = remainingLabel,
            value = VeQueFormatters.formatVnd(remainingVnd),
            valueColor = if (remainingVnd > 0L) MaterialTheme.colorScheme.primary else semantic.successFg,
            stackVertically = stackVertically,
        )
        if (excessVnd > 0L) {
            MoneySummaryRow(
                label = "Tiền thừa cần xử lý",
                value = VeQueFormatters.formatVnd(excessVnd),
                valueColor = semantic.warningFg,
                stackVertically = stackVertically,
            )
            InfoBanner(
                "Đơn đang có khoản tiền thừa ${VeQueFormatters.formatVnd(excessVnd)}. Nhà xe ghi nhận để đối trừ hoặc xử lý hoàn trả theo chính sách.",
            )
        }
        if (showClaimAction) {
            Button(
                onClick = onOpenPaymentClaimDialog,
                enabled = canOpenClaimAction,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Khai báo đã chuyển tiền")
            }
        }
    }
}

@Composable
private fun MoneySummaryRow(
    label: String,
    value: String,
    stackVertically: Boolean,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    if (stackVertically) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = valueColor,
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
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = valueColor,
            )
        }
    }
}

@Composable
internal fun PaymentClaimsSection(
    claims: List<PaymentClaimDto>,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    DetailCard(title = "Khai báo chuyển tiền của bạn (${claims.size})") {
        if (claims.isEmpty()) {
            Text(
                text = "Chưa có khai báo chuyển tiền nào.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            claims.forEach { claim ->
                val (badgeLabel, badgeTone) = when (claim.status) {
                    "PENDING" -> "Chờ kiểm tra" to BadgeTone.WARNING
                    "NEEDS_REVIEW" -> "Cần bổ sung" to BadgeTone.INFO
                    "MATCHED" -> "Đã đối soát" to BadgeTone.SUCCESS
                    "REJECTED" -> "Từ chối" to BadgeTone.ERROR
                    else -> claim.status to BadgeTone.NEUTRAL
                }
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
                        if (stackVertically) {
                            Text(
                                text = VeQueFormatters.formatVnd(claim.claimedVnd.coerceAtLeast(0L)),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            StatusBadge(label = badgeLabel, tone = badgeTone)
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = VeQueFormatters.formatVnd(claim.claimedVnd.coerceAtLeast(0L)),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                StatusBadge(label = badgeLabel, tone = badgeTone)
                            }
                        }
                        Text(
                            text = "Tham chiếu: ${claim.referenceText}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Báo chuyển lúc: ${VeQueFormatters.formatIsoDateTimeVn(claim.claimedPaidAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        claim.reviewNote?.takeIf { it.isNotBlank() }?.let { note ->
                            Text(
                                text = "Ghi chú nhà xe: $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (claim.status == "REJECTED") {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PaymentReceiptsSection(
    receipts: List<PaymentReceiptDto>,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    DetailCard(title = "Phiếu thu đã xác nhận thực nhận (${receipts.size})") {
        if (receipts.isEmpty()) {
            Text(
                text = "Nhà xe chưa ghi nhận phiếu thu thực nhận nào.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            receipts.forEach { receipt ->
                val methodLabel = when (receipt.method) {
                    "BANK_TRANSFER" -> "Chuyển khoản"
                    "CASH" -> "Tiền mặt"
                    else -> receipt.method
                }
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
                        if (stackVertically) {
                            Text(
                                text = VeQueFormatters.formatVnd(receipt.amountVnd.coerceAtLeast(0L)),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = VeQueThemeTokens.semantic.successFg,
                            )
                            StatusBadge(label = methodLabel, tone = BadgeTone.SUCCESS)
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = VeQueFormatters.formatVnd(receipt.amountVnd.coerceAtLeast(0L)),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = VeQueThemeTokens.semantic.successFg,
                                )
                                StatusBadge(label = methodLabel, tone = BadgeTone.SUCCESS)
                            }
                        }
                        Text(
                            text = "Mã đối chiếu: ${receipt.dedupeReference}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val confirmer = receipt.confirmedByName?.takeIf { it.isNotBlank() }?.let { " · Xác nhận: $it" }.orEmpty()
                        Text(
                            text = "Thực nhận lúc: ${VeQueFormatters.formatIsoDateTimeVn(receipt.receivedAt)}$confirmer",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

private fun formatTermsSummary(terms: JsonObject): List<String> = buildList {
    (terms["payeeName"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
        add("Người nhận: $it")
    }
    (terms["payeeAccount"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
        add("Tài khoản nhận: $it")
    }
    (terms["paymentMethods"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        ?.takeIf { it.isNotEmpty() }
        ?.let { methods ->
            val labels = methods.map {
                when (it) {
                    "BANK_TRANSFER" -> "Chuyển khoản"
                    "CASH" -> "Trả tiền khi lên xe"
                    else -> it
                }
            }
            add("Phương thức thanh toán: ${labels.joinToString(", ")}")
        }
    (terms["changeCancelSummary"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
        add("Đổi / hủy: $it")
    }
}

@Preview(showBackground = true)
@Composable
private fun BookingDetailScreenPreview() {
    val offeredQuote = QuoteDto(
        quoteId = "demo-quote-1",
        revisionId = "demo-rev-1",
        reviewId = "demo-review-1",
        versionNo = 1,
        status = "OFFERED",
        totalVnd = 950_000L,
        prepayVnd = 300_000L,
        termsSnapshot = JsonObject(
            mapOf(
                "payeeName" to JsonPrimitive("Nhà xe A (DEMO)"),
                "payeeAccount" to JsonPrimitive("0123456789 - Ngân hàng DEMO"),
                "paymentMethods" to JsonArray(
                    listOf(
                        JsonPrimitive("BANK_TRANSFER"),
                        JsonPrimitive("CASH"),
                    ),
                ),
                "changeCancelSummary" to JsonPrimitive("DEMO: đổi hoặc hủy trước 48 giờ khởi hành."),
            ),
        ),
        lines = listOf(
            QuoteLineDto(
                lineNo = 1,
                kind = "FARE",
                description = "Giá vé cơ bản (2 chỗ)",
                amountVnd = 900_000L,
            ),
            QuoteLineDto(
                lineNo = 2,
                kind = "LUGGAGE",
                description = "Phụ thu hành lý cồng kềnh",
                amountVnd = 50_000L,
            ),
        ),
        offeredAt = "2027-01-20T09:30:00Z",
    )

    VeQueTheme {
        BookingDetailScreen(
            state = BookingDetailUiState(
                bookingId = "demo-booking-1",
                detail = BookingDetailDto(
                    bookingId = "demo-booking-1",
                    code = "VQ-2027-001",
                    status = "WAITING_CUSTOMER",
                    luggageStatus = "ACCEPTED",
                    quoteStatus = "OFFERED",
                    confirmationCode = null,
                    rowVersion = 2,
                    trip = BookingTripSnapshotDto(
                        tripId = "demo-trip-1",
                        code = "DEMO-TRIP-1",
                        operatorName = "Nhà xe A",
                        operatorPhone = "0909000111",
                        originName = "TP Hồ Chí Minh",
                        destinationName = "Nghệ An",
                        departureAt = "2027-02-02T01:00:00Z",
                        arrivalEstimateAt = "2027-02-03T01:00:00Z",
                        tripStatus = "OPEN",
                        policyId = "demo-policy-1",
                        childRules = "DEMO: trẻ dưới 6 tuổi có thể đi kèm theo đánh giá của nhà xe.",
                        luggageRules = "DEMO: tối đa 2 kiện tiêu chuẩn; thùng cồng kềnh cần duyệt trước.",
                        changeCancelRules = "DEMO: hỗ trợ đổi chuyến trước 48 giờ.",
                    ),
                    currentRevision = BookingRevisionDto(
                        revisionId = "demo-rev-1",
                        revisionNo = 1,
                        policyId = "demo-policy-1",
                        pickupStop = TripStopDto(
                            id = "stop-pickup-1",
                            sequenceNo = 1,
                            name = "Bến xe Miền Đông mới",
                            addressText = "501 Hoàng Hữu Nam, TP Thủ Đức",
                            canPickup = true,
                            canDropoff = false,
                        ),
                        dropoffStop = TripStopDto(
                            id = "stop-dropoff-1",
                            sequenceNo = 3,
                            name = "Bến xe Bắc Vinh",
                            addressText = "Đường Thăng Long, Nghi Kim, TP Vinh",
                            canPickup = false,
                            canDropoff = true,
                        ),
                        contactName = "Nguyễn Văn An",
                        contactPhone = "0901234567",
                        seatCount = 2,
                        passengers = listOf(
                            PassengerDto(
                                id = "pax-1",
                                sequenceNo = 1,
                                displayName = "Nguyễn Văn An",
                                ageBand = "ADULT",
                                isBooker = true,
                            ),
                            PassengerDto(
                                id = "pax-2",
                                sequenceNo = 2,
                                displayName = "Nguyễn Thị Bình",
                                ageBand = "ADULT",
                                isBooker = false,
                            ),
                        ),
                        luggageItems = listOf(
                            LuggageItemDto(
                                id = "lug-1",
                                itemNo = 1,
                                pieceCount = 2,
                                description = "Vali quần áo ~20kg",
                            ),
                        ),
                        submittedAt = "2027-01-20T08:00:00Z",
                    ),
                    latestReview = BookingReviewDto(
                        reviewId = "demo-review-1",
                        reviewNo = 1,
                        revisionId = "demo-rev-1",
                        decision = "ACCEPTED",
                        reason = "Hành lý phù hợp khoang chứa.",
                        luggageDecisions = listOf(
                            LuggageDecisionDto(
                                luggageItemId = "lug-1",
                                acceptedPieces = 2,
                                decision = "ACCEPTED",
                            ),
                        ),
                        createdAt = "2027-01-20T09:15:00Z",
                    ),
                    currentQuote = offeredQuote,
                    quoteHistory = listOf(offeredQuote),
                    moneySummary = MoneySummaryDto(),
                    nextStepText = "Xem báo giá và xác nhận đồng ý để chuyển sang chờ xác nhận chỗ.",
                    fetchedAt = "2027-01-20T09:35:00Z",
                ),
            ),
            onBack = {},
            onRefresh = {},
            onEditBooking = {},
            onOpenAcceptDialog = {},
            onDismissAcceptDialog = {},
            onConfirmAcceptQuote = {},
            onOpenRequestEditDialog = {},
            onDismissRequestEditDialog = {},
            onRequestEditNoteChange = {},
            onSubmitRequestQuoteEdit = {},
            onToggleQuoteHistory = {},
            onCheckPendingResult = {},
        )
    }
}

@Preview(name = "Confirmed Ticket + 5-Metric Money 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "Confirmed Ticket + 5-Metric Money 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun ConfirmedTicketAndMoneyPreview() {
    val sampleDetail = BookingDetailDto(
        bookingId = "demo-confirmed-1",
        code = "VQ-20270202-A1B2C3",
        status = "CONFIRMED",
        luggageStatus = "ACCEPTED",
        quoteStatus = "ACCEPTED",
        confirmationCode = "CF-20270202-8K2P9Q",
        rowVersion = 5,
        trip = BookingTripSnapshotDto(
            tripId = "demo-trip-1",
            code = "DEMO-TRIP-1",
            operatorName = "Nhà xe A",
            operatorPhone = "0909000111",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            tripStatus = "OPEN",
            policyId = "demo-policy-1",
            childRules = "DEMO",
            luggageRules = "DEMO",
            changeCancelRules = "DEMO",
        ),
        currentRevision = BookingRevisionDto(
            revisionId = "rev-1",
            revisionNo = 1,
            policyId = "demo-policy-1",
            pickupStop = TripStopDto("s1", 1, "Bến xe Miền Đông mới", "TP Thủ Đức", true, false),
            dropoffStop = TripStopDto("s2", 2, "Bến xe Bắc Vinh", "TP Vinh", false, true),
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            seatCount = 2,
            passengers = listOf(PassengerDto("p1", 1, "Nguyễn Thị Hương", "ADULT", true)),
            submittedAt = "2026-12-22T08:00:00Z",
        ),
        moneySummary = MoneySummaryDto(
            dueVnd = 200_000L,
            netFundsVnd = 100_000L,
            remainingVnd = 100_000L,
            excessVnd = 0L,
            pendingClaimVnd = 50_000L,
        ),
        nextStepText = "Chỗ đã được xác nhận. Mang theo mã xác nhận khi lên xe.",
        fetchedAt = "2026-12-22T15:40:00Z",
        confirmedAt = "2026-12-22T15:38:00Z",
        paymentClaims = listOf(
            PaymentClaimDto(
                claimId = "c1",
                bookingId = "demo-confirmed-1",
                claimedVnd = 100_000L,
                claimedPaidAt = "2026-12-22T15:30:00Z",
                referenceText = "VCB 221226 DEMO 001",
                status = "MATCHED",
                createdAt = "2026-12-22T15:31:00Z",
            ),
            PaymentClaimDto(
                claimId = "c2",
                bookingId = "demo-confirmed-1",
                claimedVnd = 50_000L,
                claimedPaidAt = "2026-12-22T15:35:00Z",
                referenceText = "VCB 221226 DEMO 002",
                status = "NEEDS_REVIEW",
                reviewNote = "Chưa thấy tiền vào sao kê, đề nghị kiểm tra lại mã.",
                createdAt = "2026-12-22T15:36:00Z",
            ),
        ),
        paymentReceipts = listOf(
            PaymentReceiptDto(
                receiptId = "r1",
                bookingId = "demo-confirmed-1",
                claimId = "c1",
                amountVnd = 100_000L,
                method = "BANK_TRANSFER",
                dedupeReference = "VCB 221226 DEMO 001",
                receivedAt = "2026-12-22T15:30:00Z",
                confirmedByName = "Nhân viên A",
                createdAt = "2026-12-22T15:34:00Z",
            ),
        ),
    )
    VeQueTheme {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ConfirmedTicketCard(detail = sampleDetail)
            MoneySummaryFiveCard(
                moneySummary = sampleDetail.moneySummary,
                remainingLabel = "Còn phải trả khi lên xe",
                showClaimAction = true,
                canOpenClaimAction = true,
                onOpenPaymentClaimDialog = {},
            )
            PaymentClaimsSection(claims = sampleDetail.paymentClaims)
            PaymentReceiptsSection(receipts = sampleDetail.paymentReceipts)
        }
    }
}

@Composable
private fun OperatorCancelledTripBanner(
    reason: String?,
    onOpenChangeDetail: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.error),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Chuyến đã bị nhà xe hủy",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            if (!reason.isNullOrBlank()) {
                Text(
                    text = "Lý do từ nhà xe: $reason",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                text = "Chỗ của bạn đã được giải phóng. Nếu đơn đã phát sinh thanh toán thực nhận, nghĩa vụ hoàn tiền sẽ được theo dõi riêng ở mục đổi / hoàn tiền.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            OutlinedButton(
                onClick = onOpenChangeDetail,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Xem theo dõi đổi / hoàn tiền")
            }
        }
    }
}

@Composable
private fun ActiveChangeRequestBanner(
    summary: ChangeRequestSummaryDto,
    onOpenChangeDetail: () -> Unit,
) {
    val (statusLabel, statusTone) = changeRequestStatusPresentation(summary.status)
    val kindLabel = changeRequestKindLabel(summary.kind)
    val semantic = VeQueThemeTokens.semantic
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = semantic.infoBg,
        border = BorderStroke(1.dp, semantic.infoFg),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = kindLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = semantic.infoFg,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                StatusBadge(label = statusLabel, tone = statusTone)
            }
            Text(
                text = summary.reason,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.infoFg,
            )
            OutlinedButton(
                onClick = onOpenChangeDetail,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Xem đề nghị đổi/hủy")
            }
        }
    }
}

@Composable
private fun RefundSummarySectionCard(
    summary: RefundSummaryDto,
    onOpenChangeDetail: () -> Unit,
) {
    val (statusLabel, statusTone) = refundObligationStatusPresentation(summary.status)
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderStrong),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Hoàn tiền",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                StatusBadge(label = statusLabel, tone = statusTone)
            }
            Text(
                text = summary.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            RefundKeyValueRow("Phải hoàn", VeQueFormatters.formatVnd(summary.authorizedVnd), stackVertically)
            RefundKeyValueRow("Đã hoàn", VeQueFormatters.formatVnd(summary.refundedVnd), stackVertically)
            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
            RefundKeyValueRow("Còn phải hoàn", VeQueFormatters.formatVnd(summary.refundRemainingVnd), stackVertically, highlight = true)
            OutlinedButton(
                onClick = onOpenChangeDetail,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Xem lịch sử hoàn tiền")
            }
        }
    }
}

@Composable
private fun RefundKeyValueRow(
    label: String,
    value: String,
    stackVertically: Boolean,
    highlight: Boolean = false,
) {
    if (stackVertically) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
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

@Composable
private fun ChangeRequestActionCard(
    enabled: Boolean,
    onCreateChangeRequest: () -> Unit,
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
            Text(
                text = "Đổi chuyến hoặc hủy đơn",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Gửi đề nghị đổi sang chuyến khác cùng nhà xe hoặc hủy đơn theo chính sách đã chốt. Chỗ hiện tại vẫn được giữ cho tới khi hai bên chốt phương án.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onCreateChangeRequest,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Yêu cầu đổi / hủy")
            }
        }
    }
}

@Preview(name = "Phase 4 Cancelled Trip & Refund 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "Phase 4 Cancelled Trip & Refund 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun Phase4CancelledTripAndRefundPreview() {
    VeQueTheme {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OperatorCancelledTripBanner(
                reason = "Xe gặp sự cố kỹ thuật đột xuất, nhà xe chủ động hủy chuyến.",
                onOpenChangeDetail = {},
            )
            ActiveChangeRequestBanner(
                summary = ChangeRequestSummaryDto(
                    changeRequestId = "cr-1",
                    bookingId = "booking-1",
                    kind = "OPERATOR_CANCEL",
                    status = "PENDING",
                    reason = "Nhà xe hủy chuyến do sự cố kỹ thuật.",
                    rowVersion = 1,
                    updatedAt = "2026-12-23T12:05:00Z",
                ),
                onOpenChangeDetail = {},
            )
            RefundSummarySectionCard(
                summary = RefundSummaryDto(
                    obligationId = "ob-1",
                    authorizedVnd = 400_000L,
                    refundedVnd = 100_000L,
                    refundRemainingVnd = 300_000L,
                    status = "OPEN",
                    reason = "Nhà xe hủy chuyến: hoàn 100% số tiền đã thu.",
                    createdAt = "2026-12-23T12:05:00Z",
                ),
                onOpenChangeDetail = {},
            )
            ChangeRequestActionCard(enabled = true, onCreateChangeRequest = {})
        }
    }
}
