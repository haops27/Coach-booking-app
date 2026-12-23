package com.veque.android

import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.change.ChangeProposalDto
import com.veque.android.feature.change.ChangeRequestDetailUiState
import com.veque.android.feature.change.ChangeRequestDetailViewModel
import com.veque.android.feature.change.FakeChangeGateway
import com.veque.android.feature.change.RefundPaymentDto
import com.veque.android.feature.change.RefundSummaryDto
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
class ChangeRequestDetailViewModelTest {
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
    fun sortsProposalsVersionDescAndOnlyEnablesRespondOnLatestWhenWaitingCustomer() = runTest {
        val gw = FakeChangeGateway()
        val propV1 = ChangeProposalDto(
            proposalId = "prop-1",
            changeRequestId = "cr-1",
            versionNo = 1,
            cancellationFeeVnd = 150_000L,
            refundEstimateVnd = 250_000L,
            terms = "Phương án v1",
            createdAt = "2026-12-23T10:00:00Z",
        )
        val propV2 = ChangeProposalDto(
            proposalId = "prop-2",
            changeRequestId = "cr-1",
            versionNo = 2,
            cancellationFeeVnd = 100_000L,
            refundEstimateVnd = 300_000L,
            terms = "Phương án v2",
            createdAt = "2026-12-23T11:00:00Z",
        )
        // Intentionally pass out-of-order [v1, v2]
        val waitingItem = FakeChangeGateway.sampleDetail(
            changeRequestId = "cr-1",
            bookingId = "booking-1",
            status = "WAITING_CUSTOMER",
        ).copy(rowVersion = 3, proposals = listOf(propV1, propV2))
        val acceptedItem = FakeChangeGateway.sampleDetail(
            changeRequestId = "cr-2",
            bookingId = "booking-1",
            status = "ACCEPTED",
        ).copy(rowVersion = 4, proposals = listOf(propV2.copy(changeRequestId = "cr-2")))

        gw.requestsByBookingId["booking-1"] = mutableListOf(waitingItem, acceptedItem)

        val vm = ChangeRequestDetailViewModel(gw)
        vm.load("booking-1")
        advanceUntilIdle()

        val loadedWaiting = vm.state.value.items.first { it.changeRequestId == "cr-1" }
        assertEquals(listOf(2, 1), loadedWaiting.proposals.map { it.versionNo })
        assertTrue(vm.state.value.canRespondToProposal(loadedWaiting, propV2))
        assertFalse(vm.state.value.canRespondToProposal(loadedWaiting, propV1))

        val loadedAccepted = vm.state.value.items.first { it.changeRequestId == "cr-2" }
        assertFalse(vm.state.value.canRespondToProposal(loadedAccepted, loadedAccepted.proposals.first()))
    }

    @Test
    fun sendsExpectedRowVersionReloadsOnVersionConflictAndReconcilesUnknownOutcome() = runTest {
        val gw = FakeChangeGateway()
        val propV2 = ChangeProposalDto(
            proposalId = "prop-2",
            changeRequestId = "cr-1",
            versionNo = 2,
            cancellationFeeVnd = 100_000L,
            refundEstimateVnd = 300_000L,
            terms = "Giữ phí 100.000 đ",
            createdAt = "2026-12-23T11:00:00Z",
        )
        val item = FakeChangeGateway.sampleDetail(
            changeRequestId = "cr-1",
            bookingId = "booking-1",
            status = "WAITING_CUSTOMER",
        ).copy(rowVersion = 5, proposals = listOf(propV2))
        gw.requestsByBookingId["booking-1"] = mutableListOf(item)

        val vm = ChangeRequestDetailViewModel(gw)
        vm.load("booking-1")
        advanceUntilIdle()

        // 1. 409 VERSION_CONFLICT reloads latest data while keeping actionError
        gw.nextRespondOutcome = OperationOutcome.Failed(
            error = AppError.VersionConflict("Phiên bản đã cũ.", "VERSION_CONFLICT"),
            clientKey = "key-conflict",
        )
        val callsBefore = gw.getChangeRequestsCallCount
        assertTrue(vm.respondToProposal("cr-1", "prop-2", ChangeRequestDetailUiState.ACTION_ACCEPT, "Đồng ý"))
        advanceUntilIdle()

        assertEquals(5, gw.respondedRequests.last().third.expectedRowVersion)
        assertTrue(gw.getChangeRequestsCallCount > callsBefore)
        assertEquals(SendState.FAILED, vm.state.value.sendState)
        assertNotNull(vm.state.value.actionError)

        // 2. UNKNOWN outcome blocks duplicate clicks and reconciles via reconcilePendingOperation
        gw.nextRespondOutcome = OperationOutcome.UnknownOutcome(
            clientKey = "key-unknown-resp",
            operationType = ChangeRequestDetailUiState.OP_RESPOND_CHANGE_PROPOSAL,
            message = "Mất mạng sau khi gửi.",
        )
        assertTrue(vm.respondToProposal("cr-1", "prop-2", ChangeRequestDetailUiState.ACTION_ACCEPT))
        advanceUntilIdle()

        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)
        assertNotNull(vm.state.value.pendingOperation)
        assertFalse(vm.respondToProposal("cr-1", "prop-2", ChangeRequestDetailUiState.ACTION_REJECT))

        val acceptedItem = item.copy(
            rowVersion = 6,
            proposals = listOf(propV2.copy(acceptedAt = "2026-12-23T12:20:00Z")),
        )
        gw.requestsByBookingId["booking-1"] = mutableListOf(acceptedItem)
        gw.nextReconcileOutcome = OperationOutcome.Succeeded(acceptedItem, "key-unknown-resp")

        vm.checkPendingResult()
        advanceUntilIdle()

        assertEquals(listOf("key-unknown-resp"), gw.reconciledKeys)
        assertEquals(SendState.SYNCED, vm.state.value.sendState)
        assertNull(vm.state.value.pendingOperation)
        assertTrue(vm.state.value.notifyRefreshChangeRequestsEvent)
        assertTrue(vm.state.value.notifyRefreshBookingsEvent)
    }

    @Test
    fun mergesSupplementalTopLevelRefundObligationsAndPaymentsEvenWhenItemObligationClosed() = runTest {
        val gw = FakeChangeGateway()
        val closedMainObligation = RefundSummaryDto(
            obligationId = "ob-main-closed",
            authorizedVnd = 300_000L,
            refundedVnd = 300_000L,
            refundRemainingVnd = 0L,
            status = "CLOSED",
            reason = "Hoàn tiền đợt 1 theo phương án hủy",
            createdAt = "2026-12-23T10:00:00Z",
        )
        val supplementalOpenObligation = RefundSummaryDto(
            obligationId = "ob-late-receipt-open",
            authorizedVnd = 100_000L,
            refundedVnd = 0L,
            refundRemainingVnd = 100_000L,
            status = "OPEN",
            reason = "Nghĩa vụ hoàn bổ sung do khoản thu đến muộn",
            createdAt = "2026-12-23T12:30:00Z",
        )
        val pay1 = RefundPaymentDto(
            refundPaymentId = "rp-1",
            obligationId = "ob-main-closed",
            amountVnd = 300_000L,
            method = "BANK_TRANSFER",
            referenceText = "VCB REFUND 001",
            paidAt = "2026-12-23T10:30:00Z",
            createdAt = "2026-12-23T10:31:00Z",
        )
        val pay2 = RefundPaymentDto(
            refundPaymentId = "rp-2",
            obligationId = "ob-late-receipt-open",
            amountVnd = 50_000L,
            method = "CASH",
            referenceText = "CASH REFUND 002",
            paidAt = "2026-12-23T12:45:00Z",
            createdAt = "2026-12-23T12:46:00Z",
        )

        val item = FakeChangeGateway.sampleDetail(
            changeRequestId = "cr-1",
            bookingId = "booking-1",
            status = "ACCEPTED",
        ).copy(
            refundObligation = closedMainObligation,
            refundPayments = listOf(pay1),
        )
        gw.requestsByBookingId["booking-1"] = mutableListOf(item)
        gw.refundObligationsByBookingId["booking-1"] = mutableListOf(closedMainObligation, supplementalOpenObligation)
        gw.refundPaymentsByBookingId["booking-1"] = mutableListOf(pay1, pay2)

        val vm = ChangeRequestDetailViewModel(gw)
        vm.load("booking-1")
        advanceUntilIdle()

        val obligations = vm.state.value.refundObligations
        assertEquals(2, obligations.size)
        assertTrue(obligations.any { it.obligationId == "ob-main-closed" && it.status == "CLOSED" })
        assertTrue(obligations.any { it.obligationId == "ob-late-receipt-open" && it.status == "OPEN" && it.refundRemainingVnd == 100_000L })

        val payments = vm.state.value.refundPayments
        assertEquals(2, payments.size)
        assertEquals("rp-2", payments.first().refundPaymentId)
    }

    @Test
    fun clearForSessionChangeCancelsInFlightWorkAndWipesStateAt13() = runTest {
        val gw = FakeChangeGateway()
        val prop = ChangeProposalDto(
            proposalId = "prop-1",
            changeRequestId = "cr-1",
            versionNo = 1,
            cancellationFeeVnd = 50_000L,
            refundEstimateVnd = 350_000L,
            terms = "Điều khoản",
            createdAt = "2026-12-23T11:00:00Z",
        )
        gw.requestsByBookingId["booking-1"] = mutableListOf(
            FakeChangeGateway.sampleDetail("cr-1", "booking-1", status = "WAITING_CUSTOMER")
                .copy(proposals = listOf(prop)),
        )
        val gate = CompletableDeferred<Unit>()
        gw.onRespondSuspending = { gate.await() }

        val vm = ChangeRequestDetailViewModel(gw)
        vm.load("booking-1")
        advanceUntilIdle()

        assertTrue(vm.respondToProposal("cr-1", "prop-1", ChangeRequestDetailUiState.ACTION_ACCEPT))
        vm.clearForSessionChange()
        gate.complete(Unit)
        advanceUntilIdle()

        val wiped = vm.state.value
        assertEquals("", wiped.bookingId)
        assertTrue(wiped.items.isEmpty())
        assertTrue(wiped.refundObligations.isEmpty())
        assertTrue(wiped.refundPayments.isEmpty())
        assertEquals(SendState.NOT_SENT, wiped.sendState)
        assertFalse(wiped.isResponding)
        assertNull(wiped.pendingOperation)
    }

    @Test
    fun refreshResetsUnknownAndFailedSendStateWhenNoPendingOperationRemains() = runTest {
        val gw = FakeChangeGateway()
        val prop = ChangeProposalDto(
            proposalId = "prop-1",
            changeRequestId = "cr-1",
            versionNo = 1,
            cancellationFeeVnd = 100_000L,
            refundEstimateVnd = 300_000L,
            terms = "Điều khoản",
            createdAt = "2026-12-23T11:00:00Z",
        )
        gw.requestsByBookingId["booking-1"] = mutableListOf(
            FakeChangeGateway.sampleDetail("cr-1", "booking-1", status = "WAITING_CUSTOMER")
                .copy(rowVersion = 2, proposals = listOf(prop)),
        )

        val vm = ChangeRequestDetailViewModel(gw)
        vm.load("booking-1")
        advanceUntilIdle()

        // 1. UNKNOWN without remaining pending op -> refresh resets UNKNOWN -> NOT_SENT
        gw.nextRespondOutcome = OperationOutcome.UnknownOutcome(
            clientKey = "ephemeral-unknown-resp",
            operationType = ChangeRequestDetailUiState.OP_RESPOND_CHANGE_PROPOSAL,
            message = "Mất mạng sau khi gửi.",
        )
        assertTrue(vm.respondToProposal("cr-1", "prop-1", ChangeRequestDetailUiState.ACTION_ACCEPT))
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)

        vm.refresh()
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
        assertNull(vm.state.value.pendingOperation)
        assertNull(vm.state.value.actionError)

        // 2. FAILED -> refresh (preserveActionError = false) resets FAILED -> NOT_SENT & clears actionError
        gw.nextRespondOutcome = OperationOutcome.Failed(
            AppError.ServerFailure("Máy chủ tạm bận."),
            "fail-resp-1",
        )
        assertTrue(vm.respondToProposal("cr-1", "prop-1", ChangeRequestDetailUiState.ACTION_ACCEPT))
        advanceUntilIdle()
        assertEquals(SendState.FAILED, vm.state.value.sendState)
        assertNotNull(vm.state.value.actionError)

        vm.refresh()
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
        assertNull(vm.state.value.actionError)
    }

    @Test
    fun blocksRepeatAcceptWhenProposalAlreadyAcceptedWhileAllowingRejectAndWithdraw() = runTest {
        val gw = FakeChangeGateway()
        val alreadyAcceptedProposal = ChangeProposalDto(
            proposalId = "prop-2",
            changeRequestId = "cr-1",
            versionNo = 2,
            cancellationFeeVnd = 100_000L,
            refundEstimateVnd = 300_000L,
            terms = "Giữ phí 100.000 đ",
            acceptedAt = "2026-12-23T12:15:00Z",
            createdAt = "2026-12-23T11:00:00Z",
        )
        val item = FakeChangeGateway.sampleDetail(
            changeRequestId = "cr-1",
            bookingId = "booking-1",
            status = "WAITING_CUSTOMER",
        ).copy(rowVersion = 3, proposals = listOf(alreadyAcceptedProposal))
        gw.requestsByBookingId["booking-1"] = mutableListOf(item)

        val vm = ChangeRequestDetailViewModel(gw)
        vm.load("booking-1")
        advanceUntilIdle()

        val loaded = vm.state.value.items.single()
        assertTrue(vm.state.value.canRespondToProposal(loaded, alreadyAcceptedProposal))
        assertFalse(vm.state.value.canAcceptProposal(loaded, alreadyAcceptedProposal))

        // Repeat ACCEPT is blocked both in dialog opener and direct respondToProposal
        vm.openRespondDialog("cr-1", "prop-2", 2, ChangeRequestDetailUiState.ACTION_ACCEPT)
        assertNull(vm.state.value.respondDialog)
        assertFalse(vm.respondToProposal("cr-1", "prop-2", ChangeRequestDetailUiState.ACTION_ACCEPT))
        assertTrue(gw.respondedRequests.isEmpty())

        // REJECT still opens dialog and submits normally
        vm.openRespondDialog("cr-1", "prop-2", 2, ChangeRequestDetailUiState.ACTION_REJECT)
        assertNotNull(vm.state.value.respondDialog)
        vm.dismissRespondDialog()

        assertTrue(vm.respondToProposal("cr-1", "prop-2", ChangeRequestDetailUiState.ACTION_REJECT, "Xin lập lại"))
        advanceUntilIdle()
        assertEquals(1, gw.respondedRequests.size)
        assertEquals(ChangeRequestDetailUiState.ACTION_REJECT, gw.respondedRequests.single().third.action)

        // Reset back to WAITING_CUSTOMER + acceptedAt != null and verify WITHDRAW also works
        gw.requestsByBookingId["booking-1"] = mutableListOf(item.copy(rowVersion = 4))
        vm.load("booking-1")
        advanceUntilIdle()

        assertTrue(vm.respondToProposal("cr-1", "prop-2", ChangeRequestDetailUiState.ACTION_WITHDRAW))
        advanceUntilIdle()
        assertEquals(2, gw.respondedRequests.size)
        assertEquals(ChangeRequestDetailUiState.ACTION_WITHDRAW, gw.respondedRequests.last().third.action)
    }
}
