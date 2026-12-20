package com.veque.android.feature.trips

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripListScreen(
    state: TripListUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpenTrip: (String) -> Unit,
) {
    val displayDate = runCatching { VeQueFormatters.formatDateVn(LocalDate.parse(state.dateIso)) }.getOrElse { state.dateIso }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kết quả chuyến xe") },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("‹ Tìm lại")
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Ngày đi: $displayDate", style = MaterialTheme.typography.titleSmall)
                state.fetchedAt?.let {
                    Text(
                        "Cập nhật ${VeQueFormatters.formatTimeVn(it)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.isOffline) {
                OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
            }
            state.error?.let { errMsg ->
                ErrorBanner(errMsg)
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Thử tải lại")
                }
            }

            if (state.loading) {
                LoadingButton(label = "Đang tìm chuyến…", loading = true, onClick = {}, modifier = Modifier.fillMaxWidth())
            } else if (state.items.isEmpty() && state.error == null) {
                EmptyState(
                    title = "Không có chuyến phù hợp",
                    description = "Không có chuyến mở bán cho ngày $displayDate. Hệ thống không tự ý đổi sang ngày khác.",
                )
                Button(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Đổi bộ lọc tìm kiếm")
                }
            } else {
                state.items.forEach { trip ->
                    TripSummaryCard(trip = trip, onClick = { onOpenTrip(trip.tripId) })
                }
                Text(
                    "Số chỗ hiển thị chưa giữ chỗ cho đến khi nhà xe xác nhận.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TripSummaryCard(
    trip: PublicTripSummaryDto,
    onClick: () -> Unit,
) {
    val seatTone = when {
        trip.availableSeats <= 0 -> BadgeTone.ERROR
        trip.availableSeats <= 2 -> BadgeTone.WARNING
        else -> BadgeTone.SUCCESS
    }
    val seatLabel = if (trip.availableSeats <= 0) "Hết chỗ" else "Còn ${trip.availableSeats} chỗ"
    val paymentLabel = when {
        trip.prepayRequired -> "Yêu cầu trả trước"
        trip.allowCashOnBoard -> "Cho trả khi lên xe"
        else -> "Chuyển khoản"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
                Text("${trip.operatorName} · ${trip.code}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                StatusBadge(label = seatLabel, tone = seatTone)
            }
            Text(
                "${VeQueFormatters.formatIsoDateTimeVn(trip.departureAt)} · $paymentLabel",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                "${trip.originName} → ${trip.destinationName}",
                style = MaterialTheme.typography.bodyMedium,
            )
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        VeQueFormatters.formatVnd(trip.baseFareVnd),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        trip.fareNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("Xem →", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
