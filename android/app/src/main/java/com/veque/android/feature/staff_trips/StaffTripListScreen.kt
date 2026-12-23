package com.veque.android.feature.staff_trips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters

private enum class StaffTripFilter(val apiValue: String?, val label: String) {
    ALL(null, "Tất cả"),
    OPEN("OPEN", "Đang mở"),
    FULL("FULL", "Hết chỗ"),
    DRAFT("DRAFT", "Nháp"),
    CLOSED("CLOSED", "Đã đóng"),
    DEPARTED("DEPARTED", "Đã chạy"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffTripListScreen(
    state: StaffTripListUiState,
    onSelectStatus: (String?) -> Unit,
    onRefresh: () -> Unit,
    onOpenTrip: (String) -> Unit,
    onCreateTrip: () -> Unit = {},
    onSwitchToCustomerMode: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenRequestsPlaceholder: () -> Unit,
    onOpenFinancePlaceholder: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nhà xe · Chuyến xe") },
                actions = {
                    TextButton(
                        onClick = onSwitchToCustomerMode,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Về khách")
                    }
                },
            )
        },
        bottomBar = {
            StaffBottomBar(
                selectedTab = StaffTab.TRIPS,
                onSelectTrips = {},
                onSelectRequests = onOpenRequestsPlaceholder,
                onSelectFinance = onOpenFinancePlaceholder,
                onSelectAccount = onOpenAccount,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StaffTripFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.selectedStatus == filter.apiValue,
                        onClick = { onSelectStatus(filter.apiValue) },
                        label = { Text(filter.label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            if (state.error != null) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ErrorBanner(state.error)
                    if (!state.isForbidden) {
                        OutlinedButton(
                            onClick = onRefresh,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Thử lại")
                        }
                    } else {
                        Button(
                            onClick = onSwitchToCustomerMode,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Quay về chế độ Hành khách")
                        }
                    }
                }
            }

            when {
                state.loading && state.items.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                !state.loading && state.items.isEmpty() && state.error == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        EmptyState(
                            title = "Chưa có chuyến xe trong phạm vi phụ trách",
                            description = if (state.selectedStatus == null) {
                                "Hiện không có chuyến nào được phân công cho tài khoản nhân viên này."
                            } else {
                                "Không có chuyến nào khớp trạng thái đã lọc. Hãy chọn \"Tất cả\" hoặc tải lại."
                            },
                        )
                        if (state.canCreateTrips) {
                            Button(
                                onClick = onCreateTrip,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("+ Tạo chuyến mới")
                            }
                        }
                        OutlinedButton(
                            onClick = onRefresh,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Tải lại")
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.canCreateTrips) {
                            item {
                                Button(
                                    onClick = onCreateTrip,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("+ Tạo chuyến mới")
                                }
                            }
                        }
                        item {
                            InfoBanner(
                                "Số chỗ đã xác nhận lấy trực tiếp từ máy chủ. Yêu cầu chưa duyệt và báo giá chưa chốt không tính vào sức chứa.",
                            )
                        }
                        items(state.items, key = { it.tripId }) { trip ->
                            StaffTripCard(
                                trip = trip,
                                onClick = { onOpenTrip(trip.tripId) },
                            )
                        }
                        state.fetchedAt?.let { fetched ->
                            item {
                                Text(
                                    text = "Cập nhật từ máy chủ lúc ${VeQueFormatters.formatIsoDateTimeVn(fetched)}",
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
}

@Composable
private fun StaffTripCard(
    trip: StaffTripSummaryDto,
    onClick: () -> Unit,
) {
    val ratio = if (trip.sellableCapacity > 0) {
        (trip.confirmedSeats.toFloat() / trip.sellableCapacity.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = trip.code,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                StatusBadge(
                    label = tripStatusLabel(trip.status),
                    tone = tripStatusTone(trip.status),
                )
            }
            Text(
                text = "${trip.originName} → ${trip.destinationName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(trip.departureAt)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Đã xác nhận: ${trip.confirmedSeats}/${trip.sellableCapacity} chỗ",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Còn lại: ${trip.availableSeats}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${trip.operatorName} · ${scopeLabel(trip.accessScope)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = VeQueFormatters.formatVnd(trip.baseFareVnd),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

enum class StaffTab { TRIPS, REQUESTS, FINANCE, ACCOUNT }

@Composable
fun StaffBottomBar(
    selectedTab: StaffTab,
    onSelectTrips: () -> Unit,
    onSelectRequests: () -> Unit,
    onSelectFinance: () -> Unit,
    onSelectAccount: () -> Unit,
) {
    NavigationBar {
        NavigationBarItem(
            selected = selectedTab == StaffTab.TRIPS,
            onClick = onSelectTrips,
            icon = { Text("🚌") },
            label = { Text("Chuyến xe") },
        )
        NavigationBarItem(
            selected = selectedTab == StaffTab.REQUESTS,
            onClick = onSelectRequests,
            icon = { Text("📋") },
            label = { Text("Yêu cầu") },
        )
        NavigationBarItem(
            selected = selectedTab == StaffTab.FINANCE,
            onClick = onSelectFinance,
            icon = { Text("₫") },
            label = { Text("Tài chính") },
        )
        NavigationBarItem(
            selected = selectedTab == StaffTab.ACCOUNT,
            onClick = onSelectAccount,
            icon = { Text("👤") },
            label = { Text("Tài khoản") },
        )
    }
}

internal fun tripStatusLabel(status: String): String = when (status) {
    "DRAFT" -> "Nháp"
    "OPEN" -> "Đang mở"
    "FULL" -> "Hết chỗ"
    "CLOSED" -> "Đã đóng"
    "DEPARTED" -> "Đã khởi hành"
    "CANCELLED" -> "Đã hủy"
    else -> status
}

internal fun tripStatusTone(status: String): BadgeTone = when (status) {
    "OPEN" -> BadgeTone.SUCCESS
    "FULL", "CLOSED" -> BadgeTone.WARNING
    "CANCELLED" -> BadgeTone.ERROR
    "DEPARTED" -> BadgeTone.INFO
    else -> BadgeTone.NEUTRAL
}

internal fun scopeLabel(scope: String): String = when (scope) {
    "ALL_TRIPS" -> "Toàn nhà xe"
    "ASSIGNED_TRIPS" -> "Chuyến được giao"
    else -> scope
}
