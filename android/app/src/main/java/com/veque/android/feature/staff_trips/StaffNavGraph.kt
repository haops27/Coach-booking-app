package com.veque.android.feature.staff_trips

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navigation
import com.veque.android.app.SessionHeaderViewModel
import com.veque.android.feature.auth.ProfileScreen
import com.veque.android.feature.auth.ProfileViewModel
import com.veque.android.feature.staff_changes.StaffChangeDetailScreen
import com.veque.android.feature.staff_changes.StaffChangeDetailViewModel
import com.veque.android.feature.staff_changes.StaffChangeRequestsScreen
import com.veque.android.feature.staff_changes.StaffChangeRequestsViewModel
import com.veque.android.feature.staff_finance.StaffFinanceScreen
import com.veque.android.feature.staff_finance.StaffFinanceSection
import com.veque.android.feature.staff_finance.StaffFinanceViewModel
import com.veque.android.feature.staff_finance.StaffRefundViewModel
import com.veque.android.feature.staff_requests.QuoteBuilderScreen
import com.veque.android.feature.staff_requests.QuoteBuilderViewModel
import com.veque.android.feature.staff_requests.StaffRequestDetailScreen
import com.veque.android.feature.staff_requests.StaffRequestDetailViewModel
import com.veque.android.feature.staff_requests.StaffRequestListScreen
import com.veque.android.feature.staff_requests.StaffRequestListViewModel

const val STAFF_GRAPH_ROUTE = "staff"
const val STAFF_TRIPS_ROUTE = "staff/trips"
private const val STAFF_TRIP_NEW_ROUTE = "staff/trips/new"
private const val STAFF_TRIP_DETAIL_PATTERN = "staff/trips/{tripId}"
private const val STAFF_TRIP_EDIT_PATTERN = "staff/trips/{tripId}/edit"
private const val STAFF_REQUESTS_ROUTE = "staff/requests"
private const val STAFF_REQUEST_DETAIL_PATTERN = "staff/requests/{bookingId}"
private const val STAFF_REQUEST_QUOTE_PATTERN = "staff/requests/{bookingId}/quote"
private const val STAFF_FINANCE_ROUTE = "staff/finance"
private const val STAFF_CHANGES_ROUTE = "staff/changes"
private const val STAFF_CHANGE_DETAIL_PATTERN = "staff/changes/{changeRequestId}"
const val STAFF_ACCOUNT_ROUTE = "staff/account"
internal const val KEY_REFRESH_STAFF_DETAIL = "refresh_staff_detail"
internal const val KEY_REFRESH_STAFF_REQUESTS = "refresh_staff_requests"
internal const val KEY_REFRESH_STAFF_TRIPS = "refresh_staff_trips"
internal const val KEY_REFRESH_STAFF_TRIP_DETAIL = "refresh_staff_trip_detail"
internal const val KEY_REFRESH_STAFF_FINANCE = "refresh_staff_finance"
internal const val KEY_REFRESH_STAFF_CHANGES = "refresh_staff_changes"
internal const val KEY_REFRESH_STAFF_REFUNDS = "refresh_staff_refunds"
private const val KEY_FINANCE_SECTION = "finance_section"

fun NavGraphBuilder.staffNavGraph(
    navController: NavHostController,
    onLoggedOut: () -> Unit,
) {
    val openStaffAccount: () -> Unit = {
        navController.navigate(STAFF_ACCOUNT_ROUTE) { launchSingleTop = true }
    }
    navigation(startDestination = STAFF_TRIPS_ROUTE, route = STAFF_GRAPH_ROUTE) {
        composable(STAFF_TRIPS_ROUTE) { entry ->
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: StaffTripListViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val shouldRefreshTrips by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_STAFF_TRIPS, false)
                .collectAsStateWithLifecycle()

            LaunchedEffect(principal?.authSubject) {
                vm.clearForSessionChange()
                if (principal != null) {
                    vm.refresh()
                }
            }
            LaunchedEffect(shouldRefreshTrips, principal?.authSubject) {
                if (shouldRefreshTrips) {
                    entry.savedStateHandle[KEY_REFRESH_STAFF_TRIPS] = false
                    if (principal != null) {
                        vm.refresh()
                    }
                }
            }

            StaffTripListScreen(
                state = state,
                onSelectStatus = vm::selectStatus,
                onRefresh = vm::refresh,
                onOpenTrip = { tripId -> navController.navigate("staff/trips/${Uri.encode(tripId)}") },
                onCreateTrip = { navController.navigate(STAFF_TRIP_NEW_ROUTE) },
                onOpenAccount = openStaffAccount,
                onOpenRequestsPlaceholder = {
                    navController.navigate(STAFF_REQUESTS_ROUTE) { launchSingleTop = true }
                },
                onOpenFinancePlaceholder = {
                    navController.navigate(STAFF_FINANCE_ROUTE) { launchSingleTop = true }
                },
            )
        }

        composable(STAFF_TRIP_NEW_ROUTE) {
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: StaffTripFormViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()

            LaunchedEffect(principal?.authSubject) {
                vm.clearForSessionChange()
                if (principal != null) {
                    vm.initCreate()
                }
            }

            StaffTripFormScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRetryLoad = vm::retryLoad,
                onSelectOperator = vm::selectOperator,
                onSelectRoute = vm::selectRoute,
                onCodeChange = vm::onCodeChange,
                onDepartureAtChange = vm::onDepartureAtChange,
                onArrivalEstimateAtChange = vm::onArrivalEstimateAtChange,
                onSellableCapacityChange = vm::onSellableCapacityChange,
                onBaseFareVndChange = vm::onBaseFareVndChange,
                onPublishImmediatelyChange = vm::onPublishImmediatelyChange,
                onAddStop = vm::addStop,
                onRemoveStop = vm::removeStop,
                onMoveStopUp = vm::moveStopUp,
                onMoveStopDown = vm::moveStopDown,
                onUpdateStopName = vm::updateStopName,
                onUpdateStopAddress = vm::updateStopAddress,
                onToggleStopPickup = vm::toggleStopPickup,
                onToggleStopDropoff = vm::toggleStopDropoff,
                onUpdateStopPlannedAt = vm::updateStopPlannedAt,
                onChildRulesChange = vm::onChildRulesChange,
                onLuggageRulesChange = vm::onLuggageRulesChange,
                onChangeCancelRulesChange = vm::onChangeCancelRulesChange,
                onAllowCashOnBoardChange = vm::onAllowCashOnBoardChange,
                onAllowBankTransferChange = vm::onAllowBankTransferChange,
                onPrepayRequiredChange = vm::onPrepayRequiredChange,
                onPayeeNameChange = vm::onPayeeNameChange,
                onPayeeAccountChange = vm::onPayeeAccountChange,
                onBankNameChange = vm::onBankNameChange,
                onSubmitCreateTrip = { vm.submitCreateTrip() },
                onSubmitUpdateTrip = { vm.submitUpdateTrip() },
                onSubmitPublishPolicy = { vm.submitPublishPolicy() },
                onCheckPendingResult = vm::checkPendingResult,
                onSavedAndNavigate = {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_TRIPS, true)
                    navController.popBackStack()
                },
                onConsumeSavedEvent = vm::consumeSavedEvent,
            )
        }

        composable(
            route = STAFF_TRIP_DETAIL_PATTERN,
            arguments = listOf(navArgument("tripId") { type = NavType.StringType }),
        ) { entry ->
            val tripId = entry.arguments?.getString("tripId").orEmpty()
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: StaffTripDetailViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val shouldRefreshDetail by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_STAFF_TRIP_DETAIL, false)
                .collectAsStateWithLifecycle()

            LaunchedEffect(tripId, principal?.authSubject) {
                vm.clearForSessionChange()
                if (tripId.isNotBlank() && principal != null) vm.load(tripId)
            }
            LaunchedEffect(shouldRefreshDetail, principal?.authSubject) {
                if (shouldRefreshDetail && tripId.isNotBlank()) {
                    entry.savedStateHandle[KEY_REFRESH_STAFF_TRIP_DETAIL] = false
                    if (principal != null) vm.load(tripId)
                }
            }
            LaunchedEffect(state.notifyRefreshTripsEvent) {
                if (state.notifyRefreshTripsEvent) {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_TRIPS, true)
                    vm.consumeRefreshTripsEvent()
                }
            }
            LaunchedEffect(state.notifyRefreshAfterCancelEvent) {
                if (state.notifyRefreshAfterCancelEvent) {
                    runCatching { navController.getBackStackEntry(STAFF_TRIPS_ROUTE) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_TRIPS, true)
                    runCatching { navController.getBackStackEntry(STAFF_CHANGES_ROUTE) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_CHANGES, true)
                    runCatching { navController.getBackStackEntry(STAFF_FINANCE_ROUTE) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_REFUNDS, true)
                    vm.consumeRefreshAfterCancelEvent()
                }
            }

            StaffTripDetailScreen(
                state = state,
                onRetry = { if (tripId.isNotBlank()) vm.load(tripId) },
                onBack = { navController.popBackStack() },
                onEditTrip = { id -> navController.navigate("staff/trips/${Uri.encode(id)}/edit") },
                onPublishTrip = vm::publishTrip,
                onOpenCloseTripDialog = vm::openCloseTripDialog,
                onDismissCloseTripDialog = vm::dismissCloseTripDialog,
                onCloseTripReasonChange = vm::onCloseTripReasonChange,
                onConfirmCloseTrip = vm::confirmCloseTrip,
                onCheckPendingStatusResult = vm::checkPendingStatusResult,
                onOpenCancelTrip = vm::openCancelTripStep1,
                onProceedCancelStep2 = vm::proceedToCancelTripStep2,
                onBackCancelStep1 = vm::backToCancelTripStep1,
                onDismissCancelTrip = vm::dismissCancelTripDialog,
                onCancelTripReasonChange = vm::onCancelTripReasonChange,
                onConfirmCancelTrip = { vm.confirmCancelTrip() },
                onCheckPendingCancelResult = vm::checkPendingCancelResult,
                onDismissCancelSummary = vm::dismissCancelSummary,
                onOpenStaffChanges = {
                    navController.navigate(STAFF_CHANGES_ROUTE) { launchSingleTop = true }
                },
                onOpenStaffRefunds = {
                    val existingFinance = runCatching { navController.getBackStackEntry(STAFF_FINANCE_ROUTE) }.getOrNull()
                    if (existingFinance != null) {
                        existingFinance.savedStateHandle[KEY_FINANCE_SECTION] = StaffFinanceSection.REFUNDS.name
                        navController.popBackStack(STAFF_FINANCE_ROUTE, false)
                    } else {
                        navController.navigate(STAFF_FINANCE_ROUTE) { launchSingleTop = true }
                        runCatching { navController.getBackStackEntry(STAFF_FINANCE_ROUTE) }
                            .getOrNull()
                            ?.savedStateHandle
                            ?.set(KEY_FINANCE_SECTION, StaffFinanceSection.REFUNDS.name)
                    }
                },
            )
        }

        composable(
            route = STAFF_TRIP_EDIT_PATTERN,
            arguments = listOf(navArgument("tripId") { type = NavType.StringType }),
        ) { entry ->
            val tripId = entry.arguments?.getString("tripId").orEmpty()
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: StaffTripFormViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()

            LaunchedEffect(tripId, principal?.authSubject) {
                vm.clearForSessionChange()
                if (tripId.isNotBlank() && principal != null) {
                    vm.initEdit(tripId)
                }
            }

            StaffTripFormScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRetryLoad = vm::retryLoad,
                onSelectOperator = vm::selectOperator,
                onSelectRoute = vm::selectRoute,
                onCodeChange = vm::onCodeChange,
                onDepartureAtChange = vm::onDepartureAtChange,
                onArrivalEstimateAtChange = vm::onArrivalEstimateAtChange,
                onSellableCapacityChange = vm::onSellableCapacityChange,
                onBaseFareVndChange = vm::onBaseFareVndChange,
                onPublishImmediatelyChange = vm::onPublishImmediatelyChange,
                onAddStop = vm::addStop,
                onRemoveStop = vm::removeStop,
                onMoveStopUp = vm::moveStopUp,
                onMoveStopDown = vm::moveStopDown,
                onUpdateStopName = vm::updateStopName,
                onUpdateStopAddress = vm::updateStopAddress,
                onToggleStopPickup = vm::toggleStopPickup,
                onToggleStopDropoff = vm::toggleStopDropoff,
                onUpdateStopPlannedAt = vm::updateStopPlannedAt,
                onChildRulesChange = vm::onChildRulesChange,
                onLuggageRulesChange = vm::onLuggageRulesChange,
                onChangeCancelRulesChange = vm::onChangeCancelRulesChange,
                onAllowCashOnBoardChange = vm::onAllowCashOnBoardChange,
                onAllowBankTransferChange = vm::onAllowBankTransferChange,
                onPrepayRequiredChange = vm::onPrepayRequiredChange,
                onPayeeNameChange = vm::onPayeeNameChange,
                onPayeeAccountChange = vm::onPayeeAccountChange,
                onBankNameChange = vm::onBankNameChange,
                onSubmitCreateTrip = { vm.submitCreateTrip() },
                onSubmitUpdateTrip = { vm.submitUpdateTrip() },
                onSubmitPublishPolicy = { vm.submitPublishPolicy() },
                onCheckPendingResult = vm::checkPendingResult,
                onSavedAndNavigate = {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_TRIP_DETAIL, true)
                    runCatching { navController.getBackStackEntry(STAFF_TRIPS_ROUTE) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_TRIPS, true)
                    navController.popBackStack()
                },
                onConsumeSavedEvent = vm::consumeSavedEvent,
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
                bottomBar = {
                    StaffBottomBar(
                        selectedTab = StaffTab.REQUESTS,
                        onSelectTrips = { navController.popBackStack(STAFF_TRIPS_ROUTE, false) },
                        onSelectRequests = {},
                        onSelectFinance = { navController.navigate(STAFF_FINANCE_ROUTE) { launchSingleTop = true } },
                        onSelectAccount = openStaffAccount,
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
            LaunchedEffect(state.notifyRefreshStaffFinanceEvent) {
                if (state.notifyRefreshStaffFinanceEvent) {
                    runCatching { navController.getBackStackEntry(STAFF_FINANCE_ROUTE) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_FINANCE, true)
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_FINANCE, true)
                    vm.consumeRefreshStaffFinanceEvent()
                }
            }

            StaffRequestDetailScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRefresh = vm::refresh,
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
                onOpenDirectReceiptDialog = vm::openDirectReceiptDialog,
                onDismissDirectReceiptDialog = vm::dismissDirectReceiptDialog,
                onDirectReceiptAmountChange = vm::onDirectReceiptAmountChange,
                onDirectReceiptMethodChange = vm::onDirectReceiptMethodChange,
                onDirectReceiptReferenceChange = vm::onDirectReceiptReferenceChange,
                onDirectReceiptReceivedAtChange = vm::onDirectReceiptReceivedAtChange,
                onSubmitDirectReceipt = { vm.submitDirectReceipt() },
                onCheckPendingDirectReceiptResult = vm::checkPendingDirectReceiptResult,
                onOpenAcceptDecision = vm::openAcceptDecisionDialog,
                onOpenRejectDecision = vm::openRejectDecisionDialog,
                onDismissDecisionDialog = vm::dismissDecisionDialog,
                onDecisionReasonChange = vm::onDecisionReasonChange,
                onSubmitDecision = { vm.submitDecision() },
                onCheckPendingDecisionResult = vm::checkPendingDecisionResult,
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

        composable(STAFF_FINANCE_ROUTE) { entry ->
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: StaffFinanceViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val refundVm: StaffRefundViewModel = hiltViewModel()
            val refundState by refundVm.state.collectAsStateWithLifecycle()
            val shouldRefreshFinance by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_STAFF_FINANCE, false)
                .collectAsStateWithLifecycle()
            val shouldRefreshRefunds by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_STAFF_REFUNDS, false)
                .collectAsStateWithLifecycle()
            val requestedFinanceSectionName by entry.savedStateHandle
                .getStateFlow<String?>(KEY_FINANCE_SECTION, null)
                .collectAsStateWithLifecycle()
            val requestedFinanceSection = requestedFinanceSectionName?.let { name ->
                runCatching { StaffFinanceSection.valueOf(name) }.getOrNull()
            }

            LaunchedEffect(principal?.authSubject) {
                vm.clearForSessionChange()
                refundVm.clearForSessionChange()
                if (principal != null) {
                    vm.loadInitial()
                    refundVm.loadInitial()
                }
            }
            LaunchedEffect(shouldRefreshFinance, principal?.authSubject) {
                if (shouldRefreshFinance) {
                    entry.savedStateHandle[KEY_REFRESH_STAFF_FINANCE] = false
                    if (principal != null) {
                        vm.refresh()
                    }
                }
            }
            LaunchedEffect(shouldRefreshRefunds, principal?.authSubject) {
                if (shouldRefreshRefunds) {
                    entry.savedStateHandle[KEY_REFRESH_STAFF_REFUNDS] = false
                    if (principal != null) {
                        refundVm.refresh()
                    }
                }
            }
            LaunchedEffect(refundState.notifyRefreshStaffRefundsEvent) {
                if (refundState.notifyRefreshStaffRefundsEvent) {
                    entry.savedStateHandle[KEY_REFRESH_STAFF_REFUNDS] = true
                    refundVm.consumeRefreshEvents()
                }
            }

            StaffFinanceScreen(
                state = state,
                onSelectTrip = vm::selectTrip,
                onSelectStatus = vm::selectStatus,
                onResetFilters = vm::resetFilters,
                onRefresh = vm::refresh,
                onOpenBookingDetail = { bookingId ->
                    navController.navigate("staff/requests/${Uri.encode(bookingId)}")
                },
                onOpenReceiptForClaim = vm::openReceiptDialogForClaim,
                onDismissReceiptDialog = vm::dismissReceiptDialog,
                onReceiptAmountChange = vm::onReceiptAmountChange,
                onReceiptMethodChange = vm::onReceiptMethodChange,
                onReceiptReferenceChange = vm::onReceiptReferenceChange,
                onReceiptReceivedAtChange = vm::onReceiptReceivedAtChange,
                onSubmitRecordReceipt = { vm.submitRecordReceipt() },
                onCheckPendingReceiptResult = vm::checkPendingReceiptResult,
                onOpenReviewClaimDialog = vm::openReviewClaimDialog,
                onDismissReviewClaimDialog = vm::dismissReviewClaimDialog,
                onReviewDecisionChange = vm::onReviewDecisionChange,
                onReviewNoteChange = vm::onReviewNoteChange,
                onSubmitReviewClaim = { vm.submitReviewClaim() },
                onCheckPendingReviewResult = vm::checkPendingReviewResult,
                bottomBar = {
                    StaffBottomBar(
                        selectedTab = StaffTab.TRIPS,
                        onSelectTrips = { navController.popBackStack(STAFF_TRIPS_ROUTE, false) },
                        onSelectRequests = { navController.navigate(STAFF_REQUESTS_ROUTE) { launchSingleTop = true } },
                        onSelectFinance = {},
                        onSelectAccount = openStaffAccount,
                    )
                },
                onOpenChangeRequests = {
                    navController.navigate(STAFF_CHANGES_ROUTE) { launchSingleTop = true }
                },
                requestedSection = requestedFinanceSection,
                onConsumeRequestedSection = {
                    entry.savedStateHandle[KEY_FINANCE_SECTION] = null
                },
                refundState = refundState,
                onRefreshRefunds = refundVm::refresh,
                onSelectRefundTrip = refundVm::selectTrip,
                onSelectRefundStatus = refundVm::selectStatus,
                onResetRefundFilters = refundVm::resetFilters,
                onOpenRecordRefund = refundVm::openRecordRefundDialog,
                onDismissRecordRefund = refundVm::dismissRecordRefundDialog,
                onRefundAmountChange = refundVm::onAmountChange,
                onRefundMethodChange = refundVm::onMethodChange,
                onRefundRecipientNameChange = refundVm::onRecipientNameChange,
                onRefundRecipientAccountChange = refundVm::onRecipientAccountChange,
                onRefundReferenceChange = refundVm::onReferenceTextChange,
                onRefundPaidAtChange = refundVm::onPaidAtChange,
                onSubmitRecordRefund = { refundVm.submitRecordRefund() },
                onCheckPendingRefundResult = refundVm::checkPendingResult,
            )
        }

        composable(STAFF_CHANGES_ROUTE) { entry ->
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: StaffChangeRequestsViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val shouldRefreshChanges by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_STAFF_CHANGES, false)
                .collectAsStateWithLifecycle()

            LaunchedEffect(principal?.authSubject) {
                vm.clearForSessionChange()
                if (principal != null) {
                    vm.loadInitial()
                }
            }
            LaunchedEffect(shouldRefreshChanges, principal?.authSubject) {
                if (shouldRefreshChanges) {
                    entry.savedStateHandle[KEY_REFRESH_STAFF_CHANGES] = false
                    if (principal != null) {
                        vm.refresh()
                    }
                }
            }

            StaffChangeRequestsScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRefresh = vm::refresh,
                onSelectTrip = vm::selectTrip,
                onSelectKind = vm::selectKind,
                onSelectStatus = vm::selectStatus,
                onResetFilters = vm::resetFilters,
                onOpenDetail = { id ->
                    navController.navigate("staff/changes/${Uri.encode(id)}")
                },
                bottomBar = {
                    StaffBottomBar(
                        selectedTab = StaffTab.TRIPS,
                        onSelectTrips = { navController.popBackStack(STAFF_TRIPS_ROUTE, false) },
                        onSelectRequests = { navController.navigate(STAFF_REQUESTS_ROUTE) { launchSingleTop = true } },
                        onSelectFinance = {
                            if (!navController.popBackStack(STAFF_FINANCE_ROUTE, false)) {
                                navController.navigate(STAFF_FINANCE_ROUTE) { launchSingleTop = true }
                            }
                        },
                        onSelectAccount = openStaffAccount,
                    )
                },
            )
        }

        composable(
            route = STAFF_CHANGE_DETAIL_PATTERN,
            arguments = listOf(navArgument("changeRequestId") { type = NavType.StringType }),
        ) { entry ->
            val changeRequestId = entry.arguments?.getString("changeRequestId").orEmpty()
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: StaffChangeDetailViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()

            LaunchedEffect(changeRequestId, principal?.authSubject) {
                vm.clearForSessionChange()
                if (changeRequestId.isNotBlank() && principal != null) {
                    vm.load(changeRequestId)
                }
            }
            LaunchedEffect(state.notifyRefreshStaffChangesEvent, state.notifyRefreshStaffRefundsEvent) {
                if (state.notifyRefreshStaffChangesEvent || state.notifyRefreshStaffRefundsEvent) {
                    runCatching { navController.getBackStackEntry(STAFF_CHANGES_ROUTE) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_CHANGES, true)
                    runCatching { navController.getBackStackEntry(STAFF_FINANCE_ROUTE) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_REFUNDS, true)
                    runCatching { navController.getBackStackEntry(STAFF_TRIPS_ROUTE) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_TRIPS, true)
                    runCatching { navController.getBackStackEntry(STAFF_REQUESTS_ROUTE) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_STAFF_REQUESTS, true)
                    vm.consumeRefreshEvents()
                }
            }

            StaffChangeDetailScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRefresh = vm::refresh,
                onOpenCreateProposal = vm::openCreateProposalDialog,
                onDismissCreateProposal = vm::dismissCreateProposalDialog,
                onProposalFeeChange = vm::onProposalFeeChange,
                onProposalTermsChange = vm::onProposalTermsChange,
                onSelectReplacementCandidate = vm::onSelectReplacementCandidate,
                onReplacementBookingIdChange = vm::onReplacementBookingIdChange,
                onReplacementQuoteIdChange = vm::onReplacementQuoteIdChange,
                onSubmitCreateProposal = { vm.submitCreateProposal() },
                onOpenResolveCancel = vm::openResolveCancelDialog,
                onOpenResolveReschedule = vm::openResolveRescheduleDialog,
                onDismissResolveDialog = vm::dismissResolveDialog,
                onResolveReasonChange = vm::onResolveReasonChange,
                onConfirmResolveCancel = { vm.confirmResolveCancel() },
                onConfirmResolveReschedule = { vm.confirmResolveReschedule() },
                onOpenRejectDialog = vm::openRejectDialog,
                onDismissRejectDialog = vm::dismissRejectDialog,
                onRejectReasonChange = vm::onRejectReasonChange,
                onSubmitReject = { vm.submitReject() },
                onCheckPendingResult = vm::checkPendingResult,
            )
        }

        composable(STAFF_ACCOUNT_ROUTE) {
            val sessionObserver: SessionHeaderViewModel = hiltViewModel()
            val principal by sessionObserver.principal.collectAsStateWithLifecycle()
            val vm: ProfileViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()

            LaunchedEffect(principal?.authSubject) {
                if (principal != null) {
                    vm.loadProfile()
                }
            }

            Scaffold(
                bottomBar = {
                    StaffBottomBar(
                        selectedTab = StaffTab.ACCOUNT,
                        onSelectTrips = {
                            if (!navController.popBackStack(STAFF_TRIPS_ROUTE, false)) {
                                navController.navigate(STAFF_TRIPS_ROUTE) { launchSingleTop = true }
                            }
                        },
                        onSelectRequests = {
                            navController.navigate(STAFF_REQUESTS_ROUTE) { launchSingleTop = true }
                        },
                        onSelectFinance = {
                            navController.navigate(STAFF_FINANCE_ROUTE) { launchSingleTop = true }
                        },
                        onSelectAccount = {},
                    )
                },
            ) { padding ->
                Box(Modifier.padding(padding)) {
                    ProfileScreen(
                        state = state,
                        onRefresh = vm::loadProfile,
                        onDisplayNameChange = vm::onDisplayNameChange,
                        onPhoneChange = vm::onPhoneChange,
                        onSave = vm::saveProfile,
                        onSwitchToStaff = {},
                        onRequestLogout = vm::requestLogout,
                        onDismissLogout = vm::dismissLogoutDialog,
                        onConfirmLogout = vm::confirmLogout,
                        onLoggedOut = {
                            vm.consumeLoggedOut()
                            onLoggedOut()
                        },
                        showSwitchToStaffButton = false,
                    )
                }
            }
        }
    }
}
