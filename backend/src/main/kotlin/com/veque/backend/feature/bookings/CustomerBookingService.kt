package com.veque.backend.feature.bookings

import com.veque.backend.core.audit.AuditWriter
import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.operation.ApiException
import com.veque.backend.core.operation.OperationService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.sql.Connection
import java.sql.Timestamp
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

class CustomerBookingService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val phoneRegex = Regex("^0[0-9]{9,10}$")
    private val validAgeBands = setOf("ADULT", "CHILD_UNDER_6", "CHILD_6_11", "SENIOR")
    private val dateCodeFormatter = DateTimeFormatter.BASIC_ISO_DATE.withZone(ZoneId.of("Asia/Ho_Chi_Minh"))

    fun createBooking(
        authSubject: String,
        idempotencyKey: UUID,
        request: CreateBookingRequest,
    ): BookingDetailDto {
        val tripId = parseUuid(request.tripId, "tripId")
        val expectedPolicyId = request.expectedPolicyId?.takeIf { it.isNotBlank() }?.let { parseUuid(it, "expectedPolicyId") }
        val validated = validateRevisionFields(
            pickupStopIdRaw = request.pickupStopId,
            dropoffStopIdRaw = request.dropoffStopId,
            contactNameRaw = request.contactName,
            contactPhoneRaw = request.contactPhone,
            seatCount = request.seatCount,
            passengers = request.passengers,
            luggageItems = request.luggageItems,
        )
        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val payloadJson = json.encodeToJsonElement(request)

        val resultJson = operations.execute(
            actor = actorId,
            type = "CREATE_BOOKING",
            key = idempotencyKey,
            payload = payloadJson,
            authorize = { conn -> authorizationPolicy.requireActiveUser(conn, actorId) },
            business = { ctx ->
                val conn = ctx.connection
                val tripInfo = loadOpenTripPolicy(conn, tripId, expectedPolicyId)
                val (pickup, dropoff) = validateStopsForTrip(conn, tripId, validated.pickupStopId, validated.dropoffStopId)

                val bookingId = UUID.randomUUID()
                val revisionId = UUID.randomUUID()
                val bookingCode = generateBookingCode()
                val now = Timestamp.from(clock.instant())
                val stopSnapshot = buildJsonObject {
                    put("pickupName", pickup.name)
                    put("pickupAddress", pickup.addressText)
                    put("dropoffName", dropoff.name)
                    put("dropoffAddress", dropoff.addressText)
                }

                conn.prepareStatement(
                    """
                    INSERT INTO bookings(id, owner_id, trip_id, code, status, row_version)
                    VALUES (?, ?, ?, ?, 'PENDING_REVIEW', 1)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, bookingId)
                    stmt.setObject(2, actorId)
                    stmt.setObject(3, tripId)
                    stmt.setString(4, bookingCode)
                    stmt.executeUpdate()
                }

                insertRevisionWithDetails(
                    connection = conn,
                    revisionId = revisionId,
                    bookingId = bookingId,
                    tripId = tripId,
                    revisionNo = 1,
                    policyId = tripInfo.policyId,
                    validated = validated,
                    stopSnapshotJson = stopSnapshot.toString(),
                    submittedBy = actorId,
                    submittedAt = now,
                )

                conn.prepareStatement(
                    "UPDATE bookings SET current_revision_id = ?, updated_at = ? WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, revisionId)
                    stmt.setTimestamp(2, now)
                    stmt.setObject(3, bookingId)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "CREATE_BOOKING",
                    entityType = "bookings",
                    entity = bookingId,
                    after = buildJsonObject {
                        put("code", bookingCode)
                        put("tripId", tripId.toString())
                        put("status", "PENDING_REVIEW")
                        put("revisionNo", 1)
                        put("seatCount", validated.seatCount)
                        put("passengerCount", validated.passengers.size)
                        put("luggagePieceCount", validated.luggageItems.sumOf { it.pieceCount })
                    },
                )

                json.encodeToJsonElement(
                    BookingProjection.loadBookingDetail(conn, bookingId, clock, includeDraftQuotes = false)
                )
            },
        )
        return json.decodeFromJsonElement(resultJson)
    }

    fun updateRevision(
        authSubject: String,
        bookingIdRaw: String?,
        idempotencyKey: UUID,
        request: UpdateBookingRevisionRequest,
    ): BookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        val expectedPolicyId = request.expectedPolicyId?.takeIf { it.isNotBlank() }?.let { parseUuid(it, "expectedPolicyId") }
        if (request.expectedRowVersion <= 0) {
            throw ApiException(
                "VALIDATION_ERROR",
                "Phiên bản đơn không hợp lệ.",
                422,
                mapOf("expectedRowVersion" to "expectedRowVersion phải lớn hơn 0."),
            )
        }
        val validated = validateRevisionFields(
            pickupStopIdRaw = request.pickupStopId,
            dropoffStopIdRaw = request.dropoffStopId,
            contactNameRaw = request.contactName,
            contactPhoneRaw = request.contactPhone,
            seatCount = request.seatCount,
            passengers = request.passengers,
            luggageItems = request.luggageItems,
        )
        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val payloadJson = json.encodeToJsonElement(request)

        val resultJson = operations.execute(
            actor = actorId,
            type = "UPDATE_BOOKING_REVISION",
            key = idempotencyKey,
            payload = payloadJson,
            authorize = { conn -> authorizationPolicy.requireCustomerOwner(conn, actorId, bookingId) },
            business = { ctx ->
                val conn = ctx.connection
                val header = BookingProjection.loadBookingHeader(conn, bookingId, forUpdate = true)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                if (header.ownerId != actorId) {
                    throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                }
                if (header.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Yêu cầu đã thay đổi. Vui lòng tải lại trước khi sửa.", 409)
                }
                if (header.status !in BookingProjection.EDITABLE_STATUSES) {
                    throw ApiException(
                        "BOOKING_NOT_EDITABLE",
                        "Yêu cầu đã xác nhận hoặc đã kết thúc, không thể sửa trực tiếp.",
                        409,
                    )
                }
                val tripInfo = loadOpenTripPolicy(conn, header.tripId, expectedPolicyId)
                val (pickup, dropoff) = validateStopsForTrip(conn, header.tripId, validated.pickupStopId, validated.dropoffStopId)

                val nextRevisionNo = conn.prepareStatement(
                    "SELECT COALESCE(MAX(revision_no), 0) + 1 AS next_no FROM booking_revisions WHERE booking_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, bookingId)
                    stmt.executeQuery().use { row -> row.next(); row.getInt("next_no") }
                }

                val newRevisionId = UUID.randomUUID()
                val now = Timestamp.from(clock.instant())
                val stopSnapshot = buildJsonObject {
                    put("pickupName", pickup.name)
                    put("pickupAddress", pickup.addressText)
                    put("dropoffName", dropoff.name)
                    put("dropoffAddress", dropoff.addressText)
                }
                insertRevisionWithDetails(
                    connection = conn,
                    revisionId = newRevisionId,
                    bookingId = bookingId,
                    tripId = header.tripId,
                    revisionNo = nextRevisionNo,
                    policyId = tripInfo.policyId,
                    validated = validated,
                    stopSnapshotJson = stopSnapshot.toString(),
                    submittedBy = actorId,
                    submittedAt = now,
                )

                // Invalidate all prior active/draft quotes when revision changes (R03, BR04).
                conn.prepareStatement(
                    "UPDATE quotes SET status = 'SUPERSEDED' WHERE booking_id = ? AND status = 'OFFERED'"
                ).use { stmt ->
                    stmt.setObject(1, bookingId)
                    stmt.executeUpdate()
                }

                val newVersion = header.rowVersion + 1
                conn.prepareStatement(
                    """
                    UPDATE bookings
                    SET current_revision_id = ?, current_quote_id = NULL, status = 'PENDING_REVIEW',
                        row_version = ?, updated_at = ?
                    WHERE id = ?
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, newRevisionId)
                    stmt.setInt(2, newVersion)
                    stmt.setTimestamp(3, now)
                    stmt.setObject(4, bookingId)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "UPDATE_BOOKING_REVISION",
                    entityType = "bookings",
                    entity = bookingId,
                    before = buildJsonObject {
                        put("status", header.status)
                        put("rowVersion", header.rowVersion)
                        put("revisionId", header.currentRevisionId.toString())
                    },
                    after = buildJsonObject {
                        put("status", "PENDING_REVIEW")
                        put("rowVersion", newVersion)
                        put("revisionNo", nextRevisionNo)
                        put("seatCount", validated.seatCount)
                    },
                )

                json.encodeToJsonElement(
                    BookingProjection.loadBookingDetail(conn, bookingId, clock, includeDraftQuotes = false)
                )
            },
        )
        return json.decodeFromJsonElement(resultJson)
    }

    fun listCustomerBookings(
        authSubject: String,
        bucketRaw: String?,
        statusRaw: String?,
    ): CustomerBookingsResponse {
        val bucket = bucketRaw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        if (bucket != null && bucket !in setOf("ACTIVE", "CONFIRMED", "HISTORY")) {
            throw ApiException("VALIDATION_ERROR", "Bộ lọc nhóm đơn không hợp lệ.", 422, mapOf("bucket" to "Chỉ chấp nhận ACTIVE, CONFIRMED hoặc HISTORY."))
        }
        val status = statusRaw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        if (status != null && status !in BookingProjection.VALID_BOOKING_STATUSES) {
            throw ApiException("VALIDATION_ERROR", "Trạng thái đơn không hợp lệ.", 422)
        }

        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = findActiveUserId(conn, authSubject)
            authorizationPolicy.requireActiveUser(conn, userId)

            val whereParts = mutableListOf("b.owner_id = ?")
            val params = mutableListOf<Any>(userId)
            when (bucket) {
                "ACTIVE" -> {
                    val placeholders = BookingProjection.ACTIVE_STATUSES.joinToString(",") { "?" }
                    whereParts += "b.status IN ($placeholders)"
                    params.addAll(BookingProjection.ACTIVE_STATUSES)
                }
                "CONFIRMED" -> {
                    whereParts += "b.status = 'CONFIRMED'"
                }
                "HISTORY" -> {
                    val placeholders = BookingProjection.HISTORY_STATUSES.joinToString(",") { "?" }
                    whereParts += "b.status IN ($placeholders)"
                    params.addAll(BookingProjection.HISTORY_STATUSES)
                }
            }
            if (status != null) {
                whereParts += "b.status = ?"
                params.add(status)
            }

            val bookingIds = mutableListOf<UUID>()
            conn.prepareStatement(
                """
                SELECT b.id
                FROM bookings b
                WHERE ${whereParts.joinToString(" AND ")}
                ORDER BY b.updated_at DESC, b.created_at DESC
                """.trimIndent()
            ).use { stmt ->
                params.forEachIndexed { idx, p -> stmt.setObject(idx + 1, p) }
                stmt.executeQuery().use { row ->
                    while (row.next()) bookingIds += row.getObject("id", UUID::class.java)
                }
            }

            val items = bookingIds.map { id ->
                val d = BookingProjection.loadBookingDetail(conn, id, clock, includeDraftQuotes = false)
                BookingSummaryDto(
                    bookingId = d.bookingId,
                    code = d.code,
                    status = d.status,
                    luggageStatus = d.luggageStatus,
                    quoteStatus = d.quoteStatus,
                    confirmationCode = d.confirmationCode,
                    rowVersion = d.rowVersion,
                    tripCode = d.trip.code,
                    operatorName = d.trip.operatorName,
                    originName = d.trip.originName,
                    destinationName = d.trip.destinationName,
                    departureAt = d.trip.departureAt,
                    seatCount = d.currentRevision.seatCount,
                    passengerCount = d.currentRevision.passengers.size,
                    totalFareVnd = d.totalFareVnd,
                    moneySummary = d.moneySummary,
                    nextStepText = d.nextStepText,
                    updatedAt = d.currentRevision.submittedAt,
                )
            }
            CustomerBookingsResponse(fetchedAt = clock.instant().toString(), items = items)
        }
    }

    fun getCustomerBookingDetail(authSubject: String, bookingIdRaw: String?): BookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = findActiveUserId(conn, authSubject)
            authorizationPolicy.requireCustomerOwner(conn, userId, bookingId)
            BookingProjection.loadBookingDetail(conn, bookingId, clock, includeDraftQuotes = false)
        }
    }

    fun respondToQuote(
        authSubject: String,
        bookingIdRaw: String?,
        idempotencyKey: UUID,
        request: QuoteResponseRequest,
    ): BookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        val quoteId = parseUuid(request.quoteId, "quoteId")
        val action = request.action.trim().uppercase()
        val note = request.note?.trim()?.takeIf { it.isNotEmpty() }
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) fields["expectedRowVersion"] = "expectedRowVersion phải lớn hơn 0."
        if (action !in setOf("ACCEPT", "REQUEST_EDIT")) fields["action"] = "Chỉ chấp nhận ACCEPT hoặc REQUEST_EDIT."
        if (action == "REQUEST_EDIT" && (note == null || note.length !in 2..500)) {
            fields["note"] = "Vui lòng nhập lý do điều chỉnh (2–500 ký tự)."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin phản hồi báo giá.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val payloadJson = json.encodeToJsonElement(request)

        val resultJson = operations.execute(
            actor = actorId,
            type = "RESPOND_QUOTE",
            key = idempotencyKey,
            payload = payloadJson,
            authorize = { conn -> authorizationPolicy.requireCustomerOwner(conn, actorId, bookingId) },
            business = { ctx ->
                val conn = ctx.connection
                val header = BookingProjection.loadBookingHeader(conn, bookingId, forUpdate = true)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                if (header.ownerId != actorId) {
                    throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                }
                if (header.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Yêu cầu đã thay đổi. Vui lòng tải lại.", 409)
                }
                if (header.status != "WAITING_CUSTOMER" || header.currentQuoteId != quoteId) {
                    throw ApiException("VERSION_CONFLICT", "Báo giá này không còn là phiên bản hiện hành để phản hồi.", 409)
                }

                val quoteRow = conn.prepareStatement(
                    "SELECT status, total_vnd, prepay_vnd FROM quotes WHERE id = ? AND booking_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, quoteId)
                    stmt.setObject(2, bookingId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy báo giá.", 404)
                        Triple(
                            row.getString("status"),
                            (row.getObject("total_vnd") as? Number)?.toLong(),
                            (row.getObject("prepay_vnd") as? Number)?.toLong(),
                        )
                    }
                }
                val (qStatus, totalVnd, prepayVnd) = quoteRow
                if (qStatus != "OFFERED") {
                    throw ApiException("QUOTE_NOT_OFFERED", "Báo giá hiện không ở trạng thái chờ khách đồng ý.", 409)
                }
                val hasNullLine = conn.prepareStatement(
                    "SELECT EXISTS (SELECT 1 FROM quote_lines WHERE quote_id = ? AND amount_vnd IS NULL)"
                ).use { stmt ->
                    stmt.setObject(1, quoteId)
                    stmt.executeQuery().use { row -> row.next(); row.getBoolean(1) }
                }
                if (totalVnd == null || prepayVnd == null || hasNullLine) {
                    throw ApiException("QUOTE_INCOMPLETE", "Báo giá còn khoản phí chưa xác định, chưa thể đồng ý.", 409)
                }

                val now = Timestamp.from(clock.instant())
                val newVersion = header.rowVersion + 1
                val newStatus = if (action == "ACCEPT") {
                    conn.prepareStatement(
                        "INSERT INTO quote_acceptances(id, quote_id, accepted_by, accepted_at) VALUES (?, ?, ?, ?)"
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, quoteId)
                        stmt.setObject(3, actorId)
                        stmt.setTimestamp(4, now)
                        stmt.executeUpdate()
                    }

                    // Ledger-exact charge entry: INITIAL_QUOTE once, QUOTE_ADJUSTMENT for deltas on revised quotes.
                    val hasInitial = conn.prepareStatement(
                        "SELECT EXISTS (SELECT 1 FROM charge_entries WHERE booking_id = ? AND kind = 'INITIAL_QUOTE')"
                    ).use { stmt ->
                        stmt.setObject(1, bookingId)
                        stmt.executeQuery().use { row -> row.next(); row.getBoolean(1) }
                    }
                    if (!hasInitial) {
                        conn.prepareStatement(
                            """
                            INSERT INTO charge_entries(id, booking_id, delta_vnd, kind, quote_id, reason, created_by)
                            VALUES (?, ?, ?, 'INITIAL_QUOTE', ?, 'Khách đồng ý báo giá', ?)
                            """.trimIndent()
                        ).use { stmt ->
                            stmt.setObject(1, UUID.randomUUID())
                            stmt.setObject(2, bookingId)
                            stmt.setLong(3, totalVnd)
                            stmt.setObject(4, quoteId)
                            stmt.setObject(5, actorId)
                            stmt.executeUpdate()
                        }
                    } else {
                        val currentDue = BookingProjection.loadMoneySummary(conn, bookingId).dueVnd
                        val diff = totalVnd - currentDue
                        if (diff != 0L) {
                            conn.prepareStatement(
                                """
                                INSERT INTO charge_entries(id, booking_id, delta_vnd, kind, quote_id, reason, created_by)
                                VALUES (?, ?, ?, 'QUOTE_ADJUSTMENT', ?, 'Điều chỉnh theo báo giá mới đã đồng ý', ?)
                                """.trimIndent()
                            ).use { stmt ->
                                stmt.setObject(1, UUID.randomUUID())
                                stmt.setObject(2, bookingId)
                                stmt.setLong(3, diff)
                                stmt.setObject(4, quoteId)
                                stmt.setObject(5, actorId)
                                stmt.executeUpdate()
                            }
                        }
                    }
                    "WAITING_CONFIRMATION"
                } else {
                    "PENDING_REVIEW"
                }

                conn.prepareStatement(
                    "UPDATE bookings SET status = ?, row_version = ?, updated_at = ? WHERE id = ?"
                ).use { stmt ->
                    stmt.setString(1, newStatus)
                    stmt.setInt(2, newVersion)
                    stmt.setTimestamp(3, now)
                    stmt.setObject(4, bookingId)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = if (action == "ACCEPT") "ACCEPT_QUOTE" else "REQUEST_QUOTE_EDIT",
                    entityType = "bookings",
                    entity = bookingId,
                    before = buildJsonObject {
                        put("status", header.status)
                        put("rowVersion", header.rowVersion)
                    },
                    after = buildJsonObject {
                        put("status", newStatus)
                        put("rowVersion", newVersion)
                        put("quoteId", quoteId.toString())
                        put("action", action)
                        if (note != null) put("note", note)
                    },
                )

                json.encodeToJsonElement(
                    BookingProjection.loadBookingDetail(conn, bookingId, clock, includeDraftQuotes = false)
                )
            },
        )
        return json.decodeFromJsonElement(resultJson)
    }

    /**
     * Direct customer self-cancellation for the simplified booking flow (payments temporarily disabled).
     * Atomically locks trips -> bookings, releases any ACTIVE seat_allocations at most once,
     * withdraws any open change_requests, marks booking CANCELLED, and records reason & audit.
     */
    fun cancelBooking(
        authSubject: String,
        bookingIdRaw: String?,
        idempotencyKey: UUID,
        request: CancelBookingRequest,
    ): BookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        val reason = request.reason.trim()
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) {
            fields["expectedRowVersion"] = "expectedRowVersion phải lớn hơn 0."
        }
        if (reason.length !in 2..300) {
            fields["reason"] = "Vui lòng nhập lý do hủy (2–300 ký tự)."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin hủy đặt chỗ.", 422, fields)
        }

        val cancellableStatuses = BookingProjection.ACTIVE_STATUSES + "CONFIRMED"
        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val payloadJson = json.encodeToJsonElement(request.copy(reason = reason))

        val resultJson = operations.execute(
            actor = actorId,
            type = "CUSTOMER_CANCEL_BOOKING",
            key = idempotencyKey,
            payload = payloadJson,
            authorize = { conn -> authorizationPolicy.requireCustomerOwner(conn, actorId, bookingId) },
            business = { ctx ->
                val conn = ctx.connection
                val tripId = conn.prepareStatement("SELECT trip_id FROM bookings WHERE id = ?").use { stmt ->
                    stmt.setObject(1, bookingId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                        row.getObject("trip_id", UUID::class.java)
                    }
                }

                // Fixed lock order: operation_requests -> trips -> bookings
                ctx.locks.acquire(trips = listOf(tripId), bookings = listOf(bookingId))

                val header = BookingProjection.loadBookingHeader(conn, bookingId, forUpdate = true)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                if (header.ownerId != actorId) {
                    throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                }
                if (header.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Đơn đặt chỗ vừa thay đổi. Vui lòng tải lại trước khi hủy.", 409)
                }
                if (header.status !in cancellableStatuses) {
                    throw ApiException(
                        "BOOKING_NOT_CANCELLABLE",
                        "Đơn đặt chỗ không ở trạng thái có thể hủy (hiện tại: ${header.status}).",
                        409,
                    )
                }

                val now = Timestamp.from(clock.instant())

                // Withdraw any open change_requests first to satisfy unique index uq_open_change.
                conn.prepareStatement(
                    """
                    UPDATE change_requests
                    SET status = 'WITHDRAWN', resolved_by = ?, resolved_at = ?, row_version = row_version + 1
                    WHERE booking_id = ? AND status IN ('PENDING', 'WAITING_CUSTOMER')
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, actorId)
                    stmt.setTimestamp(2, now)
                    stmt.setObject(3, bookingId)
                    stmt.executeUpdate()
                }

                var releasedSeats = 0
                conn.prepareStatement(
                    """
                    UPDATE seat_allocations
                    SET status = 'RELEASED', released_at = ?
                    WHERE booking_id = ? AND status = 'ACTIVE'
                    RETURNING seat_count
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setTimestamp(1, now)
                    stmt.setObject(2, bookingId)
                    stmt.executeQuery().use { row ->
                        if (row.next()) releasedSeats = row.getInt("seat_count")
                    }
                }

                val newVersion = header.rowVersion + 1
                conn.prepareStatement(
                    "UPDATE bookings SET status = 'CANCELLED', row_version = ?, updated_at = ? WHERE id = ?"
                ).use { stmt ->
                    stmt.setInt(1, newVersion)
                    stmt.setTimestamp(2, now)
                    stmt.setObject(3, bookingId)
                    stmt.executeUpdate()
                }

                // Record cancellation reason in change_requests (no refund_obligations while payments are disabled).
                conn.prepareStatement(
                    """
                    INSERT INTO change_requests(id, booking_id, requested_by, kind, reason, status, resolved_by, resolved_at, row_version)
                    VALUES (?, ?, ?, 'CANCEL', ?, 'ACCEPTED', ?, ?, 1)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, UUID.randomUUID())
                    stmt.setObject(2, bookingId)
                    stmt.setObject(3, actorId)
                    stmt.setString(4, reason)
                    stmt.setObject(5, actorId)
                    stmt.setTimestamp(6, now)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "CUSTOMER_CANCEL_BOOKING",
                    entityType = "bookings",
                    entity = bookingId,
                    before = buildJsonObject {
                        put("status", header.status)
                        put("rowVersion", header.rowVersion)
                    },
                    after = buildJsonObject {
                        put("status", "CANCELLED")
                        put("rowVersion", newVersion)
                        put("releasedSeats", releasedSeats)
                        put("reason", reason)
                    },
                )

                json.encodeToJsonElement(
                    BookingProjection.loadBookingDetail(conn, bookingId, clock, includeDraftQuotes = false)
                )
            },
        )
        return json.decodeFromJsonElement(resultJson)
    }

    private data class OpenTripInfo(val tripId: UUID, val policyId: UUID)
    private data class StopInfo(val id: UUID, val sequenceNo: Int, val name: String, val addressText: String, val canPickup: Boolean, val canDropoff: Boolean)
    private data class ValidatedRevisionInput(
        val pickupStopId: UUID,
        val dropoffStopId: UUID,
        val contactName: String,
        val contactPhone: String,
        val seatCount: Int,
        val passengers: List<PassengerInputDto>,
        val luggageItems: List<LuggageItemInputDto>,
    )

    private fun validateRevisionFields(
        pickupStopIdRaw: String,
        dropoffStopIdRaw: String,
        contactNameRaw: String,
        contactPhoneRaw: String,
        seatCount: Int,
        passengers: List<PassengerInputDto>,
        luggageItems: List<LuggageItemInputDto>,
    ): ValidatedRevisionInput {
        val fields = linkedMapOf<String, String>()
        val pickupId = try { UUID.fromString(pickupStopIdRaw.trim()) } catch (_: Exception) {
            fields["pickupStopId"] = "Điểm đón không hợp lệ."; null
        }
        val dropoffId = try { UUID.fromString(dropoffStopIdRaw.trim()) } catch (_: Exception) {
            fields["dropoffStopId"] = "Điểm trả không hợp lệ."; null
        }
        if (pickupId != null && dropoffId != null && pickupId == dropoffId) {
            fields["dropoffStopId"] = "Điểm trả phải khác điểm đón."
        }
        val contactName = contactNameRaw.trim()
        if (contactName.length !in 2..100) fields["contactName"] = "Tên liên hệ phải dài từ 2 đến 100 ký tự."
        val contactPhone = contactPhoneRaw.trim().replace(Regex("[\\s\\-]"), "")
        if (!phoneRegex.matches(contactPhone)) fields["contactPhone"] = "Số điện thoại phải gồm 10–11 chữ số bắt đầu bằng 0."
        if (passengers.isEmpty()) fields["passengers"] = "Phải có ít nhất 1 hành khách."
        passengers.forEachIndexed { idx, p ->
            if (p.displayName.trim().length !in 2..100) fields["passengers[$idx].displayName"] = "Tên hành khách không hợp lệ."
            val band = p.ageBand?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
            if (band != null && band !in validAgeBands) fields["passengers[$idx].ageBand"] = "Nhóm tuổi không hợp lệ."
        }
        luggageItems.forEachIndexed { idx, l ->
            if (l.pieceCount <= 0) fields["luggageItems[$idx].pieceCount"] = "Số kiện hành lý phải lớn hơn 0."
            if (l.description.trim().length !in 2..200) fields["luggageItems[$idx].description"] = "Mô tả hành lý phải từ 2 đến 200 ký tự."
        }
        if (fields.isNotEmpty() || pickupId == null || dropoffId == null) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin yêu cầu đặt chỗ.", 422, fields)
        }
        return ValidatedRevisionInput(
            pickupStopId = pickupId,
            dropoffStopId = dropoffId,
            contactName = contactName,
            contactPhone = contactPhone,
            // Direct booking flow: 1 passenger = 1 seat (base theo số người).
            seatCount = passengers.size,
            passengers = passengers.map {
                it.copy(
                    displayName = it.displayName.trim(),
                    ageBand = it.ageBand?.trim()?.uppercase()?.takeIf { b -> b.isNotEmpty() },
                )
            },
            luggageItems = luggageItems.map { it.copy(description = it.description.trim()) },
        )
    }

    private fun loadOpenTripPolicy(connection: Connection, tripId: UUID, expectedPolicyId: UUID?): OpenTripInfo {
        connection.prepareStatement(
            """
            SELECT t.status AS trip_status, t.current_policy_id, o.status AS operator_status
            FROM trips t
            JOIN operators o ON o.id = t.operator_id
            WHERE t.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, tripId)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy chuyến xe.", 404)
                val policyId = row.getObject("current_policy_id", UUID::class.java)
                if (row.getString("operator_status") != "ACTIVE" || row.getString("trip_status") != "OPEN" || policyId == null) {
                    throw ApiException("TRIP_NOT_OPEN", "Chuyến xe hiện không còn nhận yêu cầu mới.", 409)
                }
                if (expectedPolicyId != null && expectedPolicyId != policyId) {
                    throw ApiException("VERSION_CONFLICT", "Chính sách chuyến đã thay đổi. Vui lòng xem lại trước khi gửi.", 409)
                }
                return OpenTripInfo(tripId, policyId)
            }
        }
    }

    private fun validateStopsForTrip(
        connection: Connection,
        tripId: UUID,
        pickupId: UUID,
        dropoffId: UUID,
    ): Pair<StopInfo, StopInfo> {
        val stops = mutableMapOf<UUID, StopInfo>()
        connection.prepareStatement(
            "SELECT id, sequence_no, name, address_text, can_pickup, can_dropoff FROM trip_stops WHERE trip_id = ? AND id IN (?, ?)"
        ).use { stmt ->
            stmt.setObject(1, tripId)
            stmt.setObject(2, pickupId)
            stmt.setObject(3, dropoffId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val sid = row.getObject("id", UUID::class.java)
                    stops[sid] = StopInfo(
                        id = sid,
                        sequenceNo = row.getInt("sequence_no"),
                        name = row.getString("name"),
                        addressText = row.getString("address_text"),
                        canPickup = row.getBoolean("can_pickup"),
                        canDropoff = row.getBoolean("can_dropoff"),
                    )
                }
            }
        }
        val pickup = stops[pickupId] ?: throw ApiException("VALIDATION_ERROR", "Điểm đón không thuộc chuyến này.", 422, mapOf("pickupStopId" to "Điểm đón không hợp lệ."))
        val dropoff = stops[dropoffId] ?: throw ApiException("VALIDATION_ERROR", "Điểm trả không thuộc chuyến này.", 422, mapOf("dropoffStopId" to "Điểm trả không hợp lệ."))
        if (!pickup.canPickup) throw ApiException("VALIDATION_ERROR", "Điểm đã chọn không hỗ trợ đón khách.", 422, mapOf("pickupStopId" to "Điểm này không phải điểm đón."))
        if (!dropoff.canDropoff) throw ApiException("VALIDATION_ERROR", "Điểm đã chọn không hỗ trợ trả khách.", 422, mapOf("dropoffStopId" to "Điểm này không phải điểm trả."))
        if (pickup.sequenceNo >= dropoff.sequenceNo) {
            throw ApiException("VALIDATION_ERROR", "Điểm trả phải nằm sau điểm đón.", 422, mapOf("dropoffStopId" to "Điểm trả phải sau điểm đón."))
        }
        return pickup to dropoff
    }

    private fun insertRevisionWithDetails(
        connection: Connection,
        revisionId: UUID,
        bookingId: UUID,
        tripId: UUID,
        revisionNo: Int,
        policyId: UUID,
        validated: ValidatedRevisionInput,
        stopSnapshotJson: String,
        submittedBy: UUID,
        submittedAt: Timestamp,
    ) {
        connection.prepareStatement(
            """
            INSERT INTO booking_revisions(
                id, booking_id, trip_id, revision_no, policy_id, pickup_stop_id, dropoff_stop_id,
                contact_name, contact_phone, seat_count, stop_snapshot, submitted_by, submitted_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, revisionId)
            stmt.setObject(2, bookingId)
            stmt.setObject(3, tripId)
            stmt.setInt(4, revisionNo)
            stmt.setObject(5, policyId)
            stmt.setObject(6, validated.pickupStopId)
            stmt.setObject(7, validated.dropoffStopId)
            stmt.setString(8, validated.contactName)
            stmt.setString(9, validated.contactPhone)
            stmt.setInt(10, validated.seatCount)
            stmt.setString(11, stopSnapshotJson)
            stmt.setObject(12, submittedBy)
            stmt.setTimestamp(13, submittedAt)
            stmt.executeUpdate()
        }

        connection.prepareStatement(
            "INSERT INTO passengers(id, revision_id, sequence_no, display_name, age_band, is_booker) VALUES (?, ?, ?, ?, ?, ?)"
        ).use { stmt ->
            validated.passengers.forEachIndexed { idx, p ->
                stmt.setObject(1, UUID.randomUUID())
                stmt.setObject(2, revisionId)
                stmt.setInt(3, idx + 1)
                stmt.setString(4, p.displayName)
                stmt.setString(5, p.ageBand)
                stmt.setBoolean(6, p.isBooker)
                stmt.addBatch()
            }
            stmt.executeBatch()
        }

        if (validated.luggageItems.isNotEmpty()) {
            connection.prepareStatement(
                "INSERT INTO luggage_items(id, revision_id, item_no, piece_count, description) VALUES (?, ?, ?, ?, ?)"
            ).use { stmt ->
                validated.luggageItems.forEachIndexed { idx, l ->
                    stmt.setObject(1, UUID.randomUUID())
                    stmt.setObject(2, revisionId)
                    stmt.setInt(3, idx + 1)
                    stmt.setInt(4, l.pieceCount)
                    stmt.setString(5, l.description)
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }
        }
    }

    private fun generateBookingCode(): String {
        val datePart = dateCodeFormatter.format(clock.instant())
        val suffix = UUID.randomUUID().toString().replace("-", "").take(6).uppercase()
        return "VQ-$datePart-$suffix"
    }

    private fun parseUuid(raw: String?, field: String): UUID {
        if (raw.isNullOrBlank()) throw ApiException("VALIDATION_ERROR", "Thiếu thông tin $field.", 422, mapOf(field to "Bắt buộc nhập UUID hợp lệ."))
        return try {
            UUID.fromString(raw.trim())
        } catch (_: IllegalArgumentException) {
            throw ApiException("VALIDATION_ERROR", "Giá trị $field không đúng định dạng UUID.", 422, mapOf(field to "Phải là UUID hợp lệ."))
        }
    }

    private fun findActiveUserId(connection: Connection, authSubject: String): UUID {
        connection.prepareStatement("SELECT id, status FROM users WHERE auth_subject = ?").use { stmt ->
            stmt.setString(1, authSubject)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("UNAUTHORIZED", "Vui lòng đăng nhập.", 401)
                if (row.getString("status") != "ACTIVE") throw ApiException("FORBIDDEN", "Tài khoản hiện không thể truy cập.", 403)
                return row.getObject("id", UUID::class.java)
            }
        }
    }
}
