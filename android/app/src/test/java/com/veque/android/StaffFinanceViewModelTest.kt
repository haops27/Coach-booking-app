package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.staff_finance.FakeStaffFinanceGateway
import com.veque.android.feature.staff_finance.StaffFinanceViewModel
import com.veque.android.feature.staff_finance.StaffPaymentClaimsResponse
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
class StaffFinanceViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val fixedNow: Instant = Instant.parse("2026-12-23T08:00:00Z")

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun locksReceiptAndReviewDialogsWhenCanReceiveMoneyIsFalse() = runTest {
        val gw = FakeStaffFinanceGateway()
        val claimNoPerm = FakeStaffFinanceGateway.defaultClaim(canReceiveMoney = false)
        gw.claimsProvider = { _, _, _ ->
            ApiResult.Success(StaffPaymentClaimsResponse("2026-12-23T08:00:00Z", listOf(claimNoPerm)))
        }

        val vm = StaffFinanceViewModel(gw, null) { fixedNow }
        vm.loadInitial()
        advanceUntilIdle()

        vm.openReceiptDialogForClaim(claimNoPerm)
        assertFalse(vm.state.value.receiptDialog.visible)

        vm.openReviewClaimDialog(claimNoPerm)
        assertFalse(vm.state.value.reviewDialog.visible)
    }

    @Test
    fun validatesReceiptAmountReferenceAndReviewNoteWhilePreservingFormData() = runTest {
        val gw = FakeStaffFinanceGateway()
        val claim = FakeStaffFinanceGateway.defaultClaim(canReceiveMoney = true)
        val vm = StaffFinanceViewModel(gw, null) { fixedNow }
        vm.loadInitial()
        advanceUntilIdle()

        // 1. RecordReceiptDialog validation
        vm.openReceiptDialogForClaim(claim)
        assertTrue(vm.state.value.receiptDialog.visible)
        assertEquals("100000", vm.state.value.receiptDialog.amountVndInput)
        assertEquals("BANK_TRANSFER", vm.state.value.receiptDialog.method)
        assertEquals("claim-1", vm.state.value.receiptDialog.claimId)

        // amountVnd <= 0 rejected while keeping referenceText
        vm.onReceiptAmountChange("0")
        assertFalse(vm.submitRecordReceipt())
        assertNotNull(vm.state.value.receiptDialog.amountError)
        assertEquals("VCB 221226 DEMO 001", vm.state.value.receiptDialog.referenceText)

        // referenceText < 2 and > 120 rejected while keeping valid amount
        vm.onReceiptAmountChange("100000")
        vm.onReceiptReferenceChange("a")
        assertFalse(vm.submitRecordReceipt())
        assertNotNull(vm.state.value.receiptDialog.referenceError)
        assertEquals("100000", vm.state.value.receiptDialog.amountVndInput)

        vm.onReceiptReferenceChange("R".repeat(121))
        assertFalse(vm.submitRecordReceipt())
        assertNotNull(vm.state.value.receiptDialog.referenceError)

        // 2. ReviewClaimDialog validation (reviewNote 2..300)
        vm.dismissReceiptDialog()
        vm.openReviewClaimDialog(claim)
        assertTrue(vm.state.value.reviewDialog.visible)

        vm.onReviewNoteChange("x")
        assertFalse(vm.submitReviewClaim())
        assertNotNull(vm.state.value.reviewDialog.noteError)

        vm.onReviewNoteChange("N".repeat(301))
        assertFalse(vm.submitReviewClaim())
        assertNotNull(vm.state.value.reviewDialog.noteError)

        vm.onReviewNoteChange("Chưa thấy tiền vào sao kê, đề nghị khách kiểm tra lại mã.")
        assertTrue(vm.submitReviewClaim())
        advanceUntilIdle()
        assertFalse(vm.state.value.reviewDialog.visible)
        assertEquals(1, gw.reviewedClaims.size)
    }

    @Test
    fun handles409DuplicateReferenceClaimMatchedClaimNotReviewableAnd403Forbidden() = runTest {
        val gw = FakeStaffFinanceGateway()
        val claim = FakeStaffFinanceGateway.defaultClaim(canReceiveMoney = true)
        val vm = StaffFinanceViewModel(gw, null) { fixedNow }
        vm.loadInitial()
        advanceUntilIdle()

        vm.openReceiptDialogForClaim(claim)

        // 1. 409 DUPLICATE_PAYMENT_REFERENCE keeps form data intact
        gw.recordReceiptHandler = { _, _ ->
            OperationOutcome.Failed(
                AppError.BusinessRule("Mã giao dịch đã tồn tại.", "DUPLICATE_PAYMENT_REFERENCE"),
                "k-dup",
            )
        }
        assertTrue(vm.submitRecordReceipt())
        advanceUntilIdle()
        assertEquals("DUPLICATE_PAYMENT_REFERENCE", vm.state.value.receiptDialog.submitErrorCode)
        assertTrue(vm.state.value.receiptDialog.submitError!!.contains("2 lần"))
        assertEquals("100000", vm.state.value.receiptDialog.amountVndInput)
        assertEquals("VCB 221226 DEMO 001", vm.state.value.receiptDialog.referenceText)

        // 2. 409 CLAIM_ALREADY_MATCHED keeps form data intact
        gw.recordReceiptHandler = { _, _ ->
            OperationOutcome.Failed(
                AppError.BusinessRule("Khai báo đã khớp trước đó.", "CLAIM_ALREADY_MATCHED"),
                "k-matched",
            )
        }
        assertTrue(vm.submitRecordReceipt())
        advanceUntilIdle()
        assertEquals("CLAIM_ALREADY_MATCHED", vm.state.value.receiptDialog.submitErrorCode)
        assertEquals("100000", vm.state.value.receiptDialog.amountVndInput)

        // 3. 409 CLAIM_NOT_REVIEWABLE on reviewPaymentClaim
        vm.dismissReceiptDialog()
        vm.openReviewClaimDialog(claim)
        vm.onReviewNoteChange("Không tìm thấy giao dịch trên sao kê.")
        gw.reviewClaimHandler = { _, _ ->
            OperationOutcome.Failed(
                AppError.BusinessRule("Khai báo đã xử lý xong.", "CLAIM_NOT_REVIEWABLE"),
                "k-not-rev",
            )
        }
        assertTrue(vm.submitReviewClaim())
        advanceUntilIdle()
        assertEquals("CLAIM_NOT_REVIEWABLE", vm.state.value.reviewDialog.submitErrorCode)
        assertTrue(vm.state.value.reviewDialog.visible)

        // 4. 403 FORBIDDEN wipes RAM state & closes dialog
        gw.reviewClaimHandler = { _, _ ->
            OperationOutcome.Failed(AppError.Forbidden("Quyền thu tiền đã bị thu hồi."), "k-403")
        }
        assertTrue(vm.submitReviewClaim())
        advanceUntilIdle()
        assertTrue(vm.state.value.permissionRevoked)
        assertTrue(vm.state.value.items.isEmpty())
        assertFalse(vm.state.value.reviewDialog.visible)
    }

    @Test
    fun unknownReceiptAndReviewOperationsReconcileViaDedicatedGatewayMethods() = runTest {
        val gw = FakeStaffFinanceGateway()
        val claim = FakeStaffFinanceGateway.defaultClaim(canReceiveMoney = true)
        val vm = StaffFinanceViewModel(gw, null) { fixedNow }
        vm.loadInitial()
        advanceUntilIdle()

        // 1. RECORD_PAYMENT_RECEIPT -> UNKNOWN -> reconcileReceiptOperation
        vm.openReceiptDialogForClaim(claim)
        gw.recordReceiptHandler = { _, _ ->
            OperationOutcome.UnknownOutcome("receipt-unknown-1", StaffFinanceViewModel.OP_RECORD_PAYMENT_RECEIPT, "Timeout")
        }
        assertTrue(vm.submitRecordReceipt())
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.receiptDialog.sendState)
        assertFalse(vm.state.value.receiptDialog.canSubmit)

        vm.checkPendingReceiptResult()
        advanceUntilIdle()
        assertEquals(listOf("receipt-unknown-1"), gw.reconciledReceiptKeys)
        assertFalse(vm.state.value.receiptDialog.visible)
        assertNull(vm.state.value.pendingReceiptOp)

        // 2. REVIEW_PAYMENT_CLAIM -> UNKNOWN -> reconcileReviewClaimOperation
        vm.openReviewClaimDialog(claim)
        vm.onReviewNoteChange("Cần khách gửi thêm ảnh biên lai chuyển khoản.")
        gw.reviewClaimHandler = { _, _ ->
            OperationOutcome.UnknownOutcome("review-unknown-1", StaffFinanceViewModel.OP_REVIEW_PAYMENT_CLAIM, "Timeout")
        }
        assertTrue(vm.submitReviewClaim())
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.reviewDialog.sendState)
        assertFalse(vm.state.value.reviewDialog.canSubmit)

        vm.checkPendingReviewResult()
        advanceUntilIdle()
        assertEquals(listOf("review-unknown-1"), gw.reconciledReviewKeys)
        assertFalse(vm.state.value.reviewDialog.visible)
        assertNull(vm.state.value.pendingReviewOp)
    }

    @Test
    fun clearForSessionChangeCancelsInFlightJobsAndWipesRamStateAndDialogs() = runTest {
        val gate = CompletableDeferred<Unit>()
        val gw = FakeStaffFinanceGateway()
        val claim = FakeStaffFinanceGateway.defaultClaim(canReceiveMoney = true)
        val vm = StaffFinanceViewModel(gw, null) { fixedNow }
        vm.loadInitial()
        advanceUntilIdle()

        vm.openReceiptDialogForClaim(claim)
        gw.recordReceiptHandler = { _, _ ->
            gate.await()
            OperationOutcome.Succeeded(FakeStaffFinanceGateway.defaultStaffDetail(), "k-late")
        }
        assertTrue(vm.submitRecordReceipt())

        vm.clearForSessionChange()
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(vm.state.value.items.isEmpty())
        assertFalse(vm.state.value.receiptDialog.visible)
        assertEquals("", vm.state.value.receiptDialog.referenceText)
        assertFalse(vm.state.value.reviewDialog.visible)
    }

    @Test
    fun openReviewClaimDialogLocksInUnknownWhenPendingPayloadHasNoBookingId() = runTest {
        val gw = FakeStaffFinanceGateway()
        val key = "review-no-booking-id-key"
        gw.seedUnknownOperationWithRawPayload(
            clientKey = key,
            operationType = StaffFinanceViewModel.OP_REVIEW_PAYMENT_CLAIM,
            payloadJson = """{"decision":"NEEDS_REVIEW","reviewNote":"Thiếu bookingId như StaffFinanceRepository thật"}""",
        )

        val claim = FakeStaffFinanceGateway.defaultClaim(bookingId = "b-any-1", canReceiveMoney = true)
        val vm = StaffFinanceViewModel(gw, null) { fixedNow }
        vm.loadInitial()
        advanceUntilIdle()

        vm.openReviewClaimDialog(claim)
        assertTrue(vm.state.value.reviewDialog.visible)
        assertEquals(SendState.UNKNOWN, vm.state.value.reviewDialog.sendState)
        assertEquals(key, vm.state.value.reviewDialog.pendingOperation?.clientKey)
        assertFalse(vm.state.value.reviewDialog.canSubmit)
    }
}
