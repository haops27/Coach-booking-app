package com.veque.android.feature.staff_trips

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.veque.android.app.SessionHeaderViewModel
import com.veque.android.core.ui.EmptyState
import com.veque.android.feature.staff_requests.QuoteBuilderScreen
import com.veque.android.feature.staff_requests.QuoteBuilderViewModel
import com.veque.android.feature.staff_requests.StaffRequestDetailScreen
import com.veque.android.feature.staff_requests.StaffRequestDetailViewModel
import com.veque.android.feature.staff_requests.StaffRequestListScreen
import com.veque.android.feature.staff_requests.StaffRequestListViewModel

const val STAFF_GRAPH_ROUTE = "staff"
const val STAFF_TRIPS_ROUTE = "staff/trips"
private const val STAFF_TRIP_DETAIL_PATTERN = "staff/trips/{tripId}"
private const val STAFF_REQUESTS_ROUTE = "staff/requests"
private const val STAFF_REQUEST_DETAIL_PATTERN = "staff/requests/{bookingId}"
private const val STAFF_REQUEST_QUOTE_PATTERN = "staff/requests/{bookingId}/quote"
private const val STAFF_FINANCE_ROUTE = "staff/finance"
internal const val KEY_REFRESH_STAFF_DETAIL = "refresh_staff_detail"
internal const val KEY_REFRESH_STAFF_REQUESTS = "refresh_staff_requests"

@OptIn(ExperimentalMaterial3Api::class)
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

        composable(STAFF_REQUESTS_ROUTE) { entry ->
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: StaffRequestListViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val shouldRefreshRequests by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_STAFF_REQUESTS, false)
                .collectAsStateWithLifecycle()

            LaunchedEffect(principal?.authSubject) {
                vm.clearForSessionChange()
                if (principal != null) {
                    vm.loadInitial()
                }
            }
            LaunchedEffect(shouldRefreshRequests, principal?.authSubject) {
                if (shouldRefreshRequests) {
                    entry.savedStateHandle[KEY_REFRESH_STAFF_REQUESTS] = false
                    if (principal != null) {
                        vm.refresh()
                    }
                }
            }

            StaffRequestListScreen(
                state = state,
                onSelectTrip = vm::selectTrip,
                onSelectStatus = vm::selectStatus,
                onQueryChange = vm::onQueryChange,
                onSubmitSearch = vm::submitSearch,
                onClearQuery = vm::clearQuery,
                onResetFilters = vm::resetFilters,
                onRefresh = vm::refresh,
                onOpenDetail = { bookingId ->
                    navController.navigate("staff/requests/${Uri.encode(bookingId)}")
                },
                onSwitchToCustomerMode = onSwitchToCustomerMode,
                bottomBar = {
                    StaffBottomBar(
                        selectedTab = StaffTab.REQUESTS,
                        onSelectTrips = { navController.popBackStack(STAFF_TRIPS_ROUTE, false) },
                        onSelectRequests = {},
                        onSelectFinance = { navController.navigate(STAFF_FINANCE_ROUTE) { launchSingleTop = true } },
                        onSelectAccount = onOpenAccount,
                    )
                },
            )
        }

        composable(
            route = STAFF_REQUEST_DETAIL_PATTERN,
            arguments = listOf(navArgument("bookingId") { type = NavType.StringType }),
        ) { entry ->
            val bookingId = entry.arguments?.getString("bookingId").orEmpty()
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: StaffRequestDetailViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val shouldRefresh by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_STAFF_DETAIL, false)
                .collectAsStateWithLifecycle()

            LaunchedEffect(bookingId, principal?.authSubject) {
                vm.clearForSessionChange()
                if (bookingId.isNotBlank() && principal != null) {
                    vm.load(bookingId)
                }
            }
            LaunchedEffect(shouldRefresh) {
                if (shouldRefresh && bookingId.isNotBlank()) {
                    entry.savedStateHandle[KEY_REFRESH_STAFF_DETAIL] = false
                    vm.load(bookingId)
                }
            }
            LaunchedEffect(state.notifyRefreshStaffRequestsEvent) {
                if (state.notifyRefreshStaffRequestsEvent) {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_REQUESTS, true)
                    vm.consumeRefreshStaffRequestsEvent()
                }
            }

            StaffRequestDetailScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRefresh = vm::refresh,
                onSwitchToCustomerMode = onSwitchToCustomerMode,
                onOpenReviewDialog = vm::openReviewDialog,
                onDismissReviewDialog = vm::dismissReviewDialog,
                onSelectOverallDecision = vm::selectOverallDecision,
                onReviewReasonChange = vm::onReviewReasonChange,
                onSelectLuggageDecision = vm::selectLuggageDecision,
                onLuggagePiecesChange = vm::onLuggageAcceptedPiecesChange,
                onLuggageNoteChange = vm::onLuggageNoteChange,
                onSubmitReview = { vm.submitReview() },
                onOpenQuoteBuilder = { id ->
                    navController.navigate("staff/requests/${Uri.encode(id)}/quote")
                },
                onCheckPendingResult = vm::checkPendingResult,
                onOpenConfirmSeatsDialog = vm::openConfirmSeatsDialog,
                onDismissConfirmSeatsDialog = vm::dismissConfirmSeatsDialog,
                onConfirmSeats = vm::confirmSeats,
                onCheckPendingConfirmResult = vm::checkPendingConfirmResult,
            )
        }

        composable(
            route = STAFF_REQUEST_QUOTE_PATTERN,
            arguments = listOf(navArgument("bookingId") { type = NavType.StringType }),
        ) { entry ->
            val bookingId = entry.arguments?.getString("bookingId").orEmpty()
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: QuoteBuilderViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()

            LaunchedEffect(bookingId, principal?.authSubject) {
                vm.clearForSessionChange()
                if (bookingId.isNotBlank() && principal != null) {
                    vm.load(bookingId)
                }
            }

            QuoteBuilderScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRetryLoad = { if (bookingId.isNotBlank()) vm.load(bookingId) },
                onSwitchToCustomerMode = onSwitchToCustomerMode,
                onAddLine = vm::addLine,
                onRemoveLine = vm::removeLine,
                onUpdateLineKind = vm::updateLineKind,
                onUpdateLineDescription = vm::updateLineDescription,
                onUpdateLineAmount = vm::updateLineAmount,
                onPrepayChange = vm::onPrepayChange,
                onToggleCashOnBoard = vm::toggleCashOnBoard,
                onToggleBankTransfer = vm::toggleBankTransfer,
                onPayeeNameChange = vm::onPayeeNameChange,
                onPayeeAccountChange = vm::onPayeeAccountChange,
                onChangeCancelSummaryChange = vm::onChangeCancelSummaryChange,
                onSaveDraft = { vm.saveDraft() },
                onSendOffer = { vm.sendOffer() },
                onCheckPendingResult = vm::checkPendingResult,
                onSavedAndBack = {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_DETAIL, true)
                    navController.popBackStack()
                },
                onConsumeSavedNavigation = vm::consumeSavedNavigationEvent,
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
