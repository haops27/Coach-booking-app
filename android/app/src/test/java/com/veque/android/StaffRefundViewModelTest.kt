package com.veque.android

import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.staff_finance.FakeStaffRefundGateway
import com.veque.android.feature.staff_finance.StaffRefundViewModel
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
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class StaffRefundViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val fixedNow = Instant.parse("2026-12-23T12:00:00Z") // 19:00 VN

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun locksActionsWhenCanRefundIsFalseOrStatusNotOpen() = runTest {
        val gw = FakeStaffRefundGateway()
        val noPerm = FakeStaffRefundGateway.sampleObligation("ob-noperm", status = "OPEN", canRefund = false)
        val closed = FakeStaffRefundGateway.sampleObligation("ob-closed", authorizedVnd = 300_000L, refundedVnd = 300_000L, status = "CLOSED", canRefund = true)
        val voided = FakeStaffRefundGateway.sampleObligation("ob-void", status = "VOID", canRefund = true)
        gw.obligations.addAll(listOf(noPerm, closed, voided))

        val vm = StaffRefundViewModel(gw, nowProvider = { fixedNow })
        vm.loadInitial()
        advanceUntilIdle()

        assertFalse(vm.state.value.canRecordRefund(noPerm))
        assertFalse(vm.state.value.canRecordRefund(closed))
        assertFalse(vm.state.value.canRecordRefund(voided))

        vm.openRecordRefundDialog(noPerm)
        assertFalse(vm.state.value.refundDialog.visible)
        vm.openRecordRefundDialog(closed)
        assertFalse(vm.state.value.refundDialog.visible)
    }

    @Test
    fun validatesFieldsAndPreservesFormOnValidationAndBusinessErrors() = runTest {
        val gw = FakeStaffRefundGateway()
        val ob = FakeStaffRefundGateway.sampleObligation("ob-1", authorizedVnd = 300_000L, refundedVnd = 100_000L, status = "OPEN")
        gw.obligations.add(ob)

        val vm = StaffRefundViewModel(gw, nowProvider = { fixedNow })
        vm.loadInitial()
        advanceUntilIdle()

        vm.openRecordRefundDialog(ob)
        assertTrue(vm.state.value.refundDialog.visible)
        assertEquals("200000", vm.state.value.refundDialog.amountVndInput)

        // 1. amount <= 0
        vm.onAmountChange("0")
        vm.onRecipientNameChange("Nguyễn Thị Hương")
        vm.onReferenceTextChange("VCB REFUND 001")
        assertFalse(vm.submitRecordRefund())
        assertNotNull(vm.state.value.refundDialog.amountError)
        assertEquals("VCB REFUND 001", vm.state.value.refundDialog.referenceText)

        // 2. amount > refundRemainingVnd (200_000)
        vm.onAmountChange("250000")
        assertFalse(vm.submitRecordRefund())
        assertNotNull(vm.state.value.refundDialog.amountError)

        // 3. recipientName < 2 and > 120
        vm.onAmountChange("200000")
        vm.onRecipientNameChange("A")
        assertFalse(vm.submitRecordRefund())
        assertNotNull(vm.state.value.refundDialog.recipientNameError)

        vm.onRecipientNameChange("N".repeat(121))
        assertFalse(vm.submitRecordRefund())
        assertNotNull(vm.state.value.refundDialog.recipientNameError)

        // 4. referenceText < 2 and > 120
        vm.onRecipientNameChange("Nguyễn Thị Hương")
        vm.onReferenceTextChange("X")
        assertFalse(vm.submitRecordRefund())
        assertNotNull(vm.state.value.refundDialog.referenceError)

        vm.onReferenceTextChange("R".repeat(121))
        assertFalse(vm.submitRecordRefund())
        assertNotNull(vm.state.value.refundDialog.referenceError)

        // 5. Business errors preserve entered fields
        vm.onReferenceTextChange("VCB REFUND 231226 001")
        vm.onRecipientAccountChange("1234567890")
        val errorCodes = listOf(
            "DUPLICATE_REFUND_REFERENCE",
            "REFUND_EXCEEDS_OBLIGATION",
            "INSUFFICIENT_RECEIPT_BALANCE",
        )
        for (code in errorCodes) {
            gw.nextRecordOutcome = OperationOutcome.Failed(AppError.BusinessRule("Err $code", code), "k-$code")
            assertTrue(vm.submitRecordRefund())
            advanceUntilIdle()
            assertEquals(SendState.FAILED, vm.state.value.sendState)
            assertEquals("200000", vm.state.value.refundDialog.amountVndInput)
            assertEquals("VCB REFUND 231226 001", vm.state.value.refundDialog.referenceText)
            assertEquals("1234567890", vm.state.value.refundDialog.recipientAccount)
        }

        // 6. 403 FORBIDDEN clears RAM and closes dialog
        gw.nextRecordOutcome = OperationOutcome.Failed(AppError.Forbidden("Thiếu quyền canRefund."), "k-403")
        assertTrue(vm.submitRecordRefund())
        advanceUntilIdle()
        assertTrue(vm.state.value.permissionRevoked)
        assertTrue(vm.state.value.items.isEmpty())
        assertFalse(vm.state.value.refundDialog.visible)
    }

    @Test
    fun handlesUnknownReconcileResetOnRefreshAndClearForSessionChangeAt13() = runTest {
        val gw = FakeStaffRefundGateway()
        val ob = FakeStaffRefundGateway.sampleObligation("ob-1", authorizedVnd = 300_000L, refundedVnd = 0L, status = "OPEN")
        gw.obligations.add(ob)

        val vm = StaffRefundViewModel(gw, nowProvider = { fixedNow })
        vm.loadInitial()
        advanceUntilIdle()

        // 1. UNKNOWN without persisted pending -> refresh resets UNKNOWN -> NOT_SENT
        vm.openRecordRefundDialog(ob)
        vm.onReferenceTextChange("VCB REFUND 001")
        gw.nextRecordOutcome = OperationOutcome.UnknownOutcome(
            clientKey = "k-ephemeral",
            operationType = "RECORD_REFUND_PAYMENT",
            message = "Timeout",
        )
        assertTrue(vm.submitRecordRefund())
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)

        vm.dismissRecordRefundDialog()
        assertFalse(vm.state.value.refundDialog.visible)
        assertNotNull(vm.state.value.pendingOperation)

        vm.refresh()
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
        assertNull(vm.state.value.pendingOperation)

        // 2. Persisted UNKNOWN -> reconcile resolves cleanly
        gw.seedUnknownRefundOp("k-persisted", "ob-1")
        vm.refresh()
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)

        val closedOb = ob.copy(refundedVnd = 300_000L, refundRemainingVnd = 0L, status = "CLOSED")
        gw.obligations[0] = closedOb
        gw.nextReconcileOutcome = OperationOutcome.Succeeded(closedOb, "k-persisted")
        vm.checkPendingResult()
        advanceUntilIdle()

        assertEquals(listOf("k-persisted"), gw.reconciledKeys)
        assertEquals("CLOSED", vm.state.value.items.single().status)
        assertNull(vm.state.value.pendingOperation)

        // 3. AT13 clearForSessionChange cancels in-flight submit and wipes RAM
        gw.obligations[0] = ob
        vm.refresh()
        advanceUntilIdle()
        vm.openRecordRefundDialog(ob)
        vm.onReferenceTextChange("VCB REFUND 002")
        val gate = CompletableDeferred<Unit>()
        gw.onRecordSuspending = { gate.await() }
        gw.nextRecordOutcome = null
        assertTrue(vm.submitRecordRefund())

        vm.clearForSessionChange()
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(vm.state.value.items.isEmpty())
        assertFalse(vm.state.value.refundDialog.visible)
        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
    }

    @Test
    fun emptyPaidAtReturnsRefundSpecificVietnameseValidationMessage() = runTest {
        val gw = FakeStaffRefundGateway()
        val ob = FakeStaffRefundGateway.sampleObligation("ob-1", authorizedVnd = 300_000L, refundedVnd = 0L, status = "OPEN")
        gw.obligations.add(ob)

        val vm = StaffRefundViewModel(gw, nowProvider = { fixedNow })
        vm.loadInitial()
        advanceUntilIdle()

        vm.openRecordRefundDialog(ob)
        vm.onReferenceTextChange("VCB REFUND 001")
        vm.onPaidAtChange("   ")
        assertFalse(vm.submitRecordRefund())

        val paidAtErr = vm.state.value.refundDialog.paidAtError
        assertNotNull(paidAtErr)
        assertTrue(paidAtErr!!.contains("thời điểm chi hoàn"))
        assertFalse(paidAtErr.contains("thời điểm thực nhận"))
    }
}
