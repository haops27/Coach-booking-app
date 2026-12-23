package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.FakeBookingGateway
import com.veque.android.feature.change.ChangeRequestCreateUiState
import com.veque.android.feature.change.ChangeRequestCreateViewModel
import com.veque.android.feature.change.FakeChangeGateway
import com.veque.android.feature.trips.CachedTripData
import com.veque.android.feature.trips.LocationDto
import com.veque.android.feature.trips.PublicTripDetailDto
import com.veque.android.feature.trips.PublicTripSummaryDto
import com.veque.android.feature.trips.TripGateway
import com.veque.android.feature.trips.TripOperatorDto
import com.veque.android.feature.trips.TripPolicyDto
import kotlinx.coroutines.CompletableDeferred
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

@OptIn(ExperimentalCoroutinesApi::class)
class ChangeRequestCreateViewModelTest {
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
    fun validatesReasonLengthAndBlocksOperatorCancelKind() = runTest {
        val bookingGw = FakeBookingGateway()
        val tripGw = FakeRescheduleTripGateway()
        val changeGw = FakeChangeGateway()
        val vm = ChangeRequestCreateViewModel(bookingGw, tripGw, changeGw)

        vm.load(FakeBookingGateway.BOOKING_ID_CONFIRMED)
        advanceUntilIdle()

        assertNotNull(vm.state.value.booking)
        assertTrue(vm.state.value.isBookingEligible)
        assertEquals(ChangeRequestCreateUiState.KIND_CANCEL, vm.state.value.selectedKind)

        // OPERATOR_CANCEL must never be selectable by customer
        vm.selectKind("OPERATOR_CANCEL")
        assertEquals(ChangeRequestCreateUiState.KIND_CANCEL, vm.state.value.selectedKind)

        // Reason < 5 chars rejected
        vm.onReasonChange("  abc ")
        assertFalse(vm.submit())
        assertNotNull(vm.state.value.reasonError)
        assertEquals("  abc ", vm.state.value.reason)

        // Reason > 500 chars rejected
        val tooLong = "A".repeat(501)
        vm.onReasonChange(tooLong)
        assertFalse(vm.submit())
        assertNotNull(vm.state.value.reasonError)
        assertEquals(tooLong, vm.state.value.reason)

        // Valid reason submits and emits refresh flags
        vm.onReasonChange("Gia đình thay đổi lịch về quê dịp Tết.")
        assertTrue(vm.submit())
        advanceUntilIdle()

        assertEquals(1, changeGw.createdRequests.size)
        assertEquals("CANCEL", changeGw.createdRequests.single().second.kind)
        assertNull(changeGw.createdRequests.single().second.requestedTripId)
        assertEquals(SendState.SYNCED, vm.state.value.sendState)
        assertTrue(vm.state.value.notifyRefreshChangeRequestsEvent)
        assertTrue(vm.state.value.notifyRefreshBookingsEvent)
    }

    @Test
    fun filtersOpenSameOperatorTripsExcludingCurrentTripWhenSelectingChange() = runTest {
        val bookingGw = FakeBookingGateway()
        val tripGw = FakeRescheduleTripGateway()
        val changeGw = FakeChangeGateway()
        val vm = ChangeRequestCreateViewModel(bookingGw, tripGw, changeGw)

        vm.load(FakeBookingGateway.BOOKING_ID_CONFIRMED)
        advanceUntilIdle()

        vm.selectKind(ChangeRequestCreateUiState.KIND_CHANGE)
        advanceUntilIdle()

        // Only trip-same-op-open should pass: excludes current trip, CLOSED trip, and other operator trip
        val candidates = vm.state.value.candidateTrips
        assertEquals(1, candidates.size)
        assertEquals("trip-same-op-open", candidates.single().tripId)

        // Select candidate trip and submit
        vm.selectRequestedTrip("trip-same-op-open")
        vm.onReasonChange("Xin đổi sang chuyến ngày hôm sau cùng nhà xe.")
        assertTrue(vm.submit())
        advanceUntilIdle()

        val sent = changeGw.createdRequests.single().second
        assertEquals("CHANGE", sent.kind)
        assertEquals("trip-same-op-open", sent.requestedTripId)
    }

    @Test
    fun handlesAllBusinessAndValidationErrorsWhilePreservingFormInputs() = runTest {
        val bookingGw = FakeBookingGateway()
        val tripGw = FakeRescheduleTripGateway()
        val changeGw = FakeChangeGateway()
        val vm = ChangeRequestCreateViewModel(bookingGw, tripGw, changeGw)

        vm.load(FakeBookingGateway.BOOKING_ID_CONFIRMED)
        advanceUntilIdle()

        vm.selectKind(ChangeRequestCreateUiState.KIND_CHANGE)
        advanceUntilIdle()
        vm.selectRequestedTrip("trip-same-op-open")
        val keptReason = "Cần đổi sang chuyến sáng hôm sau do kẹt lịch."
        vm.onReasonChange(keptReason)

        val cases = listOf(
            AppError.BusinessRule("open exists", "OPEN_CHANGE_REQUEST_EXISTS") to false,
            AppError.BusinessRule("not actionable", "CHANGE_REQUEST_NOT_ACTIONABLE") to false,
            AppError.BusinessRule("cross operator", "CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED") to true,
            AppError.BusinessRule("trip closed", "TRIP_NOT_OPEN") to true,
        )

        for ((err, expectTripInline) in cases) {
            changeGw.nextCreateOutcome = OperationOutcome.Failed(err, "key-${err.code}")
            assertTrue(vm.submit())
            advanceUntilIdle()

            assertEquals(SendState.FAILED, vm.state.value.sendState)
            assertNotNull(vm.state.value.submitError)
            if (expectTripInline) {
                assertNotNull(vm.state.value.requestedTripError)
            }
            // Form inputs preserved
            assertEquals(ChangeRequestCreateUiState.KIND_CHANGE, vm.state.value.selectedKind)
            assertEquals(keptReason, vm.state.value.reason)
            assertEquals("trip-same-op-open", vm.state.value.requestedTripId)
        }

        // VALIDATION_ERROR maps field errors inline and preserves inputs
        changeGw.nextCreateOutcome = OperationOutcome.Failed(
            AppError.Validation(
                message = "Dữ liệu chưa hợp lệ.",
                fields = mapOf(
                    "reason" to "Lý do không được chứa ký tự đặc biệt.",
                    "requestedTripId" to "Mã chuyến gợi ý không hợp lệ.",
                ),
            ),
            "key-validation",
        )
        assertTrue(vm.submit())
        advanceUntilIdle()

        assertEquals("Lý do không được chứa ký tự đặc biệt.", vm.state.value.reasonError)
        assertEquals("Mã chuyến gợi ý không hợp lệ.", vm.state.value.requestedTripError)
        assertEquals(keptReason, vm.state.value.reason)
    }

    @Test
    fun preventsDoubleSubmissionAndIsolatesUnknownPendingOperationByBookingId() = runTest {
        val bookingGw = FakeBookingGateway()
        val tripGw = FakeRescheduleTripGateway()
        val changeGw = FakeChangeGateway()

        // Seed an UNKNOWN op for a DIFFERENT booking — must NOT pollute BOOKING_ID_CONFIRMED
        changeGw.seedUnknownCreateOperation("other-booking-key", FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM)

        val vm = ChangeRequestCreateViewModel(bookingGw, tripGw, changeGw)
        vm.load(FakeBookingGateway.BOOKING_ID_CONFIRMED)
        advanceUntilIdle()

        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
        assertNull(vm.state.value.pendingOperation)

        // Hold first submit in-flight to verify double-click prevention
        val gate = CompletableDeferred<Unit>()
        changeGw.onCreateSuspending = { gate.await() }
        changeGw.nextCreateOutcome = OperationOutcome.UnknownOutcome(
            clientKey = "key-unknown-1",
            operationType = ChangeRequestCreateUiState.OP_CREATE_CHANGE_REQUEST,
            message = "Mất kết nối sau khi gửi.",
        )

        vm.onReasonChange("Gia đình có việc đột xuất cần hủy đơn.")
        assertTrue(vm.submit())
        assertTrue(vm.state.value.isSubmitting)
        assertFalse(vm.submit()) // Second click ignored while submitting

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, changeGw.createdRequests.size)
        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)
        assertNotNull(vm.state.value.pendingOperation)
        assertFalse(vm.submit()) // Blocked while UNKNOWN

        // Reconcile resolves to created ChangeRequestDetailDto
        val resolvedDto = FakeChangeGateway.sampleDetail(
            changeRequestId = "cr-reconciled",
            bookingId = FakeBookingGateway.BOOKING_ID_CONFIRMED,
        )
        changeGw.nextReconcileOutcome = OperationOutcome.Succeeded(resolvedDto, "key-unknown-1")
        vm.checkPendingResult()
        advanceUntilIdle()

        assertEquals(listOf("key-unknown-1"), changeGw.reconciledKeys)
        assertEquals(SendState.SYNCED, vm.state.value.sendState)
        assertEquals("cr-reconciled", vm.state.value.createdChangeRequest?.changeRequestId)
        assertTrue(vm.state.value.notifyRefreshChangeRequestsEvent)
        assertTrue(vm.state.value.notifyRefreshBookingsEvent)
    }

    @Test
    fun clearForSessionChangeCancelsInFlightWorkAndWipesRamStateAt13() = runTest {
        val bookingGw = FakeBookingGateway()
        val tripGw = FakeRescheduleTripGateway()
        val changeGw = FakeChangeGateway()
        val gate = CompletableDeferred<Unit>()
        changeGw.onCreateSuspending = { gate.await() }

        val vm = ChangeRequestCreateViewModel(bookingGw, tripGw, changeGw)
        vm.load(FakeBookingGateway.BOOKING_ID_CONFIRMED)
        advanceUntilIdle()

        vm.selectKind(ChangeRequestCreateUiState.KIND_CHANGE)
        vm.onReasonChange("Lý do riêng tư của tài khoản A.")
        assertTrue(vm.submit())

        // Account logs out / switches while submit is still in flight
        vm.clearForSessionChange()
        gate.complete(Unit)
        advanceUntilIdle()

        val wiped = vm.state.value
        assertEquals("", wiped.bookingId)
        assertNull(wiped.booking)
        assertEquals("", wiped.reason)
        assertNull(wiped.requestedTripId)
        assertEquals(SendState.NOT_SENT, wiped.sendState)
        assertFalse(wiped.isSubmitting)
        assertNull(wiped.createdChangeRequest)
    }

    @Test
    fun reloadResetsUnknownAndFailedSendStateWhenNoPendingOperationRemains() = runTest {
        val bookingGw = FakeBookingGateway()
        val tripGw = FakeRescheduleTripGateway()
        val changeGw = FakeChangeGateway()
        val vm = ChangeRequestCreateViewModel(bookingGw, tripGw, changeGw)

        vm.load(FakeBookingGateway.BOOKING_ID_CONFIRMED)
        advanceUntilIdle()

        // 1. Trigger UNKNOWN without persisting a pending operation -> reload must reset UNKNOWN -> NOT_SENT
        changeGw.nextCreateOutcome = OperationOutcome.UnknownOutcome(
            clientKey = "ephemeral-unknown-key",
            operationType = ChangeRequestCreateUiState.OP_CREATE_CHANGE_REQUEST,
            message = "Mất mạng sau khi gửi.",
        )
        vm.onReasonChange("Gia đình thay đổi lịch về quê dịp Tết.")
        assertTrue(vm.submit())
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)

        // Pending list is empty -> retryLoad() clears stale UNKNOWN
        vm.retryLoad()
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
        assertNull(vm.state.value.pendingOperation)
        assertNull(vm.state.value.submitError)

        // 2. Trigger FAILED -> retryLoad() resets FAILED -> NOT_SENT and clears submitError
        changeGw.nextCreateOutcome = OperationOutcome.Failed(
            AppError.ServerFailure("Máy chủ tạm bận."),
            "fail-key-1",
        )
        assertTrue(vm.submit())
        advanceUntilIdle()
        assertEquals(SendState.FAILED, vm.state.value.sendState)
        assertNotNull(vm.state.value.submitError)

        vm.retryLoad()
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
        assertNull(vm.state.value.submitError)
    }

    private class FakeRescheduleTripGateway : TripGateway {
        override suspend fun getLocations(): Pair<ApiResult<CachedTripData<List<LocationDto>>>, AppError?> {
            val items = listOf(
                LocationDto("loc-hcm", "HCM", "TP Hồ Chí Minh"),
                LocationDto("loc-na", "NA", "Nghệ An"),
            )
            return ApiResult.Success(CachedTripData(items, 1_797_822_900_000L, false)) to null
        }

        override suspend fun searchTrips(
            originId: String,
            destinationId: String,
            dateIso: String,
        ): Pair<ApiResult<CachedTripData<List<PublicTripSummaryDto>>>, AppError?> {
            val trips = listOf(
                // Current trip (must be filtered out)
                sampleTrip(
                    tripId = FakeBookingGateway.DEMO_TRIP_ID_1,
                    code = "DEMO-TRIP-1",
                    operatorId = "op-a",
                    operatorName = "Nhà xe A (Demo)",
                    status = "OPEN",
                ),
                // Valid same-operator OPEN trip (must be kept)
                sampleTrip(
                    tripId = "trip-same-op-open",
                    code = "DEMO-TRIP-2",
                    operatorId = "op-a",
                    operatorName = "Nhà xe A (Demo)",
                    status = "OPEN",
                ),
                // Same operator but CLOSED (must be filtered out)
                sampleTrip(
                    tripId = "trip-same-op-closed",
                    code = "DEMO-TRIP-3",
                    operatorId = "op-a",
                    operatorName = "Nhà xe A (Demo)",
                    status = "CLOSED",
                ),
                // Different operator OPEN (must be filtered out)
                sampleTrip(
                    tripId = "trip-other-op-open",
                    code = "DEMO-TRIP-4",
                    operatorId = "op-b",
                    operatorName = "Nhà xe B (Demo)",
                    status = "OPEN",
                ),
            )
            return ApiResult.Success(CachedTripData(trips, 1_797_822_900_000L, false)) to null
        }

        override suspend fun getTripDetail(
            tripId: String,
        ): Pair<ApiResult<CachedTripData<PublicTripDetailDto>>, AppError?> {
            val detail = PublicTripDetailDto(
                tripId = tripId,
                code = "DEMO-TRIP-1",
                operator = TripOperatorDto("op-a", "Nhà xe A (Demo)", "0900000001"),
                originName = "TP Hồ Chí Minh",
                destinationName = "Nghệ An",
                departureAt = "2027-02-02T01:00:00Z",
                baseFareVnd = 650_000L,
                sellableCapacity = 36,
                availableSeats = 12,
                status = "OPEN",
                rowVersion = 1,
                stops = emptyList(),
                policy = TripPolicyDto(
                    id = FakeBookingGateway.DEMO_POLICY_ID_1,
                    versionNo = 1,
                    childRules = "",
                    luggageRules = "",
                    changeCancelRules = "",
                    allowCashOnBoard = true,
                    allowBankTransfer = true,
                    prepayRequired = false,
                ),
                fetchedAt = "2026-12-23T12:00:00Z",
            )
            return ApiResult.Success(CachedTripData(detail, 1_797_822_900_000L, false)) to null
        }

        private fun sampleTrip(
            tripId: String,
            code: String,
            operatorId: String,
            operatorName: String,
            status: String,
        ) = PublicTripSummaryDto(
            tripId = tripId,
            code = code,
            operatorId = operatorId,
            operatorName = operatorName,
            originId = "loc-hcm",
            originName = "TP Hồ Chí Minh",
            destinationId = "loc-na",
            destinationName = "Nghệ An",
            departureAt = "2027-02-03T01:00:00Z",
            baseFareVnd = 650_000L,
            sellableCapacity = 36,
            availableSeats = 14,
            allowCashOnBoard = true,
            allowBankTransfer = true,
            prepayRequired = false,
            status = status,
            rowVersion = 1,
        )
    }
}
