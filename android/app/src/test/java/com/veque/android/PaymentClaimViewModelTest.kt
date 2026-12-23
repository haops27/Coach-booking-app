package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.BookingDetailViewModel
import com.veque.android.feature.booking.FakeBookingGateway
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.resolveRemainingMoneyLabel
import com.veque.android.feature.payments.FakePaymentGateway
import com.veque.android.feature.payments.PaymentClaimValidator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
class PaymentClaimViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val fixedNow: Instant = Instant.parse("2026-12-22T16:00:00Z") // 23:00 VN

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun validatesClaimAmountReferenceLengthAndPreservesValidFieldsOnError() = runTest {
        val bookingGw = FakeBookingGateway()
        val paymentGw = FakePaymentGateway()
        val vm = BookingDetailViewModel(bookingGw, paymentGw) { fixedNow }

        vm.load(FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM)
        advanceUntilIdle()

        vm.openPaymentClaimDialog()
        advanceUntilIdle()

        // Verify payeeSnapshot 3 standard keys extracted
        val payee = vm.state.value.paymentClaim.payeeInfo
        assertEquals("Nhà xe A (Demo)", payee.payeeName)
        assertEquals("DEMO-ACC-001", payee.payeeAccount)
        assertEquals("Ngân hàng Demo", payee.bankName)

        // 1. claimedVnd <= 0 rejected while preserving valid paidAt & referenceText
        vm.onPaymentClaimAmountChange("0")
        vm.onPaymentClaimPaidAtChange("22/12/2026 22:30")
        vm.onPaymentClaimReferenceChange("VCB 221226 DEMO 001")
        assertFalse(vm.submitPaymentClaim())
        assertNotNull(vm.state.value.paymentClaim.claimedVndError)
        assertEquals("22/12/2026 22:30", vm.state.value.paymentClaim.claimedPaidAtVnInput)
        assertEquals("VCB 221226 DEMO 001", vm.state.value.paymentClaim.referenceText)

        // 2. referenceText < 2 chars rejected while preserving valid amount
        vm.onPaymentClaimAmountChange("100000")
        vm.onPaymentClaimReferenceChange("a")
        assertFalse(vm.submitPaymentClaim())
        assertNotNull(vm.state.value.paymentClaim.referenceTextError)
        assertEquals("100000", vm.state.value.paymentClaim.claimedVndInput)

        // 3. referenceText > 120 chars rejected
        vm.onPaymentClaimReferenceChange("R".repeat(121))
        assertFalse(vm.submitPaymentClaim())
        assertNotNull(vm.state.value.paymentClaim.referenceTextError)

        // 4. Server failure keeps all valid form inputs intact for retry
        paymentGw.nextCreateOutcome = OperationOutcome.Failed(
            error = AppError.ServerFailure("Máy chủ tạm bận."),
            clientKey = "fail-key-1",
        )
        vm.onPaymentClaimReferenceChange("VCB 221226 DEMO 001")
        assertTrue(vm.submitPaymentClaim())
        advanceUntilIdle()

        assertEquals(SendState.FAILED, vm.state.value.paymentClaim.sendState)
        assertEquals("100000", vm.state.value.paymentClaim.claimedVndInput)
        assertEquals("22/12/2026 22:30", vm.state.value.paymentClaim.claimedPaidAtVnInput)
        assertEquals("VCB 221226 DEMO 001", vm.state.value.paymentClaim.referenceText)

        // 5. Valid retry succeeds and converts VN 24h time to ISO-8601 UTC
        paymentGw.nextCreateOutcome = null
        assertTrue(vm.submitPaymentClaim())
        advanceUntilIdle()

        val sent = paymentGw.createdRequests.last().second
        assertEquals(100_000L, sent.claimedVnd)
        assertEquals("2026-12-22T15:30:00Z", sent.claimedPaidAt)
        assertEquals("VCB 221226 DEMO 001", sent.referenceText)
        assertFalse(vm.state.value.paymentClaim.isOpen)
        assertTrue(vm.state.value.notifyRefreshBookingsEvent)
        // pendingClaimVnd increased, netFundsVnd remains 0 (BR02)
        val updatedPayments = paymentGw.paymentsByBookingId[FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM]!!
        assertEquals(100_000L, updatedPayments.moneySummary.pendingClaimVnd)
        assertEquals(0L, updatedPayments.moneySummary.netFundsVnd)
    }

    @Test
    fun hidesAndBlocksClaimSubmissionWhenAllowBankTransferIsFalse() = runTest {
        val bookingGw = FakeBookingGateway()
        val paymentGw = FakePaymentGateway()
        paymentGw.paymentsByBookingId[FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM] =
            FakePaymentGateway.defaultCashOnlyPayments(FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM)

        val vm = BookingDetailViewModel(bookingGw, paymentGw) { fixedNow }
        vm.load(FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM)
        advanceUntilIdle()

        vm.openPaymentClaimDialog()
        advanceUntilIdle()

        assertEquals(false, vm.state.value.paymentClaim.payments?.allowBankTransfer)
        assertFalse(vm.state.value.paymentClaim.canSubmit)

        vm.onPaymentClaimAmountChange("100000")
        vm.onPaymentClaimPaidAtChange("22/12/2026 22:30")
        vm.onPaymentClaimReferenceChange("VCB 221226")
        assertFalse(vm.submitPaymentClaim())
        assertTrue(paymentGw.createdRequests.isEmpty())
    }

    @Test
    fun unknownCreatePaymentClaimIsIsolatedByBookingIdAndReconcilesViaPaymentGateway() = runTest {
        val bookingGw = FakeBookingGateway()
        val paymentGw = FakePaymentGateway()
        val unknownKey = "93000000-0000-4000-8000-000000000099"
        paymentGw.seedUnknownClaimOperation(
            clientKey = unknownKey,
            bookingId = FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM,
        )

        // Unrelated booking must NOT be locked
        val vmOther = BookingDetailViewModel(bookingGw, paymentGw) { fixedNow }
        vmOther.load(FakeBookingGateway.BOOKING_ID_CONFIRMED)
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vmOther.state.value.paymentClaim.sendState)
        assertNull(vmOther.state.value.paymentClaim.pendingOperation)

        // Matching booking MUST be locked in SendState.UNKNOWN
        val vmSame = BookingDetailViewModel(bookingGw, paymentGw) { fixedNow }
        vmSame.load(FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM)
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vmSame.state.value.paymentClaim.sendState)
        assertEquals(unknownKey, vmSame.state.value.paymentClaim.pendingOperation?.clientKey)

        vmSame.openPaymentClaimDialog()
        advanceUntilIdle()
        assertFalse(vmSame.state.value.paymentClaim.canSubmit)

        // Reconcile via PaymentGateway -> closes dialog & triggers refresh_bookings event
        vmSame.checkPendingPaymentClaim()
        advanceUntilIdle()

        assertEquals(listOf(unknownKey), paymentGw.reconciledKeys)
        assertFalse(vmSame.state.value.paymentClaim.isOpen)
        assertNull(vmSame.state.value.paymentClaim.pendingOperation)
        assertTrue(vmSame.state.value.notifyRefreshBookingsEvent)
    }

    @Test
    fun clearForSessionChangeCancelsInFlightJobsAndWipesDialogAndRamState() = runTest {
        val bookingGw = FakeBookingGateway()
        val paymentGw = FakePaymentGateway()
        val gate = CompletableDeferred<Unit>()
        paymentGw.onGetPaymentsSuspending = { gate.await() }

        val vm = BookingDetailViewModel(bookingGw, paymentGw) { fixedNow }
        vm.load(FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM)
        advanceUntilIdle()

        vm.openPaymentClaimDialog()
        vm.onPaymentClaimAmountChange("150000")
        vm.onPaymentClaimReferenceChange("VCB PRIVATE REF")
        assertTrue(vm.state.value.paymentClaim.isOpen)
        assertTrue(vm.state.value.paymentClaim.loadingPayments)

        // Switch account / logout (AT13) while getBookingPayments is still in flight
        vm.clearForSessionChange()
        gate.complete(Unit)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals("", state.bookingId)
        assertNull(state.detail)
        assertFalse(state.paymentClaim.isOpen)
        assertEquals("", state.paymentClaim.claimedVndInput)
        assertEquals("", state.paymentClaim.referenceText)
        assertNull(state.paymentClaim.payments)
        assertNull(state.paymentClaim.pendingOperation)
    }

    @Test
    fun validatorRejectsFutureTimeBeyond10MinutesAndInvalidFormat() {
        val (isoBad, errBad) = PaymentClaimValidator.parseVnInputToUtcIso("2026-12-22 15:30", fixedNow)
        assertNull(isoBad)
        assertNotNull(errBad)

        // fixedNow = 23:00 VN -> 23:20 VN is 20 minutes in the future (> 10 min limit)
        val (isoFuture, errFuture) = PaymentClaimValidator.parseVnInputToUtcIso("22/12/2026 23:20", fixedNow)
        assertNull(isoFuture)
        assertNotNull(errFuture)

        // 22:30 VN = 15:30 UTC
        val (isoOk, errOk) = PaymentClaimValidator.parseVnInputToUtcIso("22/12/2026 22:30", fixedNow)
        assertEquals("2026-12-22T15:30:00Z", isoOk)
        assertNull(errOk)
    }

    @Test
    fun resolveRemainingMoneyLabelUsesCashOnBoardOnlyWhenAllowCashIsTrue() = runTest {
        val bookingGw = FakeBookingGateway()
        val baseConfirmed = (bookingGw.getBookingDetail(FakeBookingGateway.BOOKING_ID_CONFIRMED).first as ApiResult.Success)
            .data.data.copy(
                status = "CONFIRMED",
                moneySummary = MoneySummaryDto(
                    dueVnd = 200_000L,
                    netFundsVnd = 100_000L,
                    remainingVnd = 100_000L,
                    excessVnd = 0L,
                    pendingClaimVnd = 0L,
                ),
            )

        // AT03: CONFIRMED + allowCashOnBoard = true -> "Còn phải trả khi lên xe"
        val cashAllowedPayments = FakePaymentGateway.defaultBankAllowedPayments(baseConfirmed.bookingId)
            .copy(allowCashOnBoard = true, prepayVnd = 0L)
        assertEquals(
            "Còn phải trả khi lên xe",
            resolveRemainingMoneyLabel(baseConfirmed, cashAllowedPayments),
        )

        // AT04: CONFIRMED + allowCashOnBoard = false (bank transfer only) -> "Còn phải trả"
        val bankOnlyQuote = baseConfirmed.currentQuote?.copy(
            termsSnapshot = JsonObject(
                mapOf("paymentMethods" to JsonArray(listOf(JsonPrimitive("BANK_TRANSFER")))),
            ),
        )
        val bankOnlyDetail = baseConfirmed.copy(currentQuote = bankOnlyQuote)
        val bankOnlyPayments = FakePaymentGateway.defaultBankAllowedPayments(baseConfirmed.bookingId)
            .copy(allowCashOnBoard = false, allowBankTransfer = true, prepayVnd = 100_000L)
        assertEquals(
            "Còn phải trả",
            resolveRemainingMoneyLabel(bankOnlyDetail, bankOnlyPayments),
        )
        // Also when payments is not loaded yet and quote has only BANK_TRANSFER
        assertEquals(
            "Còn phải trả",
            resolveRemainingMoneyLabel(bankOnlyDetail, null),
        )
    }

    @Test
    fun submitPaymentClaimMapsServerValidationFieldsInlineAndPreservesFormData() = runTest {
        val bookingGw = FakeBookingGateway()
        val paymentGw = FakePaymentGateway()
        val vm = BookingDetailViewModel(bookingGw, paymentGw) { fixedNow }

        vm.load(FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM)
        advanceUntilIdle()
        vm.openPaymentClaimDialog()
        advanceUntilIdle()

        vm.onPaymentClaimAmountChange("150000")
        vm.onPaymentClaimPaidAtChange("22/12/2026 22:30")
        vm.onPaymentClaimReferenceChange("VCB 221226 REF 001")

        paymentGw.nextCreateOutcome = OperationOutcome.Failed(
            error = AppError.Validation(
                message = "Dữ liệu khai báo không hợp lệ.",
                fields = mapOf(
                    "claimedVnd" to "Số tiền vượt hạn mức cho phép.",
                    "claimedPaidAt" to "Thời điểm chuyển không hợp lệ trên máy chủ.",
                    "referenceText" to "Mã tham chiếu chứa ký tự không hợp lệ.",
                    "bookingId" to "Đơn không hỗ trợ thao tác này.",
                ),
            ),
            clientKey = "val-key-1",
        )

        assertTrue(vm.submitPaymentClaim())
        advanceUntilIdle()

        val claim = vm.state.value.paymentClaim
        assertEquals(SendState.FAILED, claim.sendState)
        assertEquals("Số tiền vượt hạn mức cho phép.", claim.claimedVndError)
        assertEquals("Thời điểm chuyển không hợp lệ trên máy chủ.", claim.claimedPaidAtError)
        assertEquals("Mã tham chiếu chứa ký tự không hợp lệ.", claim.referenceTextError)
        assertEquals("Đơn không hỗ trợ thao tác này.", claim.submitError)
        // Form data must remain intact
        assertEquals("150000", claim.claimedVndInput)
        assertEquals("22/12/2026 22:30", claim.claimedPaidAtVnInput)
        assertEquals("VCB 221226 REF 001", claim.referenceText)
    }

    @Test
    fun loadResetsStaleUnknownPaymentClaimStateWhenPendingOpIsCleared() = runTest {
        val bookingGw = FakeBookingGateway()
        val paymentGw = FakePaymentGateway()
        val unknownKey = "93000000-0000-4000-8000-000000000105"
        paymentGw.seedUnknownClaimOperation(
            clientKey = unknownKey,
            bookingId = FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM,
        )

        val vm = BookingDetailViewModel(bookingGw, paymentGw) { fixedNow }
        vm.load(FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM)
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.paymentClaim.sendState)
        assertNotNull(vm.state.value.paymentClaim.pendingOperation)

        // Simulate pending op reconciled elsewhere and removed from Room
        paymentGw.pendingOperations.clear()
        vm.refresh()
        advanceUntilIdle()

        assertEquals(SendState.NOT_SENT, vm.state.value.paymentClaim.sendState)
        assertNull(vm.state.value.paymentClaim.pendingOperation)
        assertNull(vm.state.value.paymentClaim.submitError)
    }
}
