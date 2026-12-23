package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.staff_trips.FakeStaffTripManagementGateway
import com.veque.android.feature.staff_trips.StaffTripDetailViewModel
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
class StaffTripCancelViewModelTest {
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
    fun hidesAndBlocksCancelWhenNoPermissionOrTripAlreadyCancelled() = runTest {
        val gw = FakeStaffTripManagementGateway()
        gw.tripDetailProvider = { id ->
            ApiResult.Success(
                FakeStaffTripManagementGateway.defaultTripDetail(
                    tripId = id,
                    status = "OPEN",
                    canManageTrips = false,
                ),
            )
        }
        val vm = StaffTripDetailViewModel(gw, gw)
        vm.load("trip-1")
        advanceUntilIdle()

        assertFalse(vm.state.value.canCancelTrip)
        vm.openCancelTripStep1()
        assertFalse(vm.state.value.cancelDialog.visible)

        // Already CANCELLED even with canManageTrips = true
        gw.tripDetailProvider = { id ->
            ApiResult.Success(
                FakeStaffTripManagementGateway.defaultTripDetail(
                    tripId = id,
                    status = "CANCELLED",
                    canManageTrips = true,
                ),
            )
        }
        vm.load("trip-1")
        advanceUntilIdle()

        assertFalse(vm.state.value.canCancelTrip)
        vm.openCancelTripStep1()
        assertFalse(vm.state.value.cancelDialog.visible)
    }

    @Test
    fun twoStepFlowValidatesReasonAndShowsCancelSummaryOnSuccess() = runTest {
        val gw = FakeStaffTripManagementGateway()
        var currentStatus = "OPEN"
        gw.tripDetailProvider = { id ->
            ApiResult.Success(
                FakeStaffTripManagementGateway.defaultTripDetail(
                    tripId = id,
                    status = currentStatus,
                    confirmedSeats = 6,
                    canManageTrips = true,
                ),
            )
        }
        val vm = StaffTripDetailViewModel(gw, gw)
        vm.load("trip-1")
        advanceUntilIdle()

        assertTrue(vm.state.value.canCancelTrip)
        vm.openCancelTripStep1()
        assertEquals(1, vm.state.value.cancelDialog.step)

        // Cannot submit at step 1
        assertFalse(vm.confirmCancelTrip())

        vm.proceedToCancelTripStep2()
        assertEquals(2, vm.state.value.cancelDialog.step)

        // Reason < 5 chars rejected while preserving input
        vm.onCancelTripReasonChange("1234")
        assertFalse(vm.confirmCancelTrip())
        assertNotNull(vm.state.value.cancelDialog.reasonError)
        assertEquals("1234", vm.state.value.cancelDialog.reason)

        // Reason > 300 chars rejected
        val tooLong = "R".repeat(301)
        vm.onCancelTripReasonChange(tooLong)
        assertFalse(vm.confirmCancelTrip())
        assertNotNull(vm.state.value.cancelDialog.reasonError)

        // Valid reason cancels trip, populates summary, sets refresh flags, and reloads
        currentStatus = "CANCELLED"
        vm.onCancelTripReasonChange("Xe gặp sự cố kỹ thuật đột xuất, nhà xe hủy chuyến.")
        assertTrue(vm.confirmCancelTrip())
        advanceUntilIdle()

        assertEquals(1, gw.cancelTripRequests.size)
        val summary = vm.state.value.cancelSummary
        assertNotNull(summary)
        assertEquals(3, summary?.affectedBookingCount)
        assertEquals(6, summary?.releasedSeatCount)
        assertEquals(2, summary?.createdRefundObligationCount)
        assertEquals(800_000L, summary?.totalAuthorizedRefundVnd)
        assertTrue(vm.state.value.notifyRefreshTripsEvent)
        assertTrue(vm.state.value.notifyRefreshAfterCancelEvent)
        assertFalse(vm.state.value.cancelDialog.visible)
    }

    @Test
    fun handlesTripNotCancellableVersionConflictForbiddenUnknownAndAt13() = runTest {
        val gw = FakeStaffTripManagementGateway()
        var detailLoadCount = 0
        gw.tripDetailProvider = { id ->
            detailLoadCount += 1
            ApiResult.Success(
                FakeStaffTripManagementGateway.defaultTripDetail(
                    tripId = id,
                    status = "OPEN",
                    confirmedSeats = 4,
                    canManageTrips = true,
                ),
            )
        }
        val vm = StaffTripDetailViewModel(gw, gw)
        vm.load("trip-1")
        advanceUntilIdle()

        vm.openCancelTripStep1()
        vm.proceedToCancelTripStep2()
        val keptReason = "Sự cố kỹ thuật đột xuất, buộc phải hủy chuyến."
        vm.onCancelTripReasonChange(keptReason)

        // 1. TRIP_NOT_CANCELLABLE preserves reason
        gw.cancelTripHandler = { _, _ ->
            OperationOutcome.Failed(AppError.BusinessRule("Not cancellable", "TRIP_NOT_CANCELLABLE"), "k-1")
        }
        assertTrue(vm.confirmCancelTrip())
        advanceUntilIdle()
        assertEquals(SendState.FAILED, vm.state.value.cancelSendState)
        assertEquals(keptReason, vm.state.value.cancelDialog.reason)
        assertNotNull(vm.state.value.cancelActionError)

        // 2. VERSION_CONFLICT auto-reloads and preserves cancelActionError
        gw.cancelTripHandler = { _, _ ->
            OperationOutcome.Failed(AppError.VersionConflict("Stale version", "VERSION_CONFLICT"), "k-2")
        }
        val loadsBefore = detailLoadCount
        assertTrue(vm.confirmCancelTrip())
        advanceUntilIdle()
        assertTrue(detailLoadCount > loadsBefore)
        assertEquals(SendState.FAILED, vm.state.value.cancelSendState)
        assertNotNull(vm.state.value.cancelActionError)

        // Normal load() resets FAILED -> NOT_SENT when pending == null
        vm.load("trip-1")
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vm.state.value.cancelSendState)
        assertNull(vm.state.value.cancelActionError)

        // 3. UNKNOWN + reconcileCancelTripOperation + reset when pending == null
        gw.cancelTripHandler = { _, _ ->
            OperationOutcome.UnknownOutcome("k-ephemeral", StaffTripDetailViewModel.OP_CANCEL_TRIP, "Timeout")
        }
        assertTrue(vm.confirmCancelTrip())
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.cancelSendState)

        // Dismiss dialog -> pendingCancelOperation remains for outer SendStateBanner
        vm.dismissCancelTripDialog()
        assertNotNull(vm.state.value.pendingCancelOperation)

        // Reload with no persisted pending -> resets UNKNOWN -> NOT_SENT
        vm.load("trip-1")
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vm.state.value.cancelSendState)
        assertNull(vm.state.value.pendingCancelOperation)

        // Persisted UNKNOWN -> reconcileCancelTripOperation resolves summary
        gw.seedUnknownOperation("k-persisted", StaffTripDetailViewModel.OP_CANCEL_TRIP, tripId = "trip-1")
        vm.load("trip-1")
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.cancelSendState)

        vm.checkPendingCancelResult()
        advanceUntilIdle()
        assertEquals(listOf("k-persisted"), gw.reconciledCancelKeys)
        assertNotNull(vm.state.value.cancelSummary)
        assertEquals(300_000L, vm.state.value.cancelSummary?.totalAuthorizedRefundVnd)

        // 4. 403 FORBIDDEN wipes RAM and closes dialog
        vm.dismissCancelSummary()
        vm.openCancelTripStep1()
        vm.proceedToCancelTripStep2()
        vm.onCancelTripReasonChange(keptReason)
        gw.cancelTripHandler = { _, _ ->
            OperationOutcome.Failed(AppError.Forbidden("Quyền quản lý chuyến đã bị thu hồi."), "k-403")
        }
        assertTrue(vm.confirmCancelTrip())
        advanceUntilIdle()
        assertTrue(vm.state.value.isForbidden)
        assertNull(vm.state.value.trip)
        assertFalse(vm.state.value.cancelDialog.visible)

        // 5. AT13 clearForSessionChange cancels in-flight cancelTrip and wipes RAM
        vm.load("trip-1")
        advanceUntilIdle()
        vm.openCancelTripStep1()
        vm.proceedToCancelTripStep2()
        vm.onCancelTripReasonChange(keptReason)
        val gate = CompletableDeferred<Unit>()
        gw.cancelTripHandler = { _, _ ->
            gate.await()
            OperationOutcome.Failed(AppError.ServerFailure("ignored"), "k-at13")
        }
        assertTrue(vm.confirmCancelTrip())
        vm.clearForSessionChange()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals("", vm.state.value.tripId)
        assertNull(vm.state.value.trip)
        assertFalse(vm.state.value.cancelDialog.visible)
        assertEquals(SendState.NOT_SENT, vm.state.value.cancelSendState)
    }
}
