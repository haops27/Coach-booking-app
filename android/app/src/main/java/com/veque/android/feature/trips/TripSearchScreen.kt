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
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripSearchScreen(
    state: TripSearchUiState,
    greetingBadge: String,
    isLoggedIn: Boolean,
    hasStaffRole: Boolean,
    onRetryLocations: () -> Unit,
    onSelectOrigin: (String) -> Unit,
    onSelectDestination: (String) -> Unit,
    onSwapRoute: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onSearchClick: () -> Unit,
    onQuickLogin: () -> Unit,
    onQuickRegister: () -> Unit,
    onSwitchToStaff: () -> Unit,
    onOpenHealthCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDatePicker by remember { mutableStateOf(false) }
    val todayUtcMillis = remember {
        VeQueFormatters.todayVn().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= todayUtcMillis
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            onSelectDate(picked)
                        }
                        showDatePicker = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Chọn ngày")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Hủy")
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("VỀ QUÊ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            StatusBadge(
                label = greetingBadge,
                tone = if (isLoggedIn) BadgeTone.SUCCESS else BadgeTone.INFO,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Chuyến về quê,\nan tâm hơn.", style = MaterialTheme.typography.displaySmall)
            Text(
                "Xem giá cơ sở và chính sách trước khi gửi yêu cầu đặt chỗ.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.isOffline) {
            OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
        }
        state.error?.let { ErrorBanner(it) }
        state.validationError?.let { ErrorBanner(it) }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LocationDropdown(
                    label = "Nơi đi",
                    locations = state.locations,
                    selectedId = state.selectedOriginId,
                    onSelect = onSelectOrigin,
                    enabled = !state.loadingLocations && state.locations.isNotEmpty(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(modifier = Modifier.weight(1f))
                    OutlinedButton(
                        onClick = onSwapRoute,
                        enabled = state.locations.size >= 2,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text("⇅ Đảo tuyến")
                    }
                    HorizontalDivider(modifier = Modifier.weight(1f))
                }
                LocationDropdown(
                    label = "Nơi đến",
                    locations = state.locations,
                    selectedId = state.selectedDestinationId,
                    onSelect = onSelectDestination,
                    enabled = !state.loadingLocations && state.locations.isNotEmpty(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Ngày đi (giờ Việt Nam)", style = MaterialTheme.typography.labelLarge)
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(VeQueFormatters.formatDateVn(state.selectedDate), style = MaterialTheme.typography.bodyLarge)
                            Text("Chọn ngày", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Text(
                        "Không cho chọn ngày trước hôm nay (${VeQueFormatters.formatDateVn(VeQueFormatters.todayVn())}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (state.locations.isEmpty() && !state.loadingLocations) {
                    OutlinedButton(
                        onClick = onRetryLocations,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text("Tải lại danh sách địa phương")
                    }
                }

                LoadingButton(
                    label = "Tìm chuyến",
                    loading = state.loadingLocations,
                    loadingLabel = "Đang tải địa phương…",
                    enabled = state.locations.isNotEmpty(),
                    onClick = onSearchClick,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        InfoBanner("Chiều quay lại sẽ được đặt độc lập khi bạn sẵn sàng — không ép mua khứ hồi.")

        if (!isLoggedIn) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onQuickLogin,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Đăng nhập")
                }
                OutlinedButton(
                    onClick = onQuickRegister,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Đăng ký")
                }
            }
        } else if (hasStaffRole) {
            Button(
                onClick = onSwitchToStaff,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Chuyển sang giao diện Nhà xe")
            }
        }

        OutlinedButton(
            onClick = onOpenHealthCheck,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text("Kiểm tra kết nối máy chủ (/health)")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocationDropdown(
    label: String,
    locations: List<LocationDto>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    enabled: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = locations.firstOrNull { it.id == selectedId }?.name ?: "Chọn địa phương"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = !expanded },
    ) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = enabled),
            shape = RoundedCornerShape(8.dp),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            locations.forEach { loc ->
                DropdownMenuItem(
                    text = { Text(loc.name) },
                    onClick = {
                        onSelect(loc.id)
                        expanded = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}
