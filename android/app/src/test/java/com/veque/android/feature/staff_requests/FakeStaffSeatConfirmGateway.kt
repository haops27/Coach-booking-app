package com.veque.android.feature.staff_requests

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.booking.PendingOperationMatcher

/**
 * In-memory fake StaffSeatConfirmGateway strictly for unit tests in src/test/.
 */
class FakeStaffSeatConfirmGateway : StaffSeatConfirmGateway {
    val pendingOperations: MutableList<PendingOperationEntity> = mutableListOf()
    val confirmedRequests: MutableList<Pair<String, ConfirmSeatsRequest>> = mutableListOf()
    val reconciledKeys: MutableList<String> = mutableListOf()

    var confirmHandler: suspend (String, ConfirmSeatsRequest) -> OperationOutcome<StaffBookingDetailDto> = { _, _ ->
        throw IllegalStateException("confirmHandler not configured")
    }
    var reconcileHandler: suspend (PendingOperationEntity) -> OperationOutcome<StaffBookingDetailDto?> = { pending ->
        pendingOperations.removeAll { it.clientKey == pending.clientKey }
        OperationOutcome.Succeeded(null, pending.clientKey)
    }

    fun seedUnknownConfirmOperation(clientKey: String, bookingId: String) {
        pendingOperations.add(
            PendingOperationEntity(
                ownerAuthSubject = "demo-staff-1",
                clientKey = clientKey,
                operationType = StaffRequestDetailViewModel.OP_CONFIRM_BOOKING_SEATS,
                payloadHash = "hash-$clientKey",
                payloadJson = PendingOperationMatcher.bookingPayloadJson(bookingId),
                sendState = SendState.UNKNOWN.name,
                lastAttemptAt = 1_797_953_400_000L,
            ),
        )
    }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> = pendingOperations.toList()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffBookingDetailDto?> {
        reconciledKeys.add(pending.clientKey)
        return reconcileHandler(pending)
    }

    override suspend fun confirmBookingSeats(
        bookingId: String,
        request: ConfirmSeatsRequest,
    ): OperationOutcome<StaffBookingDetailDto> {
        confirmedRequests.add(bookingId to request)
        return confirmHandler(bookingId, request)
    }
}
