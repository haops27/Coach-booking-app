package com.veque.android.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.ErrorBanner
import com.veque.android.core.ui.LoadingButton
import com.veque.android.core.ui.StatusBadge
import com.veque.android.core.ui.VeQueTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { VeQueTheme { AppNavHost() } }
    }
}

/** Kept intact for Phase 0 health check verification & FoundationScreenTest. */
@Composable
fun FoundationScreen(state: HealthUiState, onCheck: () -> Unit) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("VỀ QUÊ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text("Chuyến về nhà,\nan tâm hơn.", style = MaterialTheme.typography.headlineLarge)
            Text("Đặt chỗ cho bạn và gia đình, theo dõi xác nhận từ nhà xe.", style = MaterialTheme.typography.bodyLarge)
            StatusBadge("Kiểm tra nền tảng · Phase 0/1", tone = BadgeTone.INFO)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Kiểm tra kết nối", style = MaterialTheme.typography.titleLarge)
                    Text("Xác minh ứng dụng kết nối được dịch vụ và cơ sở dữ liệu.")
                    if (state.connected) StatusBadge("Đã kết nối máy chủ", tone = BadgeTone.SUCCESS)
                    state.error?.let { ErrorBanner(it) }
                    LoadingButton("Kiểm tra máy chủ", state.loading, onCheck, Modifier.fillMaxWidth())
                }
            }
            EmptyState("Chức năng đặt chỗ đang được xây dựng", "Bản này kiểm tra nền tảng kỹ thuật. Chưa mở tìm chuyến hoặc nhận đặt chỗ.")
            HorizontalDivider()
            Text("Yêu cầu đặt chỗ chỉ trở thành vé khi được nhà xe xác nhận.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}
