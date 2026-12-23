package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.staff_trips.FakeStaffTripManagementGateway
import com.veque.android.feature.staff_trips.StaffTripDetailViewModel
import com.veque.android.feature.staff_trips.StaffTripFormViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class StaffTripFormViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val fixedNow: Instant = Instant.parse("2026-12-23T08:00:00Z") // 15:00 VN

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun fillValidCreateForm(vm: StaffTripFormViewModel) {
        vm.onCodeChange("DEMO-TRIP-5")
        vm.onDepartureAtChange("06/02/2027 08:00")
        vm.onArrivalEstimateAtChange("07/02/2027 09:00")
        vm.onSellableCapacityChange("36")
        vm.onBaseFareVndChange("650000")
        val stops = vm.state.value.stops
        vm.updateStopName(stops[0].localId, "Bến xe Miền Đông mới")
        vm.updateStopAddress(stops[0].localId, "TP Thủ Đức, TP HCM")
        vm.updateStopName(stops[1].localId, "Bến xe Bắc Vinh")
        vm.updateStopAddress(stops[1].localId, "TP Vinh, Nghệ An")
        vm.onChildRulesChange("DEMO: trẻ dưới 6 tuổi theo thỏa thuận.")
        vm.onLuggageRulesChange("DEMO: tối đa 2 kiện tiêu chuẩn.")
        vm.onChangeCancelRulesChange("DEMO: báo trước 24h.")
        vm.onPayeeNameChange("Nhà xe A (Demo)")
        vm.onPayeeAccountChange("DEMO-ACC-001")
        vm.onBankNameChange("Ngân hàng Demo")
    }

    @Test
    fun validatesPastDepartureStopsAndPaymentMethodsOnCreate() = runTest {
        val gw = FakeStaffTripManagementGateway()
        val vm = StaffTripFormViewModel(gw, gw) { fixedNow }

        vm.initCreate()
        advanceUntilIdle()
        assertTrue(vm.state.value.canManageTrips)

        fillValidCreateForm(vm)

        // 1. Past departure time blocked for new trip
        vm.onDepartureAtChange("22/12/2026 10:00")
        assertFalse(vm.submitCreateTrip())
        assertNotNull(vm.state.value.fieldErrors["departureAt"])

        // 2. Missing pickup/dropoff order blocked (both pickup only, no dropoff)
        vm.onDepartureAtChange("06/02/2027 08:00")
        val secondStopId = vm.state.value.stops[1].localId
        vm.toggleStopDropoff(secondStopId, false)
        vm.toggleStopPickup(secondStopId, true)
        assertFalse(vm.submitCreateTrip())
        assertNotNull(vm.state.value.fieldErrors["stops"])

        // Restore dropoff
        vm.toggleStopPickup(secondStopId, false)
        vm.toggleStopDropoff(secondStopId, true)

        // 3. Both allowCashOnBoard and allowBankTransfer false -> blocked
        vm.onAllowCashOnBoardChange(false)
        vm.onAllowBankTransferChange(false)
        assertFalse(vm.submitCreateTrip())
        assertNotNull(vm.state.value.fieldErrors["policy.paymentMethods"])

        // Fix payment methods -> succeeds with UTC ISO & 3 standard payeeSnapshot keys
        vm.onAllowBankTransferChange(true)
        assertTrue(vm.submitCreateTrip())
        advanceUntilIdle()

        val req = gw.createdRequests.single()
        assertEquals("2027-02-06T01:00:00Z", req.departureAt)
        assertEquals("2027-02-07T02:00:00Z", req.arrivalEstimateAt)
        assertEquals(650_000L, req.baseFareVnd)
        assertEquals(JsonPrimitive("Nhà xe A (Demo)"), req.policy.payeeSnapshot["payeeName"])
        assertEquals(JsonPrimitive("DEMO-ACC-001"), req.policy.payeeSnapshot["payeeAccount"])
        assertEquals(JsonPrimitive("Ngân hàng Demo"), req.policy.payeeSnapshot["bankName"])
        assertNotNull(vm.state.value.savedEvent)
    }

    @Test
    fun editModeBlocksCapacityBelowConfirmedAndHandles409And403() = runTest {
        val gw = FakeStaffTripManagementGateway()
        var detailCalls = 0
        gw.tripDetailProvider = { id ->
            detailCalls++
            ApiResult.Success(
                FakeStaffTripManagementGateway.defaultTripDetail(
                    tripId = id,
                    rowVersion = if (detailCalls == 1) 1 else 2,
                    confirmedSeats = 12,
                    sellableCapacity = 36,
                ),
            )
        }

        val vm = StaffTripFormViewModel(gw, gw) { fixedNow }
        vm.initEdit("trip-1")
        advanceUntilIdle()

        // Client-side guard: sellableCapacity < confirmedSeats (11 < 12)
        vm.onSellableCapacityChange("11")
        assertFalse(vm.submitUpdateTrip())
        assertTrue(vm.state.value.fieldErrors["sellableCapacity"]!!.contains("12"))

        // Server 409 CAPACITY_BELOW_CONFIRMED -> keeps form data & maps inline error
        vm.onSellableCapacityChange("15")
        gw.updateHandler = { _, _ ->
            OperationOutcome.Failed(
                AppError.BusinessRule("Sức chứa nhỏ hơn số chỗ đã xác nhận.", "CAPACITY_BELOW_CONFIRMED"),
                "k-cap",
            )
        }
        assertTrue(vm.submitUpdateTrip())
        advanceUntilIdle()
        assertEquals("CAPACITY_BELOW_CONFIRMED", vm.state.value.actionErrorCode)
        assertEquals("15", vm.state.value.sellableCapacityInput)
        assertNotNull(vm.state.value.fieldErrors["sellableCapacity"])

        // Server 409 INVALID_TRIP_TRANSITION
        gw.updateHandler = { _, _ ->
            OperationOutcome.Failed(
                AppError.BusinessRule("Chuyến đã khởi hành không thể sửa.", "INVALID_TRIP_TRANSITION"),
                "k-trans",
            )
        }
        assertTrue(vm.submitUpdateTrip())
        advanceUntilIdle()
        assertEquals("INVALID_TRIP_TRANSITION", vm.state.value.actionErrorCode)

        // Server 409 VERSION_CONFLICT -> reloads detail (rowVersion 1 -> 2) & preserves actionError
        gw.updateHandler = { _, _ ->
            OperationOutcome.Failed(
                AppError.VersionConflict("Chuyến vừa được nhân viên khác cập nhật.", "VERSION_CONFLICT"),
                "k-ver",
            )
        }
        assertTrue(vm.submitUpdateTrip())
        advanceUntilIdle()
        assertEquals(2, detailCalls)
        assertEquals(2, vm.state.value.rowVersion)
        assertEquals("Chuyến vừa được nhân viên khác cập nhật.", vm.state.value.actionError)

        // Server 403 FORBIDDEN -> wipes RAM state
        gw.publishPolicyHandler = { _, _ ->
            OperationOutcome.Failed(AppError.Forbidden("Quyền quản lý chuyến đã bị thu hồi."), "k-403")
        }
        assertTrue(vm.submitPublishPolicy())
        advanceUntilIdle()
        assertTrue(vm.state.value.permissionRevoked)
        assertEquals("", vm.state.value.code)
        assertTrue(vm.state.value.stops.isEmpty())
    }

    @Test
    fun unknownOperationLocksSubmitAndReconcilesViaManagementGateway() = runTest {
        val gw = FakeStaffTripManagementGateway()
        val key = "update-unknown-key-1"
        gw.seedUnknownOperation(
            clientKey = key,
            operationType = StaffTripFormViewModel.OP_UPDATE_TRIP,
            tripId = "trip-1",
        )

        // Different tripId must NOT be locked
        val vmOther = StaffTripFormViewModel(gw, gw) { fixedNow }
        vmOther.initEdit("trip-2")
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vmOther.state.value.sendState)
        assertTrue(vmOther.state.value.canSubmit)

        // Matching tripId MUST be locked in SendState.UNKNOWN
        val vmSame = StaffTripFormViewModel(gw, gw) { fixedNow }
        vmSame.initEdit("trip-1")
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vmSame.state.value.sendState)
        assertFalse(vmSame.state.value.canSubmit)

        vmSame.checkPendingResult()
        advanceUntilIdle()
        assertEquals(listOf(key), gw.reconciledKeys)
        assertEquals(SendState.SYNCED, vmSame.state.value.sendState)
        assertNotNull(vmSame.state.value.savedEvent)
    }

    @Test
    fun clearForSessionChangeCancelsInFlightAndWipesRamState() = runTest {
        val gate = CompletableDeferred<Unit>()
        val gw = FakeStaffTripManagementGateway()
        gw.metadataProvider = {
            gate.await()
            ApiResult.Success(FakeStaffTripManagementGateway.defaultMetadata())
        }

        val vm = StaffTripFormViewModel(gw, gw) { fixedNow }
        vm.initCreate()
        vm.onCodeChange("PRIVATE-TRIP")
        vm.clearForSessionChange()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals("", vm.state.value.code)
        assertFalse(vm.state.value.loading)
        assertTrue(vm.state.value.operators.isEmpty())
    }

    @Test
    fun staffTripDetailCloseTripAndUnknownStatusReconcile() = runTest {
        val gw = FakeStaffTripManagementGateway()
        val vm = StaffTripDetailViewModel(gw, gw)

        vm.load("trip-1")
        advanceUntilIdle()
        assertEquals("OPEN", vm.state.value.trip?.status)
        assertTrue(vm.state.value.canManageTripActions)

        // Open close dialog & confirm -> CLOSED + refresh trips event
        vm.openCloseTripDialog()
        assertTrue(vm.state.value.showCloseTripDialog)
        vm.onCloseTripReasonChange("Đủ danh sách khách")
        vm.confirmCloseTrip()
        advanceUntilIdle()

        assertFalse(vm.state.value.showCloseTripDialog)
        assertEquals("CLOSED", vm.state.value.trip?.status)
        assertTrue(vm.state.value.notifyRefreshTripsEvent)
        assertEquals("CLOSED", gw.statusChangeRequests.single().second.targetStatus)

        // Re-open (CLOSED -> OPEN) hits UnknownOutcome -> locks & reconciles
        gw.changeStatusHandler = { _, _ ->
            OperationOutcome.UnknownOutcome("status-unknown-1", StaffTripDetailViewModel.OP_CHANGE_TRIP_STATUS, "Timeout")
        }
        vm.publishTrip()
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.statusSendState)
        assertFalse(vm.state.value.canManageTripActions)

        vm.checkPendingStatusResult()
        advanceUntilIdle()
        assertEquals(listOf("status-unknown-1"), gw.reconciledKeys)
        assertEquals(SendState.SYNCED, vm.state.value.statusSendState)
    }
}
