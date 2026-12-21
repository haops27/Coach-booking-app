package com.veque.android.feature.trips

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
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripDetailScreen(
    state: TripDetailUiState,
    isLoggedIn: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRequestBookingClick: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.trip?.code ?: "Chi tiết chuyến xe") },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("‹ Quay lại")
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
            state.error?.let { errMsg ->
                ErrorBanner(errMsg)
                OutlinedButton(
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text("Thử tải lại")
                }
            }

            val trip = state.trip
            if (state.loading && trip == null) {
                LoadingButton(label = "Đang tải chi tiết…", loading = true, onClick = {}, modifier = Modifier.fillMaxWidth())
            } else if (trip != null) {
                val seatTone = when {
                    trip.availableSeats <= 0 -> BadgeTone.ERROR
                    trip.availableSeats <= 2 -> BadgeTone.WARNING
                    else -> BadgeTone.SUCCESS
                }
                val seatLabel = if (trip.availableSeats <= 0) "Hết chỗ" else "Còn ${trip.availableSeats} / ${trip.sellableCapacity} chỗ"

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(trip.operator.name, style = MaterialTheme.typography.titleMedium)
                            StatusBadge(label = seatLabel, tone = seatTone)
                        }
                        Text("${trip.originName} → ${trip.destinationName}", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(trip.departureAt)}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Giờ đến dự kiến: ${VeQueFormatters.formatIsoDateTimeVn(trip.arrivalEstimateAt)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Liên hệ nhà xe: ${trip.operator.contactPhone}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            VeQueFormatters.formatVnd(trip.baseFareVnd),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            trip.fareNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Điểm đón / trả (theo thứ tự)", style = MaterialTheme.typography.titleMedium)
                        trip.stops.forEach { stop ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                StatusBadge(label = stop.sequenceNo.toString(), tone = BadgeTone.INFO)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stop.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        stop.addressText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    val roleText = when {
                                        stop.canPickup && stop.canDropoff -> "Đón & Trả"
                                        stop.canPickup -> "Điểm đón"
                                        else -> "Điểm trả"
                                    }
                                    Text(roleText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    val p = trip.policy
                    val payMethods = buildList {
                        if (p.allowCashOnBoard) add("Trả khi lên xe")
                        if (p.allowBankTransfer) add("Chuyển khoản")
                    }.joinToString(" / ")
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Chính sách chuyến (Phiên bản ${p.versionNo})", style = MaterialTheme.typography.titleMedium)
                        Text("• Trẻ em: ${p.childRules}", style = MaterialTheme.typography.bodyMedium)
                        Text("• Hành lý: ${p.luggageRules}", style = MaterialTheme.typography.bodyMedium)
                        Text("• Thanh toán: $payMethods (${if (p.prepayRequired) "yêu cầu trả trước" else "không bắt buộc trả trước"})", style = MaterialTheme.typography.bodyMedium)
                        Text("• Đổi / hủy: ${p.changeCancelRules}", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                val isTripOpen = trip.status == "OPEN"
                Button(
                    onClick = onRequestBookingClick,
                    enabled = isTripOpen,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        when {
                            !isTripOpen -> "Chuyến không còn mở nhận yêu cầu"
                            else -> "Gửi yêu cầu đặt chỗ"
                        }
                    )
                }

                InfoBanner(
                    when {
                        !isTripOpen -> "Chuyến hiện ở trạng thái ${trip.status}, không thể tạo yêu cầu đặt chỗ mới."
                        !isLoggedIn -> "Chưa đăng nhập vẫn xem được toàn bộ chuyến. Bấm nút trên sẽ mở Đăng nhập rồi chuyển thẳng tới biểu mẫu gửi yêu cầu (AND01)."
                        else -> "Gửi yêu cầu đặt chỗ chưa phải vé và chưa giữ chỗ cho đến khi nhà xe duyệt, bạn đồng ý báo giá và nhà xe xác nhận chỗ."
                    }
                )
            }
        }
    }
}
