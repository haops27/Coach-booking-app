package com.veque.android.feature.staff_trips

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.WarningBanner

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffTripDetailScreen(
    state: StaffTripDetailUiState,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onEditTrip: (String) -> Unit = {},
    onPublishTrip: () -> Unit = {},
    onOpenCloseTripDialog: () -> Unit = {},
    onDismissCloseTripDialog: () -> Unit = {},
    onCloseTripReasonChange: (String) -> Unit = {},
    onConfirmCloseTrip: () -> Unit = {},
    onCheckPendingStatusResult: () -> Unit = {},
    onOpenCancelTrip: () -> Unit = {},
    onProceedCancelStep2: () -> Unit = {},
    onBackCancelStep1: () -> Unit = {},
    onDismissCancelTrip: () -> Unit = {},
    onCancelTripReasonChange: (String) -> Unit = {},
    onConfirmCancelTrip: () -> Unit = {},
    onCheckPendingCancelResult: () -> Unit = {},
    onDismissCancelSummary: () -> Unit = {},
    onOpenStaffChanges: () -> Unit = {},
    onOpenStaffRefunds: () -> Unit = {},
) {
    if (state.cancelDialog.visible && state.trip != null) {
        CancelTripDialog(
            tripCode = state.trip.code,
            confirmedSeats = state.trip.confirmedSeats,
            state = state.cancelDialog,
            sendState = state.cancelSendState,
            onDismiss = onDismissCancelTrip,
            onProceedStep2 = onProceedCancelStep2,
            onBackStep1 = onBackCancelStep1,
            onReasonChange = onCancelTripReasonChange,
            onConfirmCancel = onConfirmCancelTrip,
            onCheckPendingResult = onCheckPendingCancelResult,
        )
    }
    if (state.showCloseTripDialog && state.trip != null) {
        AlertDialog(
            onDismissRequest = onDismissCloseTripDialog,
            title = { Text("Xác nhận đóng bán chuyến ${state.trip.code}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    WarningBanner(
                        message = "Chặn nhận yêu cầu mới nhưng giữ nguyên mọi chỗ đã xác nhận (${state.trip.confirmedSeats} chỗ).",
                    )
                    VeQueTextField(
                        value = state.closeTripReason,
                        onValueChange = onCloseTripReasonChange,
                        label = "Lý do đóng bán (tùy chọn)",
                        singleLine = false,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onConfirmCloseTrip,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Đóng bán")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissCloseTripDialog,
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
                title = { Text(state.trip?.code ?: "Chi tiết chuyến (Nhà xe)") },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("‹ Quay lại")
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.loading && state.trip == null -> {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            state.error != null && state.trip == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ErrorBanner(state.error)
                    if (!state.isForbidden) {
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Thử lại")
                        }
                    }
                    Button(
                        onClick = onBack,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Quay lại danh sách")
                    }
                }
            }
            state.trip == null -> {
                Box(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    EmptyState(
                        title = "Chưa có dữ liệu chuyến xe",
                        description = "Vui lòng quay lại danh sách và thử mở lại.",
                    )
                }
            }
            else -> {
                val trip = state.trip
                val ratio = if (trip.sellableCapacity > 0) {
                    (trip.confirmedSeats.toFloat() / trip.sellableCapacity.toFloat()).coerceIn(0f, 1f)
                } else 0f

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    state.error?.let { ErrorBanner(it) }

                    if (state.statusSendState != SendState.NOT_SENT || state.pendingStatusOperation != null) {
                        SendStateBanner(
                            sendState = state.statusSendState,
                            errorMessage = state.statusActionError,
                            onCheckResult = if (state.statusSendState == SendState.UNKNOWN) onCheckPendingStatusResult else null,
                        )
                    }

                    if (!state.cancelDialog.visible &&
                        (state.cancelSendState != SendState.NOT_SENT || state.pendingCancelOperation != null)
                    ) {
                        SendStateBanner(
                            sendState = state.cancelSendState,
                            errorMessage = state.cancelActionError,
                            onCheckResult = if (state.cancelSendState == SendState.UNKNOWN) onCheckPendingCancelResult else null,
                        )
                    }

                    state.cancelSummary?.let { summary ->
                        CancelTripSummaryCard(
                            summary = summary,
                            onOpenChanges = onOpenStaffChanges,
                            onOpenRefunds = onOpenStaffRefunds,
                            onDismiss = onDismissCancelSummary,
                        )
                    }

                    state.statusInfoMessage?.let { InfoBanner(it) }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                StatusBadge(label = tripStatusLabel(trip.status), tone = tripStatusTone(trip.status))
                                StatusBadge(label = scopeLabel(trip.accessScope), tone = BadgeTone.INFO)
                            }
                            Text(
                                text = "${trip.originName} → ${trip.destinationName}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text("Nhà xe: ${trip.operator.name} (${trip.operator.contactPhone})")
                            Text("Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(trip.departureAt)}")
                            trip.arrivalEstimateAt?.let {
                                Text("Dự kiến đến: ${VeQueFormatters.formatIsoDateTimeVn(it)}")
                            }
                            Text(
                                text = "Giá cơ sở: ${VeQueFormatters.formatVnd(trip.baseFareVnd)} (phiên bản ${trip.rowVersion})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            HorizontalDivider()
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Chỗ đã xác nhận: ${trip.confirmedSeats}/${trip.sellableCapacity}")
                                Text("Còn bán: ${trip.availableSeats}", fontWeight = FontWeight.SemiBold)
                            }
                            LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Điểm đón / trả theo thứ tự", style = MaterialTheme.typography.titleMedium)
                            if (trip.stops.isEmpty()) {
                                Text("Chưa cấu hình điểm dừng.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                trip.stops.forEachIndexed { idx, stop ->
                                    if (idx > 0) HorizontalDivider()
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("${stop.sequenceNo}. ${stop.name}", fontWeight = FontWeight.SemiBold)
                                        Text(stop.addressText, style = MaterialTheme.typography.bodyMedium)
                                        val roles = buildList {
                                            if (stop.canPickup) add("Đón")
                                            if (stop.canDropoff) add("Trả")
                                        }.joinToString(" · ")
                                        val timeText = stop.plannedAt?.let { VeQueFormatters.formatIsoDateTimeVn(it) }
                                        Text(
                                            text = listOfNotNull(roles.takeIf { it.isNotBlank() }, timeText).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    trip.policy?.let { policy ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Chính sách đang áp dụng (v${policy.versionNo})", style = MaterialTheme.typography.titleMedium)
                                Text("Trẻ em: ${policy.childRules}")
                                Text("Hành lý: ${policy.luggageRules}")
                                Text("Đổi / hủy: ${policy.changeCancelRules}")
                            }
                        }
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Quyền của tôi trên chuyến này", style = MaterialTheme.typography.titleMedium)
                            val p = trip.myPermissions
                            StaffPermissionRow("Quản lý chuyến", p.canManageTrips)
                            StaffPermissionRow("Duyệt yêu cầu & báo giá", p.canReview)
                            StaffPermissionRow("Xác nhận chỗ", p.canConfirmSeats)
                            StaffPermissionRow("Xác nhận thu tiền", p.canReceiveMoney)
                            StaffPermissionRow("Ghi nhận hoàn tiền", p.canRefund)
                            StaffPermissionRow("Xử lý đổi / hủy", p.canProcessChanges)
                            StaffPermissionRow("Cập nhật chuyến", p.canUpdateTrip)
                        }
                    }

                    if (trip.myPermissions.canManageTrips) {
                        Button(
                            onClick = { onEditTrip(trip.tripId) },
                            enabled = state.canManageTripActions,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Sửa chuyến & Cập nhật chính sách")
                        }

                        if (trip.status == "DRAFT" || trip.status == "CLOSED") {
                            LoadingButton(
                                label = "Công bố mở bán",
                                loading = state.statusSendState == SendState.SENDING,
                                loadingLabel = "Đang công bố chuyến…",
                                enabled = state.canManageTripActions,
                                onClick = onPublishTrip,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        if (trip.status == "OPEN") {
                            OutlinedButton(
                                onClick = onOpenCloseTripDialog,
                                enabled = state.canManageTripActions,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Text("Đóng bán")
                            }
                        }

                        if (trip.status in StaffTripDetailUiState.CANCELLABLE_TRIP_STATUSES) {
                            OutlinedButton(
                                onClick = onOpenCancelTrip,
                                enabled = state.canCancelTrip,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            ) {
                                Text("Hủy chuyến")
                            }
                        }
                    } else {
                        WarningBanner("Tài khoản chưa được cấp quyền quản lý chuyến. Các nút sửa, công bố, đóng bán và hủy chuyến đã được khóa.")
                    }

                    Text(
                        text = "Cập nhật từ máy chủ lúc ${VeQueFormatters.formatIsoDateTimeVn(trip.fetchedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StaffPermissionRow(label: String, allowed: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        StatusBadge(
            label = if (allowed) "Có" else "Không",
            tone = if (allowed) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
        )
    }
}
