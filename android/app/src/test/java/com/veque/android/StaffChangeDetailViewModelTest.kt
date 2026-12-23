package com.veque.android

import com.veque.android.core.network.AppError
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.change.ChangeProposalDto
import com.veque.android.feature.staff_changes.FakeStaffChangeGateway
import com.veque.android.feature.staff_changes.StaffChangeDetailViewModel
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
class StaffChangeDetailViewModelTest {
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
    fun locksAllActionsWhenCanProcessChangesIsFalse() = runTest {
        val gw = FakeStaffChangeGateway()
        val acceptedProp = ChangeProposalDto(
            proposalId = "prop-1",
            changeRequestId = "cr-1",
            versionNo = 1,
            cancellationFeeVnd = 50_000L,
            refundEstimateVnd = 350_000L,
            terms = "Điều khoản",
            acceptedAt = "2026-12-23T11:30:00Z",
            createdAt = "2026-12-23T11:00:00Z",
        )
        gw.detailsById["cr-1"] = FakeStaffChangeGateway.sampleDetail(
            changeRequestId = "cr-1",
            kind = "CANCEL",
            status = "WAITING_CUSTOMER",
            canProcessChanges = false,
            proposals = listOf(acceptedProp),
        )

        val vm = StaffChangeDetailViewModel(gw)
        vm.load("cr-1")
        advanceUntilIdle()

        val st = vm.state.value
        assertFalse(st.hasProcessPermission)
        assertFalse(st.canCreateProposal)
        assertFalse(st.canResolveCancel)
        assertFalse(st.canResolveReschedule)
        assertFalse(st.canReject)

        vm.openCreateProposalDialog()
        assertFalse(vm.state.value.proposalDialog.visible)
        assertFalse(vm.confirmResolveCancel())
    }

    @Test
    fun operatorCancelLocksZeroFeeAndAllowsResolveInPendingAndWaitingCustomer() = runTest {
        val gw = FakeStaffChangeGateway()
        gw.detailsById["cr-op"] = FakeStaffChangeGateway.sampleDetail(
            changeRequestId = "cr-op",
            kind = "OPERATOR_CANCEL",
            status = "PENDING",
            rowVersion = 1,
            canProcessChanges = true,
            proposals = emptyList(),
        )

        val vm = StaffChangeDetailViewModel(gw)
        vm.load("cr-op")
        advanceUntilIdle()

        assertTrue(vm.state.value.canResolveCancel)
        assertFalse(vm.state.value.canResolveReschedule)

        // Open CreateProposalDialog -> fee locked to 0L even if caller attempts edit
        vm.openCreateProposalDialog()
        assertTrue(vm.state.value.proposalDialog.isOperatorCancel)
        assertEquals(0L, vm.state.value.proposalDialog.parsedFeeVnd)
        vm.onProposalFeeChange("150000")
        assertEquals("0", vm.state.value.proposalDialog.cancellationFeeInput)
        assertEquals(0L, vm.state.value.proposalDialog.parsedFeeVnd)
        vm.dismissCreateProposalDialog()

        // Can resolve directly in PENDING without proposal
        assertTrue(vm.confirmResolveCancel("Đóng đề nghị nhà xe hủy chuyến"))
        advanceUntilIdle()
        assertEquals(1, gw.resolveCancelCalls.size)
        assertNull(gw.resolveCancelCalls.single().second.proposalId)
        assertEquals("ACCEPTED", vm.state.value.detail?.status)
    }

    @Test
    fun cancelAndChangeResolveRequireWaitingCustomerAndAcceptedLatestProposal() = runTest {
        val gw = FakeStaffChangeGateway()
        val unaccepted = ChangeProposalDto(
            proposalId = "prop-1",
            changeRequestId = "cr-change",
            versionNo = 1,
            replacementBookingId = "b-new",
            replacementQuoteId = "q-new",
            cancellationFeeVnd = 50_000L,
            refundEstimateVnd = 0L,
            terms = "Điều khoản đổi",
            acceptedAt = null,
            createdAt = "2026-12-23T11:00:00Z",
        )
        gw.detailsById["cr-change"] = FakeStaffChangeGateway.sampleDetail(
            changeRequestId = "cr-change",
            kind = "CHANGE",
            status = "WAITING_CUSTOMER",
            rowVersion = 2,
            proposals = listOf(unaccepted),
        )

        val vm = StaffChangeDetailViewModel(gw)
        vm.load("cr-change")
        advanceUntilIdle()

        assertFalse(vm.state.value.canResolveReschedule)
        assertFalse(vm.state.value.canResolveCancel)

        // Now mark latest proposal accepted -> canResolveReschedule becomes true
        gw.detailsById["cr-change"] = gw.detailsById["cr-change"]!!.copy(
            proposals = listOf(unaccepted.copy(acceptedAt = "2026-12-23T11:20:00Z")),
        )
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.state.value.canResolveReschedule)
        assertTrue(vm.confirmResolveReschedule())
        advanceUntilIdle()
        assertEquals("prop-1", gw.resolveRescheduleCalls.single().second.proposalId)
        assertEquals(2, gw.resolveRescheduleCalls.single().second.expectedRowVersion)
    }

    @Test
    fun validatesTermsAndRejectReasonAndHandlesBusinessErrorsAndForbidden() = runTest {
        val gw = FakeStaffChangeGateway()
        val acceptedProp = ChangeProposalDto(
            proposalId = "prop-1",
            changeRequestId = "cr-err",
            versionNo = 1,
            replacementBookingId = "b-new",
            replacementQuoteId = "q-new",
            cancellationFeeVnd = 100_000L,
            refundEstimateVnd = 0L,
            terms = "Điều khoản",
            acceptedAt = "2026-12-23T11:15:00Z",
            createdAt = "2026-12-23T11:00:00Z",
        )
        gw.detailsById["cr-err"] = FakeStaffChangeGateway.sampleDetail(
            changeRequestId = "cr-err",
            kind = "CHANGE",
            status = "WAITING_CUSTOMER",
            rowVersion = 3,
            proposals = listOf(acceptedProp),
        )

        val vm = StaffChangeDetailViewModel(gw)
        vm.load("cr-err")
        advanceUntilIdle()

        // 1. Validate terms < 5 and > 1000, and missing replacement IDs on CHANGE
        vm.openCreateProposalDialog()
        vm.onProposalTermsChange("abc")
        assertFalse(vm.submitCreateProposal())
        assertNotNull(vm.state.value.proposalDialog.termsError)

        vm.onProposalTermsChange("T".repeat(1001))
        assertFalse(vm.submitCreateProposal())
        assertNotNull(vm.state.value.proposalDialog.termsError)

        vm.onProposalTermsChange("Điều khoản hợp lệ đủ 5 ký tự.")
        assertFalse(vm.submitCreateProposal())
        assertNotNull(vm.state.value.proposalDialog.replacementError)
        vm.dismissCreateProposalDialog()

        // 2. Validate reject reason < 5 and > 300
        vm.openRejectDialog()
        vm.onRejectReasonChange("1234")
        assertFalse(vm.submitReject())
        assertNotNull(vm.state.value.rejectDialog.reasonError)

        vm.onRejectReasonChange("R".repeat(301))
        assertFalse(vm.submitReject())
        assertNotNull(vm.state.value.rejectDialog.reasonError)
        vm.dismissRejectDialog()

        // 3. INSUFFICIENT_CAPACITY highlights preserving old seat & funds
        gw.nextResolveRescheduleOutcome = OperationOutcome.Failed(
            AppError.BusinessRule("No seat", "INSUFFICIENT_CAPACITY"),
            "k-cap",
        )
        assertTrue(vm.confirmResolveReschedule())
        advanceUntilIdle()
        assertTrue(vm.state.value.actionError!!.contains("Chỗ cũ và tiền cũ vẫn được giữ nguyên"))

        // 4. VERSION_CONFLICT auto-reloads and preserves actionError
        gw.nextResolveRescheduleOutcome = OperationOutcome.Failed(
            AppError.VersionConflict("Stale", "VERSION_CONFLICT"),
            "k-ver",
        )
        val callsBefore = gw.getDetailCallCount
        assertTrue(vm.confirmResolveReschedule())
        advanceUntilIdle()
        assertTrue(gw.getDetailCallCount > callsBefore)
        assertEquals(SendState.FAILED, vm.state.value.sendState)
        assertNotNull(vm.state.value.actionError)

        // Normal refresh resets FAILED -> NOT_SENT when pending == null
        vm.refresh()
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
        assertNull(vm.state.value.actionError)

        // 5. 403 FORBIDDEN clears RAM and closes open dialogs
        vm.openRejectDialog()
        vm.onRejectReasonChange("Lý do từ chối hợp lệ.")
        gw.nextRejectOutcome = OperationOutcome.Failed(AppError.Forbidden("Bị thu hồi quyền."), "k-403")
        assertTrue(vm.submitReject())
        advanceUntilIdle()
        assertTrue(vm.state.value.permissionRevoked)
        assertNull(vm.state.value.detail)
        assertFalse(vm.state.value.rejectDialog.visible)
    }

    @Test
    fun handlesUnknownReconcileResetOnRefreshAndClearForSessionChangeAt13() = runTest {
        val gw = FakeStaffChangeGateway()
        val acceptedProp = ChangeProposalDto(
            proposalId = "prop-1",
            changeRequestId = "cr-u",
            versionNo = 1,
            cancellationFeeVnd = 50_000L,
            refundEstimateVnd = 350_000L,
            terms = "Điều khoản",
            acceptedAt = "2026-12-23T11:15:00Z",
            createdAt = "2026-12-23T11:00:00Z",
        )
        val detail = FakeStaffChangeGateway.sampleDetail(
            changeRequestId = "cr-u",
            kind = "CANCEL",
            status = "WAITING_CUSTOMER",
            proposals = listOf(acceptedProp),
        )
        gw.detailsById["cr-u"] = detail

        val vm = StaffChangeDetailViewModel(gw)
        vm.load("cr-u")
        advanceUntilIdle()

        // 1. UNKNOWN without persisted pending -> refresh resets UNKNOWN -> NOT_SENT
        gw.nextResolveCancelOutcome = OperationOutcome.UnknownOutcome(
            clientKey = "k-ephemeral",
            operationType = "RESOLVE_CANCEL_REQUEST",
            message = "Timeout",
        )
        assertTrue(vm.confirmResolveCancel())
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)

        vm.refresh()
        advanceUntilIdle()
        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
        assertNull(vm.state.value.pendingOperation)

        // 2. Persisted UNKNOWN -> reconcile resolves cleanly
        gw.seedUnknownOperation("k-persisted", "RESOLVE_CANCEL_REQUEST", "cr-u")
        vm.refresh()
        advanceUntilIdle()
        assertEquals(SendState.UNKNOWN, vm.state.value.sendState)

        val resolved = detail.copy(status = "ACCEPTED", bookingStatus = "CANCELLED")
        gw.nextReconcileOutcome = OperationOutcome.Succeeded(resolved, "k-persisted")
        vm.checkPendingResult()
        advanceUntilIdle()
        assertEquals(listOf("k-persisted"), gw.reconciledKeys)
        assertEquals(SendState.SYNCED, vm.state.value.sendState)
        assertTrue(vm.state.value.notifyRefreshStaffChangesEvent)
        assertTrue(vm.state.value.notifyRefreshStaffRefundsEvent)

        // 3. AT13 clearForSessionChange cancels in-flight work and wipes RAM
        gw.detailsById["cr-u"] = detail
        vm.load("cr-u")
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        gw.onActionSuspending = { gate.await() }
        gw.nextResolveCancelOutcome = null
        assertTrue(vm.confirmResolveCancel())
        vm.clearForSessionChange()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals("", vm.state.value.changeRequestId)
        assertNull(vm.state.value.detail)
        assertEquals(SendState.NOT_SENT, vm.state.value.sendState)
    }

    @Test
    fun versionConflictReloadAutoClosesOpenDialogsWhenRequestNoLongerActionableWhileKeepingActionError() = runTest {
        val gw = FakeStaffChangeGateway()
        val pendingDetail = FakeStaffChangeGateway.sampleDetail(
            changeRequestId = "cr-vc",
            kind = "CANCEL",
            status = "PENDING",
            rowVersion = 1,
        )
        gw.detailsById["cr-vc"] = pendingDetail

        val vm = StaffChangeDetailViewModel(gw)
        vm.load("cr-vc")
        advanceUntilIdle()

        // 1. Open CreateProposalDialog, server concurrently transitions request to ACCEPTED -> 409 VERSION_CONFLICT
        vm.openCreateProposalDialog()
        vm.onProposalFeeChange("50000")
        vm.onProposalTermsChange("Giữ phí hủy 50.000 đ theo chính sách.")
        assertTrue(vm.state.value.proposalDialog.visible)

        gw.nextCreateProposalOutcome = OperationOutcome.Failed(
            AppError.VersionConflict("Phiên bản đã cũ.", "VERSION_CONFLICT"),
            "k-vc-prop",
        )
        gw.detailsById["cr-vc"] = pendingDetail.copy(status = "ACCEPTED", rowVersion = 2)

        assertTrue(vm.submitCreateProposal())
        advanceUntilIdle()

        assertFalse(vm.state.value.proposalDialog.visible)
        assertEquals("ACCEPTED", vm.state.value.detail?.status)
        assertNotNull(vm.state.value.actionError)

        // 2. Open RejectDialog, server concurrently transitions request to REJECTED -> 409 VERSION_CONFLICT
        gw.detailsById["cr-vc"] = pendingDetail.copy(status = "PENDING", rowVersion = 3)
        vm.load("cr-vc")
        advanceUntilIdle()

        vm.openRejectDialog()
        vm.onRejectReasonChange("Đã quá thời hạn hỗ trợ đổi/hủy.")
        assertTrue(vm.state.value.rejectDialog.visible)

        gw.nextRejectOutcome = OperationOutcome.Failed(
            AppError.VersionConflict("Phiên bản đã cũ.", "VERSION_CONFLICT"),
            "k-vc-rej",
        )
        gw.detailsById["cr-vc"] = pendingDetail.copy(status = "REJECTED", rowVersion = 4)

        assertTrue(vm.submitReject())
        advanceUntilIdle()

        assertFalse(vm.state.value.rejectDialog.visible)
        assertEquals("REJECTED", vm.state.value.detail?.status)
        assertNotNull(vm.state.value.actionError)
    }
}
