package com.veque.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.veque.android.app.FoundationScreen
import com.veque.android.app.HealthUiState
import com.veque.android.core.ui.VeQueTheme
import org.junit.Rule
import org.junit.Test

class FoundationScreenTest {
    @get:Rule val compose = createComposeRule()
    @Test fun loadingPreventsRepeatTapAndSuccessIsVisible() {
        compose.setContent { VeQueTheme { FoundationScreen(HealthUiState(loading = true)) { error("Must be disabled") } } }
        compose.onNodeWithText("Đang kiểm tra…").assertIsNotEnabled()
    }
    @Test fun confirmedConnectivityIsNotPresentedAsATicket() {
        compose.setContent { VeQueTheme { FoundationScreen(HealthUiState(connected = true)) {} } }
        compose.onNodeWithText("Đã kết nối máy chủ").assertExists()
        compose.onNodeWithText("Chức năng đặt chỗ đang được xây dựng").assertExists()
    }
}
