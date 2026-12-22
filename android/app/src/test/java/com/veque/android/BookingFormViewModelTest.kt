package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.SendState
import com.veque.android.feature.auth.AuthGateway
import com.veque.android.feature.auth.CachedProfile
import com.veque.android.feature.auth.LoginResponse
import com.veque.android.feature.auth.RegisterResponse
import com.veque.android.feature.auth.UserProfileDto
import com.veque.android.feature.booking.BookingFormMode
import com.veque.android.feature.booking.BookingFormViewModel
import com.veque.android.feature.booking.FakeBookingGateway
import com.veque.android.feature.trips.CachedTripData
import com.veque.android.feature.trips.LocationDto
import com.veque.android.feature.trips.PublicTripDetailDto
import com.veque.android.feature.trips.PublicTripSummaryDto
import com.veque.android.feature.trips.TripGateway
import com.veque.android.feature.trips.TripOperatorDto
import com.veque.android.feature.trips.TripPolicyDto
import com.veque.android.feature.trips.TripStopDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

private class StubAuthGateway(profile: UserProfileDto?) : AuthGateway {
    override val currentProfile: StateFlow<UserProfileDto?> = MutableStateFlow(profile)
    override suspend fun register(email: String, password: String, displayName: String, phone: String): ApiResult<RegisterResponse> =
        ApiResult.Failure(AppError.ServerFailure("unused"))
    override suspend fun login(email: String, password: String): ApiResult<LoginResponse> =
        ApiResult.Failure(AppError.ServerFailure("unused"))
    override suspend fun refreshProfile(): ApiResult<UserProfileDto> =
        currentProfile.value?.let { ApiResult.Success(it) } ?: ApiResult.Failure(AppError.Unauthorized("no user"))
    override suspend fun updateProfile(displayName: String, phone: String, expectedRowVersion: Int, idempotencyKey: String): ApiResult<UserProfileDto> =
        ApiResult.Failure(AppError.ServerFailure("unused"))
    override suspend fun cachedProfile(): CachedProfile? = null
    override suspend fun remoteLogout() {}
    override fun clearInMemoryProfile() {}
}

private class StubTripGateway(private val detail: PublicTripDetailDto) : TripGateway {
    override suspend fun getLocations(): Pair<ApiResult<CachedTripData<List<LocationDto>>>, AppError?> =
        ApiResult.Success(CachedTripData(emptyList<LocationDto>(), 1_797_822_900_000L, false)) to null
    override suspend fun searchTrips(originId: String, destinationId: String, dateIso: String): Pair<ApiResult<CachedTripData<List<PublicTripSummaryDto>>>, AppError?> =
        ApiResult.Success(CachedTripData(emptyList<PublicTripSummaryDto>(), 1_797_822_900_000L, false)) to null
    override suspend fun getTripDetail(tripId: String): Pair<ApiResult<CachedTripData<PublicTripDetailDto>>, AppError?> =
        ApiResult.Success(CachedTripData(detail, 1_797_822_900_000L, false)) to null
}

@OptIn(ExperimentalCoroutinesApi::class)
class BookingFormViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private val demoProfile = UserProfileDto(
        userId = "u-1",
        authSubject = "demo-customer-1",
        email = "customer1@example.test",
        displayName = "Nguyễn Thị Hương",
        phone = "0912345678",
        rowVersion = 1,
    )

    private val demoTrip = PublicTripDetailDto(
        tripId = FakeBookingGateway.DEMO_TRIP_ID_1,
        code = "DEMO-TRIP-1",
        operator = TripOperatorDto("op-1", "Nhà xe A", "0000000011"),
        originName = "TP Hồ Chí Minh",
        destinationName = "Nghệ An",
        departureAt = "2027-02-02T01:00:00Z",
        baseFareVnd = 100_000L,
        sellableCapacity = 40,
        availableSeats = 28,
        status = "OPEN",
        rowVersion = 1,
        stops = listOf(
            TripStopDto("s1", 1, "Bến xe Miền Đông mới", "TP Thủ Đức", canPickup = true, canDropoff = false),
            TripStopDto("s2", 2, "Trạm Bình Dương", "QL13", canPickup = true, canDropoff = true),
            TripStopDto("s3", 3, "Ngã tư Bình Phước", "TP Thủ Đức", canPickup = true, canDropoff = false),
            TripStopDto("s4", 4, "Bến xe Bắc Vinh", "TP Vinh", canPickup = false, canDropoff = true),
        ),
        policy = TripPolicyDto(
            id = FakeBookingGateway.DEMO_POLICY_ID_1,
            versionNo = 1,
            childRules = "Trẻ dưới 6 tuổi có thể đi kèm theo đánh giá của nhà xe.",
            luggageRules = "Tối đa 2 kiện hành lý tiêu chuẩn.",
            changeCancelRules = "Cần nhân viên nhà xe xem xét.",
            allowCashOnBoard = true,
            allowBankTransfer = true,
            prepayRequired = false,
        ),
        fetchedAt = "2026-12-21T03:15:00Z",
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun dropoffStopsFilterAfterPickupAndResetWhenPickupMovesPastDropoff() = runTest {
        val bookingGateway = FakeBookingGateway()
        val vm = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))

        vm.initCreate(demoTrip.tripId)
        advanceUntilIdle()

        // Default pickup is s1 (seq=1), so valid dropoffs are s2 (seq=2) and s4 (seq=4)
        assertEquals("s1", vm.state.value.selectedPickupStopId)
        assertEquals(listOf("s2", "s4"), vm.state.value.availableDropoffStops.map { it.id })

        vm.selectDropoffStop("s2")
        assertEquals("s2", vm.state.value.selectedDropoffStopId)

        // Change pickup to s3 (seq=3) -> s2 (seq=2) is no longer valid, must reset to null with notice
        vm.selectPickupStop("s3")
        advanceUntilIdle()

        assertEquals("s3", vm.state.value.selectedPickupStopId)
        assertEquals(listOf("s4"), vm.state.value.availableDropoffStops.map { it.id })
        assertNull(vm.state.value.selectedDropoffStopId)
        assertNotNull(vm.state.value.dropoffResetNotice)
    }

    @Test
    fun prefillsContactFromProfileAndAllowsSeatMismatchWithPassengers() = runTest {
        val bookingGateway = FakeBookingGateway()
        val vm = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))

        vm.initCreate(demoTrip.tripId)
        advanceUntilIdle()

        assertEquals("Nguyễn Thị Hương", vm.state.value.contactName)
        assertEquals("0912345678", vm.state.value.contactPhone)
        assertEquals(demoTrip.policy.childRules, vm.state.value.childRules)

        // 3 passengers (1 adult + 2 children), 2 seats
        vm.addPassenger()
        vm.addPassenger()
        vm.incrementSeatCount()
        val pax = vm.state.value.passengers
        vm.updatePassengerName(pax[1].localId, "Bé Minh")
        vm.updatePassengerAgeBand(pax[1].localId, "CHILD_UNDER_6")
        vm.updatePassengerName(pax[2].localId, "Bé An")
        vm.updatePassengerAgeBand(pax[2].localId, "CHILD_6_11")
        advanceUntilIdle()

        assertEquals(2, vm.state.value.seatCount)
        assertEquals(3, vm.state.value.passengers.size)
        assertTrue(vm.state.value.seatMismatchWithPassengers)
        assertTrue(vm.proceedToReview())
        assertEquals(2, vm.state.value.step)
    }

    @Test
    fun noLuggageSubmitsEmptyListAndDraftPersistsAndRestores() = runTest {
        val bookingGateway = FakeBookingGateway()
        val vm1 = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))

        vm1.initCreate(demoTrip.tripId)
        advanceUntilIdle()
        vm1.onContactNameChange("Trần Văn Minh")
        vm1.incrementSeatCount()
        vm1.addLuggageItem()
        vm1.setNoLuggage(true)
        advanceUntilIdle()

        // Simulate process death by creating a fresh ViewModel reading from the same BookingGateway draft store
        val vm2 = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))
        vm2.initCreate(demoTrip.tripId)
        advanceUntilIdle()

        assertTrue(vm2.state.value.draftRestoredNotice)
        assertEquals("Trần Văn Minh", vm2.state.value.contactName)
        assertEquals(2, vm2.state.value.seatCount)
        assertFalse(vm2.state.value.noLuggage)
        assertTrue(vm2.state.value.luggageItems.isEmpty())

        assertTrue(vm2.proceedToReview())
        vm2.submit()
        advanceUntilIdle()

        val nav = vm2.state.value.navigationEvent
        assertNotNull(nav)
        assertFalse(nav!!.isEdit)
        // Draft deleted after submission
        assertNull(bookingGateway.loadDraft(demoTrip.tripId))
        val created = bookingGateway.getBookingDetail(nav.bookingId).first as ApiResult.Success
        assertTrue(created.data.data.currentRevision.luggageItems.isEmpty())
        assertEquals("NO_LUGGAGE", created.data.data.luggageStatus)
    }

    @Test
    fun editModeLoadsExistingRevisionAndShowsInvalidationWarning() = runTest {
        val bookingGateway = FakeBookingGateway()
        val vm = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))

        vm.initEdit(FakeBookingGateway.BOOKING_ID_QUOTE_READY)
        advanceUntilIdle()

        val st = vm.state.value
        assertEquals(BookingFormMode.EDIT, st.mode)
        assertTrue(st.showEditInvalidationWarning)
        assertEquals(FakeBookingGateway.BOOKING_ID_QUOTE_READY, st.bookingId)
        assertEquals(4, st.expectedRowVersion)
        assertEquals(2, st.seatCount)
        assertEquals(3, st.passengers.size)
        assertEquals(3, st.luggageItems.size)
    }

    @Test
    fun unknownOutcomeKeepsSameKeyAndReconcilesToBookingDetail() = runTest {
        val bookingGateway = FakeBookingGateway()
        bookingGateway.simulateUnknownOnWrite = true
        val vm = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))

        vm.initCreate(demoTrip.tripId)
        advanceUntilIdle()
        vm.setNoLuggage(true)
        assertTrue(vm.proceedToReview())
        vm.submit()
        advanceUntilIdle()

        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)
        val pendingKey = vm.state.value.pendingOperation?.clientKey
        assertNotNull(pendingKey)

        // Calling submit() again while UNKNOWN must NOT create a second pending operation / key
        vm.submit()
        advanceUntilIdle()
        assertEquals(1, bookingGateway.listPendingOperations().size)
        assertEquals(pendingKey, vm.state.value.pendingOperation?.clientKey)

        // Seed resolved booking for that exact pending key and reconcile
        bookingGateway.simulateUnknownOnWrite = false
        bookingGateway.seedUnknownPendingOperation(
            clientKey = pendingKey!!,
            operationType = "CREATE_BOOKING",
            resolvedBookingId = FakeBookingGateway.BOOKING_ID_PENDING,
        )
        vm.checkPendingResult()
        advanceUntilIdle()

        assertEquals(SendState.SYNCED, vm.state.value.sendState)
        assertNull(vm.state.value.pendingOperation)
        assertEquals(FakeBookingGateway.BOOKING_ID_PENDING, vm.state.value.navigationEvent?.bookingId)
    }

    @Test
    fun unknownCreateBookingLocksOnlyMatchingTripAndNotOtherTrip() = runTest {
        val bookingGateway = FakeBookingGateway()
        val tripBId = "50000000-0000-0000-0000-000000000099"
        bookingGateway.seedUnknownPendingOperation(
            clientKey = "91000000-0000-4000-8000-000000000011",
            operationType = "CREATE_BOOKING",
            tripId = demoTrip.tripId,
        )

        val tripB = demoTrip.copy(tripId = tripBId, code = "DEMO-TRIP-B")
        val vmTripB = BookingFormViewModel(bookingGateway, StubTripGateway(tripB), StubAuthGateway(demoProfile))
        vmTripB.initCreate(tripBId)
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vmTripB.state.value.sendState)
        assertNull(vmTripB.state.value.pendingOperation)

        val vmTripA = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))
        vmTripA.initCreate(demoTrip.tripId)
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vmTripA.state.value.sendState)
        assertEquals("91000000-0000-4000-8000-000000000011", vmTripA.state.value.pendingOperation?.clientKey)
    }

    @Test
    fun unknownUpdateRevisionLocksOnlyMatchingBooking() = runTest {
        val bookingGateway = FakeBookingGateway()
        bookingGateway.seedUnknownPendingOperation(
            clientKey = "91000000-0000-4000-8000-000000000022",
            operationType = "UPDATE_BOOKING_REVISION",
            bookingId = FakeBookingGateway.BOOKING_ID_PENDING,
        )

        // Booking #2 must NOT be locked by booking #1's UNKNOWN operation
        val vmOther = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))
        vmOther.initEdit(FakeBookingGateway.BOOKING_ID_QUOTE_READY)
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vmOther.state.value.sendState)
        assertNull(vmOther.state.value.pendingOperation)

        // Booking #1 MUST be locked
        val vmSame = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))
        vmSame.initEdit(FakeBookingGateway.BOOKING_ID_PENDING)
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vmSame.state.value.sendState)
        assertEquals("91000000-0000-4000-8000-000000000022", vmSame.state.value.pendingOperation?.clientKey)
    }

    @Test
    fun mapsIndexedServerValidationErrorsToLocalIdsAndReturnsToStep1() = runTest {
        val bookingGateway = FakeBookingGateway()
        val vm = BookingFormViewModel(bookingGateway, StubTripGateway(demoTrip), StubAuthGateway(demoProfile))

        vm.initCreate(demoTrip.tripId)
        advanceUntilIdle()
        vm.addLuggageItem()
        val paxId = vm.state.value.passengers.first().localId
        val lugId = vm.state.value.luggageItems.first().localId
        vm.updateLuggagePieces(lugId, "2")
        vm.updateLuggageDescription(lugId, "Vali quần áo")
        assertTrue(vm.proceedToReview())
        assertEquals(2, vm.state.value.step)

        bookingGateway.simulatedError = AppError.Validation(
            message = "Vui lòng kiểm tra dữ liệu đã nhập.",
            fields = mapOf(
                "passengers[0].displayName" to "Tên hành khách không hợp lệ.",
                "luggageItems[0].pieceCount" to "Số kiện vượt giới hạn.",
                "luggageItems[0].description" to "Mô tả quá ngắn.",
                "contactPhone" to "SĐT không hợp lệ.",
            ),
        )

        vm.submit()
        advanceUntilIdle()

        assertEquals(1, vm.state.value.step)
        assertEquals(SendState.FAILED, vm.state.value.sendState)
        assertEquals("Tên hành khách không hợp lệ.", vm.state.value.fieldErrors[BookingFormViewModel.passengerFieldKey(paxId)])
        assertEquals("Số kiện vượt giới hạn.", vm.state.value.fieldErrors[BookingFormViewModel.luggagePiecesKey(lugId)])
        assertEquals("Mô tả quá ngắn.", vm.state.value.fieldErrors[BookingFormViewModel.luggageDescKey(lugId)])
        assertEquals("SĐT không hợp lệ.", vm.state.value.fieldErrors[BookingFormViewModel.FIELD_CONTACT_PHONE])
    }
}
