package com.veque.android.feature.staff_changes

import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.change.ChangeProposalDto
import com.veque.android.feature.change.RefundPaymentDto
import com.veque.android.feature.change.RefundSummaryDto
import kotlinx.serialization.Serializable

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
    val kind: String, // CHANGE | CANCEL | OPERATOR_CANCEL
    val status: String, // PENDING | WAITING_CUSTOMER | ACCEPTED | REJECTED | WITHDRAWN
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
    val kind: String, // CHANGE | CANCEL | OPERATOR_CANCEL
    val status: String, // PENDING | WAITING_CUSTOMER | ACCEPTED | REJECTED | WITHDRAWN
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
