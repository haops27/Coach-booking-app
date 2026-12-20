package com.veque.android.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.VeQueTextField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterScreen(
    state: RegisterUiState,
    onEmailChange: (String) -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onConfirmPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onNavigateLogin: () -> Unit,
    onBack: () -> Unit,
    onRegistered: (String) -> Unit,
) {
    LaunchedEffect(state.registeredEmail) {
        state.registeredEmail?.let(onRegistered)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Đăng ký tài khoản khách") },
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
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.error?.let { ErrorBanner(it) }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VeQueTextField(
                        value = state.email,
                        onValueChange = onEmailChange,
                        label = "Email",
                        errorText = state.fieldErrors["email"],
                        enabled = !state.loading,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    )
                    VeQueTextField(
                        value = state.displayName,
                        onValueChange = onDisplayNameChange,
                        label = "Tên hiển thị",
                        errorText = state.fieldErrors["displayName"],
                        enabled = !state.loading,
                    )
                    VeQueTextField(
                        value = state.phone,
                        onValueChange = onPhoneChange,
                        label = "Số điện thoại liên hệ",
                        errorText = state.fieldErrors["phone"],
                        helperText = "Gồm 10–11 chữ số bắt đầu bằng 0.",
                        enabled = !state.loading,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    )
                    VeQueTextField(
                        value = state.password,
                        onValueChange = onPasswordChange,
                        label = "Mật khẩu",
                        errorText = state.fieldErrors["password"],
                        helperText = "Từ 8 đến 72 ký tự (UTF-8 byte).",
                        isPassword = true,
                        enabled = !state.loading,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    VeQueTextField(
                        value = state.confirmPassword,
                        onValueChange = onConfirmPasswordChange,
                        label = "Xác nhận mật khẩu",
                        errorText = state.fieldErrors["confirmPassword"],
                        isPassword = true,
                        enabled = !state.loading,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    LoadingButton(
                        label = "Tạo tài khoản",
                        loading = state.loading,
                        loadingLabel = "Đang tạo tài khoản…",
                        onClick = onSubmit,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = onNavigateLogin,
                        modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp),
                        enabled = !state.loading,
                    ) {
                        Text("Đã có tài khoản? Đăng nhập")
                    }
                }
            }

            Text(
                "Tài khoản đăng ký mới luôn là tài khoản Khách. Quyền Nhà xe do hệ thống cấp riêng.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
