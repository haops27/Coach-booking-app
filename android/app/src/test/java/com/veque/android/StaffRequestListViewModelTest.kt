package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.feature.staff_requests.CreateQuoteRequest
import com.veque.android.feature.staff_requests.StaffBookingDetailDto
import com.veque.android.feature.staff_requests.StaffBookingSummaryDto
import com.veque.android.feature.staff_requests.StaffBookingsResponse
import com.veque.android.feature.staff_requests.StaffRequestGateway
import com.veque.android.feature.staff_requests.StaffRequestListViewModel
import com.veque.android.feature.staff_requests.StaffStatusFilter
import com.veque.android.feature.staff_requests.SubmitReviewRequest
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

/** Test-only fake located strictly in src/test/ so Phase2DataModule stays bound to StaffRequestRepository. */
internal class FakeStaffRequestGateway : StaffRequestGateway {
    var simulatedError: AppError? = null
    var lastRequestedTripId: String? = null
    var lastRequestedStatus: String? = null
    var lastRequestedQuery: String? = null

    var seededBookings: List<StaffBookingSummaryDto> = listOf(
        StaffBookingSummaryDto(
            bookingId = "b-1",
            code = "VQ-20270202-A1",
            status = "PENDING_REVIEW",
            luggageStatus = "PENDING",
            quoteStatus = "NONE",
            rowVersion = 1,
            tripId = "trip-1",
            tripCode = "DEMO-TRIP-1",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            seatCount = 2,
            passengerCount = 3,
            luggagePieceCount = 3,
            updatedAt = "2026-12-22T03:00:00Z",
        ),
        StaffBookingSummaryDto(
            bookingId = "b-2",
            code = "VQ-20270202-B2",
            status = "REJECTED",
            luggageStatus = "REJECTED",
            quoteStatus = "WITHDRAWN",
            rowVersion = 2,
            tripId = "trip-1",
            tripCode = "DEMO-TRIP-1",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Trần Văn Nam",
            contactPhone = "0988112233",
            seatCount = 1,
            passengerCount = 1,
            luggagePieceCount = 2,
            updatedAt = "2026-12-22T03:10:00Z",
        ),
        StaffBookingSummaryDto(
            bookingId = "b-3",
            code = "VQ-20270204-C3",
            status = "CANCELLED",
            luggageStatus = "NO_LUGGAGE",
            quoteStatus = "WITHDRAWN",
            rowVersion = 3,
            tripId = "trip-3",
            tripCode = "DEMO-TRIP-3",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-04T01:00:00Z",
            contactName = "Lê Thị Hoa",
            contactPhone = "0905123456",
            seatCount = 1,
            passengerCount = 2,
            luggagePieceCount = 0,
            updatedAt = "2026-12-22T03:20:00Z",
        ),
    )

    override suspend fun listBookings(
        tripId: String?,
        status: String?,
        query: String?,
    ): ApiResult<StaffBookingsResponse> {
        lastRequestedTripId = tripId
        lastRequestedStatus = status
        lastRequestedQuery = query
        simulatedError?.let { return ApiResult.Failure(it) }

        val q = query?.trim()?.lowercase().orEmpty()
        val matched = seededBookings.filter { item ->
            (tripId == null || item.tripId == tripId) &&
                (status == null || item.status == status) &&
                (q.isEmpty() ||
                    item.code.lowercase().contains(q) ||
                    item.contactName.lowercase().contains(q) ||
                    item.contactPhone.contains(q))
        }
        return ApiResult.Success(
            StaffBookingsResponse(fetchedAt = "2026-12-22T03:30:00Z", items = matched),
        )
    }

    override suspend fun getBookingDetail(bookingId: String): ApiResult<StaffBookingDetailDto> =
        ApiResult.Failure(AppError.NotFound("Not configured"))

    override suspend fun submitReview(
        bookingId: String,
        request: SubmitReviewRequest,
    ): OperationOutcome<StaffBookingDetailDto> =
        OperationOutcome.Failed(AppError.ServerFailure("Not configured"), "key-1")

    override suspend fun createQuote(
        bookingId: String,
        request: CreateQuoteRequest,
    ): OperationOutcome<StaffBookingDetailDto> =
        OperationOutcome.Failed(AppError.ServerFailure("Not configured"), "key-2")
}

private class StubStaffTripGateway : StaffTripGateway {
    var simulatedError: AppError? = null
    var trips: List<StaffTripSummaryDto> = listOf(
        StaffTripSummaryDto(
            tripId = "trip-1",
            code = "DEMO-TRIP-1",
            operatorId = "op-1",
            operatorName = "Nhà xe A",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            baseFareVnd = 100_000L,
            sellableCapacity = 40,
            confirmedSeats = 12,
            availableSeats = 28,
            status = "OPEN",
            rowVersion = 1,
            accessScope = "ALL_TRIPS",
        ),
        StaffTripSummaryDto(
            tripId = "trip-3",
            code = "DEMO-TRIP-3",
            operatorId = "op-1",
            operatorName = "Nhà xe A",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-04T01:00:00Z",
            baseFareVnd = 100_000L,
            sellableCapacity = 2,
            confirmedSeats = 1,
            availableSeats = 1,
            status = "OPEN",
            rowVersion = 1,
            accessScope = "ALL_TRIPS",
        ),
    )

    override suspend fun listTrips(status: String?): ApiResult<StaffTripsResponse> {
        simulatedError?.let { return ApiResult.Failure(it) }
        return ApiResult.Success(StaffTripsResponse(fetchedAt = "2026-12-22T03:30:00Z", items = trips))
    }

    override suspend fun getTripDetail(tripId: String): ApiResult<StaffTripDetailDto> =
        ApiResult.Failure(AppError.NotFound("unused"))
}

@OptIn(ExperimentalCoroutinesApi::class)
class StaffRequestListViewModelTest {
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
    fun filtersByTripStatusRejectedCancelledAndSearchQuery() = runTest {
        val requestGateway = FakeStaffRequestGateway()
        val tripGateway = StubStaffTripGateway()
        val vm = StaffRequestListViewModel(requestGateway, tripGateway)

        vm.loadInitial()
        advanceUntilIdle()
        assertEquals(2, vm.state.value.trips.size)
        assertEquals(3, vm.state.value.items.size)

        // Filter by PENDING_REVIEW
        vm.selectStatus(StaffStatusFilter.PENDING_REVIEW)
        advanceUntilIdle()
        assertEquals("PENDING_REVIEW", requestGateway.lastRequestedStatus)
        assertEquals(listOf("b-1"), vm.state.value.items.map { it.bookingId })

        // Filter by REJECTED_OR_CANCELLED -> passes status=null to API and returns BOTH REJECTED & CANCELLED
        vm.selectStatus(StaffStatusFilter.REJECTED_OR_CANCELLED)
        advanceUntilIdle()
        assertNull(requestGateway.lastRequestedStatus)
        assertEquals(listOf("b-2", "b-3"), vm.state.value.items.map { it.bookingId })

        // Combine with trip filter
        vm.selectTrip("trip-1")
        advanceUntilIdle()
        assertEquals("trip-1", requestGateway.lastRequestedTripId)
        assertEquals(listOf("b-2"), vm.state.value.items.map { it.bookingId })

        // Search by phone
        vm.selectStatus(StaffStatusFilter.ALL)
        vm.selectTrip(null)
        vm.onQueryChange("0912345678")
        vm.submitSearch()
        advanceUntilIdle()
        assertEquals("0912345678", requestGateway.lastRequestedQuery)
        assertEquals(listOf("b-1"), vm.state.value.items.map { it.bookingId })
    }

    @Test
    fun clearsItemsInRamImmediatelyOn403Forbidden() = runTest {
        val requestGateway = FakeStaffRequestGateway()
        val tripGateway = StubStaffTripGateway()
        val vm = StaffRequestListViewModel(requestGateway, tripGateway)

        vm.loadInitial()
        advanceUntilIdle()
        assertEquals(3, vm.state.value.items.size)

        requestGateway.simulatedError = AppError.Forbidden("Quyền nhân viên đã bị thu hồi.")
        vm.refresh()
        advanceUntilIdle()

        assertTrue(vm.state.value.permissionRevoked)
        assertTrue(vm.state.value.items.isEmpty())
        assertTrue(vm.state.value.trips.isEmpty())
        assertEquals("Quyền nhân viên đã bị thu hồi.", vm.state.value.error)
    }

    @Test
    fun clearForSessionChangeResetsAllStateForAt13() = runTest {
        val requestGateway = FakeStaffRequestGateway()
        val tripGateway = StubStaffTripGateway()
        val vm = StaffRequestListViewModel(requestGateway, tripGateway)

        vm.loadInitial()
        advanceUntilIdle()
        assertTrue(vm.state.value.items.isNotEmpty())
        assertTrue(vm.state.value.trips.isNotEmpty())

        vm.clearForSessionChange()

        assertTrue(vm.state.value.items.isEmpty())
        assertTrue(vm.state.value.trips.isEmpty())
        assertNull(vm.state.value.selectedTripId)
        assertEquals(StaffStatusFilter.ALL, vm.state.value.selectedStatus)
        assertEquals("", vm.state.value.query)
        assertFalse(vm.state.value.permissionRevoked)
    }

    @Test
    fun handlesEmptyAndErrorWithRetry() = runTest {
        val requestGateway = FakeStaffRequestGateway()
        requestGateway.seededBookings = emptyList()
        val tripGateway = StubStaffTripGateway()
        val vm = StaffRequestListViewModel(requestGateway, tripGateway)

        vm.loadInitial()
        advanceUntilIdle()
        assertTrue(vm.state.value.items.isEmpty())
        assertNull(vm.state.value.error)

        requestGateway.simulatedError = AppError.Connectivity("Mất kết nối mạng.")
        vm.refresh()
        advanceUntilIdle()
        assertEquals("Mất kết nối mạng.", vm.state.value.error)
        assertFalse(vm.state.value.permissionRevoked)

        requestGateway.simulatedError = null
        vm.refresh()
        advanceUntilIdle()
        assertNull(vm.state.value.error)
    }
}
