package com.veque.android.feature.staff_changes

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.change.RefundSummaryDto
import com.veque.android.feature.change.refundObligationStatusPresentation
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StaffChangeRequestsScreen(
    state: StaffChangeRequestsUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSelectTrip: (String?) -> Unit,
    onSelectKind: (String?) -> Unit,
    onSelectStatus: (String?) -> Unit,
    onResetFilters: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onSwitchToCustomerMode: () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Hàng đợi đổi / hủy") },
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
        bottomBar = bottomBar,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isOffline) {
                OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
            }

            if (state.permissionRevoked) {
                ErrorBanner(
                    message = state.error ?: "Bạn không còn quyền truy cập hàng đợi đổi/hủy của chuyến này.",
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

            // Filters Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (state.trips.isNotEmpty()) {
                        Text(
                            text = "Lọc theo chuyến xe",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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

                    Text(
                        text = "Lọc theo loại đề nghị",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StaffChangeRequestsUiState.KIND_FILTERS.forEach { kind ->
                            FilterChip(
                                selected = state.selectedKind == kind,
                                onClick = { onSelectKind(kind) },
                                label = { Text(staffChangeKindFilterLabel(kind)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }

                    Text(
                        text = "Lọc theo trạng thái",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StaffChangeRequestsUiState.STATUS_FILTERS.forEach { status ->
                            FilterChip(
                                selected = state.selectedStatus == status,
                                onClick = { onSelectStatus(status) },
                                label = { Text(staffChangeStatusFilterLabel(status)) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
            }

            when {
                state.loading && state.items.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Đang tải danh sách đề nghị đổi / hủy…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                        title = "Không có đề nghị đổi / hủy phù hợp",
                        description = if (state.hasActiveFilter) {
                            "Thử đặt lại bộ lọc chuyến xe, loại đề nghị hoặc trạng thái để xem toàn bộ hàng đợi."
                        } else {
                            "Hiện chưa có đề nghị đổi chuyến, hủy đơn hoặc hủy chuyến nào trong phạm vi của bạn."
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
                        StaffChangeRequestItemCard(
                            item = item,
                            onClick = { onOpenDetail(item.changeRequestId) },
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StaffChangeRequestItemCard(
    item: StaffChangeRequestItemDto,
    onClick: () -> Unit,
) {
    val (statusLabel, statusTone) = staffChangeStatusPresentation(item.status)
    val kindLabel = staffChangeKindLabel(item.kind)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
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
                    text = "${item.bookingCode} · $kindLabel",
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
                text = "${item.tripCode} · ${item.originName} → ${item.destinationName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(item.departureAt)} · Tạo lúc ${VeQueFormatters.formatIsoDateTimeVn(item.createdAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = item.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Thực nhận: ${VeQueFormatters.formatVnd(item.moneySummary.netFundsVnd)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (item.latestProposalVersionNo != null) {
                    StatusBadge(
                        label = if (item.isLatestProposalAccepted) {
                            "Phương án v${item.latestProposalVersionNo} · Khách đã đồng ý"
                        } else {
                            "Phương án v${item.latestProposalVersionNo}"
                        },
                        tone = if (item.isLatestProposalAccepted) BadgeTone.SUCCESS else BadgeTone.INFO,
                    )
                }
                item.refundObligation?.let { ob ->
                    val (obLabel, obTone) = refundObligationStatusPresentation(ob.status)
                    StatusBadge(
                        label = "Hoàn ${VeQueFormatters.formatVnd(ob.refundRemainingVnd)} · $obLabel",
                        tone = obTone,
                    )
                }
            }
        }
    }
}

fun staffChangeKindLabel(kind: String): String = when (kind) {
    "CHANGE" -> "Đổi chuyến"
    "CANCEL" -> "Hủy đơn"
    "OPERATOR_CANCEL" -> "Nhà xe hủy chuyến"
    else -> "Thay đổi đơn"
}

fun staffChangeKindFilterLabel(kind: String?): String = when (kind) {
    null -> "Tất cả loại"
    else -> staffChangeKindLabel(kind)
}

fun staffChangeStatusPresentation(status: String): Pair<String, BadgeTone> = when (status) {
    "PENDING" -> "Chờ lập phương án" to BadgeTone.WARNING
    "WAITING_CUSTOMER" -> "Chờ khách phản hồi" to BadgeTone.INFO
    "ACCEPTED" -> "Đã chốt xử lý" to BadgeTone.SUCCESS
    "REJECTED" -> "Đã từ chối" to BadgeTone.ERROR
    "WITHDRAWN" -> "Khách đã rút" to BadgeTone.NEUTRAL
    else -> "Chưa xác định" to BadgeTone.NEUTRAL
}

fun staffChangeStatusFilterLabel(status: String?): String = when (status) {
    null -> "Tất cả"
    "PENDING" -> "Chờ xử lý"
    "WAITING_CUSTOMER" -> "Chờ khách"
    "ACCEPTED" -> "Đã chốt"
    "REJECTED" -> "Từ chối"
    "WITHDRAWN" -> "Đã rút"
    else -> status
}

// ================= PREVIEWS (360dp · 100% & 150%) =================

private fun previewStaffChangeListState(): StaffChangeRequestsUiState = StaffChangeRequestsUiState(
    items = listOf(
        StaffChangeRequestItemDto(
            changeRequestId = "cr-1",
            bookingId = "b-1",
            bookingCode = "VQ-20270202-A1B2C3",
            bookingStatus = "CONFIRMED",
            tripId = "t-1",
            tripCode = "DEMO-TRIP-1",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            kind = "CHANGE",
            status = "WAITING_CUSTOMER",
            reason = "Xin đổi sang chuyến sáng hôm sau cùng nhà xe.",
            rowVersion = 2,
            latestProposalVersionNo = 1,
            isLatestProposalAccepted = true,
            moneySummary = MoneySummaryDto(dueVnd = 400_000L, netFundsVnd = 400_000L),
            myPermissions = StaffPermissionsDto(canProcessChanges = true),
            createdAt = "2026-12-23T10:00:00Z",
        ),
        StaffChangeRequestItemDto(
            changeRequestId = "cr-2",
            bookingId = "b-2",
            bookingCode = "VQ-20270202-D4E5F6",
            bookingStatus = "CANCELLED",
            tripId = "t-2",
            tripCode = "DEMO-TRIP-2",
            originName = "TP Hồ Chí Minh",
            destinationName = "Thanh Hóa",
            departureAt = "2027-02-03T01:00:00Z",
            contactName = "Trần Văn Minh",
            contactPhone = "0987654321",
            kind = "OPERATOR_CANCEL",
            status = "PENDING",
            reason = "Xe gặp sự cố kỹ thuật đột xuất, nhà xe hủy chuyến.",
            rowVersion = 1,
            moneySummary = MoneySummaryDto(dueVnd = 0L, netFundsVnd = 300_000L, excessVnd = 300_000L),
            refundObligation = RefundSummaryDto(
                obligationId = "ob-1",
                authorizedVnd = 300_000L,
                refundedVnd = 0L,
                refundRemainingVnd = 300_000L,
                status = "OPEN",
                reason = "Nhà xe hủy chuyến",
                createdAt = "2026-12-23T11:00:00Z",
            ),
            myPermissions = StaffPermissionsDto(canProcessChanges = true),
            createdAt = "2026-12-23T11:00:00Z",
        ),
    ),
    fetchedAt = Instant.parse("2026-12-23T12:00:00Z"),
)

@Preview(name = "StaffChangeRequests 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StaffChangeRequests 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StaffChangeRequestsScreenPreview() {
    VeQueTheme {
        StaffChangeRequestsScreen(
            state = previewStaffChangeListState(),
            onBack = {},
            onRefresh = {},
            onSelectTrip = {},
            onSelectKind = {},
            onSelectStatus = {},
            onResetFilters = {},
            onOpenDetail = {},
        )
    }
}
