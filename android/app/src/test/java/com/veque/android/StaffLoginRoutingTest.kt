package com.veque.android

import com.veque.android.app.ROUTE_ACCOUNT
import com.veque.android.app.ROUTE_BOOKING_DETAIL_PATTERN
import com.veque.android.app.ROUTE_BOOKING_NEW_PATTERN
import com.veque.android.app.ROUTE_FOUNDATION
import com.veque.android.app.ROUTE_LOGIN_PATTERN
import com.veque.android.app.ROUTE_MY_BOOKINGS
import com.veque.android.app.ROUTE_REGISTER
import com.veque.android.app.ROUTE_STAFF_GRAPH
import com.veque.android.app.ROUTE_TRIPS_LIST_PATTERN
import com.veque.android.app.ROUTE_TRIPS_SEARCH
import com.veque.android.app.ROUTE_TRIP_DETAIL_PATTERN
import com.veque.android.app.isRouteAllowedForStaff
import com.veque.android.app.resolvePostLoginRoute
import com.veque.android.feature.staff_trips.STAFF_ACCOUNT_ROUTE
import com.veque.android.feature.staff_trips.STAFF_TRIPS_ROUTE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StaffLoginRoutingTest {
    @Test
    fun staffLoginAlwaysRedirectsToStaffGraphEvenWithCustomerRedirect() {
        assertEquals(ROUTE_STAFF_GRAPH, resolvePostLoginRoute(isStaff = true, redirect = null))
        assertEquals(ROUTE_STAFF_GRAPH, resolvePostLoginRoute(isStaff = true, redirect = ""))
        assertEquals(ROUTE_STAFF_GRAPH, resolvePostLoginRoute(isStaff = true, redirect = ROUTE_ACCOUNT))
        assertEquals(ROUTE_STAFF_GRAPH, resolvePostLoginRoute(isStaff = true, redirect = ROUTE_MY_BOOKINGS))
        assertEquals(ROUTE_STAFF_GRAPH, resolvePostLoginRoute(isStaff = true, redirect = "bookings/new/trip-1"))
    }

    @Test
    fun customerLoginRespectsRedirectOrDefaultsToAccount() {
        assertEquals(ROUTE_ACCOUNT, resolvePostLoginRoute(isStaff = false, redirect = null))
        assertEquals(ROUTE_ACCOUNT, resolvePostLoginRoute(isStaff = false, redirect = ""))
        assertEquals(ROUTE_MY_BOOKINGS, resolvePostLoginRoute(isStaff = false, redirect = ROUTE_MY_BOOKINGS))
        assertEquals("bookings/new/trip-1", resolvePostLoginRoute(isStaff = false, redirect = "bookings/new/trip-1"))
    }

    @Test
    fun staffSessionAllowsOnlyStaffAndHealthRoutes() {
        assertTrue(isRouteAllowedForStaff(null))
        assertTrue(isRouteAllowedForStaff(ROUTE_STAFF_GRAPH))
        assertTrue(isRouteAllowedForStaff(STAFF_TRIPS_ROUTE))
        assertTrue(isRouteAllowedForStaff(STAFF_ACCOUNT_ROUTE))
        assertTrue(isRouteAllowedForStaff("staff/changes"))
        assertTrue(isRouteAllowedForStaff("staff/requests"))
        assertTrue(isRouteAllowedForStaff("staff/finance"))
        assertTrue(isRouteAllowedForStaff(ROUTE_FOUNDATION))

        assertFalse(isRouteAllowedForStaff(ROUTE_TRIPS_SEARCH))
        assertFalse(isRouteAllowedForStaff(ROUTE_TRIPS_LIST_PATTERN))
        assertFalse(isRouteAllowedForStaff(ROUTE_TRIP_DETAIL_PATTERN))
        assertFalse(isRouteAllowedForStaff(ROUTE_MY_BOOKINGS))
        assertFalse(isRouteAllowedForStaff(ROUTE_BOOKING_NEW_PATTERN))
        assertFalse(isRouteAllowedForStaff(ROUTE_BOOKING_DETAIL_PATTERN))
        assertFalse(isRouteAllowedForStaff(ROUTE_ACCOUNT))
        assertFalse(isRouteAllowedForStaff(ROUTE_LOGIN_PATTERN))
        assertFalse(isRouteAllowedForStaff(ROUTE_REGISTER))
    }
}
