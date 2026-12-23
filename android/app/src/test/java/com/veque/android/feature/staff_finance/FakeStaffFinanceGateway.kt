package com.veque.android.feature.staff_finance

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.BookingRevisionDto
import com.veque.android.feature.booking.BookingTripSnapshotDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.PassengerDto
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.staff_requests.StaffBookingDetailDto
import com.veque.android.feature.trips.TripStopDto

/**
 * In-memory fake StaffFinanceGateway strictly for unit tests in src/test/.
 */
class FakeStaffFinanceGateway : StaffFinanceGateway {
    val pendingOperations: MutableList<PendingOperationEntity> = mutableListOf()
    val recordedReceipts: MutableList<Pair<String, RecordPaymentReceiptRequest>> = mutableListOf()
    val reviewedClaims: MutableList<Pair<String, ReviewPaymentClaimRequest>> = mutableListOf()
    val reconciledReceiptKeys: MutableList<String> = mutableListOf()
    val reconciledReviewKeys: MutableList<String> = mutableListOf()

    var claimsProvider: suspend (String?, String?, String?) -> ApiResult<StaffPaymentClaimsResponse> = { _, _, _ ->
        ApiResult.Success(
            StaffPaymentClaimsResponse(
                fetchedAt = "2026-12-23T08:00:00Z",
                items = listOf(defaultClaim()),
            ),
        )
    }
    var recordReceiptHandler: suspend (String, RecordPaymentReceiptRequest) -> OperationOutcome<StaffBookingDetailDto> =
        { bookingId, _ ->
            OperationOutcome.Succeeded(defaultStaffDetail(bookingId), "receipt-key-1")
        }
    var reviewClaimHandler: suspend (String, ReviewPaymentClaimRequest) -> OperationOutcome<StaffPaymentClaimItemDto> =
        { claimId, req ->
            OperationOutcome.Succeeded(
                defaultClaim(claimId = claimId, status = req.decision, reviewNote = req.reviewNote),
                "review-key-1",
            )
        }
    var reconcileReceiptHandler: suspend (PendingOperationEntity) -> OperationOutcome<StaffBookingDetailDto?> = { pending ->
        pendingOperations.removeAll { it.clientKey == pending.clientKey }
        OperationOutcome.Succeeded(defaultStaffDetail("b-1"), pending.clientKey)
    }
    var reconcileReviewHandler: suspend (PendingOperationEntity) -> OperationOutcome<StaffPaymentClaimItemDto?> = { pending ->
        pendingOperations.removeAll { it.clientKey == pending.clientKey }
        OperationOutcome.Succeeded(defaultClaim(status = "NEEDS_REVIEW", reviewNote = "Đã đối soát"), pending.clientKey)
    }

    fun seedUnknownOperation(clientKey: String, operationType: String, bookingId: String) {
        seedUnknownOperationWithRawPayload(
            clientKey = clientKey,
            operationType = operationType,
            payloadJson = PendingOperationMatcher.bookingPayloadJson(bookingId),
        )
    }

    fun seedUnknownOperationWithRawPayload(clientKey: String, operationType: String, payloadJson: String) {
        pendingOperations.add(
            PendingOperationEntity(
                ownerAuthSubject = "demo-staff-1",
                clientKey = clientKey,
                operationType = operationType,
                payloadHash = "hash-$clientKey",
                payloadJson = payloadJson,
                sendState = SendState.UNKNOWN.name,
                lastAttemptAt = 1_797_953_400_000L,
            ),
        )
    }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> = pendingOperations.toList()

    override suspend fun reconcileReceiptOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffBookingDetailDto?> {
        reconciledReceiptKeys.add(pending.clientKey)
        return reconcileReceiptHandler(pending)
    }

    override suspend fun reconcileReviewClaimOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffPaymentClaimItemDto?> {
        reconciledReviewKeys.add(pending.clientKey)
        return reconcileReviewHandler(pending)
    }

    override suspend fun listPaymentClaims(
        tripId: String?,
        status: String?,
        bookingId: String?,
    ): ApiResult<StaffPaymentClaimsResponse> = claimsProvider(tripId, status, bookingId)

    override suspend fun recordPaymentReceipt(
        bookingId: String,
        request: RecordPaymentReceiptRequest,
    ): OperationOutcome<StaffBookingDetailDto> {
        recordedReceipts.add(bookingId to request)
        return recordReceiptHandler(bookingId, request)
    }

    override suspend fun reviewPaymentClaim(
        claimId: String,
        request: ReviewPaymentClaimRequest,
    ): OperationOutcome<StaffPaymentClaimItemDto> {
        reviewedClaims.add(claimId to request)
        return reviewClaimHandler(claimId, request)
    }

    companion object {
        fun defaultClaim(
            claimId: String = "claim-1",
            bookingId: String = "b-1",
            status: String = "PENDING",
            canReceiveMoney: Boolean = true,
            reviewNote: String? = null,
        ): StaffPaymentClaimItemDto = StaffPaymentClaimItemDto(
            claimId = claimId,
            bookingId = bookingId,
            bookingCode = "VQ-20270202-A1B2C3",
            bookingStatus = "WAITING_CONFIRMATION",
            tripId = "trip-1",
            tripCode = "DEMO-TRIP-1",
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-02T01:00:00Z",
            contactName = "Nguyễn Thị Hương",
            contactPhone = "0912345678",
            claimedVnd = 100_000L,
            claimedPaidAt = "2026-12-22T15:30:00Z",
            referenceText = "VCB 221226 DEMO 001",
            status = status,
            reviewNote = reviewNote,
            createdAt = "2026-12-22T15:31:00Z",
            prepayVnd = 100_000L,
            moneySummary = MoneySummaryDto(
                dueVnd = 200_000L,
                netFundsVnd = 0L,
                remainingVnd = 200_000L,
                excessVnd = 0L,
                pendingClaimVnd = 100_000L,
            ),
            myPermissions = StaffPermissionsDto(canReceiveMoney = canReceiveMoney),
        )

        fun defaultStaffDetail(bookingId: String = "b-1"): StaffBookingDetailDto = StaffBookingDetailDto(
            bookingId = bookingId,
            code = "VQ-20270202-A1B2C3",
            status = "WAITING_CONFIRMATION",
            luggageStatus = "ACCEPTED",
            quoteStatus = "ACCEPTED",
            confirmationCode = null,
            rowVersion = 4,
            trip = BookingTripSnapshotDto(
                tripId = "trip-1",
                code = "DEMO-TRIP-1",
                operatorName = "Nhà xe A",
                operatorPhone = "0000000011",
                originName = "TP Hồ Chí Minh",
                destinationName = "Nghệ An",
                departureAt = "2027-02-02T01:00:00Z",
                tripStatus = "OPEN",
                policyId = "pol-1",
                childRules = "DEMO",
                luggageRules = "DEMO",
                changeCancelRules = "DEMO",
            ),
            tripConfirmedSeats = 12,
            tripSellableCapacity = 40,
            myPermissions = StaffPermissionsDto(canReceiveMoney = true),
            currentRevision = BookingRevisionDto(
                revisionId = "rev-1",
                revisionNo = 1,
                policyId = "pol-1",
                pickupStop = TripStopDto("s1", 1, "Bến xe Miền Đông", "TP Thủ Đức", true, false),
                dropoffStop = TripStopDto("s2", 2, "Bến xe Bắc Vinh", "TP Vinh", false, true),
                contactName = "Nguyễn Thị Hương",
                contactPhone = "0912345678",
                seatCount = 2,
                passengers = listOf(PassengerDto("p1", 1, "Nguyễn Thị Hương", "ADULT", true)),
                submittedAt = "2026-12-22T08:00:00Z",
            ),
            moneySummary = MoneySummaryDto(
                dueVnd = 200_000L,
                netFundsVnd = 100_000L,
                remainingVnd = 100_000L,
                excessVnd = 0L,
                pendingClaimVnd = 0L,
            ),
            fetchedAt = "2026-12-23T08:00:00Z",
        )
    }
}
