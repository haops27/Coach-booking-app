package com.veque.backend.feature.staffreview

import com.veque.backend.core.audit.AuditWriter
import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.auth.StaffPermission
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.operation.ApiException
import com.veque.backend.core.operation.OperationService
import com.veque.backend.feature.auth.toDto
import com.veque.backend.feature.bookings.BookingProjection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.security.SecureRandom
import java.sql.Connection
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Clock
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Atomic seat confirmation service (N06, N07, SD11, AT03, AT05).
 * Lock ordering inside Serializable TransactionRunner:
 *   operation_requests -> trips FOR UPDATE -> bookings FOR UPDATE
 */
class SeatConfirmationService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val random = SecureRandom()
    private val codeChars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val vnDateFmt = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneId.of("Asia/Ho_Chi_Minh"))

    fun confirmBookingSeats(
        authSubject: String,
        bookingIdRaw: String?,
        key: UUID,
        request: ConfirmSeatsRequest,
    ): StaffBookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        val expectedRevisionId = parseUuid(request.expectedRevisionId, "expectedRevisionId")
        val expectedQuoteId = parseUuid(request.expectedQuoteId, "expectedQuoteId")
        if (request.expectedRowVersion <= 0) {
            throw ApiException(
                "VALIDATION_ERROR",
                "Phiên bản đơn phải lớn hơn 0.",
                422,
                mapOf("expectedRowVersion" to "Phải lớn hơn 0."),
            )
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val normalizedPayload = json.encodeToJsonElement(
            request.copy(
                expectedRevisionId = expectedRevisionId.toString(),
                expectedQuoteId = expectedQuoteId.toString(),
            )
        )

        val element = operations.execute(
            actor = actorId,
            type = "CONFIRM_BOOKING_SEATS",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val tripId = findBookingTripId(conn, bookingId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                // Condition 1 (N07): active staff with can_confirm_seats and trip scope
                authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.CONFIRM_SEATS,
                )
            },
            business = { ctx ->
                val conn = ctx.connection
                val tripId = findBookingTripId(conn, bookingId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)

                // Fixed lock order preventing deadlocks (trips -> bookings) after operation_requests lock.
                ctx.locks.acquire(trips = listOf(tripId), bookings = listOf(bookingId))

                // Re-verify Condition 1 inside locked transaction
                val assignment = authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.CONFIRM_SEATS,
                ).first()

                val tripRow = conn.prepareStatement(
                    "SELECT status, sellable_capacity FROM trips WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, tripId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy chuyến xe.", 404)
                        row.getString("status") to row.getInt("sellable_capacity")
                    }
                }
                val (tripStatus, sellableCapacity) = tripRow

                val header = BookingProjection.loadBookingHeader(conn, bookingId, forUpdate = true)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)

                // Condition 2 (N07): exact optimistic version + revision + quote match
                if (header.rowVersion != request.expectedRowVersion ||
                    header.currentRevisionId != expectedRevisionId ||
                    header.currentQuoteId != expectedQuoteId
                ) {
                    throw ApiException(
                        "VERSION_CONFLICT",
                        "Yêu cầu hoặc báo giá vừa thay đổi phiên bản. Vui lòng tải lại trước khi xác nhận chỗ.",
                        409,
                    )
                }

                // Condition 3 (N07): trip OPEN, booking WAITING_CONFIRMATION, no existing allocation
                if (tripStatus != "OPEN") {
                    throw ApiException("TRIP_NOT_OPEN", "Chuyến xe không còn mở bán (trạng thái: $tripStatus).", 409)
                }
                if (header.status != "WAITING_CONFIRMATION") {
                    throw ApiException(
                        "BOOKING_NOT_CONFIRMABLE",
                        "Chỉ có thể xác nhận chỗ cho đơn đang ở trạng thái WAITING_CONFIRMATION (hiện tại: ${header.status}).",
                        409,
                    )
                }
                val alreadyAllocated = conn.prepareStatement(
                    "SELECT 1 FROM seat_allocations WHERE booking_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, bookingId)
                    stmt.executeQuery().use { it.next() }
                }
                if (alreadyAllocated) {
                    throw ApiException("BOOKING_NOT_CONFIRMABLE", "Đơn này đã được phân bổ chỗ trước đó.", 409)
                }

                // Load revision seat_count and policy flags
                val revInfo = conn.prepareStatement(
                    """
                    SELECT br.seat_count, tp.allow_cash_on_board, tp.prepay_required
                    FROM booking_revisions br
                    JOIN trip_policies tp ON tp.id = br.policy_id
                    WHERE br.id = ?
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, expectedRevisionId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy phiên bản yêu cầu.", 404)
                        Triple(
                            row.getInt("seat_count"),
                            row.getBoolean("allow_cash_on_board"),
                            row.getBoolean("prepay_required"),
                        )
                    }
                }
                val (requestedSeats, allowCashOnBoard, prepayRequired) = revInfo

                // Condition 4 (N07): latest review on currentRevisionId is ACCEPTED AND 100% luggage ACCEPTED
                val latestReview = BookingProjection.loadReviewsForRevision(conn, expectedRevisionId).firstOrNull()
                val luggageItems = BookingProjection.loadLuggageItems(conn, expectedRevisionId)
                val luggageOk = BookingProjection.isLuggageFullyAccepted(luggageItems, latestReview)
                if (!luggageOk) {
                    throw ApiException(
                        "LUGGAGE_NOT_ACCEPTED",
                        "Chưa đủ điều kiện hành lý: cần duyệt ACCEPTED cho yêu cầu và toàn bộ kiện hành lý trước khi xác nhận chỗ.",
                        409,
                    )
                }

                // Condition 5 (N07): quote OFFERED on currentRevisionId AND accepted by booking owner
                val quoteRow = conn.prepareStatement(
                    """
                    SELECT q.status, q.revision_id, q.prepay_vnd, qa.accepted_by
                    FROM quotes q
                    LEFT JOIN quote_acceptances qa ON qa.quote_id = q.id
                    WHERE q.id = ? AND q.booking_id = ?
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, expectedQuoteId)
                    stmt.setObject(2, bookingId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) null
                        else QuoteCheckRow(
                            status = row.getString("status"),
                            revisionId = row.getObject("revision_id", UUID::class.java),
                            prepayVnd = (row.getObject("prepay_vnd") as? Number)?.toLong(),
                            acceptedBy = row.getObject("accepted_by", UUID::class.java),
                        )
                    }
                }
                if (quoteRow == null ||
                    quoteRow.status != "OFFERED" ||
                    quoteRow.revisionId != expectedRevisionId ||
                    quoteRow.prepayVnd == null ||
                    quoteRow.acceptedBy != header.ownerId
                ) {
                    throw ApiException(
                        "QUOTE_NOT_ACCEPTED",
                        "Khách hàng chưa đồng ý phiên bản báo giá hiện hành.",
                        409,
                    )
                }

                // Condition 6 (N07): payment condition computed directly from fund_postings (BR02/BR05)
                val netFundsVnd = conn.prepareStatement(
                    "SELECT COALESCE(SUM(delta_vnd), 0)::bigint FROM fund_postings WHERE booking_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, bookingId)
                    stmt.executeQuery().use { row -> row.next(); row.getLong(1) }
                }
                val requiredPrepayVnd = quoteRow.prepayVnd
                val paymentMet = BookingProjection.isPaymentConditionMet(
                    requiredPrepayVnd = requiredPrepayVnd,
                    prepayRequired = prepayRequired,
                    allowCashOnBoard = allowCashOnBoard,
                    netFundsVnd = netFundsVnd,
                )
                if (!paymentMet) {
                    throw ApiException(
                        "PREPAY_NOT_MET",
                        "Chưa đạt điều kiện thanh toán trước (đã nhận hợp lệ: $netFundsVnd đ, yêu cầu trả trước: $requiredPrepayVnd đ).",
                        409,
                    )
                }

                // Condition 7 (N07): atomic seat capacity check (double-guarded by trg_allocation_capacity)
                val usedSeats = conn.prepareStatement(
                    "SELECT COALESCE(SUM(seat_count), 0)::int FROM seat_allocations WHERE trip_id = ? AND status IN ('ACTIVE', 'CONSUMED')"
                ).use { stmt ->
                    stmt.setObject(1, tripId)
                    stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
                }
                if (usedSeats + requestedSeats > sellableCapacity) {
                    throw ApiException(
                        "INSUFFICIENT_CAPACITY",
                        "Chuyến xe không còn đủ chỗ (cần $requestedSeats chỗ, còn trống ${maxOf(sellableCapacity - usedSeats, 0)} chỗ). Tiền đã thu hợp lệ vẫn được giữ nguyên trong sổ.",
                        409,
                    )
                }

                val now = clock.instant()
                val confirmationCode = generateConfirmationCode(now)
                val allocationId = UUID.randomUUID()
                try {
                    conn.prepareStatement(
                        """
                        INSERT INTO seat_allocations(
                            id, booking_id, trip_id, revision_id, quote_id, seat_count,
                            confirmation_code, status, confirmed_by, confirmed_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, allocationId)
                        stmt.setObject(2, bookingId)
                        stmt.setObject(3, tripId)
                        stmt.setObject(4, expectedRevisionId)
                        stmt.setObject(5, expectedQuoteId)
                        stmt.setInt(6, requestedSeats)
                        stmt.setString(7, confirmationCode)
                        stmt.setObject(8, actorId)
                        stmt.setTimestamp(9, Timestamp.from(now))
                        stmt.executeUpdate()
                    }
                } catch (ex: SQLException) {
                    if (ex.message?.contains("Trip capacity exceeded", ignoreCase = true) == true) {
                        throw ApiException(
                            "INSUFFICIENT_CAPACITY",
                            "Chuyến xe vừa hết chỗ trống. Tiền đã thu hợp lệ vẫn được giữ nguyên trong sổ.",
                            409,
                        )
                    }
                    throw ex
                }

                conn.prepareStatement(
                    "UPDATE bookings SET status = 'CONFIRMED', row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, bookingId)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "CONFIRM_BOOKING_SEATS",
                    entityType = "seat_allocations",
                    entity = allocationId,
                    before = buildJsonObject {
                        put("bookingStatus", header.status)
                        put("rowVersion", header.rowVersion)
                    },
                    after = buildJsonObject {
                        put("bookingId", bookingId.toString())
                        put("bookingStatus", "CONFIRMED")
                        put("confirmationCode", confirmationCode)
                        put("seatCount", requestedSeats)
                        put("netFundsVnd", netFundsVnd)
                    },
                )

                val detail = BookingProjection.buildStaffBookingDetail(conn, bookingId, tripId, assignment.permissions.toDto(), clock)
                json.encodeToJsonElement(detail)
            },
        )
        return json.decodeFromJsonElement(element)
    }

    /**
     * Direct Accept / Reject decision flow based on published trip base_fare_vnd and seat_count
     * (ignores luggage items, manual quoting, and payment steps).
     * Lock ordering inside Serializable TransactionRunner:
     *   operation_requests -> trips FOR UPDATE -> bookings FOR UPDATE
     */
    fun decideBooking(
        authSubject: String,
        bookingIdRaw: String?,
        key: UUID,
        request: BookingDecisionRequest,
    ): StaffBookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        val expectedRevisionId = parseUuid(request.expectedRevisionId, "expectedRevisionId")
        val decision = request.decision.trim().uppercase()
        val reason = request.reason?.trim()?.takeIf { it.isNotEmpty() }
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) {
            fields["expectedRowVersion"] = "Phiên bản đơn phải lớn hơn 0."
        }
        if (decision !in setOf("ACCEPT", "REJECT")) {
            fields["decision"] = "Chỉ chấp nhận ACCEPT hoặc REJECT."
        }
        if (decision == "REJECT" && (reason == null || reason.length !in 2..500)) {
            fields["reason"] = "Bắt buộc nhập lý do từ chối (2–500 ký tự)."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin xử lý yêu cầu.", 422, fields)
        }

        val requiredPermission = if (decision == "ACCEPT") StaffPermission.CONFIRM_SEATS else StaffPermission.REVIEW
        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val normalizedPayload = json.encodeToJsonElement(
            request.copy(
                expectedRevisionId = expectedRevisionId.toString(),
                decision = decision,
                reason = reason,
            )
        )

        val element = operations.execute(
            actor = actorId,
            type = "DECIDE_BOOKING",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                authorizationPolicy.requireStaffScope(conn, actorId)
                val tripId = findBookingTripId(conn, bookingId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = requiredPermission,
                )
            },
            business = { ctx ->
                val conn = ctx.connection
                val tripId = findBookingTripId(conn, bookingId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)

                // Fixed lock order preventing deadlocks (trips -> bookings) after operation_requests lock.
                ctx.locks.acquire(trips = listOf(tripId), bookings = listOf(bookingId))

                val assignment = authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = requiredPermission,
                ).first()

                val header = BookingProjection.loadBookingHeader(conn, bookingId, forUpdate = true)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)

                if (header.rowVersion != request.expectedRowVersion || header.currentRevisionId != expectedRevisionId) {
                    throw ApiException(
                        "VERSION_CONFLICT",
                        "Yêu cầu vừa thay đổi phiên bản. Vui lòng tải lại trước khi xử lý.",
                        409,
                    )
                }

                if (header.status !in BookingProjection.ACTIVE_STATUSES) {
                    throw ApiException(
                        "BOOKING_NOT_ACTIONABLE",
                        "Yêu cầu không còn ở trạng thái chờ xử lý (hiện tại: ${header.status}).",
                        409,
                    )
                }

                val now = clock.instant()
                val nextReviewNo = conn.prepareStatement(
                    "SELECT COALESCE(MAX(review_no), 0) + 1 FROM booking_reviews WHERE revision_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, expectedRevisionId)
                    stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
                }
                val reviewId = UUID.randomUUID()

                if (decision == "REJECT") {
                    conn.prepareStatement(
                        """
                        INSERT INTO booking_reviews(id, revision_id, reviewed_by, review_no, decision, reason)
                        VALUES (?, ?, ?, ?, 'REJECTED', ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, reviewId)
                        stmt.setObject(2, expectedRevisionId)
                        stmt.setObject(3, actorId)
                        stmt.setInt(4, nextReviewNo)
                        stmt.setString(5, reason)
                        stmt.executeUpdate()
                    }
                    conn.prepareStatement(
                        "UPDATE bookings SET status = 'REJECTED', row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, bookingId)
                        stmt.executeUpdate()
                    }
                    AuditWriter.write(
                        connection = conn,
                        actor = actorId,
                        operation = ctx.id,
                        action = "REJECT_BOOKING",
                        entityType = "bookings",
                        entity = bookingId,
                        before = buildJsonObject {
                            put("bookingStatus", header.status)
                            put("rowVersion", header.rowVersion)
                        },
                        after = buildJsonObject {
                            put("bookingStatus", "REJECTED")
                            put("reason", reason.orEmpty())
                        },
                    )
                } else {
                    val (tripStatus, sellableCapacity, baseFareVnd) = conn.prepareStatement(
                        "SELECT status, sellable_capacity, base_fare_vnd FROM trips WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, tripId)
                        stmt.executeQuery().use { row ->
                            if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy chuyến xe.", 404)
                            Triple(
                                row.getString("status"),
                                row.getInt("sellable_capacity"),
                                row.getLong("base_fare_vnd"),
                            )
                        }
                    }
                    if (tripStatus != "OPEN") {
                        throw ApiException("TRIP_NOT_OPEN", "Chuyến xe không còn mở bán (trạng thái: $tripStatus).", 409)
                    }

                    val alreadyAllocated = conn.prepareStatement(
                        "SELECT 1 FROM seat_allocations WHERE booking_id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, bookingId)
                        stmt.executeQuery().use { it.next() }
                    }
                    if (alreadyAllocated) {
                        throw ApiException("BOOKING_NOT_CONFIRMABLE", "Đơn này đã được xác nhận chỗ trước đó.", 409)
                    }

                    val requestedSeats = conn.prepareStatement(
                        "SELECT seat_count FROM booking_revisions WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, expectedRevisionId)
                        stmt.executeQuery().use { row ->
                            if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy phiên bản yêu cầu.", 404)
                            row.getInt("seat_count")
                        }
                    }

                    val usedSeats = conn.prepareStatement(
                        "SELECT COALESCE(SUM(seat_count), 0)::int FROM seat_allocations WHERE trip_id = ? AND status IN ('ACTIVE', 'CONSUMED')"
                    ).use { stmt ->
                        stmt.setObject(1, tripId)
                        stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
                    }
                    if (usedSeats + requestedSeats > sellableCapacity) {
                        throw ApiException(
                            "INSUFFICIENT_CAPACITY",
                            "Chuyến xe không còn đủ chỗ (cần $requestedSeats chỗ, còn trống ${maxOf(sellableCapacity - usedSeats, 0)} chỗ).",
                            409,
                        )
                    }

                    val totalFareVnd = baseFareVnd * requestedSeats

                    // Record ACCEPTED review (luggage intentionally ignored in direct booking flow).
                    conn.prepareStatement(
                        """
                        INSERT INTO booking_reviews(id, revision_id, reviewed_by, review_no, decision, reason)
                        VALUES (?, ?, ?, ?, 'ACCEPTED', ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, reviewId)
                        stmt.setObject(2, expectedRevisionId)
                        stmt.setObject(3, actorId)
                        stmt.setInt(4, nextReviewNo)
                        stmt.setString(5, reason)
                        stmt.executeUpdate()
                    }

                    // Record fixed-fare quote snapshot using published base_fare_vnd to preserve V1 FK invariants.
                    val nextQuoteVersion = conn.prepareStatement(
                        "SELECT COALESCE(MAX(version_no), 0) + 1 FROM quotes WHERE booking_id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, bookingId)
                        stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
                    }
                    val quoteId = UUID.randomUUID()
                    conn.prepareStatement(
                        """
                        INSERT INTO quotes(
                            id, booking_id, revision_id, review_id, version_no,
                            total_vnd, prepay_vnd, terms_snapshot, created_by, status, offered_at
                        ) VALUES (?, ?, ?, ?, ?, ?, 0, ?::jsonb, ?, 'OFFERED', ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, quoteId)
                        stmt.setObject(2, bookingId)
                        stmt.setObject(3, expectedRevisionId)
                        stmt.setObject(4, reviewId)
                        stmt.setInt(5, nextQuoteVersion)
                        stmt.setLong(6, totalFareVnd)
                        stmt.setString(7, """{"directConfirmation":true,"fixedFare":true}""")
                        stmt.setObject(8, actorId)
                        stmt.setTimestamp(9, Timestamp.from(now))
                        stmt.executeUpdate()
                    }
                    conn.prepareStatement(
                        """
                        INSERT INTO quote_lines(id, quote_id, line_no, kind, description, amount_vnd)
                        VALUES (?, ?, 1, 'FARE', ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, quoteId)
                        stmt.setString(3, "Giá vé công khai ($requestedSeats hành khách)")
                        stmt.setLong(4, totalFareVnd)
                        stmt.executeUpdate()
                    }
                    conn.prepareStatement(
                        """
                        INSERT INTO quote_acceptances(id, quote_id, accepted_by, accepted_at)
                        VALUES (?, ?, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, quoteId)
                        stmt.setObject(3, header.ownerId)
                        stmt.setTimestamp(4, Timestamp.from(now))
                        stmt.executeUpdate()
                    }

                    val confirmationCode = generateConfirmationCode(now)
                    val allocationId = UUID.randomUUID()
                    try {
                        conn.prepareStatement(
                            """
                            INSERT INTO seat_allocations(
                                id, booking_id, trip_id, revision_id, quote_id, seat_count,
                                confirmation_code, status, confirmed_by, confirmed_at
                            ) VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)
                            """.trimIndent()
                        ).use { stmt ->
                            stmt.setObject(1, allocationId)
                            stmt.setObject(2, bookingId)
                            stmt.setObject(3, tripId)
                            stmt.setObject(4, expectedRevisionId)
                            stmt.setObject(5, quoteId)
                            stmt.setInt(6, requestedSeats)
                            stmt.setString(7, confirmationCode)
                            stmt.setObject(8, actorId)
                            stmt.setTimestamp(9, Timestamp.from(now))
                            stmt.executeUpdate()
                        }
                    } catch (ex: SQLException) {
                        if (ex.message?.contains("Trip capacity exceeded", ignoreCase = true) == true) {
                            throw ApiException(
                                "INSUFFICIENT_CAPACITY",
                                "Chuyến xe vừa hết chỗ trống.",
                                409,
                            )
                        }
                        throw ex
                    }

                    conn.prepareStatement(
                        """
                        UPDATE bookings
                        SET status = 'CONFIRMED', current_quote_id = ?, row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP
                        WHERE id = ?
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, quoteId)
                        stmt.setObject(2, bookingId)
                        stmt.executeUpdate()
                    }

                    AuditWriter.write(
                        connection = conn,
                        actor = actorId,
                        operation = ctx.id,
                        action = "ACCEPT_BOOKING",
                        entityType = "seat_allocations",
                        entity = allocationId,
                        before = buildJsonObject {
                            put("bookingStatus", header.status)
                            put("rowVersion", header.rowVersion)
                        },
                        after = buildJsonObject {
                            put("bookingId", bookingId.toString())
                            put("bookingStatus", "CONFIRMED")
                            put("confirmationCode", confirmationCode)
                            put("seatCount", requestedSeats)
                            put("totalFareVnd", totalFareVnd)
                        },
                    )
                }

                val detail = BookingProjection.buildStaffBookingDetail(conn, bookingId, tripId, assignment.permissions.toDto(), clock)
                json.encodeToJsonElement(detail)
            },
        )
        return json.decodeFromJsonElement(element)
    }

    private data class QuoteCheckRow(
        val status: String,
        val revisionId: UUID,
        val prepayVnd: Long?,
        val acceptedBy: UUID?,
    )

    private fun generateConfirmationCode(now: java.time.Instant): String {
        val datePart = vnDateFmt.format(now)
        val suffix = buildString {
            repeat(6) { append(codeChars[random.nextInt(codeChars.length)]) }
        }
        return "CF-$datePart-$suffix"
    }

    private fun findBookingTripId(conn: Connection, bookingId: UUID): UUID? =
        conn.prepareStatement("SELECT trip_id FROM bookings WHERE id = ?").use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row -> if (row.next()) row.getObject("trip_id", UUID::class.java) else null }
        }

    private fun findActiveUserId(conn: Connection, authSubject: String): UUID =
        conn.prepareStatement("SELECT id, status FROM users WHERE auth_subject = ?").use { stmt ->
            stmt.setString(1, authSubject)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("UNAUTHORIZED", "Vui lòng đăng nhập.", 401)
                if (row.getString("status") != "ACTIVE") throw ApiException("FORBIDDEN", "Tài khoản hiện không thể truy cập.", 403)
                row.getObject("id", UUID::class.java)
            }
        }

    private fun parseUuid(raw: String?, field: String): UUID {
        if (raw.isNullOrBlank()) throw ApiException("VALIDATION_ERROR", "Thiếu thông tin $field.", 422, mapOf(field to "Bắt buộc nhập UUID hợp lệ."))
        return try {
            UUID.fromString(raw.trim())
        } catch (_: IllegalArgumentException) {
            throw ApiException("VALIDATION_ERROR", "Giá trị $field không đúng định dạng UUID.", 422, mapOf(field to "Phải là UUID hợp lệ."))
        }
    }
}
