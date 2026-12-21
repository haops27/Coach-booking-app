package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.ui.VeQueFormatters
import com.veque.android.feature.staff_trips.StaffTripDetailDto
import com.veque.android.feature.staff_trips.StaffTripGateway
import com.veque.android.feature.staff_trips.StaffTripListViewModel
import com.veque.android.feature.staff_trips.StaffTripSummaryDto
import com.veque.android.feature.staff_trips.StaffTripsResponse
import com.veque.android.feature.trips.CachedTripData
import com.veque.android.feature.trips.LocationDto
import com.veque.android.feature.trips.PublicTripDetailDto
import com.veque.android.feature.trips.PublicTripSummaryDto
import com.veque.android.feature.trips.TripGateway
import com.veque.android.feature.trips.TripListViewModel
import com.veque.android.feature.trips.TripSearchViewModel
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

private class FakeTripGateway : TripGateway {
    var locationsResult: Pair<ApiResult<CachedTripData<List<LocationDto>>>, AppError?> =
        ApiResult.Success(
            CachedTripData(
                data = listOf(
                    LocationDto("loc-hcm", "HCM", "TP Hồ Chí Minh"),
                    LocationDto("loc-na", "NA", "Nghệ An"),
                ),
                fetchedAtMillis = 1_700_000_000_000L,
                isOffline = false,
            )
        ) to null as AppError?

    var searchResult: Pair<ApiResult<CachedTripData<List<PublicTripSummaryDto>>>, AppError?> =
        ApiResult.Success(
            CachedTripData(
                data = emptyList<PublicTripSummaryDto>(),
                fetchedAtMillis = 1_700_000_000_000L,
                isOffline = false,
            )
        ) to null as AppError?

    override suspend fun getLocations(): Pair<ApiResult<CachedTripData<List<LocationDto>>>, AppError?> =
        locationsResult

    override suspend fun searchTrips(
        originId: String,
        destinationId: String,
        dateIso: String,
    ): Pair<ApiResult<CachedTripData<List<PublicTripSummaryDto>>>, AppError?> = searchResult

    override suspend fun getTripDetail(
        tripId: String,
    ): Pair<ApiResult<CachedTripData<PublicTripDetailDto>>, AppError?> =
        ApiResult.Failure(AppError.NotFound("Not found")) to null
}

private class FakeStaffTripGateway : StaffTripGateway {
    var listResult: ApiResult<StaffTripsResponse> = ApiResult.Success(
        StaffTripsResponse(fetchedAt = "2027-02-01T00:00:00Z", items = emptyList())
    )

    override suspend fun listTrips(status: String?): ApiResult<StaffTripsResponse> = listResult

    override suspend fun getTripDetail(tripId: String): ApiResult<StaffTripDetailDto> =
        ApiResult.Failure(AppError.Forbidden("Không có quyền"))
}

@OptIn(ExperimentalCoroutinesApi::class)
class TripSearchViewModelTest {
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
    fun formatVndUsesExactIntegerGrouping() {
        assertEquals("0 đ", VeQueFormatters.formatVnd(0L))
        assertEquals("1.250.000 đ", VeQueFormatters.formatVnd(1_250_000L))
        assertEquals("-450.000 đ", VeQueFormatters.formatVnd(-450_000L))
    }

    @Test
    fun formatIsoDateTimeVnConvertsUtcToHoChiMinh() {
        assertEquals("07:30 · 02/02/2027", VeQueFormatters.formatIsoDateTimeVn("2027-02-02T00:30:00Z"))
        assertEquals("Chưa xác định", VeQueFormatters.formatIsoDateTimeVn(null))
    }

    @Test
    fun searchViewModelBlocksPastDateAndValidatesRoute() = runTest {
        val gateway = FakeTripGateway()
        val vm = TripSearchViewModel(gateway)
        advanceUntilIdle()

        assertEquals("loc-hcm", vm.state.value.selectedOriginId)
        assertEquals("loc-na", vm.state.value.selectedDestinationId)

        vm.swapRoute()
        assertEquals("loc-na", vm.state.value.selectedOriginId)
        assertEquals("loc-hcm", vm.state.value.selectedDestinationId)

        val pastDate = VeQueFormatters.todayVn().minusDays(1)
        assertFalse(vm.selectDate(pastDate))
        assertNotNull(vm.state.value.validationError)

        vm.selectDestination("loc-na")
        assertNull(vm.validateForSearch())
        assertEquals("Nơi đến phải khác nơi đi.", vm.state.value.validationError)

        vm.selectDestination("loc-hcm")
        val params = vm.validateForSearch()
        assertNotNull(params)
        assertEquals("loc-na", params?.first)
        assertEquals("loc-hcm", params?.second)
    }

    @Test
    fun tripListEmptyDoesNotAutoChangeDateAndOfflineShowsFetchedAt() = runTest {
        val gateway = FakeTripGateway()
        val vm = TripListViewModel(gateway)

        vm.search("loc-hcm", "loc-na", "2027-02-09")
        advanceUntilIdle()

        assertEquals("2027-02-09", vm.state.value.dateIso)
        assertTrue(vm.state.value.items.isEmpty())
        assertFalse(vm.state.value.isOffline)

        val cachedAt = 1_700_000_123_000L
        gateway.searchResult = ApiResult.Success(
            CachedTripData(
                data = listOf(
                    PublicTripSummaryDto(
                        tripId = "t1",
                        code = "DEMO-TRIP-1",
                        operatorId = "op1",
                        operatorName = "Nhà xe A",
                        originId = "loc-hcm",
                        originName = "TP Hồ Chí Minh",
                        destinationId = "loc-na",
                        destinationName = "Nghệ An",
                        departureAt = "2027-02-02T01:00:00Z",
                        baseFareVnd = 950_000L,
                        sellableCapacity = 40,
                        availableSeats = 12,
                        allowCashOnBoard = true,
                        allowBankTransfer = true,
                        prepayRequired = false,
                        status = "OPEN",
                        rowVersion = 1,
                    )
                ),
                fetchedAtMillis = cachedAt,
                isOffline = true,
            )
        ) to AppError.Connectivity("Không kết nối được máy chủ.")

        vm.search("loc-hcm", "loc-na", "2027-02-02")
        advanceUntilIdle()

        assertTrue(vm.state.value.isOffline)
        assertEquals(Instant.ofEpochMilli(cachedAt), vm.state.value.fetchedAt)
        assertEquals(1, vm.state.value.items.size)
        assertNotNull(vm.state.value.error)
    }

    @Test
    fun staffTripListClearsItemsOnForbidden() = runTest {
        val gateway = FakeStaffTripGateway()
        gateway.listResult = ApiResult.Success(
            StaffTripsResponse(
                fetchedAt = "2027-02-01T00:00:00Z",
                items = listOf(
                    StaffTripSummaryDto(
                        tripId = "t1",
                        code = "DEMO-TRIP-1",
                        operatorId = "op1",
                        operatorName = "Nhà xe A",
                        originName = "TP Hồ Chí Minh",
                        destinationName = "Nghệ An",
                        departureAt = "2027-02-02T01:00:00Z",
                        baseFareVnd = 950_000L,
                        sellableCapacity = 40,
                        confirmedSeats = 10,
                        availableSeats = 30,
                        status = "OPEN",
                        rowVersion = 1,
                        accessScope = "ALL_TRIPS",
                    )
                ),
            )
        )
        val vm = StaffTripListViewModel(gateway)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.items.size)

        gateway.listResult = ApiResult.Failure(AppError.Forbidden("Quyền nhân viên đã bị thu hồi."))
        vm.refresh()
        advanceUntilIdle()

        assertTrue(vm.state.value.isForbidden)
        assertTrue(vm.state.value.items.isEmpty())
        assertEquals("Quyền nhân viên đã bị thu hồi.", vm.state.value.error)
    }
}
