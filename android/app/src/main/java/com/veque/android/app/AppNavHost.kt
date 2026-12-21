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
const val ROUTE_PLANNING = "planning"
const val ROUTE_MY_BOOKINGS = "my-bookings"
const val ROUTE_ACCOUNT = "account/profile"
const val ROUTE_LOGIN_PATTERN = "auth/login?redirect={redirect}"
const val ROUTE_REGISTER = "auth/register"
const val ROUTE_STAFF_GRAPH = STAFF_GRAPH_ROUTE
const val ROUTE_FOUNDATION = "foundation"

fun tripsListRoute(originId: String, destinationId: String, dateIso: String): String =
    "trips/list?originId=${Uri.encode(originId)}&destinationId=${Uri.encode(destinationId)}&date=${Uri.encode(dateIso)}"

fun tripDetailRoute(tripId: String): String = "trips/${Uri.encode(tripId)}"

fun loginRoute(redirect: String? = null): String =
    if (redirect.isNullOrBlank()) "auth/login?redirect=" else "auth/login?redirect=${Uri.encode(redirect)}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val sessionObserver: SessionHeaderViewModel = hiltViewModel()
    val principal by sessionObserver.principal.collectAsStateWithLifecycle()
    val profile by sessionObserver.profile.collectAsStateWithLifecycle()
    var lastRegisteredEmail by remember { mutableStateOf<String?>(null) }

    val navigateTab: (CustomerTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    NavHost(navController = navController, startDestination = ROUTE_TRIPS_SEARCH) {
        composable(ROUTE_TRIPS_SEARCH) {
            val vm: TripSearchViewModel = hiltViewModel()
            val state by vm.state.collectAsStateWithLifecycle()
            CustomerRoleScaffold(currentRoute, navigateTab) { padding ->
                TripSearchScreen(
                    state = state,
                    greetingBadge = if (principal == null) "Chế độ công khai" else "Xin chào, ${principal!!.displayName}",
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
                    onOpenHealthCheck = { navController.navigate(ROUTE_FOUNDATION) },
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
                    if (principal == null) {
                        navController.navigate(loginRoute(tripDetailRoute(tripId)))
                    }
                },
            )
        }

        composable(ROUTE_PLANNING) {
            CustomerRoleScaffold(currentRoute, navigateTab) { padding ->
                PlaceholderTabScreen(
                    title = "Kế hoạch & Nhóm",
                    subtitle = "Đang xây dựng (Phase 4)",
                    description = "Lưu kế hoạch chưa biết ngày và tham gia nhóm cùng quê sẽ mở ở Phase 4. Kế hoạch và nhóm không giữ chỗ.",
                    modifier = Modifier.padding(padding),
                )
            }
        }

        composable(ROUTE_MY_BOOKINGS) {
            CustomerRoleScaffold(currentRoute, navigateTab) { padding ->
                PlaceholderTabScreen(
                    title = "Chuyến của tôi",
                    subtitle = "Đang xây dựng (Phase 2–3)",
                    description = "Danh sách yêu cầu, báo giá và chỗ đã xác nhận sẽ mở ở Phase 2–3. Hiện chưa giả lập vé.",
                    modifier = Modifier.padding(padding),
                )
            }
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
                        OutlinedButton(
                            onClick = { navController.navigate(ROUTE_FOUNDATION) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Kiểm tra kết nối máy chủ (/health)")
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
                            onOpenHealthCheck = { navController.navigate(ROUTE_FOUNDATION) },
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
                onLoginSuccess = {
                    lastRegisteredEmail = null
                    vm.consumeSuccess()
                    val target = redirect ?: ROUTE_ACCOUNT
                    navController.navigate(target) {
                        popUpTo(ROUTE_LOGIN_PATTERN) { inclusive = true }
                        launchSingleTop = true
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
            onSwitchToCustomerMode = {
                val popped = navController.popBackStack(ROUTE_TRIPS_SEARCH, false)
                if (!popped) {
                    navController.navigate(ROUTE_TRIPS_SEARCH) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            },
            onOpenAccount = {
                navController.navigate(ROUTE_ACCOUNT) { launchSingleTop = true }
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

@Composable
private fun PlaceholderTabScreen(
    title: String,
    subtitle: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineLarge)
        EmptyState(title = subtitle, description = description)
    }
}
