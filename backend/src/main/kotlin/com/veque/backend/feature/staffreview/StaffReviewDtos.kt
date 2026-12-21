package com.veque.backend.feature.staffreview

import com.veque.backend.feature.auth.StaffPermissionsDto
import com.veque.backend.feature.bookings.BookingReviewDto
import com.veque.backend.feature.bookings.BookingRevisionDto
import com.veque.backend.feature.bookings.BookingTripSnapshotDto
import com.veque.backend.feature.bookings.MoneySummaryDto
import com.veque.backend.feature.bookings.QuoteDto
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
    val moneySummary: MoneySummaryDto = MoneySummaryDto(),
    val fetchedAt: String,
)

@Serializable
data class LuggageDecisionInputDto(
    val luggageItemId: String,
    val acceptedPieces: Int,
    val decision: String,
    val note: String? = null,
)

@Serializable
data class SubmitReviewRequest(
    val expectedRevisionId: String,
    val expectedRowVersion: Int,
    val decision: String,
    val reason: String? = null,
    val luggageDecisions: List<LuggageDecisionInputDto> = emptyList(),
)

@Serializable
data class QuoteLineInputDto(
    val kind: String,
    val description: String,
    val amountVnd: Long? = null,
)

@Serializable
data class CreateQuoteRequest(
    val expectedRevisionId: String,
    val expectedRowVersion: Int,
    val mode: String,
    val prepayVnd: Long? = null,
    val termsSnapshot: JsonObject = JsonObject(emptyMap()),
    val lines: List<QuoteLineInputDto>,
)
