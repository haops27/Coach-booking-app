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
) {
    val detail = state.detail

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

            // 1. 4 independent statuses
            FourStatusPanel(
                bookingStatus = detail.status,
                luggageStatus = detail.luggageStatus,
                quoteStatus = detail.quoteStatus,
                moneySummary = detail.moneySummary,
                isOffline = state.isOffline,
                fetchedAtMillis = state.fetchedAt?.toEpochMilli(),
                hasPendingReconcile = state.pendingOperation != null,
                confirmationCode = detail.confirmationCode,
            )

            // Banner for WAITING_CONFIRMATION
            if (detail.status == "WAITING_CONFIRMATION") {
                InfoBanner(
                    "Đã đồng ý báo giá — chưa phải vé. Chờ nhà xe kiểm tra điều kiện và xác nhận chỗ.",
                )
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
