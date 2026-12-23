package com.veque.android.feature.booking

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.bookingStatusPresentation
import com.veque.android.core.ui.luggageStatusPresentation
import java.time.Instant

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyBookingsScreen(
    state: MyBookingsUiState,
    isLoggedIn: Boolean,
    onSelectBucket: (BookingBucketFilter) -> Unit,
    onRefresh: () -> Unit,
    onReconcilePending: (PendingOperationEntity) -> Unit,
    onOpenBooking: (String) -> Unit,
    onConsumeOpenBookingEvent: () -> Unit,
    onExploreTrips: () -> Unit,
    onLoginClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(state.openBookingIdEvent) {
        val target = state.openBookingIdEvent
        if (!target.isNullOrBlank()) {
            onConsumeOpenBookingEvent()
            onOpenBooking(target)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Chuyến của tôi",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            if (isLoggedIn) {
                OutlinedButton(
                    onClick = onRefresh,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Tải lại")
                }
            }
        }

        if (!isLoggedIn) {
            EmptyState(
                title = "Đăng nhập để xem yêu cầu của bạn",
                description = "Các yêu cầu đặt chỗ, báo giá và chỗ đã xác nhận được cô lập theo từng tài khoản.",
            )
            Button(
                onClick = onLoginClick,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Đăng nhập")
            }
            return@Column
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BookingBucketFilter.entries.forEach { bucket ->
                FilterChip(
                    selected = state.selectedBucket == bucket,
                    onClick = { onSelectBucket(bucket) },
                    label = { Text(bucket.label) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }

        if (state.isOffline) {
            OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
        } else if (state.fetchedAt != null) {
            Text(
                text = "Đồng bộ lúc ${VeQueFormatters.formatDateTimeVn(state.fetchedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        state.reconcileMessage?.let { InfoBanner(it) }

        if (state.unknownOperations.isNotEmpty()) {
            val firstPending = state.unknownOperations.first()
            SendStateBanner(
                sendState = if (state.reconcilingKey != null) SendState.SENDING else SendState.UNKNOWN,
                onCheckResult = { onReconcilePending(firstPending) },
            )
        }

        if (state.error != null && !state.isOffline) {
            ErrorBanner(state.error)
            Button(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Thử tải lại")
            }
        }

        when {
            state.loading && state.items.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator()
                    Text("Đang tải danh sách yêu cầu…", style = MaterialTheme.typography.bodyMedium)
                }
            }
            state.items.isEmpty() -> {
                EmptyState(
                    title = "Chưa có yêu cầu nào trong mục \"${state.selectedBucket.label}\"",
                    description = "Bạn có thể tìm chuyến xe dịp Tết và gửi yêu cầu đặt chỗ mới.",
                )
                Button(
                    onClick = onExploreTrips,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Tìm chuyến xe")
                }
            }
            else -> {
                state.items.forEach { item ->
                    BookingSummaryCard(
                        item = item,
                        onClick = { onOpenBooking(item.bookingId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BookingSummaryCard(
    item: BookingSummaryDto,
    onClick: () -> Unit,
) {
    val stackVertically = LocalDensity.current.fontScale >= 1.3f
    val bookingPres = bookingStatusPresentation(item.status, item.confirmationCode)
    val luggagePres = luggageStatusPresentation(item.luggageStatus)
    val isConfirmedSeat = item.status == "CONFIRMED"

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isConfirmedSeat) 2.dp else 1.dp,
            color = if (isConfirmedSeat) VeQueThemeTokens.semantic.successFg else VeQueThemeTokens.semantic.borderDefault,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (stackVertically) {
                Text(item.code, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                StatusBadge(label = bookingPres.label, tone = bookingPres.tone)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(item.code, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    StatusBadge(label = bookingPres.label, tone = bookingPres.tone)
                }
            }

            if (isConfirmedSeat) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = VeQueThemeTokens.semantic.successBg,
                    border = BorderStroke(1.dp, VeQueThemeTokens.semantic.successFg),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        StatusBadge(label = "Vé / Chỗ đã xác nhận", tone = BadgeTone.SUCCESS)
                        item.confirmationCode?.takeIf { it.isNotBlank() }?.let { code ->
                            Text(
                                text = "Mã xác nhận chỗ: $code",
                                style = MaterialTheme.typography.titleSmall,
                                color = VeQueThemeTokens.semantic.successFg,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            } else if (item.status in setOf("PENDING_REVIEW", "NEEDS_EDIT", "WAITING_CUSTOMER", "WAITING_CONFIRMATION")) {
                Text(
                    text = "Yêu cầu chưa giữ chỗ · chưa phải vé",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = "${item.originName} → ${item.destinationName}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${item.operatorName} · ${item.tripCode} · ${VeQueFormatters.formatIsoDateTimeVn(item.departureAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${item.seatCount} chỗ · ${item.passengerCount} hành khách",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

            val moneyText = if (item.moneySummary.dueVnd > 0L) {
                "Còn phải trả: ${VeQueFormatters.formatVnd(item.moneySummary.remainingVnd.coerceAtLeast(0L))}"
            } else {
                "Tiền: Chưa chốt"
            }
            if (item.moneySummary.pendingClaimVnd > 0L) {
                Text(
                    text = "Chờ kiểm tra tự khai: ${VeQueFormatters.formatVnd(item.moneySummary.pendingClaimVnd)} (chưa cộng vào thực nhận)",
                    style = MaterialTheme.typography.bodySmall,
                    color = VeQueThemeTokens.semantic.warningFg,
                )
            }
            if (stackVertically) {
                StatusBadge(label = luggagePres.label, tone = luggagePres.tone)
                Text(
                    text = moneyText,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(label = luggagePres.label, tone = luggagePres.tone)
                    Text(
                        text = moneyText,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Text(
                text = item.nextStepText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MyBookingsScreenPreview() {
    VeQueTheme {
        MyBookingsScreen(
            state = MyBookingsUiState(
                selectedBucket = BookingBucketFilter.ACTIVE,
                fetchedAt = Instant.parse("2027-01-20T09:35:00Z"),
                items = listOf(
                    BookingSummaryDto(
                        bookingId = "demo-booking-1",
                        code = "VQ-2027-001",
                        status = "WAITING_CUSTOMER",
                        luggageStatus = "ACCEPTED",
                        quoteStatus = "OFFERED",
                        confirmationCode = null,
                        rowVersion = 2,
                        tripCode = "DEMO-TRIP-1",
                        operatorName = "Nhà xe A",
                        originName = "TP Hồ Chí Minh",
                        destinationName = "Nghệ An",
                        departureAt = "2027-02-02T01:00:00Z",
                        seatCount = 2,
                        passengerCount = 2,
                        moneySummary = MoneySummaryDto(
                            dueVnd = 950_000L,
                            netFundsVnd = 0L,
                            remainingVnd = 950_000L,
                            excessVnd = 0L,
                        ),
                        nextStepText = "Xem báo giá và xác nhận đồng ý để chuyển sang chờ xác nhận chỗ.",
                        updatedAt = "2027-01-20T09:30:00Z",
                    ),
                    BookingSummaryDto(
                        bookingId = "demo-booking-2",
                        code = "VQ-2027-002",
                        status = "PENDING_REVIEW",
                        luggageStatus = "PENDING",
                        quoteStatus = "NONE",
                        confirmationCode = null,
                        rowVersion = 1,
                        tripCode = "DEMO-TRIP-2",
                        operatorName = "Nhà xe B",
                        originName = "Bình Dương",
                        destinationName = "Thanh Hóa",
                        departureAt = "2027-02-04T11:30:00Z",
                        seatCount = 1,
                        passengerCount = 1,
                        moneySummary = MoneySummaryDto(),
                        nextStepText = "Nhà xe đang xem xét yêu cầu và hành lý của bạn.",
                        updatedAt = "2027-01-20T08:15:00Z",
                    ),
                ),
            ),
            isLoggedIn = true,
            onSelectBucket = {},
            onRefresh = {},
            onReconcilePending = {},
            onOpenBooking = {},
            onConsumeOpenBookingEvent = {},
            onExploreTrips = {},
            onLoginClick = {},
        )
    }
}
