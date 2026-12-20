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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.veque.android.core.ui.BadgeTone
import com.veque.android.core.ui.EmptyState
import com.veque.android.core.ui.InfoBanner
import com.veque.android.core.ui.StatusBadge
import com.veque.android.feature.auth.LoginScreen
import com.veque.android.feature.auth.LoginViewModel
import com.veque.android.feature.auth.ProfileScreen
import com.veque.android.feature.auth.ProfileViewModel
import com.veque.android.feature.auth.RegisterScreen
import com.veque.android.feature.auth.RegisterViewModel
import com.veque.android.feature.auth.UserProfileDto

const val ROUTE_TRIPS_SEARCH = "trips/search"
const val ROUTE_PLANNING = "planning"
const val ROUTE_MY_BOOKINGS = "my-bookings"
const val ROUTE_ACCOUNT = "account/profile"
const val ROUTE_LOGIN_PATTERN = "auth/login?redirect={redirect}"
const val ROUTE_REGISTER = "auth/register"
const val ROUTE_STAFF_GRAPH = "staff"
const val ROUTE_FOUNDATION = "foundation"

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
            CustomerRoleScaffold(currentRoute, navigateTab) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text("VỀ QUÊ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text("Chuyến về quê,\nan tâm hơn.", style = MaterialTheme.typography.displaySmall)
                    StatusBadge(
                        label = if (principal == null) "Chế độ công khai" else "Xin chào, ${principal!!.displayName}",
                        tone = if (principal == null) BadgeTone.INFO else BadgeTone.SUCCESS,
                    )
                    EmptyState(
                        title = "Tìm chuyến công bố đang hoàn thiện (Chặng 1.2)",
                        description = "Chức năng tìm và xem chi tiết chuyến xe (U07) sẽ được ghép ngay sau khi hoàn tất Chặng 1.1. Hiện chưa hiển thị chuyến giả.",
                    )
                    if (principal == null) {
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
                    } else if (!profile?.staffAssignments.isNullOrEmpty()) {
                        Button(
                            onClick = { navController.navigate(ROUTE_STAFF_GRAPH) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text("Chuyển sang giao diện Nhà xe")
                        }
                    }
                    OutlinedButton(
                        onClick = { navController.navigate(ROUTE_FOUNDATION) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Kiểm tra kết nối máy chủ (/health)")
                    }
                    InfoBanner("Yêu cầu đặt chỗ chỉ trở thành vé khi được nhà xe xác nhận.")
                }
            }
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

        // Temporary placeholder matching CONTRACT.md §8 until Dev B plugs in StaffNavGraph.kt (Chặng 1.2).
        composable(ROUTE_STAFF_GRAPH) {
            StaffPlaceholderScreen(
                profile = profile,
                onBackToCustomer = { navController.popBackStack() },
            )
        }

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StaffPlaceholderScreen(
    profile: UserProfileDto?,
    onBackToCustomer: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Khu vực Nhà xe") },
                navigationIcon = {
                    TextButton(onClick = onBackToCustomer, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("‹ Khách")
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            EmptyState(
                title = "Danh sách chuyến Nhà xe (Chặng 1.2)",
                description = "Màn hình feature/staff_trips/ (Dev B) sẽ được gắn vào route này theo đúng hợp đồng NavGraphBuilder.staffNavGraph.",
            )
            profile?.staffAssignments?.forEach { assignment ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(assignment.operatorName, style = MaterialTheme.typography.titleMedium)
                        StatusBadge(label = assignment.scope, tone = BadgeTone.INFO)
                        val p = assignment.permissions
                        PermissionRow("Quản lý chuyến", p.canManageTrips)
                        PermissionRow("Duyệt & báo giá", p.canReview)
                        PermissionRow("Xác nhận chỗ", p.canConfirmSeats)
                        PermissionRow("Xác nhận thu tiền", p.canReceiveMoney)
                        PermissionRow("Ghi hoàn tiền", p.canRefund)
                        PermissionRow("Xử lý đổi/hủy", p.canProcessChanges)
                        PermissionRow("Cập nhật chuyến", p.canUpdateTrip)
                    }
                }
            }
            OutlinedButton(
                onClick = onBackToCustomer,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text("Chuyển về chế độ Hành khách")
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, allowed: Boolean) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        StatusBadge(
            label = if (allowed) "Có" else "Không",
            tone = if (allowed) BadgeTone.SUCCESS else BadgeTone.NEUTRAL,
        )
    }
}
