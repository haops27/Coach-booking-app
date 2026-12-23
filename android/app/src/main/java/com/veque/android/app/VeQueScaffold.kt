package com.veque.android.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import com.veque.android.core.ui.VeQueBottomNavBar
import com.veque.android.core.ui.VeQueBottomNavItem

enum class CustomerTab(val route: String, val label: String, val symbol: String) {
    TRIPS(ROUTE_TRIPS_SEARCH, "Tìm chuyến", "🔍"),
    MY_BOOKINGS(ROUTE_MY_BOOKINGS, "Chuyến của tôi", "🎫"),
    ACCOUNT(ROUTE_ACCOUNT, "Tài khoản", "👤"),
}

@Composable
fun CustomerRoleScaffold(
    currentRoute: String?,
    onSelectTab: (CustomerTab) -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            VeQueBottomNavBar(
                items = CustomerTab.entries.map { tab ->
                    VeQueBottomNavItem(
                        symbol = tab.symbol,
                        label = tab.label,
                        selected = currentRoute == tab.route,
                        onClick = { onSelectTab(tab) },
                    )
                },
            )
        },
    ) { padding ->
        Box { content(padding) }
    }
}
