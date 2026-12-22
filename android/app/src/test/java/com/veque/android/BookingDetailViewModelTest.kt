package com.veque.android

import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.BookingDetailDto
import com.veque.android.feature.booking.BookingDetailUiState
import com.veque.android.feature.booking.BookingDetailViewModel
import com.veque.android.feature.booking.BookingGateway
import com.veque.android.feature.booking.CachedBookingData
import com.veque.android.feature.booking.FakeBookingGateway
import com.veque.android.feature.booking.QuoteResponseRequest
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
class BookingDetailViewModelTest {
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
    fun disablesAcceptButtonWhenQuoteHasNullAmountLine() = runTest {
        val gateway = FakeBookingGateway()
        val vm = BookingDetailViewModel(gateway)

        vm.load(FakeBookingGateway.BOOKING_ID_QUOTE_INCOMPLETE)
        advanceUntilIdle()

        assertTrue(vm.state.value.hasIncompleteQuote)
        assertFalse(vm.state.value.canAcceptQuote)
        // Opening dialog must be ignored when quote is incomplete
        vm.openAcceptDialog()
        assertFalse(vm.state.value.showAcceptDialog)
    }

    @Test
    fun acceptsCompleteOfferedQuoteAndTransitionsToWaitingConfirmation() = runTest {
        val gateway = FakeBookingGateway()
        val vm = BookingDetailViewModel(gateway)

        vm.load(FakeBookingGateway.BOOKING_ID_QUOTE_READY)
        advanceUntilIdle()

        assertFalse(vm.state.value.hasIncompleteQuote)
        assertTrue(vm.state.value.canAcceptQuote)

        vm.openAcceptDialog()
        assertTrue(vm.state.value.showAcceptDialog)

        vm.confirmAcceptQuote()
        advanceUntilIdle()

        assertFalse(vm.state.value.showAcceptDialog)
        assertEquals(SendState.SYNCED, vm.state.value.sendState)
        assertEquals("WAITING_CONFIRMATION", vm.state.value.detail?.status)
        assertEquals("ACCEPTED", vm.state.value.detail?.quoteStatus)
        assertNull(vm.state.value.detail?.confirmationCode)
        assertEquals(280_000L, vm.state.value.detail?.moneySummary?.dueVnd)
    }

    @Test
    fun validatesRequestQuoteEditNoteBetween2And500Chars() = runTest {
        val gateway = FakeBookingGateway()
        val vm = BookingDetailViewModel(gateway)

        vm.load(FakeBookingGateway.BOOKING_ID_QUOTE_READY)
        advanceUntilIdle()

        vm.openRequestEditDialog()
        assertTrue(vm.state.value.showRequestEditDialog)

        // Too short (1 char)
        vm.onRequestEditNoteChange("a")
        assertFalse(vm.submitRequestQuoteEdit())
        assertNotNull(vm.state.value.requestEditNoteError)

        // Too long (501 chars)
        vm.onRequestEditNoteChange("x".repeat(501))
        assertFalse(vm.submitRequestQuoteEdit())
        assertNotNull(vm.state.value.requestEditNoteError)

        // Valid note
        vm.onRequestEditNoteChange("Nhờ nhà xe xem lại phụ thu hành lý nếu giảm 1 kiện.")
        assertTrue(vm.submitRequestQuoteEdit())
        advanceUntilIdle()

        assertFalse(vm.state.value.showRequestEditDialog)
        assertEquals("PENDING_REVIEW", vm.state.value.detail?.status)
        assertEquals("REQUESTED_EDIT", vm.state.value.detail?.quoteStatus)
    }

    @Test
    fun allowsEditR03OnlyForFourEditableStatuses() = runTest {
        val gateway = FakeBookingGateway()
        val vm = BookingDetailViewModel(gateway)

        // PENDING_REVIEW -> editable
        vm.load(FakeBookingGateway.BOOKING_ID_PENDING)
        advanceUntilIdle()
        assertTrue(vm.state.value.canEditBooking)

        // WAITING_CUSTOMER -> editable
        vm.load(FakeBookingGateway.BOOKING_ID_QUOTE_READY)
        advanceUntilIdle()
        assertTrue(vm.state.value.canEditBooking)

        // WAITING_CONFIRMATION -> editable
        vm.load(FakeBookingGateway.BOOKING_ID_WAITING_CONFIRM)
        advanceUntilIdle()
        assertTrue(vm.state.value.canEditBooking)

        // CONFIRMED -> NOT editable
        vm.load(FakeBookingGateway.BOOKING_ID_CONFIRMED)
        advanceUntilIdle()
        assertFalse(vm.state.value.canEditBooking)

        // COMPLETED -> NOT editable
        vm.load(FakeBookingGateway.BOOKING_ID_COMPLETED)
        advanceUntilIdle()
        assertFalse(vm.state.value.canEditBooking)

        // CANCELLED -> NOT editable
        vm.load(FakeBookingGateway.BOOKING_ID_CANCELLED)
        advanceUntilIdle()
        assertFalse(vm.state.value.canEditBooking)
    }

    @Test
    fun unknownRespondQuoteLocksOnlyMatchingBooking() = runTest {
        val gateway = FakeBookingGateway()
        gateway.seedUnknownPendingOperation(
            clientKey = "91000000-0000-4000-8000-000000000033",
            operationType = "RESPOND_QUOTE",
            bookingId = FakeBookingGateway.BOOKING_ID_QUOTE_READY,
        )

        // Other booking must NOT be locked
        val vmOther = BookingDetailViewModel(gateway)
        vmOther.load(FakeBookingGateway.BOOKING_ID_PENDING)
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vmOther.state.value.sendState)
        assertNull(vmOther.state.value.pendingOperation)

        // Matching booking MUST be locked
        val vmSame = BookingDetailViewModel(gateway)
        vmSame.load(FakeBookingGateway.BOOKING_ID_QUOTE_READY)
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vmSame.state.value.sendState)
        assertEquals("91000000-0000-4000-8000-000000000033", vmSame.state.value.pendingOperation?.clientKey)
        assertFalse(vmSame.state.value.canEditBooking)
    }

    @Test
    fun versionConflictOnQuoteResponseReloadsLatestDetailAndPreservesActionError() = runTest {
        val base = FakeBookingGateway()
        var detailCallCount = 0
        val conflictMessage = "Báo giá v2 đã bị thay thế bởi v3. Vui lòng xem lại bản mới."
        val gateway = object : BookingGateway by base {
            override suspend fun getBookingDetail(bookingId: String): Pair<ApiResult<CachedBookingData<BookingDetailDto>>, AppError?> {
                detailCallCount++
                val (res, err) = base.getBookingDetail(bookingId)
                if (detailCallCount >= 2 && res is ApiResult.Success) {
                    val original = res.data.data
                    val newerQuote = original.currentQuote?.copy(
                        quoteId = "quote-v3-newer",
                        versionNo = 3,
                        totalVnd = 300_000L,
                    )
                    val refreshed = original.copy(rowVersion = original.rowVersion + 1, currentQuote = newerQuote)
                    return ApiResult.Success(res.data.copy(data = refreshed)) to err
                }
                return res to err
            }

            override suspend fun respondToQuote(
                bookingId: String,
                request: QuoteResponseRequest,
            ): OperationOutcome<BookingDetailDto> = OperationOutcome.Failed(
                error = AppError.VersionConflict(conflictMessage, "VERSION_CONFLICT"),
                clientKey = "conflict-key-1",
            )
        }

        val vm = BookingDetailViewModel(gateway)
        vm.load(FakeBookingGateway.BOOKING_ID_QUOTE_READY)
        advanceUntilIdle()
        assertEquals(2, vm.state.value.detail?.currentQuote?.versionNo)

        vm.openAcceptDialog()
        vm.confirmAcceptQuote()
        advanceUntilIdle()

        assertEquals(2, detailCallCount)
        assertEquals(3, vm.state.value.detail?.currentQuote?.versionNo)
        assertEquals(300_000L, vm.state.value.detail?.currentQuote?.totalVnd)
        assertEquals(conflictMessage, vm.state.value.actionError)
        assertEquals(SendState.FAILED, vm.state.value.sendState)
    }

    @Test
    fun canEditBookingIsFalseWhenSendingOrUnknown() = runTest {
        val gateway = FakeBookingGateway()
        val detail = (gateway.getBookingDetail(FakeBookingGateway.BOOKING_ID_QUOTE_READY).first as ApiResult.Success).data.data

        val baseState = BookingDetailUiState(detail = detail, isOffline = false, sendState = SendState.NOT_SENT)
        assertTrue(baseState.canEditBooking)
        assertFalse(baseState.copy(sendState = SendState.SENDING).canEditBooking)
        assertFalse(baseState.copy(sendState = SendState.UNKNOWN).canEditBooking)
    }
}
