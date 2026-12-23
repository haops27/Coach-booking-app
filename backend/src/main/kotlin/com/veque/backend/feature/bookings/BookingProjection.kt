package com.veque.backend.feature.bookings

import com.veque.backend.core.operation.ApiException
import com.veque.backend.feature.auth.StaffPermissionsDto
import com.veque.backend.feature.changes.ChangeProjection
import com.veque.backend.feature.payments.ConfirmationChecklistDto
import com.veque.backend.feature.payments.PaymentClaimDto
import com.veque.backend.feature.payments.PaymentReceiptDto
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.trips.TripStopDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.sql.Connection
import java.time.Clock
import java.util.UUID

/** Shared read projection helpers for Customer (U10/U12) and Staff (N02-N04) endpoints. */
object BookingProjection {
    private val json = Json { ignoreUnknownKeys = true }

    val VALID_BOOKING_STATUSES = setOf(
        "DRAFT",
        "PENDING_REVIEW",
        "NEEDS_EDIT",
        "WAITING_CUSTOMER",
        "WAITING_CONFIRMATION",
        "CONFIRMED",
        "REJECTED",
        "CANCELLED",
        "COMPLETED",
    )

    val ACTIVE_STATUSES = setOf("PENDING_REVIEW", "NEEDS_EDIT", "WAITING_CUSTOMER", "WAITING_CONFIRMATION")
    val HISTORY_STATUSES = setOf("REJECTED", "CANCELLED", "COMPLETED")
    val EDITABLE_STATUSES = setOf("PENDING_REVIEW", "NEEDS_EDIT", "WAITING_CUSTOMER", "WAITING_CONFIRMATION")
    val REVIEWABLE_STATUSES = setOf("PENDING_REVIEW", "NEEDS_EDIT", "WAITING_CUSTOMER")
    val QUOTABLE_STATUSES = setOf("PENDING_REVIEW", "WAITING_CUSTOMER", "WAITING_CONFIRMATION")

    fun loadBookingDetail(
        connection: Connection,
        bookingId: UUID,
        clock: Clock,
        includeDraftQuotes: Boolean = false,
    ): BookingDetailDto {
        val header = loadBookingHeader(connection, bookingId)
            ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
        val currentRevision = loadRevision(connection, header.currentRevisionId)
        val tripSnapshot = loadTripSnapshot(connection, header.tripId, currentRevision.policyId.let(UUID::fromString))
        val reviewsForCurrent = loadReviewsForRevision(connection, header.currentRevisionId)
        val latestReview = reviewsForCurrent.firstOrNull()
        val quotes = loadQuotesForBooking(connection, bookingId, includeDraftQuotes)
        val currentQuote = header.currentQuoteId?.let { qid ->
            quotes.firstOrNull { it.quoteId == qid.toString() }
        }
        val money = loadMoneySummary(connection, bookingId)
        val confirmationCode = loadActiveConfirmationCode(connection, bookingId)
        val confirmedAt = loadConfirmedAt(connection, bookingId)
        val claims = loadPaymentClaims(connection, bookingId)
        val receipts = loadPaymentReceipts(connection, bookingId)
        val activeChangeRequest = ChangeProjection.loadActiveChangeSummaryForBooking(connection, bookingId)
        val refundSummary = ChangeProjection.loadLatestRefundSummaryForBooking(connection, bookingId)
        val tripCancellationReason = ChangeProjection.loadTripCancellationReason(connection, bookingId, tripSnapshot.tripStatus)
        val luggageStatus = computeLuggageStatus(currentRevision.luggageItems, latestReview)
        val quoteStatus = computeQuoteStatus(
            bookingStatus = header.status,
            currentQuote = currentQuote,
            allQuotes = loadQuotesForBooking(connection, bookingId, includeDraftQuotes = true),
            includeDraftQuotes = includeDraftQuotes,
        )
        return BookingDetailDto(
            bookingId = header.bookingId.toString(),
            code = header.code,
            status = header.status,
            luggageStatus = luggageStatus,
            quoteStatus = quoteStatus,
            confirmationCode = confirmationCode,
            rowVersion = header.rowVersion,
            trip = tripSnapshot,
            currentRevision = currentRevision,
            latestReview = latestReview,
            currentQuote = currentQuote,
            quoteHistory = quotes,
            moneySummary = money,
            nextStepText = buildNextStepText(header.status, currentQuote),
            fetchedAt = clock.instant().toString(),
            confirmedAt = confirmedAt,
            paymentClaims = claims,
            paymentReceipts = receipts,
            activeChangeRequest = activeChangeRequest,
            refundSummary = refundSummary,
            tripCancellationReason = tripCancellationReason,
        )
    }

    data class BookingHeader(
        val bookingId: UUID,
        val ownerId: UUID,
        val tripId: UUID,
        val code: String,
        val currentRevisionId: UUID,
        val currentQuoteId: UUID?,
        val status: String,
        val rowVersion: Int,
        val updatedAt: String,
    )

    fun loadBookingHeader(connection: Connection, bookingId: UUID, forUpdate: Boolean = false): BookingHeader? {
        val lockClause = if (forUpdate) " FOR UPDATE" else ""
        connection.prepareStatement(
            """
            SELECT id, owner_id, trip_id, code, current_revision_id, current_quote_id, status, row_version, updated_at
            FROM bookings
            WHERE id = ?$lockClause
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                if (!row.next()) return null
                val revId = row.getObject("current_revision_id", UUID::class.java)
                    ?: throw ApiException("SERVER_FAILURE", "Yêu cầu chưa có phiên bản hợp lệ.", 500)
                return BookingHeader(
                    bookingId = row.getObject("id", UUID::class.java),
                    ownerId = row.getObject("owner_id", UUID::class.java),
                    tripId = row.getObject("trip_id", UUID::class.java),
                    code = row.getString("code"),
                    currentRevisionId = revId,
                    currentQuoteId = row.getObject("current_quote_id", UUID::class.java),
                    status = row.getString("status"),
                    rowVersion = row.getInt("row_version"),
                    updatedAt = row.getTimestamp("updated_at").toInstant().toString(),
                )
            }
        }
    }

    fun loadTripSnapshot(connection: Connection, tripId: UUID, policyId: UUID): BookingTripSnapshotDto {
        connection.prepareStatement(
            """
            SELECT t.id, t.code, o.name AS operator_name, o.contact_phone,
                   lo.name AS origin_name, ld.name AS destination_name,
                   t.departure_at, t.arrival_estimate_at, t.status,
                   p.id AS policy_id, p.child_rules, p.luggage_rules, p.change_cancel_rules
            FROM trips t
            JOIN operators o ON o.id = t.operator_id
            JOIN routes r ON r.id = t.route_id
            JOIN locations lo ON lo.id = r.origin_id
            JOIN locations ld ON ld.id = r.destination_id
            JOIN trip_policies p ON p.id = ?
            WHERE t.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, policyId)
            stmt.setObject(2, tripId)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy thông tin chuyến xe.", 404)
                return BookingTripSnapshotDto(
                    tripId = row.getObject("id", UUID::class.java).toString(),
                    code = row.getString("code"),
                    operatorName = row.getString("operator_name"),
                    operatorPhone = row.getString("contact_phone"),
                    originName = row.getString("origin_name"),
                    destinationName = row.getString("destination_name"),
                    departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                    arrivalEstimateAt = row.getTimestamp("arrival_estimate_at")?.toInstant()?.toString(),
                    tripStatus = row.getString("status"),
                    policyId = row.getObject("policy_id", UUID::class.java).toString(),
                    childRules = row.getString("child_rules"),
                    luggageRules = row.getString("luggage_rules"),
                    changeCancelRules = row.getString("change_cancel_rules"),
                )
            }
        }
    }

    fun loadRevisionsForBooking(connection: Connection, bookingId: UUID): List<BookingRevisionDto> {
        val ids = mutableListOf<UUID>()
        connection.prepareStatement(
            "SELECT id FROM booking_revisions WHERE booking_id = ? ORDER BY revision_no DESC"
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) ids += row.getObject("id", UUID::class.java)
            }
        }
        return ids.map { loadRevision(connection, it) }
    }

    fun loadRevision(connection: Connection, revisionId: UUID): BookingRevisionDto {
        val base = connection.prepareStatement(
            """
            SELECT br.id, br.revision_no, br.policy_id, br.pickup_stop_id, br.dropoff_stop_id,
                   br.contact_name, br.contact_phone, br.seat_count, br.submitted_at
            FROM booking_revisions br
            WHERE br.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, revisionId)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy phiên bản yêu cầu.", 404)
                val pickupId = row.getObject("pickup_stop_id", UUID::class.java)
                val dropoffId = row.getObject("dropoff_stop_id", UUID::class.java)
                BookingRevisionBase(
                    revisionId = row.getObject("id", UUID::class.java),
                    revisionNo = row.getInt("revision_no"),
                    policyId = row.getObject("policy_id", UUID::class.java),
                    pickupStopId = pickupId,
                    dropoffStopId = dropoffId,
                    contactName = row.getString("contact_name"),
                    contactPhone = row.getString("contact_phone"),
                    seatCount = row.getInt("seat_count"),
                    submittedAt = row.getTimestamp("submitted_at").toInstant().toString(),
                )
            }
        }
        val pickupStop = loadStop(connection, base.pickupStopId)
        val dropoffStop = loadStop(connection, base.dropoffStopId)
        val passengers = loadPassengers(connection, base.revisionId)
        val luggage = loadLuggageItems(connection, base.revisionId)
        return BookingRevisionDto(
            revisionId = base.revisionId.toString(),
            revisionNo = base.revisionNo,
            policyId = base.policyId.toString(),
            pickupStop = pickupStop,
            dropoffStop = dropoffStop,
            contactName = base.contactName,
            contactPhone = base.contactPhone,
            seatCount = base.seatCount,
            passengers = passengers,
            luggageItems = luggage,
            submittedAt = base.submittedAt,
        )
    }

    private data class BookingRevisionBase(
        val revisionId: UUID,
        val revisionNo: Int,
        val policyId: UUID,
        val pickupStopId: UUID,
        val dropoffStopId: UUID,
        val contactName: String,
        val contactPhone: String,
        val seatCount: Int,
        val submittedAt: String,
    )

    fun loadStop(connection: Connection, stopId: UUID): TripStopDto {
        connection.prepareStatement(
            "SELECT id, sequence_no, name, address_text, can_pickup, can_dropoff, planned_at FROM trip_stops WHERE id = ?"
        ).use { stmt ->
            stmt.setObject(1, stopId)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy điểm dừng.", 404)
                return TripStopDto(
                    id = row.getObject("id", UUID::class.java).toString(),
                    sequenceNo = row.getInt("sequence_no"),
                    name = row.getString("name"),
                    addressText = row.getString("address_text"),
                    canPickup = row.getBoolean("can_pickup"),
                    canDropoff = row.getBoolean("can_dropoff"),
                    plannedAt = row.getTimestamp("planned_at")?.toInstant()?.toString(),
                )
            }
        }
    }

    fun loadPassengers(connection: Connection, revisionId: UUID): List<PassengerDto> {
        val list = mutableListOf<PassengerDto>()
        connection.prepareStatement(
            "SELECT id, sequence_no, display_name, age_band, is_booker FROM passengers WHERE revision_id = ? ORDER BY sequence_no ASC"
        ).use { stmt ->
            stmt.setObject(1, revisionId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    list += PassengerDto(
                        id = row.getObject("id", UUID::class.java).toString(),
                        sequenceNo = row.getInt("sequence_no"),
                        displayName = row.getString("display_name"),
                        ageBand = row.getString("age_band"),
                        isBooker = row.getBoolean("is_booker"),
                    )
                }
            }
        }
        return list
    }

    fun loadLuggageItems(connection: Connection, revisionId: UUID): List<LuggageItemDto> {
        val list = mutableListOf<LuggageItemDto>()
        connection.prepareStatement(
            "SELECT id, item_no, piece_count, description FROM luggage_items WHERE revision_id = ? ORDER BY item_no ASC"
        ).use { stmt ->
            stmt.setObject(1, revisionId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    list += LuggageItemDto(
                        id = row.getObject("id", UUID::class.java).toString(),
                        itemNo = row.getInt("item_no"),
                        pieceCount = row.getInt("piece_count"),
                        description = row.getString("description"),
                    )
                }
            }
        }
        return list
    }

    fun loadReviewsForBooking(connection: Connection, bookingId: UUID): List<BookingReviewDto> {
        val reviewRows = mutableListOf<BookingReviewDto>()
        connection.prepareStatement(
            """
            SELECT brv.id, brv.review_no, brv.revision_id, brv.decision, brv.reason, brv.created_at
            FROM booking_reviews brv
            JOIN booking_revisions br ON br.id = brv.revision_id
            WHERE br.booking_id = ?
            ORDER BY br.revision_no DESC, brv.review_no DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val rid = row.getObject("id", UUID::class.java)
                    reviewRows += BookingReviewDto(
                        reviewId = rid.toString(),
                        reviewNo = row.getInt("review_no"),
                        revisionId = row.getObject("revision_id", UUID::class.java).toString(),
                        decision = row.getString("decision"),
                        reason = row.getString("reason"),
                        luggageDecisions = emptyList(),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return reviewRows.map { rev ->
            rev.copy(luggageDecisions = loadLuggageDecisions(connection, UUID.fromString(rev.reviewId)))
        }
    }

    fun loadReviewsForRevision(connection: Connection, revisionId: UUID): List<BookingReviewDto> {
        val reviewRows = mutableListOf<BookingReviewDto>()
        connection.prepareStatement(
            """
            SELECT id, review_no, revision_id, decision, reason, created_at
            FROM booking_reviews
            WHERE revision_id = ?
            ORDER BY review_no DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, revisionId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    reviewRows += BookingReviewDto(
                        reviewId = row.getObject("id", UUID::class.java).toString(),
                        reviewNo = row.getInt("review_no"),
                        revisionId = row.getObject("revision_id", UUID::class.java).toString(),
                        decision = row.getString("decision"),
                        reason = row.getString("reason"),
                        luggageDecisions = emptyList(),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return reviewRows.map { rev ->
            rev.copy(luggageDecisions = loadLuggageDecisions(connection, UUID.fromString(rev.reviewId)))
        }
    }

    private fun loadLuggageDecisions(connection: Connection, reviewId: UUID): List<LuggageDecisionDto> {
        val list = mutableListOf<LuggageDecisionDto>()
        connection.prepareStatement(
            """
            SELECT luggage_item_id, accepted_pieces, decision, note
            FROM luggage_decisions
            WHERE review_id = ?
            ORDER BY created_at ASC, id ASC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, reviewId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    list += LuggageDecisionDto(
                        luggageItemId = row.getObject("luggage_item_id", UUID::class.java).toString(),
                        acceptedPieces = row.getInt("accepted_pieces"),
                        decision = row.getString("decision"),
                        note = row.getString("note"),
                    )
                }
            }
        }
        return list
    }

    fun loadQuotesForBooking(
        connection: Connection,
        bookingId: UUID,
        includeDraftQuotes: Boolean,
    ): List<QuoteDto> {
        val statusClause = if (includeDraftQuotes) "" else " AND q.status <> 'DRAFT'"
        val quotes = mutableListOf<QuoteDto>()
        connection.prepareStatement(
            """
            SELECT q.id, q.revision_id, q.review_id, q.version_no, q.status,
                   q.total_vnd, q.prepay_vnd, q.terms_snapshot, q.offered_at,
                   qa.accepted_at
            FROM quotes q
            LEFT JOIN quote_acceptances qa ON qa.quote_id = q.id
            WHERE q.booking_id = ?$statusClause
            ORDER BY q.version_no DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val totalObj = row.getObject("total_vnd")
                    val prepayObj = row.getObject("prepay_vnd")
                    val termsText = row.getString("terms_snapshot")
                    val termsObj: JsonObject = runCatching {
                        if (termsText.isNullOrBlank()) JsonObject(emptyMap())
                        else json.parseToJsonElement(termsText).jsonObject
                    }.getOrDefault(JsonObject(emptyMap()))
                    quotes += QuoteDto(
                        quoteId = row.getObject("id", UUID::class.java).toString(),
                        revisionId = row.getObject("revision_id", UUID::class.java).toString(),
                        reviewId = row.getObject("review_id", UUID::class.java).toString(),
                        versionNo = row.getInt("version_no"),
                        status = row.getString("status"),
                        totalVnd = (totalObj as? Number)?.toLong(),
                        prepayVnd = (prepayObj as? Number)?.toLong(),
                        termsSnapshot = termsObj,
                        lines = emptyList(),
                        acceptedAt = row.getTimestamp("accepted_at")?.toInstant()?.toString(),
                        offeredAt = row.getTimestamp("offered_at")?.toInstant()?.toString(),
                    )
                }
            }
        }
        return quotes.map { q -> q.copy(lines = loadQuoteLines(connection, UUID.fromString(q.quoteId))) }
    }

    private fun loadQuoteLines(connection: Connection, quoteId: UUID): List<QuoteLineDto> {
        val list = mutableListOf<QuoteLineDto>()
        connection.prepareStatement(
            "SELECT line_no, kind, description, amount_vnd FROM quote_lines WHERE quote_id = ? ORDER BY line_no ASC"
        ).use { stmt ->
            stmt.setObject(1, quoteId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val amt = row.getObject("amount_vnd")
                    list += QuoteLineDto(
                        lineNo = row.getInt("line_no"),
                        kind = row.getString("kind"),
                        description = row.getString("description"),
                        amountVnd = (amt as? Number)?.toLong(),
                    )
                }
            }
        }
        return list
    }

    fun loadMoneySummary(connection: Connection, bookingId: UUID): MoneySummaryDto {
        val pendingClaimVnd = connection.prepareStatement(
            """
            SELECT COALESCE(SUM(claimed_vnd), 0)::bigint
            FROM payment_claims
            WHERE booking_id = ? AND status IN ('PENDING', 'NEEDS_REVIEW')
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row -> if (row.next()) row.getLong(1) else 0L }
        }
        connection.prepareStatement(
            "SELECT due_vnd, net_funds_vnd, remaining_vnd, excess_vnd FROM v_booking_money WHERE booking_id = ?"
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                if (!row.next()) return MoneySummaryDto(pendingClaimVnd = pendingClaimVnd)
                return MoneySummaryDto(
                    dueVnd = row.getLong("due_vnd"),
                    netFundsVnd = row.getLong("net_funds_vnd"),
                    remainingVnd = row.getLong("remaining_vnd"),
                    excessVnd = row.getLong("excess_vnd"),
                    pendingClaimVnd = pendingClaimVnd,
                )
            }
        }
    }

    fun loadPaymentClaims(connection: Connection, bookingId: UUID): List<PaymentClaimDto> {
        val list = mutableListOf<PaymentClaimDto>()
        connection.prepareStatement(
            """
            SELECT id, booking_id, claimed_vnd, claimed_paid_at, reference_text, status, review_note, created_at
            FROM payment_claims
            WHERE booking_id = ?
            ORDER BY created_at DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    list += PaymentClaimDto(
                        claimId = row.getObject("id", UUID::class.java).toString(),
                        bookingId = row.getObject("booking_id", UUID::class.java).toString(),
                        claimedVnd = row.getLong("claimed_vnd"),
                        claimedPaidAt = row.getTimestamp("claimed_paid_at").toInstant().toString(),
                        referenceText = row.getString("reference_text"),
                        status = row.getString("status"),
                        reviewNote = row.getString("review_note"),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return list
    }

    fun loadPaymentReceipts(connection: Connection, bookingId: UUID): List<PaymentReceiptDto> {
        val list = mutableListOf<PaymentReceiptDto>()
        connection.prepareStatement(
            """
            SELECT pr.id, pr.original_booking_id, pr.claim_id, pr.amount_vnd,
                   pr.method, pr.dedupe_reference, pr.received_at, pr.created_at,
                   u.display_name AS confirmed_by_name
            FROM payment_receipts pr
            LEFT JOIN users u ON u.id = pr.confirmed_by
            WHERE pr.original_booking_id = ?
            ORDER BY pr.received_at DESC, pr.created_at DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    list += PaymentReceiptDto(
                        receiptId = row.getObject("id", UUID::class.java).toString(),
                        bookingId = row.getObject("original_booking_id", UUID::class.java).toString(),
                        claimId = row.getObject("claim_id", UUID::class.java)?.toString(),
                        amountVnd = row.getLong("amount_vnd"),
                        method = row.getString("method"),
                        dedupeReference = row.getString("dedupe_reference"),
                        receivedAt = row.getTimestamp("received_at").toInstant().toString(),
                        confirmedByName = row.getString("confirmed_by_name"),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return list
    }

    fun loadConfirmedAt(connection: Connection, bookingId: UUID): String? =
        connection.prepareStatement(
            "SELECT confirmed_at FROM seat_allocations WHERE booking_id = ? AND status IN ('ACTIVE', 'CONSUMED')"
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                if (row.next()) row.getTimestamp("confirmed_at")?.toInstant()?.toString() else null
            }
        }

    fun isLuggageFullyAccepted(luggageItems: List<LuggageItemDto>, latestReview: BookingReviewDto?): Boolean {
        if (latestReview == null || latestReview.decision != "ACCEPTED") return false
        if (luggageItems.isEmpty()) return true
        val byItemId = latestReview.luggageDecisions.associateBy { it.luggageItemId }
        return luggageItems.all { item ->
            val d = byItemId[item.id]
            d != null && d.decision == "ACCEPTED" && d.acceptedPieces == item.pieceCount
        }
    }

    fun loadConfirmationChecklist(
        connection: Connection,
        base: BookingDetailDto,
        confirmedSeats: Int,
        sellableCapacity: Int,
    ): ConfirmationChecklistDto {
        val tripOpen = base.trip.tripStatus == "OPEN"
        val waitingConfirm = base.status == "WAITING_CONFIRMATION"
        val luggageOk = isLuggageFullyAccepted(base.currentRevision.luggageItems, base.latestReview)
        val currentQuote = base.currentQuote
        val quoteAccepted = currentQuote != null &&
            currentQuote.status == "OFFERED" &&
            currentQuote.revisionId == base.currentRevision.revisionId &&
            currentQuote.prepayVnd != null &&
            currentQuote.acceptedAt != null

        val policyFlags = connection.prepareStatement(
            "SELECT allow_cash_on_board, prepay_required FROM trip_policies WHERE id = ?"
        ).use { stmt ->
            stmt.setObject(1, UUID.fromString(base.currentRevision.policyId))
            stmt.executeQuery().use { row ->
                if (row.next()) row.getBoolean("allow_cash_on_board") to row.getBoolean("prepay_required")
                else false to true
            }
        }
        val (allowCashOnBoard, prepayRequired) = policyFlags
        val requiredPrepayVnd = currentQuote?.prepayVnd ?: 0L
        val netFundsVnd = base.moneySummary.netFundsVnd
        val paymentOk = quoteAccepted && when {
            requiredPrepayVnd > 0L -> netFundsVnd >= requiredPrepayVnd
            prepayRequired -> netFundsVnd >= requiredPrepayVnd && netFundsVnd > 0L
            allowCashOnBoard -> true
            else -> netFundsVnd > 0L
        }
        val availableSeats = maxOf(sellableCapacity - confirmedSeats, 0)
        val requestedSeats = base.currentRevision.seatCount
        val capacityOk = availableSeats >= requestedSeats

        val reasons = mutableListOf<String>()
        if (!tripOpen) reasons += "Chuyến xe không còn mở bán (trạng thái: ${base.trip.tripStatus})."
        if (!waitingConfirm) reasons += "Đơn chưa ở trạng thái WAITING_CONFIRMATION."
        if (!luggageOk) reasons += "Cần duyệt ACCEPTED cho yêu cầu và 100% kiện hành lý."
        if (!quoteAccepted) reasons += "Khách chưa đồng ý báo giá hiện hành."
        if (quoteAccepted && !paymentOk) reasons += "Chưa đủ tiền trả trước (đã nhận $netFundsVnd đ / cần $requiredPrepayVnd đ)."
        if (!capacityOk) reasons += "Không đủ chỗ trống (cần $requestedSeats chỗ, còn $availableSeats chỗ)."

        return ConfirmationChecklistDto(
            tripOpen = tripOpen,
            bookingWaitingConfirmation = waitingConfirm,
            luggageFullyAccepted = luggageOk,
            quoteAccepted = quoteAccepted,
            paymentConditionMet = paymentOk,
            capacityAvailable = capacityOk,
            requiredPrepayVnd = requiredPrepayVnd,
            netFundsVnd = netFundsVnd,
            availableSeats = availableSeats,
            requestedSeats = requestedSeats,
            blockingReasons = reasons,
        )
    }

    fun buildStaffBookingDetail(
        connection: Connection,
        bookingId: UUID,
        tripId: UUID,
        permissions: StaffPermissionsDto,
        clock: Clock,
    ): StaffBookingDetailDto {
        val base = loadBookingDetail(connection, bookingId, clock, includeDraftQuotes = true)
        val (confirmedSeats, sellableCapacity) = loadTripCapacityCounts(connection, tripId)
        val revisions = loadRevisionsForBooking(connection, bookingId)
        val reviews = loadReviewsForBooking(connection, bookingId)
        val checklist = loadConfirmationChecklist(connection, base, confirmedSeats, sellableCapacity)
        return StaffBookingDetailDto(
            bookingId = base.bookingId,
            code = base.code,
            status = base.status,
            luggageStatus = base.luggageStatus,
            quoteStatus = base.quoteStatus,
            confirmationCode = base.confirmationCode,
            rowVersion = base.rowVersion,
            trip = base.trip,
            tripConfirmedSeats = confirmedSeats,
            tripSellableCapacity = sellableCapacity,
            myPermissions = permissions,
            currentRevision = base.currentRevision,
            latestReview = base.latestReview,
            currentQuote = base.currentQuote,
            revisionHistory = revisions,
            reviewHistory = reviews,
            quoteHistory = base.quoteHistory,
            moneySummary = base.moneySummary,
            fetchedAt = base.fetchedAt,
            confirmedAt = base.confirmedAt,
            paymentClaims = base.paymentClaims,
            paymentReceipts = base.paymentReceipts,
            confirmationChecklist = checklist,
            activeChangeRequest = base.activeChangeRequest,
            refundSummary = base.refundSummary,
            tripCancellationReason = base.tripCancellationReason,
        )
    }

    fun loadActiveConfirmationCode(connection: Connection, bookingId: UUID): String? {
        connection.prepareStatement(
            "SELECT confirmation_code FROM seat_allocations WHERE booking_id = ? AND status IN ('ACTIVE', 'CONSUMED')"
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                return if (row.next()) row.getString("confirmation_code") else null
            }
        }
    }

    fun loadTripCapacityCounts(connection: Connection, tripId: UUID): Pair<Int, Int> {
        connection.prepareStatement(
            """
            SELECT t.sellable_capacity,
                   COALESCE(SUM(sa.seat_count), 0)::int AS confirmed_seats
            FROM trips t
            LEFT JOIN seat_allocations sa ON sa.trip_id = t.id AND sa.status IN ('ACTIVE', 'CONSUMED')
            WHERE t.id = ?
            GROUP BY t.id
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, tripId)
            stmt.executeQuery().use { row ->
                return if (row.next()) row.getInt("confirmed_seats") to row.getInt("sellable_capacity") else 0 to 0
            }
        }
    }

    fun computeLuggageStatus(luggageItems: List<LuggageItemDto>, latestReview: BookingReviewDto?): String {
        if (luggageItems.isEmpty()) return "NO_LUGGAGE"
        if (latestReview == null) return "PENDING"
        if (latestReview.decision == "NEEDS_EDIT") return "NEEDS_EDIT"
        val decisions = latestReview.luggageDecisions
        if (decisions.isEmpty()) {
            return if (latestReview.decision == "REJECTED") "REJECTED" else "PENDING"
        }
        val acceptedCount = decisions.count { it.decision == "ACCEPTED" }
        val rejectedCount = decisions.count { it.decision == "REJECTED" }
        val partialCount = decisions.count { it.decision == "PARTIAL" }
        return when {
            acceptedCount == luggageItems.size -> "ACCEPTED"
            rejectedCount == luggageItems.size -> "REJECTED"
            partialCount > 0 || (acceptedCount > 0 && rejectedCount > 0) -> "PARTIAL"
            else -> "PENDING"
        }
    }

    /** Shared N07 payment eligibility check used by both direct seat confirmation and atomic reschedule. */
    fun isPaymentConditionMet(
        requiredPrepayVnd: Long,
        prepayRequired: Boolean,
        allowCashOnBoard: Boolean,
        netFundsVnd: Long,
    ): Boolean = when {
        requiredPrepayVnd > 0L -> netFundsVnd >= requiredPrepayVnd
        prepayRequired -> netFundsVnd >= requiredPrepayVnd && netFundsVnd > 0L
        allowCashOnBoard -> true
        else -> netFundsVnd > 0L
    }

    fun computeQuoteStatus(
        bookingStatus: String,
        currentQuote: QuoteDto?,
        allQuotes: List<QuoteDto>,
        includeDraftQuotes: Boolean,
    ): String {
        if (currentQuote != null) {
            return when {
                currentQuote.acceptedAt != null -> "ACCEPTED"
                currentQuote.status == "OFFERED" && bookingStatus == "WAITING_CUSTOMER" -> "OFFERED"
                currentQuote.status == "OFFERED" && bookingStatus == "PENDING_REVIEW" -> "REQUESTED_EDIT"
                else -> currentQuote.status
            }
        }
        val hasDraft = allQuotes.any { it.status == "DRAFT" }
        if (includeDraftQuotes && hasDraft) return "DRAFT_INTERNAL"
        val latest = allQuotes.firstOrNull { it.status != "DRAFT" }
        return latest?.status ?: "NONE"
    }

    fun buildNextStepText(status: String, currentQuote: QuoteDto?): String = when (status) {
        "PENDING_REVIEW" -> if (currentQuote?.status == "OFFERED") {
            "Bạn đã yêu cầu điều chỉnh báo giá. Đang chờ nhà xe phản hồi."
        } else {
            "Đã gửi yêu cầu — chưa giữ chỗ. Chờ nhà xe duyệt hành lý và báo giá."
        }
        "NEEDS_EDIT" -> "Nhà xe cần bạn điều chỉnh thông tin hoặc hành lý trước khi báo giá."
        "WAITING_CUSTOMER" -> "Xem kỹ báo giá hiện hành và bấm Đồng ý hoặc Yêu cầu điều chỉnh."
        "WAITING_CONFIRMATION" -> "Đã đồng ý báo giá — chưa phải vé. Chờ nhà xe kiểm tra điều kiện và xác nhận chỗ."
        "CONFIRMED" -> "Chỗ đã được xác nhận. Theo dõi lịch trình và tình trạng thanh toán."
        "REJECTED" -> "Yêu cầu đã bị từ chối. Xem lý do và chọn chuyến khác nếu cần."
        "CANCELLED" -> "Yêu cầu đã hủy."
        "COMPLETED" -> "Chuyến đi đã hoàn thành."
        else -> "Đang xử lý yêu cầu."
    }
}
