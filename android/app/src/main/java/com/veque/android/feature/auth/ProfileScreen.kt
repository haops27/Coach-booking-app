package com.veque.android.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.OfflineFreshnessBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueTextField
import com.veque.android.core.ui.WarningBanner

@Composable
fun ProfileScreen(
    state: ProfileUiState,
    onRefresh: () -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onSave: () -> Unit,
    onSwitchToStaff: () -> Unit,
    onOpenHealthCheck: () -> Unit,
    onRequestLogout: () -> Unit,
    onDismissLogout: () -> Unit,
    onConfirmLogout: () -> Unit,
    onLoggedOut: () -> Unit,
) {
    LaunchedEffect(state.loggedOut) {
        if (state.loggedOut) onLoggedOut()
    }

    if (state.showLogoutDialog) {
        val pendingText = buildString {
            if (state.pendingWork.draftCount > 0) {
                append("Bạn còn ${state.pendingWork.draftCount} bản nháp chưa gửi. ")
            }
            if (state.pendingWork.pendingOperationCount > 0) {
                append("Có ${state.pendingWork.pendingOperationCount} thao tác chưa xác định kết quả. ")
            }
            append("Khi đăng xuất, token trên máy sẽ bị xóa và dữ liệu riêng sẽ bị khóa theo tài khoản gốc.")
        }
        AlertDialog(
            onDismissRequest = onDismissLogout,
            title = { Text("Xác nhận đăng xuất?") },
            text = { Text(pendingText, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(
                    onClick = onConfirmLogout,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Đăng xuất")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissLogout, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Ở lại")
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val profile = state.profile
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Tài khoản", style = MaterialTheme.typography.headlineLarge)
            if (profile != null) {
                StatusBadge(label = "v${profile.rowVersion}", tone = BadgeTone.NEUTRAL)
            }
        }

        if (state.isOffline) {
            OfflineFreshnessBanner(fetchedAt = state.fetchedAt)
        }
        if (state.savedNotice) {
            InfoBanner("Đã lưu hồ sơ mới nhất trên máy chủ.")
        }
        state.error?.let { errMsg ->
            ErrorBanner(errMsg)
        }
        if (state.versionConflict) {
            WarningBanner("Hồ sơ đã được sửa ở phiên khác. Nhấn tải lại để rà soát trước khi lưu.")
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Tải lại hồ sơ mới nhất")
            }
        }

        if (profile != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                profile.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (profile.staffAssignments.isNotEmpty()) {
                            StatusBadge(
                                label = profile.staffAssignments.first().operatorName,
                                tone = BadgeTone.INFO,
                            )
                        } else {
                            StatusBadge(label = "Khách", tone = BadgeTone.NEUTRAL)
                        }
                    }

                    HorizontalDivider()

                    VeQueTextField(
                        value = state.displayNameInput,
                        onValueChange = onDisplayNameChange,
                        label = "Tên hiển thị",
                        errorText = state.fieldErrors["displayName"],
                        enabled = !state.saving,
                    )
                    VeQueTextField(
                        value = state.phoneInput,
                        onValueChange = onPhoneChange,
                        label = "Số điện thoại liên hệ",
                        errorText = state.fieldErrors["phone"],
                        helperText = "Không tự sửa ngầm số liên hệ trong các đơn đã gửi.",
                        enabled = !state.saving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    )
                    LoadingButton(
                        label = "Lưu thay đổi hồ sơ",
                        loading = state.saving,
                        loadingLabel = "Đang lưu…",
                        onClick = onSave,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (profile.staffAssignments.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Vai trò được cấp quyền từ máy chủ", style = MaterialTheme.typography.titleSmall)
                        profile.staffAssignments.forEach { assignment ->
                            val scopeLabel = if (assignment.scope == "ALL_TRIPS") {
                                "Tất cả chuyến (ALL_TRIPS)"
                            } else {
                                "Chuyến được phân công (ASSIGNED_TRIPS)"
                            }
                            Text(
                                "${assignment.operatorName} · $scopeLabel",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = onSwitchToStaff,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Chuyển sang giao diện Nhà xe")
                        }
                    }
                }
            }
        } else if (state.loading) {
            LoadingButton(label = "Đang tải hồ sơ…", loading = true, onClick = {}, modifier = Modifier.fillMaxWidth())
        } else {
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Thử tải lại hồ sơ")
            }
        }

        OutlinedButton(
            onClick = onOpenHealthCheck,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text("Kiểm tra kết nối máy chủ (/health)")
        }

        Button(
            onClick = onRequestLogout,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
        ) {
            Text("Đăng xuất")
        }
    }
}
