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
import java.sql.Connection
import java.sql.Timestamp
import java.sql.Types
import java.time.Clock
import java.util.UUID

class StaffReviewService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val validQuoteLineKinds = setOf("FARE", "SURCHARGE", "LUGGAGE")

    fun listBookings(
        authSubject: String,
        tripIdRaw: String?,
        statusRaw: String?,
        queryRaw: String?,
    ): StaffBookingsResponse {
        val tripIdFilter = tripIdRaw?.trim()?.takeIf { it.isNotEmpty() }?.let { parseUuid(it, "tripId") }
        val statusFilter = statusRaw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        if (statusFilter != null && statusFilter !in BookingProjection.VALID_BOOKING_STATUSES) {
            throw ApiException("VALIDATION_ERROR", "Trạng thái lọc không hợp lệ.", 422)
        }
        val query = queryRaw?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()

        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = findActiveUserId(conn, authSubject)
            val assignments = if (tripIdFilter != null) {
                authorizationPolicy.requireStaffScope(conn, userId, tripId = tripIdFilter)
            } else {
                authorizationPolicy.requireStaffScope(conn, userId)
            }

            val allTripsOperatorIds = assignments.filter { it.scope == "ALL_TRIPS" }.map { it.operatorId }.toSet()
            val assignedTripIds = assignments.filter { it.scope == "ASSIGNED_TRIPS" }.flatMap { it.assignedTripIds }.toSet()
            if (allTripsOperatorIds.isEmpty() && assignedTripIds.isEmpty()) {
                return@run StaffBookingsResponse(fetchedAt = clock.instant().toString(), items = emptyList())
            }

            val scopeClauses = mutableListOf<String>()
            val params = mutableListOf<Any>()
            if (allTripsOperatorIds.isNotEmpty()) {
                scopeClauses += "t.operator_id IN (${allTripsOperatorIds.joinToString(",") { "?" }})"
                params.addAll(allTripsOperatorIds)
            }
            if (assignedTripIds.isNotEmpty()) {
                scopeClauses += "t.id IN (${assignedTripIds.joinToString(",") { "?" }})"
                params.addAll(assignedTripIds)
            }

            val whereParts = mutableListOf("(${scopeClauses.joinToString(" OR ")})")
            if (tripIdFilter != null) {
                whereParts += "b.trip_id = ?"
                params.add(tripIdFilter)
            }
            if (statusFilter != null) {
                whereParts += "b.status = ?"
                params.add(statusFilter)
            }
            if (query != null) {
                val pattern = "%$query%"
                whereParts += "(LOWER(b.code) LIKE ? OR LOWER(br.contact_name) LIKE ? OR LOWER(br.contact_phone) LIKE ?)"
                params.add(pattern)
                params.add(pattern)
                params.add(pattern)
            }

            val bookingIds = mutableListOf<UUID>()
            conn.prepareStatement(
                """
                SELECT b.id
                FROM bookings b
                JOIN trips t ON t.id = b.trip_id
                LEFT JOIN booking_revisions br ON br.id = b.current_revision_id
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
                val d = BookingProjection.loadBookingDetail(conn, id, clock, includeDraftQuotes = true)
                StaffBookingSummaryDto(
                    bookingId = d.bookingId,
                    code = d.code,
                    status = d.status,
                    luggageStatus = d.luggageStatus,
                    quoteStatus = d.quoteStatus,
                    rowVersion = d.rowVersion,
                    tripId = d.trip.tripId,
                    tripCode = d.trip.code,
                    originName = d.trip.originName,
                    destinationName = d.trip.destinationName,
                    departureAt = d.trip.departureAt,
                    contactName = d.currentRevision.contactName,
                    contactPhone = d.currentRevision.contactPhone,
                    seatCount = d.currentRevision.seatCount,
                    passengerCount = d.currentRevision.passengers.size,
                    luggagePieceCount = d.currentRevision.luggageItems.sumOf { it.pieceCount },
                    moneySummary = d.moneySummary,
                    updatedAt = d.currentRevision.submittedAt,
                )
            }
            StaffBookingsResponse(fetchedAt = clock.instant().toString(), items = items)
        }
    }

    fun getBookingDetail(authSubject: String, bookingIdRaw: String?): StaffBookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = findActiveUserId(conn, authSubject)
            // Always verify active staff membership first so non-staff get 403 immediately.
            authorizationPolicy.requireStaffScope(conn, userId)
            val tripId = findBookingTripId(conn, bookingId)
                ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
            val matching = authorizationPolicy.requireStaffScope(conn, userId, tripId = tripId)
            buildStaffDetail(conn, bookingId, tripId, matching.first().permissions.toDto())
        }
    }

    fun submitReview(
        authSubject: String,
        bookingIdRaw: String?,
        idempotencyKey: UUID,
        request: SubmitReviewRequest,
    ): StaffBookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        val expectedRevisionId = parseUuid(request.expectedRevisionId, "expectedRevisionId")
        val decision = request.decision.trim().uppercase()
        val reason = request.reason?.trim()?.takeIf { it.isNotEmpty() }
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) fields["expectedRowVersion"] = "expectedRowVersion phải lớn hơn 0."
        if (decision !in setOf("ACCEPTED", "NEEDS_EDIT", "REJECTED")) {
            fields["decision"] = "Kết quả duyệt không hợp lệ."
        }
        if (decision in setOf("NEEDS_EDIT", "REJECTED") && (reason == null || reason.length !in 2..500)) {
            fields["reason"] = "Bắt buộc nhập lý do (2–500 ký tự) khi yêu cầu sửa hoặc từ chối."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin duyệt yêu cầu.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val payloadJson = json.encodeToJsonElement(request)

        val resultJson = operations.execute(
            actor = actorId,
            type = "REVIEW_BOOKING",
            key = idempotencyKey,
            payload = payloadJson,
            authorize = { conn ->
                authorizationPolicy.requireStaffScope(conn, actorId)
                val tripId = findBookingTripId(conn, bookingId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                authorizationPolicy.requireStaffScope(
                    conn,
                    actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.REVIEW,
                )
            },
            business = { ctx ->
                val conn = ctx.connection
                val header = BookingProjection.loadBookingHeader(conn, bookingId, forUpdate = true)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                val assignment = authorizationPolicy.requireStaffScope(
                    conn,
                    actorId,
                    tripId = header.tripId,
                    requiredPermission = StaffPermission.REVIEW,
                ).first()

                if (header.rowVersion != request.expectedRowVersion || header.currentRevisionId != expectedRevisionId) {
                    throw ApiException("VERSION_CONFLICT", "Yêu cầu vừa thay đổi phiên bản. Vui lòng tải lại trước khi duyệt.", 409)
                }
                if (header.status !in BookingProjection.REVIEWABLE_STATUSES) {
                    throw ApiException("BOOKING_NOT_EDITABLE", "Trạng thái yêu cầu hiện tại không thể duyệt lại.", 409)
                }

                // Validate exact 100% coverage of luggage items on expectedRevisionId (N03).
                val luggageItems = BookingProjection.loadLuggageItems(conn, expectedRevisionId)
                val itemsById = luggageItems.associateBy { it.id }
                val seenIds = mutableSetOf<String>()
                val lErrors = linkedMapOf<String, String>()
                val normalizedDecisions = request.luggageDecisions.mapIndexed { idx, input ->
                    val itemId = input.luggageItemId.trim()
                    val item = itemsById[itemId]
                    if (item == null) {
                        lErrors["luggageDecisions[$idx].luggageItemId"] = "Kiện hành lý không thuộc phiên bản hiện hành."
                    } else if (!seenIds.add(itemId)) {
                        lErrors["luggageDecisions[$idx].luggageItemId"] = "Trùng quyết định cho cùng nhóm hành lý."
                    }
                    val d = input.decision.trim().uppercase()
                    val note = input.note?.trim()?.takeIf { it.isNotEmpty() }
                    if (d !in setOf("ACCEPTED", "PARTIAL", "REJECTED")) {
                        lErrors["luggageDecisions[$idx].decision"] = "Quyết định hành lý không hợp lệ."
                    }
                    if (item != null) {
                        when (d) {
                            "ACCEPTED" -> if (input.acceptedPieces != item.pieceCount) {
                                lErrors["luggageDecisions[$idx].acceptedPieces"] = "ACCEPTED phải nhận đủ ${item.pieceCount} kiện."
                            }
                            "PARTIAL" -> {
                                if (input.acceptedPieces <= 0 || input.acceptedPieces >= item.pieceCount) {
                                    lErrors["luggageDecisions[$idx].acceptedPieces"] = "PARTIAL phải lớn hơn 0 và nhỏ hơn ${item.pieceCount} kiện."
                                }
                                if (note == null || note.length !in 2..300) {
                                    lErrors["luggageDecisions[$idx].note"] = "Bắt buộc ghi chú khi nhận hành lý một phần."
                                }
                            }
                            "REJECTED" -> {
                                if (input.acceptedPieces != 0) {
                                    lErrors["luggageDecisions[$idx].acceptedPieces"] = "REJECTED phải đặt số kiện nhận = 0."
                                }
                                if (note == null || note.length !in 2..300) {
                                    lErrors["luggageDecisions[$idx].note"] = "Bắt buộc ghi lý do khi từ chối hành lý."
                                }
                            }
                        }
                    }
                    Triple(itemId, d, input.acceptedPieces to note)
                }
                if (luggageItems.isNotEmpty() && seenIds.size != luggageItems.size) {
                    lErrors["luggageDecisions"] = "Phải duyệt đầy đủ tất cả nhóm hành lý của đơn."
                }
                if (lErrors.isNotEmpty()) {
                    throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra quyết định duyệt hành lý.", 422, lErrors)
                }

                val nextReviewNo = conn.prepareStatement(
                    "SELECT COALESCE(MAX(review_no), 0) + 1 FROM booking_reviews WHERE revision_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, expectedRevisionId)
                    stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
                }
                val reviewId = UUID.randomUUID()
                conn.prepareStatement(
                    """
                    INSERT INTO booking_reviews(id, revision_id, reviewed_by, review_no, decision, reason)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, reviewId)
                    stmt.setObject(2, expectedRevisionId)
                    stmt.setObject(3, actorId)
                    stmt.setInt(4, nextReviewNo)
                    stmt.setString(5, decision)
                    stmt.setString(6, reason)
                    stmt.executeUpdate()
                }

                if (normalizedDecisions.isNotEmpty()) {
                    conn.prepareStatement(
                        """
                        INSERT INTO luggage_decisions(id, review_id, revision_id, luggage_item_id, accepted_pieces, decision, note)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        normalizedDecisions.forEach { (itemId, d, pair) ->
                            stmt.setObject(1, UUID.randomUUID())
                            stmt.setObject(2, reviewId)
                            stmt.setObject(3, expectedRevisionId)
                            stmt.setObject(4, UUID.fromString(itemId))
                            stmt.setInt(5, pair.first)
                            stmt.setString(6, d)
                            stmt.setString(7, pair.second)
                            stmt.addBatch()
                        }
                        stmt.executeBatch()
                    }
                }

                val newStatus = if (decision == "ACCEPTED") "PENDING_REVIEW" else decision
                val newVersion = header.rowVersion + 1
                val now = Timestamp.from(clock.instant())
                if (decision != "ACCEPTED") {
                    conn.prepareStatement(
                        "UPDATE quotes SET status = 'WITHDRAWN' WHERE booking_id = ? AND status = 'OFFERED'"
                    ).use { stmt ->
                        stmt.setObject(1, bookingId)
                        stmt.executeUpdate()
                    }
                    conn.prepareStatement(
                        "UPDATE bookings SET status = ?, current_quote_id = NULL, row_version = ?, updated_at = ? WHERE id = ?"
                    ).use { stmt ->
                        stmt.setString(1, newStatus)
                        stmt.setInt(2, newVersion)
                        stmt.setTimestamp(3, now)
                        stmt.setObject(4, bookingId)
                        stmt.executeUpdate()
                    }
                } else {
                    conn.prepareStatement(
                        "UPDATE bookings SET status = ?, row_version = ?, updated_at = ? WHERE id = ?"
                    ).use { stmt ->
                        stmt.setString(1, newStatus)
                        stmt.setInt(2, newVersion)
                        stmt.setTimestamp(3, now)
                        stmt.setObject(4, bookingId)
                        stmt.executeUpdate()
                    }
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "REVIEW_BOOKING",
                    entityType = "bookings",
                    entity = bookingId,
                    before = buildJsonObject {
                        put("status", header.status)
                        put("rowVersion", header.rowVersion)
                    },
                    after = buildJsonObject {
                        put("status", newStatus)
                        put("rowVersion", newVersion)
                        put("reviewId", reviewId.toString())
                        put("decision", decision)
                        if (reason != null) put("reason", reason)
                    },
                )

                json.encodeToJsonElement(
                    buildStaffDetail(conn, bookingId, header.tripId, assignment.permissions.toDto())
                )
            },
        )
        return json.decodeFromJsonElement(resultJson)
    }

    fun createQuote(
        authSubject: String,
        bookingIdRaw: String?,
        idempotencyKey: UUID,
        request: CreateQuoteRequest,
    ): StaffBookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        val expectedRevisionId = parseUuid(request.expectedRevisionId, "expectedRevisionId")
        val mode = request.mode.trim().uppercase()
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) fields["expectedRowVersion"] = "expectedRowVersion phải lớn hơn 0."
        if (mode !in setOf("DRAFT", "OFFERED")) fields["mode"] = "mode chỉ chấp nhận DRAFT hoặc OFFERED."
        if (request.lines.isEmpty()) fields["lines"] = "Báo giá phải có ít nhất 1 dòng phí."
        request.lines.forEachIndexed { idx, line ->
            val kind = line.kind.trim().uppercase()
            if (kind !in validQuoteLineKinds) fields["lines[$idx].kind"] = "Loại dòng phí chỉ gồm FARE, SURCHARGE hoặc LUGGAGE."
            if (line.description.trim().length !in 2..200) fields["lines[$idx].description"] = "Mô tả dòng phí phải từ 2 đến 200 ký tự."
            if (line.amountVnd != null && line.amountVnd < 0L) fields["lines[$idx].amountVnd"] = "Số tiền không được âm."
        }
        if (request.prepayVnd != null && request.prepayVnd < 0L) {
            fields["prepayVnd"] = "Tiền trả trước không được âm."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin báo giá.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val payloadJson = json.encodeToJsonElement(request)

        val resultJson = operations.execute(
            actor = actorId,
            type = "CREATE_QUOTE",
            key = idempotencyKey,
            payload = payloadJson,
            authorize = { conn ->
                authorizationPolicy.requireStaffScope(conn, actorId)
                val tripId = findBookingTripId(conn, bookingId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                authorizationPolicy.requireStaffScope(
                    conn,
                    actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.REVIEW,
                )
            },
            business = { ctx ->
                val conn = ctx.connection
                val header = BookingProjection.loadBookingHeader(conn, bookingId, forUpdate = true)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                val assignment = authorizationPolicy.requireStaffScope(
                    conn,
                    actorId,
                    tripId = header.tripId,
                    requiredPermission = StaffPermission.REVIEW,
                ).first()

                if (header.rowVersion != request.expectedRowVersion || header.currentRevisionId != expectedRevisionId) {
                    throw ApiException("VERSION_CONFLICT", "Yêu cầu vừa thay đổi phiên bản. Vui lòng tải lại.", 409)
                }
                if (header.status !in BookingProjection.QUOTABLE_STATUSES) {
                    throw ApiException("BOOKING_NOT_EDITABLE", "Trạng thái yêu cầu hiện tại không thể lập báo giá.", 409)
                }

                // Latest review for current revision must be ACCEPTED before quoting (N04).
                val latestAcceptedReviewId = conn.prepareStatement(
                    """
                    SELECT id, decision
                    FROM booking_reviews
                    WHERE revision_id = ?
                    ORDER BY review_no DESC
                    LIMIT 1
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, expectedRevisionId)
                    stmt.executeQuery().use { row ->
                        if (!row.next() || row.getString("decision") != "ACCEPTED") null
                        else row.getObject("id", UUID::class.java)
                    }
                } ?: throw ApiException("REVIEW_REQUIRED", "Cần duyệt chấp nhận yêu cầu trước khi lập báo giá.", 409)

                val hasNullLine = request.lines.any { it.amountVnd == null }
                val totalVnd: Long? = if (hasNullLine) null else request.lines.sumOf { it.amountVnd!! }
                val prepayVnd: Long? = request.prepayVnd

                if (mode == "OFFERED") {
                    if (hasNullLine || totalVnd == null || prepayVnd == null) {
                        throw ApiException("QUOTE_INCOMPLETE", "Báo giá gửi khách không được còn khoản phí hoặc trả trước chưa xác định.", 409)
                    }
                    if (prepayVnd > totalVnd) {
                        throw ApiException(
                            "VALIDATION_ERROR",
                            "Tiền trả trước không được vượt quá tổng báo giá.",
                            422,
                            mapOf("prepayVnd" to "Không được lớn hơn tổng tiền $totalVnd."),
                        )
                    }
                    if (request.termsSnapshot.isEmpty()) {
                        throw ApiException(
                            "VALIDATION_ERROR",
                            "Thiếu thông tin điều khoản/người nhận trên báo giá.",
                            422,
                            mapOf("termsSnapshot" to "Bắt buộc cung cấp điều khoản thanh toán."),
                        )
                    }
                } else if (totalVnd != null && prepayVnd != null && prepayVnd > totalVnd) {
                    throw ApiException(
                        "VALIDATION_ERROR",
                        "Tiền trả trước không được vượt quá tổng báo giá.",
                        422,
                        mapOf("prepayVnd" to "Không được lớn hơn tổng tiền $totalVnd."),
                    )
                }

                val nextVersionNo = conn.prepareStatement(
                    "SELECT COALESCE(MAX(version_no), 0) + 1 FROM quotes WHERE booking_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, bookingId)
                    stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
                }
                val now = Timestamp.from(clock.instant())
                val quoteId = UUID.randomUUID()

                if (mode == "OFFERED") {
                    conn.prepareStatement(
                        "UPDATE quotes SET status = 'SUPERSEDED' WHERE booking_id = ? AND status = 'OFFERED'"
                    ).use { stmt ->
                        stmt.setObject(1, bookingId)
                        stmt.executeUpdate()
                    }
                }

                conn.prepareStatement(
                    """
                    INSERT INTO quotes(
                        id, booking_id, revision_id, review_id, version_no, total_vnd, prepay_vnd,
                        terms_snapshot, created_by, status, offered_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, quoteId)
                    stmt.setObject(2, bookingId)
                    stmt.setObject(3, expectedRevisionId)
                    stmt.setObject(4, latestAcceptedReviewId)
                    stmt.setInt(5, nextVersionNo)
                    if (totalVnd == null) stmt.setNull(6, Types.BIGINT) else stmt.setLong(6, totalVnd)
                    if (prepayVnd == null) stmt.setNull(7, Types.BIGINT) else stmt.setLong(7, prepayVnd)
                    stmt.setString(8, request.termsSnapshot.toString())
                    stmt.setObject(9, actorId)
                    stmt.setString(10, mode)
                    if (mode == "OFFERED") stmt.setTimestamp(11, now) else stmt.setNull(11, Types.TIMESTAMP_WITH_TIMEZONE)
                    stmt.executeUpdate()
                }

                conn.prepareStatement(
                    "INSERT INTO quote_lines(id, quote_id, line_no, kind, description, amount_vnd) VALUES (?, ?, ?, ?, ?, ?)"
                ).use { stmt ->
                    request.lines.forEachIndexed { idx, line ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, quoteId)
                        stmt.setInt(3, idx + 1)
                        stmt.setString(4, line.kind.trim().uppercase())
                        stmt.setString(5, line.description.trim())
                        if (line.amountVnd == null) stmt.setNull(6, Types.BIGINT) else stmt.setLong(6, line.amountVnd)
                        stmt.addBatch()
                    }
                    stmt.executeBatch()
                }

                if (mode == "OFFERED") {
                    val newVersion = header.rowVersion + 1
                    conn.prepareStatement(
                        """
                        UPDATE bookings
                        SET current_quote_id = ?, status = 'WAITING_CUSTOMER', row_version = ?, updated_at = ?
                        WHERE id = ?
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, quoteId)
                        stmt.setInt(2, newVersion)
                        stmt.setTimestamp(3, now)
                        stmt.setObject(4, bookingId)
                        stmt.executeUpdate()
                    }
                    AuditWriter.write(
                        connection = conn,
                        actor = actorId,
                        operation = ctx.id,
                        action = "OFFER_QUOTE",
                        entityType = "bookings",
                        entity = bookingId,
                        before = buildJsonObject {
                            put("status", header.status)
                            put("rowVersion", header.rowVersion)
                        },
                        after = buildJsonObject {
                            put("status", "WAITING_CUSTOMER")
                            put("rowVersion", newVersion)
                            put("quoteId", quoteId.toString())
                            put("versionNo", nextVersionNo)
                            put("totalVnd", totalVnd!!)
                            put("prepayVnd", prepayVnd!!)
                        },
                    )
                } else {
                    AuditWriter.write(
                        connection = conn,
                        actor = actorId,
                        operation = ctx.id,
                        action = "SAVE_QUOTE_DRAFT",
                        entityType = "quotes",
                        entity = quoteId,
                        after = buildJsonObject {
                            put("bookingId", bookingId.toString())
                            put("versionNo", nextVersionNo)
                            put("status", "DRAFT")
                        },
                    )
                }

                json.encodeToJsonElement(
                    buildStaffDetail(conn, bookingId, header.tripId, assignment.permissions.toDto())
                )
            },
        )
        return json.decodeFromJsonElement(resultJson)
    }

    private fun buildStaffDetail(
        connection: Connection,
        bookingId: UUID,
        tripId: UUID,
        permissions: com.veque.backend.feature.auth.StaffPermissionsDto,
    ): StaffBookingDetailDto {
        val base = BookingProjection.loadBookingDetail(connection, bookingId, clock, includeDraftQuotes = true)
        val (confirmedSeats, sellableCapacity) = BookingProjection.loadTripCapacityCounts(connection, tripId)
        val revisions = BookingProjection.loadRevisionsForBooking(connection, bookingId)
        val reviews = BookingProjection.loadReviewsForBooking(connection, bookingId)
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
        )
    }

    private fun findBookingTripId(connection: Connection, bookingId: UUID): UUID? {
        connection.prepareStatement("SELECT trip_id FROM bookings WHERE id = ?").use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                return if (row.next()) row.getObject("trip_id", UUID::class.java) else null
            }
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
