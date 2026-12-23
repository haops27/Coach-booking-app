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
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.VeQueTextField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    state: LoginUiState,
    registeredBannerEmail: String? = null,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onNavigateRegister: () -> Unit,
    onBack: () -> Unit,
    onLoginSuccess: (isStaff: Boolean) -> Unit,
) {
    LaunchedEffect(state.succeeded) {
        if (state.succeeded) onLoginSuccess(state.isStaffAccount)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Đăng nhập") },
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
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Chào mừng trở lại", style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Đăng nhập để quản lý hồ sơ, yêu cầu đặt chỗ hoặc khu vực nhà xe.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (!registeredBannerEmail.isNullOrBlank()) {
                InfoBanner("Đã tạo tài khoản khách cho $registeredBannerEmail. Vui lòng đăng nhập để tiếp tục.")
            }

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
                        value = state.password,
                        onValueChange = onPasswordChange,
                        label = "Mật khẩu",
                        errorText = state.fieldErrors["password"],
                        helperText = "Khóa tạm 5 phút sau 5 lần nhập sai liên tiếp.",
                        isPassword = true,
                        enabled = !state.loading,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    LoadingButton(
                        label = "Đăng nhập",
                        loading = state.loading,
                        loadingLabel = "Đang đăng nhập…",
                        onClick = onSubmit,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = onNavigateRegister,
                        modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp),
                        enabled = !state.loading,
                    ) {
                        Text("Chưa có tài khoản? Đăng ký ngay")
                    }
                }
            }

            InfoBanner("Bạn vẫn có thể xem các chuyến xe công bố mà không cần đăng nhập.")
        }
    }
}
