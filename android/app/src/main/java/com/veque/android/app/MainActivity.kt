package com.veque.android.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.veque.android.core.ui.*
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { VeQueTheme { AppNavHost() } }
    }
}

@Composable fun AppNavHost() {
    NavHost(navController = rememberNavController(), startDestination = "foundation") {
        composable("foundation") {
            val model: HealthViewModel = hiltViewModel()
            val state by model.state.collectAsStateWithLifecycle()
            FoundationScreen(state, model::check)
        }
    }
}

@Composable fun FoundationScreen(state: HealthUiState, onCheck: () -> Unit) {
    Scaffold { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("VỀ QUÊ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text("Chuyến về nhà,\nan tâm hơn.", style = MaterialTheme.typography.headlineLarge)
            Text("Đặt chỗ cho bạn và gia đình, theo dõi xác nhận từ nhà xe.", style = MaterialTheme.typography.bodyLarge)
            StatusBadge("Bản phát triển · Phase 0")
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Kiểm tra kết nối", style = MaterialTheme.typography.titleLarge)
                    Text("Xác minh ứng dụng kết nối được dịch vụ và cơ sở dữ liệu.")
                    if (state.connected) StatusBadge("Đã kết nối máy chủ")
                    state.error?.let { ErrorBanner(it) }
                    LoadingButton("Kiểm tra máy chủ", state.loading, onCheck, Modifier.fillMaxWidth())
                }
            }
            EmptyState("Chức năng đặt chỗ đang được xây dựng", "Bản này kiểm tra nền tảng kỹ thuật. Chưa mở đăng nhập, tìm chuyến hoặc nhận đặt chỗ.")
            HorizontalDivider()
            Text("Yêu cầu đặt chỗ chỉ trở thành vé khi được nhà xe xác nhận.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
