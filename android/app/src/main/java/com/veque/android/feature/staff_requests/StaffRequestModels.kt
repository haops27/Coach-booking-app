package com.veque.android.feature.staff_requests

import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.BookingReviewDto
import com.veque.android.feature.booking.BookingRevisionDto
import com.veque.android.feature.booking.BookingTripSnapshotDto
import com.veque.android.feature.booking.MoneySummaryDto
import com.veque.android.feature.booking.QuoteDto
import com.veque.android.feature.change.ChangeRequestSummaryDto
import com.veque.android.feature.change.RefundSummaryDto
import com.veque.android.feature.payments.ConfirmationChecklistDto
import com.veque.android.feature.payments.PaymentClaimDto
import com.veque.android.feature.payments.PaymentReceiptDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class StaffBookingSummaryDto(
    val bookingId: String,
    val code: String,
    val status: String,
    val luggageStatus: String,
    val quoteStatus: String,
    val rowVersion: Int,
    val tripId: String,
    val tripCode: String,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val contactName: String,
    val contactPhone: String,
    val seatCount: Int,
    val passengerCount: Int,
    val luggagePieceCount: Int,
    val totalFareVnd: Long = 0L,
    val moneySummary: MoneySummaryDto = MoneySummaryDto(),
    val updatedAt: String,
)

@Serializable
data class StaffBookingsResponse(
    val fetchedAt: String,
    val items: List<StaffBookingSummaryDto>,
)

@Serializable
data class StaffBookingDetailDto(
    val bookingId: String,
    val code: String,
    val status: String,
    val luggageStatus: String,
    val quoteStatus: String,
    val confirmationCode: String? = null,
    val rowVersion: Int,
    val trip: BookingTripSnapshotDto,
    val tripConfirmedSeats: Int,
    val tripSellableCapacity: Int,
    val myPermissions: StaffPermissionsDto,
    val currentRevision: BookingRevisionDto,
    val latestReview: BookingReviewDto? = null,
    val currentQuote: QuoteDto? = null,
    val revisionHistory: List<BookingRevisionDto> = emptyList(),
    val reviewHistory: List<BookingReviewDto> = emptyList(),
    val quoteHistory: List<QuoteDto> = emptyList(),
    val totalFareVnd: Long = 0L,
    val moneySummary: MoneySummaryDto = MoneySummaryDto(),
    val fetchedAt: String,
    val confirmedAt: String? = null,
    val paymentClaims: List<PaymentClaimDto> = emptyList(),
    val paymentReceipts: List<PaymentReceiptDto> = emptyList(),
    val confirmationChecklist: ConfirmationChecklistDto? = null,
    val activeChangeRequest: ChangeRequestSummaryDto? = null,
    val refundSummary: RefundSummaryDto? = null,
    val tripCancellationReason: String? = null,
)

@Serializable
data class LuggageDecisionInputDto(
    val luggageItemId: String,
    val acceptedPieces: Int,
    val decision: String, // ACCEPTED | PARTIAL | REJECTED
    val note: String? = null,
)

@Serializable
data class SubmitReviewRequest(
    val expectedRevisionId: String,
    val expectedRowVersion: Int,
    val decision: String, // ACCEPTED | NEEDS_EDIT | REJECTED
    val reason: String? = null,
    val luggageDecisions: List<LuggageDecisionInputDto> = emptyList(),
)

@Serializable
data class QuoteLineInputDto(
    val kind: String, // FARE | SURCHARGE | LUGGAGE
    val description: String,
    val amountVnd: Long? = null, // null allowed ONLY in mode = DRAFT
)

@Serializable
data class CreateQuoteRequest(
    val expectedRevisionId: String,
    val expectedRowVersion: Int,
    val mode: String, // DRAFT | OFFERED
    val prepayVnd: Long? = null,
    val termsSnapshot: JsonObject = JsonObject(emptyMap()),
    val lines: List<QuoteLineInputDto>,
)

@Serializable
data class ConfirmSeatsRequest(
    val expectedRevisionId: String,
    val expectedQuoteId: String,
    val expectedRowVersion: Int,
)

@Serializable
data class BookingDecisionRequest(
    val expectedRevisionId: String,
    val expectedRowVersion: Int,
    val decision: String, // ACCEPT | REJECT
    val reason: String? = null,
)
