package com.veque.android.app

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.veque.android.core.ui.EmptyState
import com.veque.android.feature.auth.LoginScreen
import com.veque.android.feature.auth.LoginViewModel
import com.veque.android.feature.auth.ProfileScreen
import com.veque.android.feature.auth.ProfileViewModel
import com.veque.android.feature.auth.RegisterScreen
import com.veque.android.feature.auth.RegisterViewModel
import com.veque.android.feature.booking.BookingDetailScreen
import com.veque.android.feature.booking.BookingDetailViewModel
import com.veque.android.feature.booking.BookingFormScreen
import com.veque.android.feature.booking.BookingFormViewModel
import com.veque.android.feature.booking.MyBookingsScreen
import com.veque.android.feature.booking.MyBookingsViewModel
import com.veque.android.feature.change.ChangeRequestCreateScreen
import com.veque.android.feature.change.ChangeRequestCreateViewModel
import com.veque.android.feature.change.ChangeRequestDetailScreen
import com.veque.android.feature.change.ChangeRequestDetailViewModel
import com.veque.android.feature.staff_trips.STAFF_GRAPH_ROUTE
import com.veque.android.feature.staff_trips.staffNavGraph
import com.veque.android.feature.trips.TripDetailScreen
import com.veque.android.feature.trips.TripDetailViewModel
import com.veque.android.feature.trips.TripListScreen
import com.veque.android.feature.trips.TripListViewModel
import com.veque.android.feature.trips.TripSearchScreen
import com.veque.android.feature.trips.TripSearchViewModel

const val ROUTE_TRIPS_SEARCH = "trips/search"
const val ROUTE_TRIPS_LIST_PATTERN = "trips/list?originId={originId}&destinationId={destinationId}&date={date}"
const val ROUTE_TRIP_DETAIL_PATTERN = "trips/{tripId}"
const val ROUTE_MY_BOOKINGS = "my-bookings"
const val ROUTE_BOOKING_NEW_PATTERN = "bookings/new/{tripId}"
const val ROUTE_BOOKING_EDIT_PATTERN = "bookings/{bookingId}/edit"
const val ROUTE_BOOKING_DETAIL_PATTERN = "bookings/{bookingId}"
const val ROUTE_BOOKING_CHANGE_NEW_PATTERN = "bookings/{bookingId}/change/new"
const val ROUTE_BOOKING_CHANGE_DETAIL_PATTERN = "bookings/{bookingId}/change"
const val ROUTE_ACCOUNT = "account/profile"
const val ROUTE_LOGIN_PATTERN = "auth/login?redirect={redirect}"
const val ROUTE_REGISTER = "auth/register"
const val ROUTE_STAFF_GRAPH = STAFF_GRAPH_ROUTE
const val ROUTE_FOUNDATION = "foundation"

private const val KEY_REFRESH_BOOKING_DETAIL = "refresh_detail"
private const val KEY_REFRESH_BOOKINGS = "refresh_bookings"
private const val KEY_REFRESH_CHANGE_REQUESTS = "refresh_change_requests"

fun tripsListRoute(originId: String, destinationId: String, dateIso: String): String =
    "trips/list?originId=${Uri.encode(originId)}&destinationId=${Uri.encode(destinationId)}&date=${Uri.encode(dateIso)}"

fun tripDetailRoute(tripId: String): String = "trips/${Uri.encode(tripId)}"

fun bookingNewRoute(tripId: String): String = "bookings/new/${Uri.encode(tripId)}"

fun bookingEditRoute(bookingId: String): String = "bookings/${Uri.encode(bookingId)}/edit"

fun bookingDetailRoute(bookingId: String): String = "bookings/${Uri.encode(bookingId)}"

fun bookingChangeNewRoute(bookingId: String): String = "bookings/${Uri.encode(bookingId)}/change/new"

fun bookingChangeDetailRoute(bookingId: String): String = "bookings/${Uri.encode(bookingId)}/change"

fun loginRoute(redirect: String? = null): String =
    if (redirect.isNullOrBlank()) "auth/login?redirect=" else "auth/login?redirect=${Uri.encode(redirect)}"

internal fun resolvePostLoginRoute(isStaff: Boolean, redirect: String?): String =
    if (isStaff) ROUTE_STAFF_GRAPH else (redirect?.takeIf { it.isNotBlank() } ?: ROUTE_ACCOUNT)

internal fun isRouteAllowedForStaff(route: String?): Boolean {
    if (route == null) return true
    return route == ROUTE_STAFF_GRAPH ||
        route.startsWith("staff/") ||
        route == ROUTE_FOUNDATION
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val sessionObserver: SessionHeaderViewModel = hiltViewModel()
    val principal by sessionObserver.principal.collectAsStateWithLifecycle()
    val profile by sessionObserver.profile.collectAsStateWithLifecycle()
    val isStaffSession = principal != null && !profile?.staffAssignments.isNullOrEmpty()
    var lastRegisteredEmail by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(isStaffSession, currentRoute) {
        if (isStaffSession && !isRouteAllowedForStaff(currentRoute)) {
            navController.navigate(ROUTE_STAFF_GRAPH) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    val navigateTab: (CustomerTab) -> Unit = { tab ->
        if (tab == CustomerTab.TRIPS) {
            val popped = navController.popBackStack(ROUTE_TRIPS_SEARCH, inclusive = false)
            if (!popped) {
                navController.navigate(ROUTE_TRIPS_SEARCH) {
                    popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                    launchSingleTop = true
                }
            }
        } else {
            navController.navigate(tab.route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    NavHost(navController = navController, startDestination = ROUTE_TRIPS_SEARCH) {
        composable(ROUTE_TRIPS_SEARCH) {
            val vm: TripSearchViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            CustomerRoleScaffold(currentRoute, navigateTab) { padding ->
                TripSearchScreen(
                    state = state,
                    greetingBadge = principal?.let { "Xin chào, ${it.displayName}" },
                    isLoggedIn = principal != null,
                    hasStaffRole = !profile?.staffAssignments.isNullOrEmpty(),
                    onRetryLocations = vm::loadLocations,
                    onSelectOrigin = vm::selectOrigin,
                    onSelectDestination = vm::selectDestination,
                    onSwapRoute = vm::swapRoute,
                    onSelectDate = { vm.selectDate(it) },
                    onSearchClick = {
                        vm.validateForSearch()?.let { (originId, destinationId, dateIso) ->
                            navController.navigate(tripsListRoute(originId, destinationId, dateIso))
                        }
                    },
                    onQuickLogin = { navController.navigate(loginRoute(ROUTE_ACCOUNT)) },
                    onQuickRegister = { navController.navigate(ROUTE_REGISTER) },
                    onSwitchToStaff = { navController.navigate(ROUTE_STAFF_GRAPH) },
                    modifier = Modifier.padding(padding),
                )
            }
        }

        composable(
            route = ROUTE_TRIPS_LIST_PATTERN,
            arguments = listOf(
                navArgument("originId") { type = NavType.StringType; defaultValue = "" },
                navArgument("destinationId") { type = NavType.StringType; defaultValue = "" },
                navArgument("date") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            val originId = entry.arguments?.getString("originId").orEmpty()
            val destinationId = entry.arguments?.getString("destinationId").orEmpty()
            val dateIso = entry.arguments?.getString("date").orEmpty()
            val vm: TripListViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(originId, destinationId, dateIso) {
                if (originId.isNotBlank() && destinationId.isNotBlank() && dateIso.isNotBlank()) {
                    vm.search(originId, destinationId, dateIso)
                }
            }
            TripListScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRetry = { vm.search(originId, destinationId, dateIso) },
                onOpenTrip = { tripId -> navController.navigate(tripDetailRoute(tripId)) },
            )
        }

        composable(
            route = ROUTE_TRIP_DETAIL_PATTERN,
            arguments = listOf(navArgument("tripId") { type = NavType.StringType }),
        ) { entry ->
            val tripId = entry.arguments?.getString("tripId").orEmpty()
            val vm: TripDetailViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(tripId) {
                if (tripId.isNotBlank()) vm.load(tripId)
            }
            TripDetailScreen(
                state = state,
                isLoggedIn = principal != null,
                onBack = { navController.popBackStack() },
                onRetry = { if (tripId.isNotBlank()) vm.load(tripId) },
                onRequestBookingClick = {
                    val target = bookingNewRoute(tripId)
                    if (principal == null) {
                        navController.navigate(loginRoute(target))
                    } else {
                        navController.navigate(target)
                    }
                },
            )
        }

        composable(ROUTE_MY_BOOKINGS) { entry ->
            val vm: MyBookingsViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val shouldRefreshBookings by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_BOOKINGS, false)
                .collectAsStateWithLifecycle()
            LaunchedEffect(principal?.authSubject) {
                vm.clearForSessionChange()
                if (principal != null) {
                    vm.load()
                }
            }
            LaunchedEffect(shouldRefreshBookings, principal?.authSubject) {
                if (shouldRefreshBookings) {
                    entry.savedStateHandle[KEY_REFRESH_BOOKINGS] = false
                    if (principal != null) {
                        vm.refresh()
                    }
                }
            }
            CustomerRoleScaffold(currentRoute, navigateTab) { padding ->
                MyBookingsScreen(
                    state = state,
                    isLoggedIn = principal != null,
                    onSelectBucket = vm::selectBucket,
                    onRefresh = vm::refresh,
                    onReconcilePending = vm::reconcileOperation,
                    onOpenBooking = { bookingId ->
                        navController.navigate(bookingDetailRoute(bookingId))
                    },
                    onConsumeOpenBookingEvent = vm::consumeOpenBookingEvent,
                    onExploreTrips = { navigateTab(CustomerTab.TRIPS) },
                    onLoginClick = { navController.navigate(loginRoute(ROUTE_MY_BOOKINGS)) },
                    modifier = Modifier.padding(padding),
                )
            }
        }

        composable(
            route = ROUTE_BOOKING_NEW_PATTERN,
            arguments = listOf(navArgument("tripId") { type = NavType.StringType }),
        ) { entry ->
            val tripId = entry.arguments?.getString("tripId").orEmpty()
            val vm: BookingFormViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(tripId) {
                if (tripId.isNotBlank()) vm.initCreate(tripId)
            }
            BookingFormScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRetryLoad = vm::retryLoad,
                onSelectPickup = vm::selectPickupStop,
                onSelectDropoff = vm::selectDropoffStop,
                onContactNameChange = vm::onContactNameChange,
                onContactPhoneChange = vm::onContactPhoneChange,
                onDecrementSeats = vm::decrementSeatCount,
                onIncrementSeats = vm::incrementSeatCount,
                onAddPassenger = vm::addPassenger,
                onRemovePassenger = vm::removePassenger,
                onPassengerNameChange = vm::updatePassengerName,
                onPassengerAgeBandChange = vm::updatePassengerAgeBand,
                onPassengerIsBookerChange = vm::updatePassengerIsBooker,
                onToggleNoLuggage = vm::setNoLuggage,
                onAddLuggageItem = vm::addLuggageItem,
                onRemoveLuggageItem = vm::removeLuggageItem,
                onLuggagePiecesChange = vm::updateLuggagePieces,
                onLuggageDescriptionChange = vm::updateLuggageDescription,
                onProceedToReview = { vm.proceedToReview() },
                onBackToStep1 = vm::backToEditStep,
                onSubmit = vm::submit,
                onCheckPendingResult = vm::checkPendingResult,
                onNavigateToBooking = {
                    runCatching { navController.getBackStackEntry(ROUTE_MY_BOOKINGS) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_BOOKINGS, true)
                    navController.navigate(ROUTE_MY_BOOKINGS) {
                        popUpTo(navController.graph.findStartDestination().id) { inclusive = false }
                        launchSingleTop = true
                    }
                },
                onConsumeNavigation = vm::consumeNavigationEvent,
            )
        }

        composable(
            route = ROUTE_BOOKING_EDIT_PATTERN,
            arguments = listOf(navArgument("bookingId") { type = NavType.StringType }),
        ) { entry ->
            val bookingId = entry.arguments?.getString("bookingId").orEmpty()
            val vm: BookingFormViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            LaunchedEffect(bookingId) {
                if (bookingId.isNotBlank()) vm.initEdit(bookingId)
            }
            BookingFormScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRetryLoad = vm::retryLoad,
                onSelectPickup = vm::selectPickupStop,
                onSelectDropoff = vm::selectDropoffStop,
                onContactNameChange = vm::onContactNameChange,
                onContactPhoneChange = vm::onContactPhoneChange,
                onDecrementSeats = vm::decrementSeatCount,
                onIncrementSeats = vm::incrementSeatCount,
                onAddPassenger = vm::addPassenger,
                onRemovePassenger = vm::removePassenger,
                onPassengerNameChange = vm::updatePassengerName,
                onPassengerAgeBandChange = vm::updatePassengerAgeBand,
                onPassengerIsBookerChange = vm::updatePassengerIsBooker,
                onToggleNoLuggage = vm::setNoLuggage,
                onAddLuggageItem = vm::addLuggageItem,
                onRemoveLuggageItem = vm::removeLuggageItem,
                onLuggagePiecesChange = vm::updateLuggagePieces,
                onLuggageDescriptionChange = vm::updateLuggageDescription,
                onProceedToReview = { vm.proceedToReview() },
                onBackToStep1 = vm::backToEditStep,
                onSubmit = vm::submit,
                onCheckPendingResult = vm::checkPendingResult,
                onNavigateToBooking = {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_BOOKING_DETAIL, true)
                    navController.popBackStack()
                },
                onConsumeNavigation = vm::consumeNavigationEvent,
            )
        }

        composable(
            route = ROUTE_BOOKING_DETAIL_PATTERN,
            arguments = listOf(navArgument("bookingId") { type = NavType.StringType }),
        ) { entry ->
            val bookingId = entry.arguments?.getString("bookingId").orEmpty()
            val vm: BookingDetailViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val shouldRefresh by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_BOOKING_DETAIL, false)
                .collectAsStateWithLifecycle()

            LaunchedEffect(bookingId, principal?.authSubject) {
                vm.clearForSessionChange()
                if (bookingId.isNotBlank() && principal != null) {
                    vm.load(bookingId)
                }
            }
            LaunchedEffect(shouldRefresh) {
                if (shouldRefresh && bookingId.isNotBlank() && principal != null) {
                    entry.savedStateHandle[KEY_REFRESH_BOOKING_DETAIL] = false
                    vm.load(bookingId)
                }
            }
            LaunchedEffect(state.notifyRefreshBookingsEvent) {
                if (state.notifyRefreshBookingsEvent) {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_BOOKINGS, true)
                    vm.consumeRefreshBookingsEvent()
                }
            }
            BookingDetailScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRefresh = vm::refresh,
                onEditBooking = { id -> navController.navigate(bookingEditRoute(id)) },
                onOpenAcceptDialog = vm::openAcceptDialog,
                onDismissAcceptDialog = vm::dismissAcceptDialog,
                onConfirmAcceptQuote = vm::confirmAcceptQuote,
                onOpenRequestEditDialog = vm::openRequestEditDialog,
                onDismissRequestEditDialog = vm::dismissRequestEditDialog,
                onRequestEditNoteChange = vm::onRequestEditNoteChange,
                onSubmitRequestQuoteEdit = { vm.submitRequestQuoteEdit() },
                onToggleQuoteHistory = vm::toggleQuoteHistory,
                onCheckPendingResult = vm::checkPendingResult,
                onOpenPaymentClaimDialog = vm::openPaymentClaimDialog,
                onDismissPaymentClaimDialog = vm::dismissPaymentClaimDialog,
                onRetryLoadPayments = vm::retryLoadPayments,
                onPaymentClaimAmountChange = vm::onPaymentClaimAmountChange,
                onPaymentClaimPaidAtChange = vm::onPaymentClaimPaidAtChange,
                onPaymentClaimReferenceChange = vm::onPaymentClaimReferenceChange,
                onSubmitPaymentClaim = { vm.submitPaymentClaim() },
                onCheckPendingPaymentClaim = vm::checkPendingPaymentClaim,
                onCreateChangeRequest = { id -> navController.navigate(bookingChangeNewRoute(id)) },
                onOpenChangeRequestDetail = { id -> navController.navigate(bookingChangeDetailRoute(id)) },
                onOpenCancelDialog = vm::openCancelDialog,
                onDismissCancelDialog = vm::dismissCancelDialog,
                onCancelReasonChange = vm::onCancelReasonChange,
                onSubmitCancelBooking = { vm.submitCancelBooking() },
                onCheckPendingCancelResult = vm::checkPendingCancelResult,
            )
        }

        composable(
            route = ROUTE_BOOKING_CHANGE_NEW_PATTERN,
            arguments = listOf(navArgument("bookingId") { type = NavType.StringType }),
        ) { entry ->
            val bookingId = entry.arguments?.getString("bookingId").orEmpty()
            val vm: ChangeRequestCreateViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()

            LaunchedEffect(bookingId, principal?.authSubject) {
                vm.clearForSessionChange()
                if (bookingId.isNotBlank() && principal != null) {
                    vm.load(bookingId)
                }
            }

            ChangeRequestCreateScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRetryLoad = vm::retryLoad,
                onOpenExistingChangeRequest = {
                    navController.navigate(bookingChangeDetailRoute(bookingId)) {
                        popUpTo(ROUTE_BOOKING_CHANGE_NEW_PATTERN) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onSelectKind = vm::selectKind,
                onReasonChange = vm::onReasonChange,
                onSelectCandidateDate = vm::selectCandidateDate,
                onRetryCandidates = vm::loadCandidateTrips,
                onSelectRequestedTrip = vm::selectRequestedTrip,
                onSubmit = { vm.submit() },
                onCheckPendingResult = vm::checkPendingResult,
                onCreated = {
                    runCatching { navController.getBackStackEntry(ROUTE_BOOKING_DETAIL_PATTERN) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_BOOKING_DETAIL, true)
                    runCatching { navController.getBackStackEntry(ROUTE_MY_BOOKINGS) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_BOOKINGS, true)
                    runCatching { navController.getBackStackEntry(ROUTE_BOOKING_CHANGE_DETAIL_PATTERN) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_CHANGE_REQUESTS, true)
                    navController.navigate(bookingChangeDetailRoute(bookingId)) {
                        popUpTo(ROUTE_BOOKING_CHANGE_NEW_PATTERN) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                onConsumeCreatedEvent = vm::consumeCreatedEvent,
            )
        }

        composable(
            route = ROUTE_BOOKING_CHANGE_DETAIL_PATTERN,
            arguments = listOf(navArgument("bookingId") { type = NavType.StringType }),
        ) { entry ->
            val bookingId = entry.arguments?.getString("bookingId").orEmpty()
            val vm: ChangeRequestDetailViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            val shouldRefreshChangeRequests by entry.savedStateHandle
                .getStateFlow(KEY_REFRESH_CHANGE_REQUESTS, false)
                .collectAsStateWithLifecycle()

            LaunchedEffect(bookingId, principal?.authSubject) {
                vm.clearForSessionChange()
                if (bookingId.isNotBlank() && principal != null) {
                    vm.load(bookingId)
                }
            }
            LaunchedEffect(shouldRefreshChangeRequests, principal?.authSubject) {
                if (shouldRefreshChangeRequests) {
                    entry.savedStateHandle[KEY_REFRESH_CHANGE_REQUESTS] = false
                    if (bookingId.isNotBlank() && principal != null) {
                        vm.refresh()
                    }
                }
            }
            LaunchedEffect(state.notifyRefreshBookingsEvent, state.notifyRefreshChangeRequestsEvent) {
                if (state.notifyRefreshBookingsEvent || state.notifyRefreshChangeRequestsEvent) {
                    runCatching { navController.getBackStackEntry(ROUTE_BOOKING_DETAIL_PATTERN) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_BOOKING_DETAIL, true)
                    runCatching { navController.getBackStackEntry(ROUTE_MY_BOOKINGS) }
                        .getOrNull()
                        ?.savedStateHandle
                        ?.set(KEY_REFRESH_BOOKINGS, true)
                    vm.consumeRefreshEvents()
                }
            }

            ChangeRequestDetailScreen(
                state = state,
                onBack = { navController.popBackStack() },
                onRefresh = vm::refresh,
                onCreateNewRequest = { navController.navigate(bookingChangeNewRoute(bookingId)) },
                onOpenRespondDialog = vm::openRespondDialog,
                onDismissRespondDialog = vm::dismissRespondDialog,
                onRespondNoteChange = vm::onRespondNoteChange,
                onSubmitRespondDialog = { vm.submitRespondDialog() },
                onCheckPendingResult = vm::checkPendingResult,
            )
        }

        composable(ROUTE_ACCOUNT) {
            CustomerRoleScaffold(currentRoute, navigateTab) { padding ->
                if (principal == null) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("Tài khoản", style = MaterialTheme.typography.headlineLarge)
                        EmptyState(
                            title = "Bạn chưa đăng nhập",
                            description = "Đăng nhập để xem và chỉnh sửa hồ sơ cá nhân, quản lý yêu cầu đặt chỗ hoặc truy cập vai trò Nhà xe nếu được cấp quyền.",
                        )
                        Button(
                            onClick = { navController.navigate(loginRoute(ROUTE_ACCOUNT)) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Đăng nhập")
                        }
                        OutlinedButton(
                            onClick = { navController.navigate(ROUTE_REGISTER) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Đăng ký tài khoản khách")
                        }
                    }
                } else {
                    val vm: ProfileViewModel = hiltViewModel()
                    val state by vm.state.collectAsStateWithLifecycle()
                    LaunchedEffect(principal?.authSubject) {
                        vm.loadProfile()
                    }
                    androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
                        ProfileScreen(
                            state = state,
                            onRefresh = vm::loadProfile,
                            onDisplayNameChange = vm::onDisplayNameChange,
                            onPhoneChange = vm::onPhoneChange,
                            onSave = vm::saveProfile,
                            onSwitchToStaff = { navController.navigate(ROUTE_STAFF_GRAPH) },
                            onRequestLogout = vm::requestLogout,
                            onDismissLogout = vm::dismissLogoutDialog,
                            onConfirmLogout = vm::confirmLogout,
                            onLoggedOut = {
                                vm.consumeLoggedOut()
                                navController.navigate(ROUTE_TRIPS_SEARCH) {
                                    popUpTo(0) { inclusive = true }
                                }
                            },
                        )
                    }
                }
            }
        }

        composable(
            route = ROUTE_LOGIN_PATTERN,
            arguments = listOf(navArgument("redirect") { type = NavType.StringType; defaultValue = "" }),
        ) { entry ->
            val redirect = entry.arguments?.getString("redirect")?.takeIf { it.isNotBlank() }
            val vm: LoginViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            LoginScreen(
                state = state,
                registeredBannerEmail = lastRegisteredEmail,
                onEmailChange = vm::onEmailChange,
                onPasswordChange = vm::onPasswordChange,
                onSubmit = vm::submit,
                onNavigateRegister = { navController.navigate(ROUTE_REGISTER) },
                onBack = { navController.popBackStack() },
                onLoginSuccess = { isStaff ->
                    lastRegisteredEmail = null
                    vm.consumeSuccess()
                    val target = resolvePostLoginRoute(isStaff = isStaff, redirect = redirect)
                    if (isStaff) {
                        val activeRoute = navController.currentDestination?.route
                        if (activeRoute != ROUTE_STAFF_GRAPH && activeRoute?.startsWith("staff/") != true) {
                            navController.navigate(target) {
                                popUpTo(0) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    } else {
                        navController.navigate(target) {
                            popUpTo(ROUTE_LOGIN_PATTERN) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                },
            )
        }

        composable(ROUTE_REGISTER) {
            val vm: RegisterViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            RegisterScreen(
                state = state,
                onEmailChange = vm::onEmailChange,
                onDisplayNameChange = vm::onDisplayNameChange,
                onPhoneChange = vm::onPhoneChange,
                onPasswordChange = vm::onPasswordChange,
                onConfirmPasswordChange = vm::onConfirmPasswordChange,
                onSubmit = vm::submit,
                onNavigateLogin = { navController.popBackStack() },
                onBack = { navController.popBackStack() },
                onRegistered = { email ->
                    lastRegisteredEmail = email
                    vm.consumeRegistered()
                    navController.navigate(loginRoute(ROUTE_ACCOUNT)) {
                        popUpTo(ROUTE_REGISTER) { inclusive = true }
                    }
                },
            )
        }

        staffNavGraph(
            navController = navController,
            onLoggedOut = {
                navController.navigate(ROUTE_TRIPS_SEARCH) {
                    popUpTo(0) { inclusive = true }
                }
            },
        )

        composable(ROUTE_FOUNDATION) {
            val model: HealthViewModel = hiltViewModel()
            val state by model.state.collectAsStateWithLifecycle()
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Kiểm tra kết nối") },
                        navigationIcon = {
                            TextButton(onClick = { navController.popBackStack() }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("‹ Quay lại")
                            }
                        },
                    )
                },
            ) { padding ->
                androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
                    FoundationScreen(state, model::check)
                }
            }
        }
    }
}
