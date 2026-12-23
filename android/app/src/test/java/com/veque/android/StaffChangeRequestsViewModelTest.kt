package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.feature.staff_changes.FakeStaffChangeGateway
import com.veque.android.feature.staff_changes.StaffChangeRequestsViewModel
import com.veque.android.feature.staff_trips.StaffTripDetailDto
import com.veque.android.feature.staff_trips.StaffTripGateway
import com.veque.android.feature.staff_trips.StaffTripSummaryDto
import com.veque.android.feature.staff_trips.StaffTripsResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StaffChangeRequestsViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun filtersByTripStatusAndKindAndResetsFilters() = runTest {
        val changeGw = FakeStaffChangeGateway()
        changeGw.items.addAll(
            listOf(
                FakeStaffChangeGateway.sampleItem("cr-1", tripId = "trip-1", kind = "CANCEL", status = "PENDING"),
                FakeStaffChangeGateway.sampleItem("cr-2", tripId = "trip-1", kind = "CHANGE", status = "WAITING_CUSTOMER"),
                FakeStaffChangeGateway.sampleItem("cr-3", tripId = "trip-2", kind = "OPERATOR_CANCEL", status = "ACCEPTED"),
            ),
        )
        val tripGw = object : StaffTripGateway {
            override suspend fun listTrips(status: String?): ApiResult<StaffTripsResponse> = ApiResult.Success(
                StaffTripsResponse(
                    fetchedAt = "2026-12-23T12:00:00Z",
                    items = listOf(
                        StaffTripSummaryDto("trip-1", "DEMO-1", "op-a", "Nhà xe A", "HCM", "NA", "2027-02-02T01:00:00Z", null, 500_000L, 36, 10, 26, "OPEN", 1, "ALL_TRIPS"),
                        StaffTripSummaryDto("trip-2", "DEMO-2", "op-a", "Nhà xe A", "HCM", "TH", "2027-02-03T01:00:00Z", null, 500_000L, 36, 5, 31, "CANCELLED", 2, "ALL_TRIPS"),
                    ),
                ),
            )
            override suspend fun getTripDetail(tripId: String): ApiResult<StaffTripDetailDto> =
                ApiResult.Failure(AppError.NotFound("not used"))
        }

        val vm = StaffChangeRequestsViewModel(changeGw, tripGw)
        vm.loadInitial()
        advanceUntilIdle()

        assertEquals(2, vm.state.value.trips.size)
        assertEquals(3, vm.state.value.items.size)

        vm.selectTrip("trip-1")
        advanceUntilIdle()
        assertEquals(listOf("cr-1", "cr-2"), vm.state.value.items.map { it.changeRequestId })

        vm.selectKind("CHANGE")
        advanceUntilIdle()
        assertEquals(listOf("cr-2"), vm.state.value.items.map { it.changeRequestId })

        vm.selectStatus("PENDING")
        advanceUntilIdle()
        assertTrue(vm.state.value.items.isEmpty())

        vm.resetFilters()
        advanceUntilIdle()
        assertFalse(vm.state.value.hasActiveFilter)
        assertEquals(3, vm.state.value.items.size)
    }

    @Test
    fun wipesRamOnForbiddenAndClearForSessionChangeAt13() = runTest {
        val changeGw = FakeStaffChangeGateway()
        changeGw.items.add(FakeStaffChangeGateway.sampleItem("cr-1"))
        val vm = StaffChangeRequestsViewModel(changeGw)

        vm.loadInitial()
        advanceUntilIdle()
        assertEquals(1, vm.state.value.items.size)

        // 403 FORBIDDEN wipes items & flags permissionRevoked
        changeGw.nextListError = AppError.Forbidden("Quyền nhân viên đã bị thu hồi.")
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.state.value.permissionRevoked)
        assertTrue(vm.state.value.items.isEmpty())

        // Session change resets state cleanly
        vm.clearForSessionChange()
        assertFalse(vm.state.value.permissionRevoked)
        assertNull(vm.state.value.error)
        assertTrue(vm.state.value.items.isEmpty())
    }
}
