package com.veque.android.feature.staff_requests

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.bookingStatusPresentation
import com.veque.android.core.ui.luggageStatusPresentation
import com.veque.android.feature.staff_trips.StaffTripSummaryDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffRequestListScreen(
    state: StaffRequestListUiState,
    onSelectTrip: (String?) -> Unit,
    onSelectStatus: (StaffStatusFilter) -> Unit,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onClearQuery: () -> Unit,
    onResetFilters: () -> Unit,
    onRefresh: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onSwitchToCustomerMode: () -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    var tripMenuExpanded by remember { mutableStateOf(false) }
    val stackVertically = LocalDensity.current.fontScale >= 1.3f

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Yêu cầu đặt chỗ") },
                actions = {
                    if (!state.permissionRevoked) {
                        TextButton(
                            onClick = onRefresh,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("Tải lại")
                        }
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.permissionRevoked) {
                ErrorBanner(
                    state.error ?: "Quyền nhân viên đã bị thu hồi hoặc ngoài phạm vi truy cập (403 FORBIDDEN).",
                )
                EmptyState(
                    title = "Không có quyền truy cập khu vực Nhà xe",
                    description = "Dữ liệu yêu cầu phía nhà xe đã được xóa khỏi bộ nhớ. Hãy liên hệ quản trị nhà xe hoặc chuyển về chế độ Hành khách.",
                )
                Button(
                    onClick = onSwitchToCustomerMode,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Chuyển về chế độ Hành khách")
                }
                return@Column
            }

            // Filter card: Trip selector + Search box + Status chips
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val selectedTrip = state.trips.firstOrNull { it.tripId == state.selectedTripId }
                    val tripButtonLabel = selectedTrip?.let {
                        "Chuyến: ${it.code} (${it.originName} → ${it.destinationName})"
                    } ?: "Chuyến: Tất cả chuyến được giao"

                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { tripMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(tripButtonLabel)
                        }
                        DropdownMenu(
                            expanded = tripMenuExpanded,
                            onDismissRequest = { tripMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Tất cả chuyến được giao") },
                                onClick = {
                                    tripMenuExpanded = false
                                    onSelectTrip(null)
                                },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                            state.trips.forEach { trip ->
                                DropdownMenuItem(
                                    text = {
                                        Text("${trip.code} · ${trip.originName} → ${trip.destinationName}")
                                    },
                                    onClick = {
                                        tripMenuExpanded = false
                                        onSelectTrip(trip.tripId)
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                )
                            }
                        }
                    }

                    VeQueTextField(
                        value = state.query,
                        onValueChange = onQueryChange,
                        label = "Tìm mã đơn, tên hoặc SĐT khách",
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    )

                    if (stackVertically) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onSubmitSearch,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Tìm kiếm")
                            }
                            if (state.query.isNotBlank()) {
                                OutlinedButton(
                                    onClick = onClearQuery,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("Xóa từ khóa")
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onSubmitSearch,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Tìm kiếm")
                            }
                            if (state.query.isNotBlank()) {
                                OutlinedButton(
                                    onClick = onClearQuery,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text("Xóa từ khóa")
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StaffStatusFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = state.selectedStatus == filter,
                                onClick = { onSelectStatus(filter) },
                                label = { Text(filter.label) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
            }

            state.fetchedAt?.let { fetched ->
                Text(
                    text = "Cập nhật lúc ${VeQueFormatters.formatIsoDateTimeVn(fetched)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (state.error != null) {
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
                        title = "Không có yêu cầu phù hợp",
                        description = if (state.hasActiveFilters) {
                            "Không tìm thấy yêu cầu nào khớp bộ lọc chuyến, trạng thái hoặc từ khóa hiện tại."
                        } else {
                            "Chưa có yêu cầu đặt chỗ nào trong phạm vi chuyến bạn phụ trách."
                        },
                    )
                    if (state.hasActiveFilters) {
                        OutlinedButton(
                            onClick = onResetFilters,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Xóa toàn bộ bộ lọc")
                        }
                    }
                }
                else -> {
                    state.items.forEach { item ->
                        StaffRequestSummaryCard(
                            item = item,
                            stackVertically = stackVertically,
                            onClick = { onOpenDetail(item.bookingId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StaffRequestSummaryCard(
    item: StaffBookingSummaryDto,
    stackVertically: Boolean,
    onClick: () -> Unit,
) {
    val bookingPres = bookingStatusPresentation(item.status)
    val luggagePres = luggageStatusPresentation(item.luggageStatus)

    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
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

            Text(
                text = "${item.tripCode} · ${item.originName} → ${item.destinationName}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(item.departureAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

            if (stackVertically) {
                Text(
                    text = "Khách: ${item.contactName}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "SĐT: ${item.contactPhone}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.contactName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Text(
                        text = item.contactPhone,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (stackVertically) {
                Text(
                    text = "${item.seatCount} chỗ · ${item.passengerCount} hành khách · ${item.luggagePieceCount} kiện",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StatusBadge(label = luggagePres.label, tone = luggagePres.tone)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${item.seatCount} chỗ · ${item.passengerCount} người · ${item.luggagePieceCount} kiện",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    StatusBadge(label = luggagePres.label, tone = luggagePres.tone)
                }
            }
        }
    }
}

@Preview(name = "StaffRequestList 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StaffRequestList 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StaffRequestListScreenPreview() {
    VeQueTheme {
        StaffRequestListScreen(
            state = StaffRequestListUiState(
                trips = listOf(
                    StaffTripSummaryDto(
                        tripId = "trip-1",
                        code = "DEMO-TRIP-1",
                        operatorId = "op-1",
                        operatorName = "Nhà xe A",
                        originName = "TP Hồ Chí Minh",
                        destinationName = "Nghệ An",
                        departureAt = "2027-02-02T01:00:00Z",
                        baseFareVnd = 100_000L,
                        sellableCapacity = 40,
                        confirmedSeats = 12,
                        availableSeats = 28,
                        status = "OPEN",
                        rowVersion = 1,
                        accessScope = "ALL_TRIPS",
                    ),
                ),
                selectedStatus = StaffStatusFilter.PENDING_REVIEW,
                query = "Hương",
                fetchedAt = "2026-12-22T03:30:00Z",
                items = listOf(
                    StaffBookingSummaryDto(
                        bookingId = "b-1",
                        code = "VQ-20270202-A1B2C3",
                        status = "PENDING_REVIEW",
                        luggageStatus = "PENDING",
                        quoteStatus = "NONE",
                        rowVersion = 1,
                        tripId = "trip-1",
                        tripCode = "DEMO-TRIP-1",
                        originName = "TP Hồ Chí Minh",
                        destinationName = "Nghệ An",
                        departureAt = "2027-02-02T01:00:00Z",
                        contactName = "Nguyễn Thị Hương",
                        contactPhone = "0912345678",
                        seatCount = 2,
                        passengerCount = 3,
                        luggagePieceCount = 3,
                        updatedAt = "2026-12-22T03:20:00Z",
                    ),
                ),
            ),
            onSelectTrip = {},
            onSelectStatus = {},
            onQueryChange = {},
            onSubmitSearch = {},
            onClearQuery = {},
            onResetFilters = {},
            onRefresh = {},
            onOpenDetail = {},
            onSwitchToCustomerMode = {},
            bottomBar = {},
        )
    }
}
