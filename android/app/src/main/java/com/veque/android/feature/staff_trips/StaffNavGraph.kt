package com.veque.android.feature.staff_trips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navigation
import com.veque.android.core.ui.EmptyState

const val STAFF_GRAPH_ROUTE = "staff"
const val STAFF_TRIPS_ROUTE = "staff/trips"
private const val STAFF_TRIP_DETAIL_PATTERN = "staff/trips/{tripId}"
private const val STAFF_REQUESTS_ROUTE = "staff/requests"
private const val STAFF_FINANCE_ROUTE = "staff/finance"

fun NavGraphBuilder.staffNavGraph(
    navController: NavHostController,
    onSwitchToCustomerMode: () -> Unit,
    onOpenAccount: () -> Unit,
) {
    navigation(startDestination = STAFF_TRIPS_ROUTE, route = STAFF_GRAPH_ROUTE) {
        composable(STAFF_TRIPS_ROUTE) {
            val vm: StaffTripListViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            StaffTripListScreen(
                state = state,
                onSelectStatus = vm::selectStatus,
                onRefresh = vm::refresh,
                onOpenTrip = { tripId -> navController.navigate("staff/trips/$tripId") },
                onSwitchToCustomerMode = onSwitchToCustomerMode,
                onOpenAccount = onOpenAccount,
                onOpenRequestsPlaceholder = {
                    navController.navigate(STAFF_REQUESTS_ROUTE) { launchSingleTop = true }
                },
                onOpenFinancePlaceholder = {
                    navController.navigate(STAFF_FINANCE_ROUTE) { launchSingleTop = true }
                },
            )
        }

        composable(
            route = STAFF_TRIP_DETAIL_PATTERN,
            arguments = listOf(navArgument("tripId") { type = NavType.StringType }),
        ) { entry ->
            val tripId = entry.arguments?.getString("tripId").orEmpty()
            val vm: StaffTripDetailViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(tripId) {
                if (tripId.isNotBlank()) vm.load(tripId)
            }
            StaffTripDetailScreen(
                state = state,
                onRetry = { if (tripId.isNotBlank()) vm.load(tripId) },
                onBack = { navController.popBackStack() },
            )
        }

        composable(STAFF_REQUESTS_ROUTE) {
            StaffPlaceholderTabScreen(
                title = "Yêu cầu đặt chỗ",
                selectedTab = StaffTab.REQUESTS,
                emptyTitle = "Đang xây dựng (Phase 2)",
                emptyDescription = "Duyệt yêu cầu, kiểm tra hành lý và gửi báo giá sẽ mở ở Phase 2.",
                onSelectTrips = { navController.popBackStack(STAFF_TRIPS_ROUTE, false) },
                onSelectRequests = {},
                onSelectFinance = { navController.navigate(STAFF_FINANCE_ROUTE) { launchSingleTop = true } },
                onSelectAccount = onOpenAccount,
            )
        }

        composable(STAFF_FINANCE_ROUTE) {
            StaffPlaceholderTabScreen(
                title = "Tài chính & Đối soát",
                selectedTab = StaffTab.FINANCE,
                emptyTitle = "Đang xây dựng (Phase 3)",
                emptyDescription = "Xác nhận thu tiền, sổ tiền và hoàn tiền sẽ mở ở Phase 3.",
                onSelectTrips = { navController.popBackStack(STAFF_TRIPS_ROUTE, false) },
                onSelectRequests = { navController.navigate(STAFF_REQUESTS_ROUTE) { launchSingleTop = true } },
                onSelectFinance = {},
                onSelectAccount = onOpenAccount,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StaffPlaceholderTabScreen(
    title: String,
    selectedTab: StaffTab,
    emptyTitle: String,
    emptyDescription: String,
    onSelectTrips: () -> Unit,
    onSelectRequests: () -> Unit,
    onSelectFinance: () -> Unit,
    onSelectAccount: () -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(title) }) },
        bottomBar = {
            StaffBottomBar(
                selectedTab = selectedTab,
                onSelectTrips = onSelectTrips,
                onSelectRequests = onSelectRequests,
                onSelectFinance = onSelectFinance,
                onSelectAccount = onSelectAccount,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            EmptyState(title = emptyTitle, description = emptyDescription)
        }
    }
}
