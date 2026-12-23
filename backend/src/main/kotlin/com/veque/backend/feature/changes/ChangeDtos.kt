package com.veque.backend.feature.changes

import com.veque.backend.feature.auth.StaffPermissionsDto
import com.veque.backend.feature.bookings.MoneySummaryDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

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
    val kind: String,
    val status: String,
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
    val kind: String,
    val reason: String,
    val requestedTripId: String? = null,
)

@Serializable
data class RespondChangeProposalRequest(
    val expectedRowVersion: Int,
    val action: String, // ACCEPT | REJECT | WITHDRAW
    val note: String? = null,
)

@Serializable
data class StaffChangeRequestItemDto(
    val changeRequestId: String,
    val bookingId: String,
    val bookingCode: String,
    val bookingStatus: String,
    val tripId: String,
    val tripCode: String,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val contactName: String,
    val contactPhone: String,
    val kind: String,
    val status: String,
    val reason: String,
    val rowVersion: Int,
    val latestProposalVersionNo: Int? = null,
    val isLatestProposalAccepted: Boolean = false,
    val moneySummary: MoneySummaryDto = MoneySummaryDto(),
    val refundObligation: RefundSummaryDto? = null,
    val myPermissions: StaffPermissionsDto,
    val createdAt: String,
)

@Serializable
data class StaffChangeRequestsResponse(
    val fetchedAt: String,
    val items: List<StaffChangeRequestItemDto>,
)

@Serializable
data class StaffChangeRequestDetailDto(
    val changeRequestId: String,
    val bookingId: String,
    val bookingCode: String,
    val bookingStatus: String,
    val confirmationCode: String? = null,
    val tripId: String,
    val tripCode: String,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val contactName: String,
    val contactPhone: String,
    val changeCancelRules: String,
    val kind: String,
    val status: String,
    val reason: String,
    val acceptedProposalId: String? = null,
    val rowVersion: Int,
    val moneySummary: MoneySummaryDto = MoneySummaryDto(),
    val proposals: List<ChangeProposalDto> = emptyList(),
    val refundObligation: RefundSummaryDto? = null,
    val refundPayments: List<RefundPaymentDto> = emptyList(),
    val myPermissions: StaffPermissionsDto,
    val resolvedAt: String? = null,
    val createdAt: String,
    val fetchedAt: String,
)

@Serializable
data class CreateChangeProposalRequest(
    val expectedRowVersion: Int,
    val cancellationFeeVnd: Long,
    val terms: String,
    val replacementBookingId: String? = null,
    val replacementQuoteId: String? = null,
)

@Serializable
data class RejectChangeRequestBody(
    val expectedRowVersion: Int,
    val reason: String,
)

@Serializable
data class ResolveCancelRequest(
    val expectedRowVersion: Int,
    val proposalId: String? = null,
    val reason: String? = null,
)

@Serializable
data class ResolveRescheduleRequest(
    val expectedRowVersion: Int,
    val proposalId: String,
    val reason: String? = null,
)

@Serializable
data class StaffRefundObligationItemDto(
    val obligationId: String,
    val bookingId: String,
    val bookingCode: String,
    val bookingStatus: String,
    val changeRequestId: String? = null,
    val tripId: String,
    val tripCode: String,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val contactName: String,
    val contactPhone: String,
    val authorizedVnd: Long,
    val refundedVnd: Long,
    val refundRemainingVnd: Long,
    val status: String,
    val reason: String,
    val rowVersion: Int,
    val payments: List<RefundPaymentDto> = emptyList(),
    val myPermissions: StaffPermissionsDto,
    val createdAt: String,
)

@Serializable
data class StaffRefundObligationsResponse(
    val fetchedAt: String,
    val items: List<StaffRefundObligationItemDto>,
)

@Serializable
data class RecordRefundPaymentRequest(
    val amountVnd: Long,
    val method: String,
    val referenceText: String,
    val recipientName: String,
    val recipientAccount: String? = null,
    val paidAt: String,
)
