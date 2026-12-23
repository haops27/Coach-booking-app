package com.veque.backend.feature.payments

import com.veque.backend.feature.auth.StaffPermissionsDto
import com.veque.backend.feature.bookings.MoneySummaryDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class PaymentClaimDto(
    val claimId: String,
    val bookingId: String,
    val claimedVnd: Long,
    val claimedPaidAt: String,
    val referenceText: String,
    val status: String,
    val reviewNote: String? = null,
    val createdAt: String,
)

@Serializable
data class PaymentReceiptDto(
    val receiptId: String,
    val bookingId: String,
    val claimId: String? = null,
    val amountVnd: Long,
    val method: String,
    val dedupeReference: String,
    val receivedAt: String,
    val confirmedByName: String? = null,
    val createdAt: String,
)

@Serializable
data class CreatePaymentClaimRequest(
    val claimedVnd: Long,
    val claimedPaidAt: String,
    val referenceText: String,
)

@Serializable
data class BookingPaymentsDto(
    val bookingId: String,
    val bookingCode: String,
    val bookingStatus: String,
    val allowCashOnBoard: Boolean,
    val allowBankTransfer: Boolean,
    val prepayRequired: Boolean,
    val prepayVnd: Long? = null,
    val payeeSnapshot: JsonObject = JsonObject(emptyMap()),
    val moneySummary: MoneySummaryDto = MoneySummaryDto(),
    val claims: List<PaymentClaimDto> = emptyList(),
    val receipts: List<PaymentReceiptDto> = emptyList(),
    val fetchedAt: String,
)

@Serializable
data class ConfirmationChecklistDto(
    val tripOpen: Boolean = false,
    val bookingWaitingConfirmation: Boolean = false,
    val luggageFullyAccepted: Boolean = false,
    val quoteAccepted: Boolean = false,
    val paymentConditionMet: Boolean = false,
    val capacityAvailable: Boolean = false,
    val requiredPrepayVnd: Long = 0L,
    val netFundsVnd: Long = 0L,
    val availableSeats: Int = 0,
    val requestedSeats: Int = 0,
    val blockingReasons: List<String> = emptyList(),
)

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
    val status: String,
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
    val method: String,
    val referenceText: String,
    val receivedAt: String,
)

@Serializable
data class ReviewPaymentClaimRequest(
    val decision: String,
    val reviewNote: String,
)
