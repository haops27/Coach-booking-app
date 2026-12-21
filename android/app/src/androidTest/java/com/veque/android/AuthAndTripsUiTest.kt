package com.veque.android

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.veque.android.core.local.PendingWorkSummary
import com.veque.android.core.ui.VeQueTheme
import com.veque.android.feature.auth.LoginScreen
import com.veque.android.feature.auth.LoginUiState
import com.veque.android.feature.auth.ProfileScreen
import com.veque.android.feature.auth.ProfileUiState
import com.veque.android.feature.auth.UserProfileDto
import com.veque.android.feature.trips.LocationDto
import com.veque.android.feature.trips.PublicTripSummaryDto
import com.veque.android.feature.trips.TripListScreen
import com.veque.android.feature.trips.TripListUiState
import com.veque.android.feature.trips.TripSearchScreen
import com.veque.android.feature.trips.TripSearchUiState
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class AuthAndTripsUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun loginButtonMeetsMinTouchTargetAndBlocksRepeatTapWhileLoading() {
        compose.setContent {
            VeQueTheme {
                LoginScreen(
                    state = LoginUiState(email = "customer1@example.test", loading = true),
                    onEmailChange = {},
                    onPasswordChange = {},
                    onSubmit = { error("Must not submit while loading") },
                    onNavigateRegister = {},
                    onBack = {},
                    onLoginSuccess = {},
                )
            }
        }
        compose.onNode(hasText("Đang đăng nhập…") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
            .assertIsNotEnabled()
    }

    @Test
    fun tripSearchButtonMeetsMinTouchTargetAndShowsGuestActions() {
        compose.setContent {
            VeQueTheme {
                TripSearchScreen(
                    state = TripSearchUiState(
                        locations = listOf(
                            LocationDto("loc-1", "HCM", "TP Hồ Chí Minh"),
                            LocationDto("loc-2", "NA", "Nghệ An"),
                        ),
                        selectedOriginId = "loc-1",
                        selectedDestinationId = "loc-2",
                        selectedDate = LocalDate.of(2027, 2, 4),
                    ),
                    greetingBadge = "Chế độ công khai",
                    isLoggedIn = false,
                    hasStaffRole = false,
                    onRetryLocations = {},
                    onSelectOrigin = {},
                    onSelectDestination = {},
                    onSwapRoute = {},
                    onSelectDate = {},
                    onSearchClick = {},
                    onQuickLogin = {},
                    onQuickRegister = {},
                    onSwitchToStaff = {},
                    onOpenHealthCheck = {},
                )
            }
        }
        compose.onNode(hasText("Tìm chuyến") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
        compose.onNode(hasText("Đăng nhập") and hasClickAction())
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun tripListDisplaysBaseFareNoteAndEmptyStatePreservesSelectedDate() {
        compose.setContent {
            VeQueTheme {
                TripListScreen(
                    state = TripListUiState(
                        originId = "loc-1",
                        destinationId = "loc-2",
                        dateIso = "2027-02-04",
                        items = listOf(
                            PublicTripSummaryDto(
                                tripId = "trip-3",
                                code = "DEMO-TRIP-3",
                                operatorId = "op-a",
                                operatorName = "Nhà xe A",
                                originId = "loc-1",
                                originName = "TP Hồ Chí Minh",
                                destinationId = "loc-2",
                                destinationName = "Nghệ An",
                                departureAt = "2027-02-04T01:00:00Z",
                                baseFareVnd = 950_000L,
                                sellableCapacity = 2,
                                availableSeats = 1,
                                allowCashOnBoard = true,
                                allowBankTransfer = true,
                                prepayRequired = false,
                                status = "OPEN",
                                rowVersion = 1,
                            ),
                        ),
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenTrip = {},
                )
            }
        }
        compose.onNodeWithText("Giá cơ sở, chưa gồm phụ phí và hành lý").assertExists()
        compose.onNodeWithText("Còn 1 chỗ").assertExists()
    }

    @Test
    fun tripListEmptyStateDoesNotAutoChangeDate() {
        compose.setContent {
            VeQueTheme {
                TripListScreen(
                    state = TripListUiState(
                        originId = "loc-1",
                        destinationId = "loc-2",
                        dateIso = "2027-02-09",
                        items = emptyList(),
                    ),
                    onBack = {},
                    onRetry = {},
                    onOpenTrip = {},
                )
            }
        }
        compose.onNodeWithText("Không có chuyến phù hợp").assertExists()
        compose.onNodeWithText(
            "Không có chuyến mở bán cho ngày 09/02/2027. Hệ thống không tự ý đổi sang ngày khác.",
        ).assertExists()
    }

    @Test
    fun profileLogoutDialogWarnsAboutPendingDraftsAndOperations() {
        compose.setContent {
            VeQueTheme {
                ProfileScreen(
                    state = ProfileUiState(
                        profile = UserProfileDto(
                            userId = "u-1",
                            authSubject = "demo-customer-1",
                            email = "customer1@example.test",
                            displayName = "Khách A",
                            phone = "0900000001",
                            rowVersion = 1,
                        ),
                        displayNameInput = "Khách A",
                        phoneInput = "0900000001",
                        showLogoutDialog = true,
                        pendingWork = PendingWorkSummary(draftCount = 2, pendingOperationCount = 1),
                    ),
                    onRefresh = {},
                    onDisplayNameChange = {},
                    onPhoneChange = {},
                    onSave = {},
                    onSwitchToStaff = {},
                    onOpenHealthCheck = {},
                    onRequestLogout = {},
                    onDismissLogout = {},
                    onConfirmLogout = {},
                    onLoggedOut = {},
                )
            }
        }
        compose.onNodeWithText("Xác nhận đăng xuất?").assertExists()
        compose.onNodeWithText("2 bản nháp chưa gửi", substring = true).assertExists()
        compose.onNodeWithText("1 thao tác chưa xác định kết quả", substring = true).assertExists()
    }
}
