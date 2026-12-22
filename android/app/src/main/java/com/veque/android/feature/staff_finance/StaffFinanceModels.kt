package com.veque.android.feature.staff_finance

import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.MoneySummaryDto
import kotlinx.serialization.Serializable

@Serializable
data class StaffPaymentClaimItemDto(
    val claimId: String,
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
    val claimedVnd: Long,
    val claimedPaidAt: String,
    val referenceText: String,
    val status: String, // PENDING | NEEDS_REVIEW | MATCHED | REJECTED
    val reviewNote: String? = null,
    val createdAt: String,
    val prepayVnd: Long? = null,
    val moneySummary: MoneySummaryDto = MoneySummaryDto(),
    val myPermissions: StaffPermissionsDto,
)

@Serializable
data class StaffPaymentClaimsResponse(
    val fetchedAt: String,
    val items: List<StaffPaymentClaimItemDto>,
)

@Serializable
data class RecordPaymentReceiptRequest(
    val claimId: String? = null,
    val amountVnd: Long,
    val method: String, // BANK_TRANSFER | CASH
    val referenceText: String,
    val receivedAt: String,
)

@Serializable
data class ReviewPaymentClaimRequest(
    val decision: String, // NEEDS_REVIEW | REJECTED
    val reviewNote: String,
)
