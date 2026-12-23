package com.veque.android

import com.veque.android.app.CustomerTab
import com.veque.android.app.ROUTE_ACCOUNT
import com.veque.android.app.ROUTE_MY_BOOKINGS
import com.veque.android.app.ROUTE_TRIPS_SEARCH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CustomerTabNavigationTest {
    @Test
    fun customerBottomBarHasExactlyThreeActiveTabsWithoutPlanningPlaceholder() {
        val tabs = CustomerTab.entries
        assertEquals(3, tabs.size)
        assertEquals(
            listOf(CustomerTab.TRIPS, CustomerTab.MY_BOOKINGS, CustomerTab.ACCOUNT),
            tabs,
        )
        assertEquals(
            listOf("Tìm chuyến", "Chuyến của tôi", "Tài khoản"),
            tabs.map { it.label },
        )
        assertEquals(
            listOf(ROUTE_TRIPS_SEARCH, ROUTE_MY_BOOKINGS, ROUTE_ACCOUNT),
            tabs.map { it.route },
        )
        assertFalse(tabs.any { it.name.contains("PLANNING", ignoreCase = true) })
        assertFalse(tabs.any { it.label.contains("Kế hoạch", ignoreCase = true) })
        assertFalse(tabs.any { it.route.contains("planning", ignoreCase = true) })
    }
}
