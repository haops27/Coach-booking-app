package com.veque.android.feature.booking

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.veque.android.core.operation.SendState
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.SendStateBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.StepHeader
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.core.ui.VeQueThemeTokens
import com.veque.android.core.ui.WarningBanner
import com.veque.android.feature.trips.TripStopDto

private val AGE_BAND_OPTIONS = listOf(
    "ADULT" to "Người lớn",
    "CHILD_UNDER_6" to "Trẻ em dưới 6 tuổi",
    "CHILD_6_11" to "Trẻ em 6–11 tuổi",
    "SENIOR" to "Người cao tuổi",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookingFormScreen(
    state: BookingFormUiState,
    onBack: () -> Unit,
    onRetryLoad: () -> Unit,
    onSelectPickup: (String) -> Unit,
    onSelectDropoff: (String) -> Unit,
    onContactNameChange: (String) -> Unit,
    onContactPhoneChange: (String) -> Unit,
    onDecrementSeats: () -> Unit,
    onIncrementSeats: () -> Unit,
    onAddPassenger: () -> Unit,
    onRemovePassenger: (Int) -> Unit,
    onPassengerNameChange: (Int, String) -> Unit,
    onPassengerAgeBandChange: (Int, String?) -> Unit,
    onPassengerIsBookerChange: (Int, Boolean) -> Unit,
    onToggleNoLuggage: (Boolean) -> Unit,
    onAddLuggageItem: () -> Unit,
    onRemoveLuggageItem: (Int) -> Unit,
    onLuggagePiecesChange: (Int, String) -> Unit,
    onLuggageDescriptionChange: (Int, String) -> Unit,
    onProceedToReview: () -> Unit,
    onBackToStep1: () -> Unit,
    onSubmit: () -> Unit,
    onCheckPendingResult: () -> Unit,
    onNavigateToBooking: (BookingFormNavigationEvent) -> Unit,
    onConsumeNavigation: () -> Unit,
) {
    LaunchedEffect(state.navigationEvent) {
        val event = state.navigationEvent
        if (event != null) {
            onConsumeNavigation()
            onNavigateToBooking(event)
        }
    }

    val topTitle = if (state.mode == BookingFormMode.EDIT) {
        "Sửa yêu cầu đặt chỗ"
    } else {
        "Gửi yêu cầu đặt chỗ"
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(topTitle) },
                navigationIcon = {
                    TextButton(
                        onClick = {
                            if (state.step == 2) onBackToStep1() else onBack()
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("‹ Quay lại")
                    }
                },
            )
        },
    ) { padding ->
        if (state.loading) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Text("Đang tải thông tin chuyến và chính sách…", style = MaterialTheme.typography.bodyMedium)
            }
            return@Scaffold
        }

        if (state.loadError != null && state.allStops.isEmpty()) {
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StepHeader(
                currentStep = state.step,
                totalSteps = 2,
                title = if (state.step == 1) "Nhập thông tin yêu cầu" else "Xem lại & Gửi yêu cầu",
                subtitle = buildString {
                    if (state.tripCode.isNotBlank()) append(state.tripCode)
                    if (state.originName.isNotBlank() && state.destinationName.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append("${state.originName} → ${state.destinationName}")
                    }
                }.takeIf { it.isNotBlank() },
            )

            if (state.isOffline) {
                OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
            }

            if (state.showEditInvalidationWarning) {
                WarningBanner(
                    "Sửa yêu cầu sẽ hủy báo giá cũ và chờ nhà xe duyệt lại. Yêu cầu sẽ tạo phiên bản mới trước khi xác nhận chỗ.",
                )
            }

            if (state.draftRestoredNotice && state.mode == BookingFormMode.CREATE) {
                InfoBanner("Đã khôi phục bản nháp gần nhất của bạn cho chuyến này.")
            }

            if (state.loadError != null) {
                ErrorBanner(state.loadError)
            }

            if (state.sendState != SendState.NOT_SENT || state.pendingOperation != null) {
                SendStateBanner(
                    sendState = state.sendState,
                    errorMessage = state.submitError,
                    onCheckResult = if (state.sendState == SendState.UNKNOWN) onCheckPendingResult else null,
                    onRetry = if (state.sendState == SendState.FAILED) onSubmit else null,
                )
            }

            if (state.step == 1) {
                Step1Content(
                    state = state,
                    onSelectPickup = onSelectPickup,
                    onSelectDropoff = onSelectDropoff,
                    onContactNameChange = onContactNameChange,
                    onContactPhoneChange = onContactPhoneChange,
                    onDecrementSeats = onDecrementSeats,
                    onIncrementSeats = onIncrementSeats,
                    onAddPassenger = onAddPassenger,
                    onRemovePassenger = onRemovePassenger,
                    onPassengerNameChange = onPassengerNameChange,
                    onPassengerAgeBandChange = onPassengerAgeBandChange,
                    onPassengerIsBookerChange = onPassengerIsBookerChange,
                    onToggleNoLuggage = onToggleNoLuggage,
                    onAddLuggageItem = onAddLuggageItem,
                    onRemoveLuggageItem = onRemoveLuggageItem,
                    onLuggagePiecesChange = onLuggagePiecesChange,
                    onLuggageDescriptionChange = onLuggageDescriptionChange,
                    onProceedToReview = onProceedToReview,
                )
            } else {
                Step2ReviewContent(
                    state = state,
                    onBackToStep1 = onBackToStep1,
                    onSubmit = onSubmit,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Step1Content(
    state: BookingFormUiState,
    onSelectPickup: (String) -> Unit,
    onSelectDropoff: (String) -> Unit,
    onContactNameChange: (String) -> Unit,
    onContactPhoneChange: (String) -> Unit,
    onDecrementSeats: () -> Unit,
    onIncrementSeats: () -> Unit,
    onAddPassenger: () -> Unit,
    onRemovePassenger: (Int) -> Unit,
    onPassengerNameChange: (Int, String) -> Unit,
    onPassengerAgeBandChange: (Int, String?) -> Unit,
    onPassengerIsBookerChange: (Int, Boolean) -> Unit,
    onToggleNoLuggage: (Boolean) -> Unit,
    onAddLuggageItem: () -> Unit,
    onRemoveLuggageItem: (Int) -> Unit,
    onLuggagePiecesChange: (Int, String) -> Unit,
    onLuggageDescriptionChange: (Int, String) -> Unit,
    onProceedToReview: () -> Unit,
) {
    // 1. Trip summary card
    SectionCard(title = "Thông tin chuyến") {
        Text(
            text = "${state.operatorName} · ${state.tripCode}",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Khởi hành: ${VeQueFormatters.formatIsoDateTimeVn(state.departureAtIso)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.baseFareVnd?.let { fare ->
            Text(
                text = "Giá cơ sở: ${VeQueFormatters.formatVnd(fare)} / chỗ (chưa gồm phụ phí và hành lý)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }

    // 2. Pickup & Dropoff stops
    SectionCard(title = "1. Điểm đón & Điểm trả") {
        Text("Chọn điểm đón", style = MaterialTheme.typography.labelLarge)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.pickupStops.forEach { stop ->
                val selected = stop.id == state.selectedPickupStopId
                StopSelectableRow(
                    label = "#${stop.sequenceNo} · ${stop.name}",
                    address = stop.addressText,
                    selected = selected,
                    onClick = { onSelectPickup(stop.id) },
                )
            }
        }
        state.fieldErrors[BookingFormViewModel.FIELD_PICKUP]?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }

        HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)

        Text("Chọn điểm trả (sau điểm đón)", style = MaterialTheme.typography.labelLarge)
        state.dropoffResetNotice?.let { WarningBanner(it) }
        if (state.availableDropoffStops.isEmpty()) {
            Text(
                text = "Chưa có điểm trả hợp lệ sau điểm đón đang chọn.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.availableDropoffStops.forEach { stop ->
                    val selected = stop.id == state.selectedDropoffStopId
                    StopSelectableRow(
                        label = "#${stop.sequenceNo} · ${stop.name}",
                        address = stop.addressText,
                        selected = selected,
                        onClick = { onSelectDropoff(stop.id) },
                    )
                }
            }
        }
        state.fieldErrors[BookingFormViewModel.FIELD_DROPOFF]?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    // 3. Contact info
    SectionCard(title = "2. Thông tin liên hệ") {
        VeQueTextField(
            value = state.contactName,
            onValueChange = onContactNameChange,
            label = "Tên người liên hệ",
            errorText = state.fieldErrors[BookingFormViewModel.FIELD_CONTACT_NAME],
            helperText = "Tự điền từ hồ sơ, có thể sửa riêng cho yêu cầu này.",
        )
        VeQueTextField(
            value = state.contactPhone,
            onValueChange = onContactPhoneChange,
            label = "Số điện thoại liên hệ",
            errorText = state.fieldErrors[BookingFormViewModel.FIELD_CONTACT_PHONE],
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        )
    }

    // 4. Passengers
    SectionCard(title = "3. Danh sách hành khách (${state.passengers.size} người)") {
        Text(
            text = "Chỉ cần tên và nhóm tuổi (tùy chọn); không yêu cầu CCCD hoặc tài khoản riêng cho trẻ em.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        state.passengers.forEachIndexed { index, passenger ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = VeQueThemeTokens.semantic.surfaceSubtle,
                border = BorderStroke(1.dp, VeQueThemeTokens.semantic.borderDefault),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Hành khách #${index + 1}", style = MaterialTheme.typography.titleSmall)
                        if (state.passengers.size > 1) {
                            TextButton(
                                onClick = { onRemovePassenger(passenger.localId) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Xóa", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    VeQueTextField(
                        value = passenger.displayName,
                        onValueChange = { onPassengerNameChange(passenger.localId, it) },
                        label = "Họ và tên hành khách",
                        errorText = state.fieldErrors[BookingFormViewModel.passengerFieldKey(passenger.localId)],
                    )
                    Text("Nhóm tuổi (tùy chọn)", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AGE_BAND_OPTIONS.forEach { (code, label) ->
                            FilterChip(
                                selected = passenger.ageBand == code,
                                onClick = {
                                    onPassengerAgeBandChange(
                                        passenger.localId,
                                        if (passenger.ageBand == code) null else code,
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(
                                value = passenger.isBooker,
                                role = Role.Checkbox,
                                onValueChange = { onPassengerIsBookerChange(passenger.localId, it) },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = passenger.isBooker, onCheckedChange = null)
                        Spacer(Modifier.widthIn(min = 8.dp))
                        Text("Là người đặt chỗ", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        OutlinedButton(
            onClick = onAddPassenger,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text("+ Thêm hành khách")
        }
    }

    // 5. Independent seat count + childRules
    SectionCard(title = "4. Số chỗ yêu cầu (độc lập với số người)") {
        if (state.childRules.isNotBlank()) {
            InfoBanner("Quy tắc trẻ em của chuyến: ${state.childRules}")
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = onDecrementSeats,
                enabled = state.seatCount > 1,
                modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("−", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = "${state.seatCount} chỗ",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            OutlinedButton(
                onClick = onIncrementSeats,
                modifier = Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("+", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (state.seatMismatchWithPassengers) {
            WarningBanner(
                "Bạn đang chọn ${state.seatCount} chỗ cho ${state.passengers.size} hành khách. Nhà xe sẽ đối chiếu quy tắc trẻ em trước khi báo giá.",
            )
        }
        state.fieldErrors[BookingFormViewModel.FIELD_SEAT_COUNT]?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    // 6. Luggage
    SectionCard(title = "5. Hành lý mang theo") {
        if (state.luggageRules.isNotBlank()) {
            Text(
                text = state.luggageRules,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(
                    value = state.noLuggage,
                    role = Role.Checkbox,
                    onValueChange = onToggleNoLuggage,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = state.noLuggage, onCheckedChange = null)
            Spacer(Modifier.widthIn(min = 8.dp))
            Text("Không có hành lý", style = MaterialTheme.typography.bodyMedium)
        }
        if (!state.noLuggage) {
            state.luggageItems.forEachIndexed { index, item ->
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
                            Text("Nhóm hành lý #${index + 1}", style = MaterialTheme.typography.titleSmall)
                            TextButton(
                                onClick = { onRemoveLuggageItem(item.localId) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Xóa", color = MaterialTheme.colorScheme.error)
                            }
                        }
                        VeQueTextField(
                            value = item.pieceCountText,
                            onValueChange = { onLuggagePiecesChange(item.localId, it) },
                            label = "Số kiện",
                            errorText = state.fieldErrors[BookingFormViewModel.luggagePiecesKey(item.localId)],
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        VeQueTextField(
                            value = item.description,
                            onValueChange = { onLuggageDescriptionChange(item.localId, it) },
                            label = "Mô tả hành lý (loại đồ, kích thước)",
                            errorText = state.fieldErrors[BookingFormViewModel.luggageDescKey(item.localId)],
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = onAddLuggageItem,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("+ Thêm nhóm hành lý")
            }
        }
    }

    if (state.fieldErrors.isNotEmpty()) {
        ErrorBanner("Vui lòng kiểm tra các mục đang báo đỏ phía trên trước khi tiếp tục.")
    }

    Button(
        onClick = onProceedToReview,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
    ) {
        Text("Tiếp tục · Xem lại yêu cầu")
    }
}

@Composable
private fun Step2ReviewContent(
    state: BookingFormUiState,
    onBackToStep1: () -> Unit,
    onSubmit: () -> Unit,
) {
    val stackButtons = LocalDensity.current.fontScale >= 1.3f

    WarningBanner(
        "Gửi yêu cầu chưa phải vé và chưa giữ chỗ. Chỗ chỉ được xác nhận sau khi nhà xe duyệt, bạn đồng ý báo giá và nhà xe xác nhận chỗ.",
    )

    SectionCard(title = "Tóm tắt yêu cầu") {
        SummaryLine("Chuyến", "${state.tripCode} · ${state.originName} → ${state.destinationName}")
        SummaryLine("Khởi hành", VeQueFormatters.formatIsoDateTimeVn(state.departureAtIso))
        SummaryLine(
            "Điểm đón",
            state.selectedPickupStop?.let { "${it.name} (${it.addressText})" } ?: "Chưa chọn",
        )
        SummaryLine(
            "Điểm trả",
            state.selectedDropoffStop?.let { "${it.name} (${it.addressText})" } ?: "Chưa chọn",
        )
        HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
        SummaryLine("Liên hệ", "${state.contactName.trim()} · ${state.contactPhone.trim()}")
        SummaryLine("Số chỗ / Hành khách", "${state.seatCount} chỗ · ${state.passengers.size} người")
        state.passengers.forEachIndexed { idx, p ->
            val ageLabel = AGE_BAND_OPTIONS.firstOrNull { it.first == p.ageBand }?.second ?: "Chưa chọn nhóm tuổi"
            val bookerTag = if (p.isBooker) " · Người đặt" else ""
            Text(
                text = "• ${idx + 1}. ${p.displayName.trim()} ($ageLabel$bookerTag)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
        if (state.noLuggage || state.luggageItems.isEmpty()) {
            SummaryLine("Hành lý", "Không có hành lý")
        } else {
            val totalPieces = state.luggageItems.sumOf { it.pieceCountText.toIntOrNull() ?: 0 }
            SummaryLine("Hành lý", "$totalPieces kiện (${state.luggageItems.size} nhóm)")
            state.luggageItems.forEach { item ->
                Text(
                    text = "• ${item.pieceCountText} kiện — ${item.description.trim()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider(color = VeQueThemeTokens.semantic.borderDefault)
        if (stackButtons) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Báo giá dự kiến", style = MaterialTheme.typography.bodyMedium)
                StatusBadge(label = "Chưa xác định", tone = BadgeTone.NEUTRAL)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Báo giá dự kiến", style = MaterialTheme.typography.bodyMedium)
                StatusBadge(label = "Chưa xác định", tone = BadgeTone.NEUTRAL)
            }
        }
    }

    val submitLabel = if (state.mode == BookingFormMode.EDIT) "Gửi phiên bản mới" else "Gửi yêu cầu"
    val canSubmit = state.sendState != SendState.SENDING && state.sendState != SendState.UNKNOWN

    if (stackButtons) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LoadingButton(
                label = submitLabel,
                loading = state.sendState == SendState.SENDING,
                loadingLabel = "Đang gửi yêu cầu…",
                enabled = canSubmit,
                onClick = onSubmit,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = onBackToStep1,
                enabled = state.sendState != SendState.SENDING,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Quay lại sửa")
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedButton(
                onClick = onBackToStep1,
                enabled = state.sendState != SendState.SENDING,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Quay lại sửa")
            }
            LoadingButton(
                label = submitLabel,
                loading = state.sendState == SendState.SENDING,
                loadingLabel = "Đang gửi…",
                enabled = canSubmit,
                onClick = onSubmit,
                modifier = Modifier.weight(1.3f),
            )
        }
    }
}

@Composable
private fun SectionCard(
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
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            content()
        }
    }
}

@Composable
private fun StopSelectableRow(
    label: String,
    address: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else VeQueThemeTokens.semantic.surfaceSubtle,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else VeQueThemeTokens.semantic.borderDefault,
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = address,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Preview(showBackground = true)
@Composable
private fun BookingFormScreenPreview() {
    VeQueTheme {
        BookingFormScreen(
            state = BookingFormUiState(
                mode = BookingFormMode.CREATE,
                tripId = "demo-trip-1",
                step = 1,
                tripCode = "DEMO-TRIP-1",
                operatorName = "Nhà xe A",
                originName = "TP Hồ Chí Minh",
                destinationName = "Nghệ An",
                departureAtIso = "2027-02-02T01:00:00Z",
                baseFareVnd = 450_000L,
                childRules = "DEMO: trẻ dưới 6 tuổi có thể đi kèm theo đánh giá của nhà xe; vui lòng nhập đúng số chỗ cần ngồi.",
                luggageRules = "DEMO: tối đa 2 kiện hành lý tiêu chuẩn; thùng cồng kềnh cần nhà xe duyệt trước.",
                allStops = listOf(
                    TripStopDto(
                        id = "stop-pickup-1",
                        sequenceNo = 1,
                        name = "Bến xe Miền Đông mới",
                        addressText = "501 Hoàng Hữu Nam, TP Thủ Đức",
                        canPickup = true,
                        canDropoff = false,
                    ),
                    TripStopDto(
                        id = "stop-pickup-2",
                        sequenceNo = 2,
                        name = "Ngã tư Bình Phước",
                        addressText = "QL13, TP Thủ Đức",
                        canPickup = true,
                        canDropoff = false,
                    ),
                    TripStopDto(
                        id = "stop-dropoff-1",
                        sequenceNo = 3,
                        name = "Bến xe Bắc Vinh",
                        addressText = "Đường Thăng Long, Nghi Kim, TP Vinh",
                        canPickup = false,
                        canDropoff = true,
                    ),
                ),
                selectedPickupStopId = "stop-pickup-1",
                selectedDropoffStopId = "stop-dropoff-1",
                contactName = "Nguyễn Văn An",
                contactPhone = "0901234567",
                seatCount = 2,
                passengers = listOf(
                    EditablePassenger(
                        localId = 1,
                        displayName = "Nguyễn Văn An",
                        ageBand = "ADULT",
                        isBooker = true,
                    ),
                    EditablePassenger(
                        localId = 2,
                        displayName = "Nguyễn Thị Bình",
                        ageBand = "ADULT",
                        isBooker = false,
                    ),
                ),
                luggageItems = listOf(
                    EditableLuggageItem(
                        localId = 1,
                        pieceCountText = "2",
                        description = "Vali quần áo ~20kg",
                    ),
                ),
            ),
            onBack = {},
            onRetryLoad = {},
            onSelectPickup = {},
            onSelectDropoff = {},
            onContactNameChange = {},
            onContactPhoneChange = {},
            onDecrementSeats = {},
            onIncrementSeats = {},
            onAddPassenger = {},
            onRemovePassenger = {},
            onPassengerNameChange = { _, _ -> },
            onPassengerAgeBandChange = { _, _ -> },
            onPassengerIsBookerChange = { _, _ -> },
            onToggleNoLuggage = {},
            onAddLuggageItem = {},
            onRemoveLuggageItem = {},
            onLuggagePiecesChange = { _, _ -> },
            onLuggageDescriptionChange = { _, _ -> },
            onProceedToReview = {},
            onBackToStep1 = {},
            onSubmit = {},
            onCheckPendingResult = {},
            onNavigateToBooking = {},
            onConsumeNavigation = {},
        )
    }
}
