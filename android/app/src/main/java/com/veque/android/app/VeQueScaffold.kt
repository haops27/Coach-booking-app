package com.veque.android.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class CustomerTab(val route: String, val label: String, val symbol: String) {
    TRIPS(ROUTE_TRIPS_SEARCH, "Tìm chuyến", "⌕"),
    PLANNING(ROUTE_PLANNING, "Kế hoạch", "◷"),
    MY_BOOKINGS(ROUTE_MY_BOOKINGS, "Chuyến tôi", "▤"),
    ACCOUNT(ROUTE_ACCOUNT, "Tài khoản", "◉"),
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
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                CustomerTab.entries.forEach { tab ->
                    val selected = currentRoute == tab.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        icon = { Text(tab.symbol, style = MaterialTheme.typography.titleMedium) },
                        label = {
                            Text(
                                text = tab.label,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box { content(padding) }
    }
}
