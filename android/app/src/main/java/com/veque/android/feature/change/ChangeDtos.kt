package com.veque.android.feature.change

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Shared compact summary embedded in BookingDetailDto & StaffBookingDetailDto (Phase 4).
 * Strictly aligned with DDL:
 * - kind: CHANGE | CANCEL | OPERATOR_CANCEL
 * - status: PENDING | WAITING_CUSTOMER | ACCEPTED | REJECTED | WITHDRAWN
 */
@Serializable
data class ChangeRequestSummaryDto(
    val changeRequestId: String,
    val bookingId: String,
    val kind: String, // CHANGE | CANCEL | OPERATOR_CANCEL
    val status: String, // PENDING | WAITING_CUSTOMER | ACCEPTED | REJECTED | WITHDRAWN
    val reason: String,
    val rowVersion: Int,
    val latestProposalId: String? = null,
    val latestProposalVersionNo: Int? = null,
    val isLatestProposalAccepted: Boolean = false,
    val updatedAt: String,
)

/**
 * Separated refund tracking summary (BR09): authorizedVnd vs refundedVnd vs refundRemainingVnd.
 * DDL status: OPEN | CLOSED | VOID.
 */
@Serializable
data class RefundSummaryDto(
    val obligationId: String,
    val authorizedVnd: Long,
    val refundedVnd: Long,
    val refundRemainingVnd: Long,
    val status: String, // OPEN | CLOSED | VOID
    val reason: String,
    val createdAt: String,
)

@Serializable
data class RefundPaymentDto(
    val refundPaymentId: String,
    val obligationId: String,
    val amountVnd: Long,
    val method: String, // BANK_TRANSFER | CASH
    val referenceText: String,
    val recipientSnapshot: JsonObject = JsonObject(emptyMap()),
    val paidAt: String,
    val createdAt: String,
)

@Serializable
data class ReplacementBookingSummaryDto(
    val bookingId: String,
    val bookingCode: String,
    val bookingStatus: String,
    val tripId: String,
    val tripCode: String,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val seatCount: Int,
    val tripAvailableSeats: Int,
    val luggageStatus: String,
    val quoteId: String,
    val quoteTotalVnd: Long,
    val quotePrepayVnd: Long,
    val quoteAccepted: Boolean,
)

@Serializable
data class ChangeProposalDto(
    val proposalId: String,
    val changeRequestId: String,
    val versionNo: Int,
    val replacementBookingId: String? = null,
    val replacementQuoteId: String? = null,
    val replacementBooking: ReplacementBookingSummaryDto? = null,
    val cancellationFeeVnd: Long,
    val refundEstimateVnd: Long,
    val terms: String,
    val acceptedAt: String? = null,
    val createdAt: String,
)

@Serializable
data class ChangeRequestDetailDto(
    val changeRequestId: String,
    val bookingId: String,
    val bookingCode: String,
    val bookingStatus: String,
    val kind: String, // CHANGE | CANCEL | OPERATOR_CANCEL
    val status: String, // PENDING | WAITING_CUSTOMER | ACCEPTED | REJECTED | WITHDRAWN
    val reason: String,
    val acceptedProposalId: String? = null,
    val rowVersion: Int,
    val proposals: List<ChangeProposalDto> = emptyList(),
    val refundObligation: RefundSummaryDto? = null,
    val refundPayments: List<RefundPaymentDto> = emptyList(),
    val resolvedAt: String? = null,
    val createdAt: String,
    val fetchedAt: String,
)

@Serializable
data class CustomerChangeRequestsResponse(
    val fetchedAt: String,
    val items: List<ChangeRequestDetailDto>,
    val refundObligations: List<RefundSummaryDto> = emptyList(),
    val refundPayments: List<RefundPaymentDto> = emptyList(),
)

@Serializable
data class CreateChangeRequestBody(
    val kind: String, // CANCEL | CHANGE
    val reason: String,
    val requestedTripId: String? = null,
)

@Serializable
data class RespondChangeProposalRequest(
    val expectedRowVersion: Int,
    val action: String, // ACCEPT | REJECT | WITHDRAW
    val note: String? = null,
)
