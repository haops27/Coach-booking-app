package com.veque.android.feature.payments

import com.veque.android.feature.booking.MoneySummaryDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Customer-declared bank transfer claim (payment_claims). Never increases netFundsVnd (BR02). */
@Serializable
data class PaymentClaimDto(
    val claimId: String,
    val bookingId: String,
    val claimedVnd: Long,
    val claimedPaidAt: String,
    val referenceText: String,
    val status: String, // PENDING | NEEDS_REVIEW | MATCHED | REJECTED
    val reviewNote: String? = null,
    val createdAt: String,
)

/** Staff-verified payment receipt backed by payment_receipts + fund_postings(ALLOCATE) (N05). */
@Serializable
data class PaymentReceiptDto(
    val receiptId: String,
    val bookingId: String,
    val claimId: String? = null,
    val amountVnd: Long,
    val method: String, // BANK_TRANSFER | CASH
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

/**
 * Display hint for N07 seat confirmation checklist on StaffRequestDetailScreen.
 * Backend ALWAYS re-checks all 7 conditions atomically inside PostgreSQL transaction on confirm.
 */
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
) {
    val allSatisfied: Boolean
        get() = tripOpen &&
            bookingWaitingConfirmation &&
            luggageFullyAccepted &&
            quoteAccepted &&
            paymentConditionMet &&
            capacityAvailable &&
            blockingReasons.isEmpty()
}
