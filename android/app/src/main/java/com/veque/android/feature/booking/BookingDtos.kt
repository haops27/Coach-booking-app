package com.veque.android.feature.booking

import com.veque.android.feature.change.ChangeRequestSummaryDto
import com.veque.android.feature.change.RefundSummaryDto
import com.veque.android.feature.payments.PaymentClaimDto
import com.veque.android.feature.payments.PaymentReceiptDto
import com.veque.android.feature.trips.TripStopDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Independent financial ledger summary backed by PostgreSQL view v_booking_money (Long VND only). */
@Serializable
data class MoneySummaryDto(
    val dueVnd: Long = 0L,
    val netFundsVnd: Long = 0L,
    val remainingVnd: Long = 0L,
    val excessVnd: Long = 0L,
    val pendingClaimVnd: Long = 0L,
)

@Serializable
data class PassengerInputDto(
    val displayName: String,
    val ageBand: String? = null, // ADULT | CHILD_UNDER_6 | CHILD_6_11 | SENIOR | null
    val isBooker: Boolean = false,
)

@Serializable
data class PassengerDto(
    val id: String,
    val sequenceNo: Int,
    val displayName: String,
    val ageBand: String? = null,
    val isBooker: Boolean = false,
)

@Serializable
data class LuggageItemInputDto(
    val pieceCount: Int,
    val description: String,
)

@Serializable
data class LuggageItemDto(
    val id: String,
    val itemNo: Int,
    val pieceCount: Int,
    val description: String,
)

@Serializable
data class CreateBookingRequest(
    val tripId: String,
    val expectedPolicyId: String? = null,
    val pickupStopId: String,
    val dropoffStopId: String,
    val contactName: String,
    val contactPhone: String,
    val seatCount: Int,
    val passengers: List<PassengerInputDto>,
    val luggageItems: List<LuggageItemInputDto> = emptyList(),
)

@Serializable
data class UpdateBookingRevisionRequest(
    val expectedRowVersion: Int,
    val expectedPolicyId: String? = null,
    val pickupStopId: String,
    val dropoffStopId: String,
    val contactName: String,
    val contactPhone: String,
    val seatCount: Int,
    val passengers: List<PassengerInputDto>,
    val luggageItems: List<LuggageItemInputDto> = emptyList(),
)

@Serializable
data class QuoteResponseRequest(
    val quoteId: String,
    val expectedRowVersion: Int,
    val action: String, // ACCEPT | REQUEST_EDIT
    val note: String? = null,
)

@Serializable
data class CancelBookingRequest(
    val expectedRowVersion: Int,
    val reason: String,
)

@Serializable
data class BookingTripSnapshotDto(
    val tripId: String,
    val code: String,
    val operatorName: String,
    val operatorPhone: String,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val arrivalEstimateAt: String? = null,
    val tripStatus: String,
    val baseFareVnd: Long = 0L,
    val policyId: String,
    val childRules: String,
    val luggageRules: String,
    val changeCancelRules: String,
)

@Serializable
data class BookingRevisionDto(
    val revisionId: String,
    val revisionNo: Int,
    val policyId: String,
    val pickupStop: TripStopDto,
    val dropoffStop: TripStopDto,
    val contactName: String,
    val contactPhone: String,
    val seatCount: Int,
    val passengers: List<PassengerDto>,
    val luggageItems: List<LuggageItemDto> = emptyList(),
    val submittedAt: String,
)

@Serializable
data class LuggageDecisionDto(
    val luggageItemId: String,
    val acceptedPieces: Int,
    val decision: String, // ACCEPTED | PARTIAL | REJECTED
    val note: String? = null,
)

@Serializable
data class BookingReviewDto(
    val reviewId: String,
    val reviewNo: Int,
    val revisionId: String,
    val decision: String, // ACCEPTED | NEEDS_EDIT | REJECTED
    val reason: String? = null,
    val luggageDecisions: List<LuggageDecisionDto> = emptyList(),
    val createdAt: String,
)

@Serializable
data class QuoteLineDto(
    val lineNo: Int,
    val kind: String, // FARE | SURCHARGE | LUGGAGE
    val description: String,
    val amountVnd: Long? = null, // null = "Chưa xác định"
)

@Serializable
data class QuoteDto(
    val quoteId: String,
    val revisionId: String,
    val reviewId: String,
    val versionNo: Int,
    val status: String, // DRAFT | OFFERED | SUPERSEDED | WITHDRAWN
    val totalVnd: Long? = null,
    val prepayVnd: Long? = null,
    val termsSnapshot: JsonObject = JsonObject(emptyMap()),
    val lines: List<QuoteLineDto> = emptyList(),
    val acceptedAt: String? = null,
    val offeredAt: String? = null,
)

@Serializable
data class BookingSummaryDto(
    val bookingId: String,
    val code: String,
    val status: String, // bookings.status (9 DDL states)
    val luggageStatus: String, // PENDING | ACCEPTED | PARTIAL | NEEDS_EDIT | REJECTED | NO_LUGGAGE
    val quoteStatus: String, // NONE | DRAFT_INTERNAL | OFFERED | ACCEPTED | REQUESTED_EDIT | SUPERSEDED | WITHDRAWN
    val confirmationCode: String? = null,
    val rowVersion: Int,
    val tripCode: String,
    val operatorName: String,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val seatCount: Int,
    val passengerCount: Int,
    val totalFareVnd: Long = 0L,
    val moneySummary: MoneySummaryDto = MoneySummaryDto(),
    val nextStepText: String,
    val updatedAt: String,
)

@Serializable
data class CustomerBookingsResponse(
    val fetchedAt: String,
    val items: List<BookingSummaryDto>,
)

@Serializable
data class BookingDetailDto(
    val bookingId: String,
    val code: String,
    val status: String,
    val luggageStatus: String,
    val quoteStatus: String,
    val confirmationCode: String? = null,
    val rowVersion: Int,
    val trip: BookingTripSnapshotDto,
    val currentRevision: BookingRevisionDto,
    val latestReview: BookingReviewDto? = null,
    val currentQuote: QuoteDto? = null,
    val quoteHistory: List<QuoteDto> = emptyList(),
    val totalFareVnd: Long = 0L,
    val moneySummary: MoneySummaryDto = MoneySummaryDto(),
    val nextStepText: String,
    val fetchedAt: String,
    val confirmedAt: String? = null,
    val paymentClaims: List<PaymentClaimDto> = emptyList(),
    val paymentReceipts: List<PaymentReceiptDto> = emptyList(),
    val activeChangeRequest: ChangeRequestSummaryDto? = null,
    val refundSummary: RefundSummaryDto? = null,
    val tripCancellationReason: String? = null,
)

/** Local draft payload saved in Room local_drafts per ownerAuthSubject (FR07). */
@Serializable
data class BookingFormDraft(
    val tripId: String,
    val bookingId: String? = null,
    val expectedPolicyId: String? = null,
    val pickupStopId: String? = null,
    val dropoffStopId: String? = null,
    val contactName: String = "",
    val contactPhone: String = "",
    val seatCount: Int = 1,
    val passengers: List<PassengerInputDto> = emptyList(),
    val luggageItems: List<LuggageItemInputDto> = emptyList(),
)

data class CachedBookingData<T>(
    val data: T,
    val fetchedAtMillis: Long,
    val isOffline: Boolean,
)
