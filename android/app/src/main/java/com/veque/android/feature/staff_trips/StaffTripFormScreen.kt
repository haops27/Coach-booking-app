package com.veque.android.feature.staff_trips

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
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
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StaffTripFormScreen(
    state: StaffTripFormUiState,
    onBack: () -> Unit,
    onRetryLoad: () -> Unit,
    onSwitchToCustomerMode: () -> Unit,
    onSelectOperator: (String) -> Unit,
    onSelectRoute: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onDepartureAtChange: (String) -> Unit,
    onArrivalEstimateAtChange: (String) -> Unit,
    onSellableCapacityChange: (String) -> Unit,
    onBaseFareVndChange: (String) -> Unit,
    onPublishImmediatelyChange: (Boolean) -> Unit,
    onAddStop: () -> Unit,
    onRemoveStop: (String) -> Unit,
    onMoveStopUp: (Int) -> Unit,
    onMoveStopDown: (Int) -> Unit,
    onUpdateStopName: (String, String) -> Unit,
    onUpdateStopAddress: (String, String) -> Unit,
    onToggleStopPickup: (String, Boolean) -> Unit,
    onToggleStopDropoff: (String, Boolean) -> Unit,
    onUpdateStopPlannedAt: (String, String) -> Unit,
    onChildRulesChange: (String) -> Unit,
    onLuggageRulesChange: (String) -> Unit,
    onChangeCancelRulesChange: (String) -> Unit,
    onAllowCashOnBoardChange: (Boolean) -> Unit,
    onAllowBankTransferChange: (Boolean) -> Unit,
    onPrepayRequiredChange: (Boolean) -> Unit,
    onPayeeNameChange: (String) -> Unit,
    onPayeeAccountChange: (String) -> Unit,
    onBankNameChange: (String) -> Unit,
    onSubmitCreateTrip: () -> Unit,
    onSubmitUpdateTrip: () -> Unit,
    onSubmitPublishPolicy: () -> Unit,
    onCheckPendingResult: () -> Unit,
    onSavedAndNavigate: (StaffTripSavedEvent) -> Unit,
    onConsumeSavedEvent: () -> Unit,
) {
    LaunchedEffect(state.savedEvent) {
        val ev = state.savedEvent
        if (ev != null) {
            onConsumeSavedEvent()
            onSavedAndNavigate(ev)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (state.isEditMode) "Sửa chuyến & Chính sách" else "Tạo chuyến mới (N01)")
                },
                navigationIcon = {
                    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("‹ Quay lại")
                    }
                },
            )
        },
    ) { padding ->
        if (state.permissionRevoked) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ErrorBanner(
                    state.loadError ?: "Quyền nhân viên đã bị thu hồi hoặc ngoài phạm vi (403 FORBIDDEN).",
                )
                EmptyState(
                    title = "Không có quyền quản lý chuyến",
                    description = "Dữ liệu trên biểu mẫu đã được xóa khỏi bộ nhớ. Hãy liên hệ quản trị nhà xe hoặc quay về chế độ Hành khách.",
                )
                Button(
                    onClick = onSwitchToCustomerMode,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Chuyển về chế độ Hành khách")
                }
            }
            return@Scaffold
        }

        if (state.loading) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                CircularProgressIndicator()
                Text("Đang tải dữ liệu chuyến…", style = MaterialTheme.typography.bodyMedium)
            }
            return@Scaffold
        }

        if (state.loadError != null && !state.isEditMode && state.routes.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ErrorBanner(state.loadError)
                Button(
                    onClick = onRetryLoad,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Thử tải lại")
                }
            }
            return@Scaffold
        }

        val inputsEnabled = state.canSubmit

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.sendState != SendState.NOT_SENT || state.pendingOperation != null) {
                SendStateBanner(
                    sendState = state.sendState,
                    errorMessage = state.actionError,
                    onCheckResult = if (state.sendState == SendState.UNKNOWN) onCheckPendingResult else null,
                    onRetry = null,
                )
            }

            state.actionInfoMessage?.let { InfoBanner(it) }

            if (!state.canManageTrips) {
                WarningBanner(
                    message = "Tài khoản hiện không có quyền quản lý chuyến (canManageTrips = false hoặc thiếu scope ALL_TRIPS). Các thao tác lưu đã bị khóa.",
                )
            }

            // Section 1: Trip core info
            TripFormSectionCard(title = "1. Thông tin chuyến xe") {
                if (state.isEditMode) {
                    Text(
                        text = "Nhà xe: ${state.operatorDisplayLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Tuyến đường: ${state.routeDisplayLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "Mã chuyến: ${state.code} (phiên bản ${state.rowVersion})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    InfoBanner(
                        message = "Chuyến hiện đã xác nhận ${state.confirmedSeats} chỗ. Không được giảm sức chứa dưới ${state.confirmedSeats} chỗ; sửa giá cơ sở không ghi đè báo giá khách đã đồng ý.",
                    )
                } else {
                    Text("Chọn nhà xe", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.operators.forEach { op ->
                            FilterChip(
                                selected = state.selectedOperatorId == op.operatorId,
                                onClick = { onSelectOperator(op.operatorId) },
                                label = { Text(op.name) },
                                enabled = inputsEnabled,
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    state.fieldErrors["operatorId"]?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }

                    Text("Chọn tuyến đường", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.routes.forEach { route ->
                            FilterChip(
                                selected = state.selectedRouteId == route.routeId,
                                onClick = { onSelectRoute(route.routeId) },
                                label = { Text("${route.originName} → ${route.destinationName}") },
                                enabled = inputsEnabled,
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    state.fieldErrors["routeId"]?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }

                    VeQueTextField(
                        value = state.code,
                        onValueChange = onCodeChange,
                        label = "Mã chuyến (3–40 ký tự)",
                        errorText = state.fieldErrors["code"],
                        helperText = "Ví dụ: DEMO-TRIP-5 (chữ hoa, số, '-', '_').",
                        enabled = inputsEnabled,
                    )
                }

                VeQueTextField(
                    value = state.departureAtVn,
                    onValueChange = onDepartureAtChange,
                    label = "Giờ khởi hành (24h · giờ Việt Nam)",
                    errorText = state.fieldErrors["departureAt"],
                    helperText = if (state.isEditMode) {
                        "Định dạng dd/MM/yyyy HH:mm (Asia/Ho_Chi_Minh)."
                    } else {
                        "Định dạng dd/MM/yyyy HH:mm (chặn ngày/giờ quá khứ cho chuyến mới)."
                    },
                    enabled = inputsEnabled,
                )

                VeQueTextField(
                    value = state.arrivalEstimateAtVn,
                    onValueChange = onArrivalEstimateAtChange,
                    label = "Giờ dự kiến đến (tùy chọn, 24h giờ VN)",
                    errorText = state.fieldErrors["arrivalEstimateAt"],
                    helperText = "Bỏ trống nếu chưa ước lượng được giờ đến.",
                    enabled = inputsEnabled,
                )

                VeQueTextField(
                    value = state.sellableCapacityInput,
                    onValueChange = onSellableCapacityChange,
                    label = "Sức chứa bán (1–100 chỗ)",
                    errorText = state.fieldErrors["sellableCapacity"],
                    helperText = if (state.isEditMode) {
                        "Tối thiểu ${state.confirmedSeats} chỗ (bằng số chỗ đã xác nhận hiện tại)."
                    } else {
                        "Số chỗ mở bán cho chuyến."
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = inputsEnabled,
                )

                val farePreview = state.baseFareVndInput.trim().toLongOrNull()
                VeQueTextField(
                    value = state.baseFareVndInput,
                    onValueChange = onBaseFareVndChange,
                    label = "Giá cơ sở (Long VND nguyên)",
                    errorText = state.fieldErrors["baseFareVnd"],
                    helperText = if (farePreview != null) {
                        "Hiển thị: ${VeQueFormatters.formatVnd(farePreview)} · Không ghi đè báo giá đã chốt."
                    } else {
                        "Nhập số nguyên VND (>= 0), không dùng số thập phân."
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    enabled = inputsEnabled,
                )

                if (!state.isEditMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Công bố mở bán ngay (OPEN)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = if (state.publishImmediately) "Chuyến sẽ mở bán ngay sau khi tạo." else "Lưu ở trạng thái Nháp (DRAFT).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.publishImmediately,
                            onCheckedChange = onPublishImmediatelyChange,
                            enabled = inputsEnabled,
                        )
                    }
                }
            }

            // Section 2: Stops
            TripFormSectionCard(title = "2. Điểm đón / trả theo thứ tự (${state.stops.size})") {
                state.fieldErrors["stops"]?.let { err -> ErrorBanner(err) }

                state.stops.forEachIndexed { idx, stop ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = VeQueThemeTokens.semantic.surfaceSubtle,
                        border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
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
                                StatusBadge(label = "Điểm #${idx + 1}", tone = BadgeTone.INFO)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(
                                        onClick = { onMoveStopUp(idx) },
                                        enabled = inputsEnabled && idx > 0,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) { Text("↑") }
                                    TextButton(
                                        onClick = { onMoveStopDown(idx) },
                                        enabled = inputsEnabled && idx < state.stops.lastIndex,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) { Text("↓") }
                                    if (state.stops.size > 2) {
                                        TextButton(
                                            onClick = { onRemoveStop(stop.localId) },
                                            enabled = inputsEnabled,
                                            modifier = Modifier.heightIn(min = 48.dp),
                                        ) { Text("Xóa") }
                                    }
                                }
                            }
                            VeQueTextField(
                                value = stop.name,
                                onValueChange = { onUpdateStopName(stop.localId, it) },
                                label = "Tên điểm dừng",
                                enabled = inputsEnabled,
                            )
                            VeQueTextField(
                                value = stop.addressText,
                                onValueChange = { onUpdateStopAddress(stop.localId, it) },
                                label = "Địa chỉ chi tiết (đọc bằng chữ)",
                                enabled = inputsEnabled,
                            )
                            VeQueTextField(
                                value = stop.plannedAtVn,
                                onValueChange = { onUpdateStopPlannedAt(stop.localId, it) },
                                label = "Giờ dự kiến ghé (tùy chọn, dd/MM/yyyy HH:mm)",
                                enabled = inputsEnabled,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Checkbox(
                                        checked = stop.canPickup,
                                        onCheckedChange = { onToggleStopPickup(stop.localId, it) },
                                        enabled = inputsEnabled,
                                    )
                                    Text("Cho đón", style = MaterialTheme.typography.bodyMedium)
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Checkbox(
                                        checked = stop.canDropoff,
                                        onCheckedChange = { onToggleStopDropoff(stop.localId, it) },
                                        enabled = inputsEnabled,
                                    )
                                    Text("Cho trả", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onAddStop,
                    enabled = inputsEnabled,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("+ Thêm điểm đón / trả")
                }

                if (state.isEditMode) {
                    LoadingButton(
                        label = "Lưu cập nhật thông tin chuyến",
                        loading = state.sendState == SendState.SENDING,
                        loadingLabel = "Đang cập nhật chuyến…",
                        enabled = state.canSubmit,
                        onClick = onSubmitUpdateTrip,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Section 3: Policy
            val policyHeading = if (state.isEditMode) {
                val nextVer = (state.policyVersionNo ?: 1) + 1
                "3. Ban hành chính sách mới (v$nextVer · bất biến)"
            } else {
                "3. Chính sách chuyến (v1)"
            }
            TripFormSectionCard(title = policyHeading) {
                if (state.isEditMode) {
                    InfoBanner(
                        message = "Ban hành chính sách mới tạo phiên bản bất biến v+1 cho đơn mới và không ghi đè báo giá khách đã đồng ý.",
                    )
                }

                VeQueTextField(
                    value = state.childRules,
                    onValueChange = onChildRulesChange,
                    label = "Quy tắc trẻ em",
                    singleLine = false,
                    errorText = state.fieldErrors["policy.childRules"],
                    enabled = inputsEnabled,
                )
                VeQueTextField(
                    value = state.luggageRules,
                    onValueChange = onLuggageRulesChange,
                    label = "Quy tắc hành lý",
                    singleLine = false,
                    errorText = state.fieldErrors["policy.luggageRules"],
                    enabled = inputsEnabled,
                )
                VeQueTextField(
                    value = state.changeCancelRules,
                    onValueChange = onChangeCancelRulesChange,
                    label = "Quy tắc đổi / hủy",
                    singleLine = false,
                    errorText = state.fieldErrors["policy.changeCancelRules"],
                    enabled = inputsEnabled,
                )

                HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

                state.fieldErrors["policy.paymentMethods"]?.let { ErrorBanner(it) }
                state.fieldErrors["policy.prepayRequired"]?.let { ErrorBanner(it) }

                PolicyToggleRow(
                    title = "Cho phép trả tiền mặt khi lên xe",
                    checked = state.allowCashOnBoard,
                    enabled = inputsEnabled,
                    onCheckedChange = onAllowCashOnBoardChange,
                )
                PolicyToggleRow(
                    title = "Cho phép chuyển khoản ngân hàng",
                    checked = state.allowBankTransfer,
                    enabled = inputsEnabled,
                    onCheckedChange = onAllowBankTransferChange,
                )
                PolicyToggleRow(
                    title = "Yêu cầu trả trước / đặt cọc",
                    checked = state.prepayRequired,
                    enabled = inputsEnabled && state.allowBankTransfer,
                    onCheckedChange = onPrepayRequiredChange,
                )

                HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
                Text("Thông tin người nhận công bố (payeeSnapshot)", style = MaterialTheme.typography.labelLarge)
                VeQueTextField(
                    value = state.payeeName,
                    onValueChange = onPayeeNameChange,
                    label = "Tên người nhận (payeeName)",
                    enabled = inputsEnabled,
                )
                VeQueTextField(
                    value = state.payeeAccount,
                    onValueChange = onPayeeAccountChange,
                    label = "Số tài khoản (payeeAccount)",
                    enabled = inputsEnabled,
                )
                VeQueTextField(
                    value = state.bankName,
                    onValueChange = onBankNameChange,
                    label = "Ngân hàng (bankName)",
                    enabled = inputsEnabled,
                )

                if (state.isEditMode) {
                    LoadingButton(
                        label = "Ban hành chính sách mới v${(state.policyVersionNo ?: 1) + 1}",
                        loading = state.sendState == SendState.SENDING,
                        loadingLabel = "Đang ban hành chính sách…",
                        enabled = state.canSubmit,
                        onClick = onSubmitPublishPolicy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (!state.isEditMode) {
                LoadingButton(
                    label = if (state.publishImmediately) "Tạo chuyến & Công bố (OPEN)" else "Tạo chuyến Nháp (DRAFT)",
                    loading = state.sendState == SendState.SENDING,
                    loadingLabel = "Đang tạo chuyến…",
                    enabled = state.canSubmit,
                    onClick = onSubmitCreateTrip,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun TripFormSectionCard(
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun PolicyToggleRow(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Preview(name = "StaffTripForm Create 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StaffTripForm Create 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StaffTripFormCreatePreview() {
    VeQueTheme {
        StaffTripFormScreen(
            state = StaffTripFormUiState(
                isEditMode = false,
                canManageTrips = true,
                operators = listOf(
                    StaffOperatorOptionDto("op-1", "Nhà xe A (Demo)", "0000000011", "ALL_TRIPS", true),
                ),
                routes = listOf(
                    StaffRouteOptionDto("r-1", "TP HCM – Nghệ An", "o1", "TP Hồ Chí Minh", "d1", "Nghệ An"),
                ),
                selectedOperatorId = "op-1",
                selectedRouteId = "r-1",
                code = "DEMO-TRIP-5",
                departureAtVn = "06/02/2027 08:00",
                sellableCapacityInput = "36",
                baseFareVndInput = "650000",
                stops = listOf(
                    EditableTripStop("s1", null, "Bến xe Miền Đông mới", "TP Thủ Đức", true, false, "06/02/2027 08:00"),
                    EditableTripStop("s2", null, "Bến xe Bắc Vinh", "TP Vinh", false, true, "07/02/2027 09:00"),
                ),
                childRules = "DEMO: trẻ dưới 6 tuổi theo thỏa thuận.",
                luggageRules = "DEMO: tối đa 2 kiện tiêu chuẩn.",
                changeCancelRules = "DEMO: báo trước 24h.",
                payeeName = "Nhà xe A (Demo)",
                payeeAccount = "DEMO-ACC-001",
                bankName = "Ngân hàng Demo",
            ),
            onBack = {},
            onRetryLoad = {},
            onSwitchToCustomerMode = {},
            onSelectOperator = {},
            onSelectRoute = {},
            onCodeChange = {},
            onDepartureAtChange = {},
            onArrivalEstimateAtChange = {},
            onSellableCapacityChange = {},
            onBaseFareVndChange = {},
            onPublishImmediatelyChange = {},
            onAddStop = {},
            onRemoveStop = {},
            onMoveStopUp = {},
            onMoveStopDown = {},
            onUpdateStopName = { _, _ -> },
            onUpdateStopAddress = { _, _ -> },
            onToggleStopPickup = { _, _ -> },
            onToggleStopDropoff = { _, _ -> },
            onUpdateStopPlannedAt = { _, _ -> },
            onChildRulesChange = {},
            onLuggageRulesChange = {},
            onChangeCancelRulesChange = {},
            onAllowCashOnBoardChange = {},
            onAllowBankTransferChange = {},
            onPrepayRequiredChange = {},
            onPayeeNameChange = {},
            onPayeeAccountChange = {},
            onBankNameChange = {},
            onSubmitCreateTrip = {},
            onSubmitUpdateTrip = {},
            onSubmitPublishPolicy = {},
            onCheckPendingResult = {},
            onSavedAndNavigate = {},
            onConsumeSavedEvent = {},
        )
    }
}

@Preview(name = "StaffTripForm Edit 100%", widthDp = 360, fontScale = 1.0f, showBackground = true)
@Preview(name = "StaffTripForm Edit 150%", widthDp = 360, fontScale = 1.5f, showBackground = true)
@Composable
private fun StaffTripFormEditPreview() {
    VeQueTheme {
        StaffTripFormScreen(
            state = StaffTripFormUiState(
                isEditMode = true,
                tripId = "trip-1",
                rowVersion = 2,
                confirmedSeats = 12,
                policyVersionNo = 1,
                canManageTrips = true,
                operatorDisplayLabel = "Nhà xe A (0000000011)",
                routeDisplayLabel = "TP Hồ Chí Minh → Nghệ An",
                code = "DEMO-TRIP-1",
                departureAtVn = "06/02/2027 08:00",
                sellableCapacityInput = "36",
                baseFareVndInput = "700000",
                stops = listOf(
                    EditableTripStop("s1", "s1", "Bến xe Miền Đông mới", "TP Thủ Đức", true, false, "06/02/2027 08:00"),
                    EditableTripStop("s2", "s2", "Bến xe Bắc Vinh", "TP Vinh", false, true, "07/02/2027 09:00"),
                ),
                childRules = "DEMO: mỗi hành khách 1 chỗ.",
                luggageRules = "DEMO: tối đa 2 kiện.",
                changeCancelRules = "DEMO: nhân viên xem xét.",
                payeeName = "Nhà xe A (Demo)",
                payeeAccount = "DEMO-ACC-001",
                bankName = "Ngân hàng Demo",
            ),
            onBack = {},
            onRetryLoad = {},
            onSwitchToCustomerMode = {},
            onSelectOperator = {},
            onSelectRoute = {},
            onCodeChange = {},
            onDepartureAtChange = {},
            onArrivalEstimateAtChange = {},
            onSellableCapacityChange = {},
            onBaseFareVndChange = {},
            onPublishImmediatelyChange = {},
            onAddStop = {},
            onRemoveStop = {},
            onMoveStopUp = {},
            onMoveStopDown = {},
            onUpdateStopName = { _, _ -> },
            onUpdateStopAddress = { _, _ -> },
            onToggleStopPickup = { _, _ -> },
            onToggleStopDropoff = { _, _ -> },
            onUpdateStopPlannedAt = { _, _ -> },
            onChildRulesChange = {},
            onLuggageRulesChange = {},
            onChangeCancelRulesChange = {},
            onAllowCashOnBoardChange = {},
            onAllowBankTransferChange = {},
            onPrepayRequiredChange = {},
            onPayeeNameChange = {},
            onPayeeAccountChange = {},
            onBankNameChange = {},
            onSubmitCreateTrip = {},
            onSubmitUpdateTrip = {},
            onSubmitPublishPolicy = {},
            onCheckPendingResult = {},
            onSavedAndNavigate = {},
            onConsumeSavedEvent = {},
        )
    }
}
