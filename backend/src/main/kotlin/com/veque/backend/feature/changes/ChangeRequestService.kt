package com.veque.backend.feature.changes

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
import java.sql.SQLException
import java.sql.Types
import java.time.Clock
import java.util.UUID

class ChangeRequestService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val customerCreatableKinds = setOf("CANCEL", "CHANGE")
    private val allKinds = setOf("CANCEL", "CHANGE", "OPERATOR_CANCEL")
    private val allStatuses = setOf("PENDING", "WAITING_CUSTOMER", "ACCEPTED", "REJECTED", "WITHDRAWN")
    private val respondActions = setOf("ACCEPT", "REJECT", "WITHDRAW")

    fun createChangeRequest(
        authSubject: String,
        bookingIdRaw: String?,
        key: UUID,
        request: CreateChangeRequestBody,
    ): ChangeRequestDetailDto {
        val bookingId = ChangeProjection.parseUuid(bookingIdRaw, "bookingId")
        val kind = request.kind.trim().uppercase()
        val reason = request.reason.trim()
        val requestedTripId = request.requestedTripId?.trim()?.takeIf { it.isNotEmpty() }?.let {
            ChangeProjection.parseUuid(it, "requestedTripId")
        }
        val fields = linkedMapOf<String, String>()
        if (kind !in customerCreatableKinds) {
            fields["kind"] = "Chỉ chấp nhận CANCEL hoặc CHANGE."
        }
        if (reason.length !in 5..500) {
            fields["reason"] = "Lý do đổi/hủy phải từ 5–500 ký tự."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin đề nghị đổi/hủy.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) {
            ChangeProjection.findActiveUserId(it, authSubject)
        }
        val normalizedPayload = buildJsonObject {
            put("bookingId", bookingId.toString())
            put(
                "body",
                json.encodeToJsonElement(
                    request.copy(kind = kind, reason = reason, requestedTripId = requestedTripId?.toString())
                ),
            )
        }

        val element = operations.execute(
            actor = actorId,
            type = "CREATE_CHANGE_REQUEST",
            key = key,
            payload = normalizedPayload,
            authorize = { conn -> authorizationPolicy.requireCustomerOwner(conn, actorId, bookingId) },
            business = { ctx ->
                val conn = ctx.connection
                ctx.locks.acquire(bookings = listOf(bookingId))
                val header = BookingProjection.loadBookingHeader(conn, bookingId, forUpdate = true)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                if (header.ownerId != actorId) {
                    throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                }
                if (header.status !in setOf("WAITING_CONFIRMATION", "CONFIRMED")) {
                    throw ApiException(
                        "CHANGE_REQUEST_NOT_ACTIONABLE",
                        "Chỉ có thể gửi đề nghị đổi/hủy cho đơn ở trạng thái WAITING_CONFIRMATION hoặc CONFIRMED.",
                        409,
                    )
                }

                // If customer suggests a target trip for CHANGE, verify same operator and OPEN.
                if (requestedTripId != null) {
                    if (kind != "CHANGE") {
                        throw ApiException("VALIDATION_ERROR", "Chỉ dùng chuyến gợi ý khi loại đề nghị là CHANGE.", 422, mapOf("requestedTripId" to "Không áp dụng cho CANCEL."))
                    }
                    val oldOp = conn.prepareStatement("SELECT operator_id FROM trips WHERE id = ?").use { stmt ->
                        stmt.setObject(1, header.tripId)
                        stmt.executeQuery().use { row -> check(row.next()); row.getObject("operator_id", UUID::class.java) }
                    }
                    conn.prepareStatement("SELECT operator_id, status FROM trips WHERE id = ?").use { stmt ->
                        stmt.setObject(1, requestedTripId)
                        stmt.executeQuery().use { row ->
                            if (!row.next()) {
                                throw ApiException("NOT_FOUND", "Không tìm thấy chuyến xe gợi ý.", 404)
                            }
                            if (row.getObject("operator_id", UUID::class.java) != oldOp) {
                                throw ApiException("CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED", "Không hỗ trợ đổi chuyến chéo nhà xe khác.", 409)
                            }
                            if (row.getString("status") != "OPEN") {
                                throw ApiException("TRIP_NOT_OPEN", "Chuyến gợi ý hiện không mở bán.", 409)
                            }
                        }
                    }
                }

                val changeRequestId = UUID.randomUUID()
                val storedReason = if (requestedTripId != null && kind == "CHANGE") {
                    "$reason (Chuyến gợi ý: $requestedTripId)"
                } else {
                    reason
                }
                try {
                    conn.prepareStatement(
                        """
                        INSERT INTO change_requests(id, booking_id, requested_by, kind, reason, status, row_version)
                        VALUES (?, ?, ?, ?, ?, 'PENDING', 1)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, changeRequestId)
                        stmt.setObject(2, bookingId)
                        stmt.setObject(3, actorId)
                        stmt.setString(4, kind)
                        stmt.setString(5, storedReason)
                        stmt.executeUpdate()
                    }
                } catch (ex: SQLException) {
                    if (ex.sqlState == "23505") {
                        throw ApiException(
                            "OPEN_CHANGE_REQUEST_EXISTS",
                            "Đơn này đang có một đề nghị đổi/hủy chờ xử lý.",
                            409,
                        )
                    }
                    throw ex
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "CREATE_CHANGE_REQUEST",
                    entityType = "change_requests",
                    entity = changeRequestId,
                    after = buildJsonObject {
                        put("bookingId", bookingId.toString())
                        put("kind", kind)
                        put("status", "PENDING")
                    },
                )
                json.encodeToJsonElement(ChangeProjection.buildCustomerDetail(conn, changeRequestId, clock))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    fun getBookingChangeRequests(authSubject: String, bookingIdRaw: String?): CustomerChangeRequestsResponse {
        val bookingId = ChangeProjection.parseUuid(bookingIdRaw, "bookingId")
        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = ChangeProjection.findActiveUserId(conn, authSubject)
            authorizationPolicy.requireCustomerOwner(conn, userId, bookingId)
            val ids = mutableListOf<UUID>()
            conn.prepareStatement(
                "SELECT id FROM change_requests WHERE booking_id = ? ORDER BY created_at DESC"
            ).use { stmt ->
                stmt.setObject(1, bookingId)
                stmt.executeQuery().use { row ->
                    while (row.next()) ids += row.getObject("id", UUID::class.java)
                }
            }
            CustomerChangeRequestsResponse(
                fetchedAt = clock.instant().toString(),
                items = ids.map { ChangeProjection.buildCustomerDetail(conn, it, clock) },
                refundObligations = ChangeProjection.loadRefundObligationsForBooking(conn, bookingId),
                refundPayments = ChangeProjection.loadRefundPaymentsForBooking(conn, bookingId),
            )
        }
    }

    fun respondToProposal(
        authSubject: String,
        changeRequestIdRaw: String?,
        proposalIdRaw: String?,
        key: UUID,
        request: RespondChangeProposalRequest,
    ): ChangeRequestDetailDto {
        val changeRequestId = ChangeProjection.parseUuid(changeRequestIdRaw, "changeRequestId")
        val proposalId = ChangeProjection.parseUuid(proposalIdRaw, "proposalId")
        val action = request.action.trim().uppercase()
        val note = request.note?.trim()?.takeIf { it.isNotEmpty() }
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) fields["expectedRowVersion"] = "Phiên bản phải lớn hơn 0."
        if (action !in respondActions) fields["action"] = "Chỉ chấp nhận ACCEPT, REJECT hoặc WITHDRAW."
        if (note != null && note.length > 300) fields["note"] = "Ghi chú không vượt quá 300 ký tự."
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra phản hồi phương án.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) {
            ChangeProjection.findActiveUserId(it, authSubject)
        }
        val normalizedPayload = buildJsonObject {
            put("changeRequestId", changeRequestId.toString())
            put("proposalId", proposalId.toString())
            put("body", json.encodeToJsonElement(request.copy(action = action, note = note)))
        }

        val element = operations.execute(
            actor = actorId,
            type = "RESPOND_CHANGE_PROPOSAL",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val meta = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                if (meta.ownerId != actorId) {
                    throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                }
            },
            business = { ctx ->
                val conn = ctx.connection
                val crRow = conn.prepareStatement(
                    """
                    SELECT cr.booking_id, cr.status, cr.row_version, b.owner_id
                    FROM change_requests cr
                    JOIN bookings b ON b.id = cr.booking_id
                    WHERE cr.id = ?
                    FOR UPDATE OF cr
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, changeRequestId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                        if (row.getObject("owner_id", UUID::class.java) != actorId) {
                            throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                        }
                        Triple(row.getObject("booking_id", UUID::class.java), row.getString("status"), row.getInt("row_version"))
                    }
                }
                if (crRow.third != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Đề nghị đổi/hủy vừa được cập nhật. Vui lòng tải lại.", 409)
                }
                if (crRow.second != "WAITING_CUSTOMER") {
                    throw ApiException("CHANGE_REQUEST_NOT_ACTIONABLE", "Đề nghị hiện không ở trạng thái chờ khách phản hồi.", 409)
                }

                // Ensure proposalId is the latest version_no for this change request.
                val latest = conn.prepareStatement(
                    "SELECT id, accepted_at FROM change_proposals WHERE change_request_id = ? ORDER BY version_no DESC LIMIT 1 FOR UPDATE"
                ).use { stmt ->
                    stmt.setObject(1, changeRequestId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("CHANGE_REQUEST_NOT_ACTIONABLE", "Chưa có phương án nào.", 409)
                        row.getObject("id", UUID::class.java) to row.getTimestamp("accepted_at")
                    }
                }
                if (latest.first != proposalId) {
                    throw ApiException("CHANGE_REQUEST_NOT_ACTIONABLE", "Chỉ được phản hồi phương án phiên bản mới nhất.", 409)
                }

                when (action) {
                    "ACCEPT" -> {
                        conn.prepareStatement(
                            "UPDATE change_proposals SET accepted_by = ?, accepted_at = CURRENT_TIMESTAMP WHERE id = ? AND accepted_at IS NULL"
                        ).use { stmt ->
                            stmt.setObject(1, actorId)
                            stmt.setObject(2, proposalId)
                            stmt.executeUpdate()
                        }
                        conn.prepareStatement(
                            "UPDATE change_requests SET row_version = row_version + 1 WHERE id = ?"
                        ).use { stmt ->
                            stmt.setObject(1, changeRequestId)
                            stmt.executeUpdate()
                        }
                    }
                    "REJECT" -> {
                        conn.prepareStatement(
                            "UPDATE change_proposals SET accepted_by = NULL, accepted_at = NULL WHERE id = ?"
                        ).use { stmt ->
                            stmt.setObject(1, proposalId)
                            stmt.executeUpdate()
                        }
                        conn.prepareStatement(
                            "UPDATE change_requests SET status = 'PENDING', row_version = row_version + 1 WHERE id = ?"
                        ).use { stmt ->
                            stmt.setObject(1, changeRequestId)
                            stmt.executeUpdate()
                        }
                    }
                    "WITHDRAW" -> {
                        conn.prepareStatement(
                            "UPDATE change_proposals SET accepted_by = NULL, accepted_at = NULL WHERE id = ?"
                        ).use { stmt ->
                            stmt.setObject(1, proposalId)
                            stmt.executeUpdate()
                        }
                        conn.prepareStatement(
                            "UPDATE change_requests SET status = 'WITHDRAWN', resolved_by = ?, resolved_at = CURRENT_TIMESTAMP, row_version = row_version + 1 WHERE id = ?"
                        ).use { stmt ->
                            stmt.setObject(1, actorId)
                            stmt.setObject(2, changeRequestId)
                            stmt.executeUpdate()
                        }
                    }
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "RESPOND_CHANGE_PROPOSAL",
                    entityType = "change_requests",
                    entity = changeRequestId,
                    after = buildJsonObject {
                        put("proposalId", proposalId.toString())
                        put("action", action)
                        if (note != null) put("note", note)
                    },
                )
                json.encodeToJsonElement(ChangeProjection.buildCustomerDetail(conn, changeRequestId, clock))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    fun listStaffChangeRequests(
        authSubject: String,
        tripIdRaw: String?,
        statusRaw: String?,
        kindRaw: String?,
    ): StaffChangeRequestsResponse {
        val tripIdFilter = tripIdRaw?.trim()?.takeIf { it.isNotEmpty() }?.let { ChangeProjection.parseUuid(it, "tripId") }
        val statusFilter = statusRaw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        val kindFilter = kindRaw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        if (statusFilter != null && statusFilter !in allStatuses) {
            throw ApiException("VALIDATION_ERROR", "Trạng thái đề nghị không hợp lệ.", 422, mapOf("status" to "Không hợp lệ."))
        }
        if (kindFilter != null && kindFilter !in allKinds) {
            throw ApiException("VALIDATION_ERROR", "Loại đề nghị không hợp lệ.", 422, mapOf("kind" to "Chỉ chấp nhận CHANGE, CANCEL, OPERATOR_CANCEL."))
        }

        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = ChangeProjection.findActiveUserId(conn, authSubject)
            val assignments = if (tripIdFilter != null) {
                authorizationPolicy.requireStaffScope(conn, userId, tripId = tripIdFilter)
            } else {
                authorizationPolicy.requireStaffScope(conn, userId)
            }
            val allTripsOpIds = assignments.filter { it.scope == "ALL_TRIPS" }.map { it.operatorId }.toSet()
            val assignedTripIds = assignments.filter { it.scope == "ASSIGNED_TRIPS" }.flatMap { it.assignedTripIds }.toSet()
            if (allTripsOpIds.isEmpty() && assignedTripIds.isEmpty()) {
                return@run StaffChangeRequestsResponse(clock.instant().toString(), emptyList())
            }

            val scopeClauses = mutableListOf<String>()
            val params = mutableListOf<Any>()
            if (allTripsOpIds.isNotEmpty()) {
                scopeClauses += "t.operator_id IN (${allTripsOpIds.joinToString(",") { "?" }})"
                params.addAll(allTripsOpIds)
            }
            if (assignedTripIds.isNotEmpty()) {
                scopeClauses += "t.id IN (${assignedTripIds.joinToString(",") { "?" }})"
                params.addAll(assignedTripIds)
            }
            val where = mutableListOf("(${scopeClauses.joinToString(" OR ")})")
            if (tripIdFilter != null) { where += "b.trip_id = ?"; params.add(tripIdFilter) }
            if (statusFilter != null) { where += "cr.status = ?"; params.add(statusFilter) }
            if (kindFilter != null) { where += "cr.kind = ?"; params.add(kindFilter) }

            data class RowData(
                val id: UUID,
                val bookingId: UUID,
                val operatorId: UUID,
                val bookingCode: String,
                val bookingStatus: String,
                val tripId: UUID,
                val tripCode: String,
                val originName: String,
                val destinationName: String,
                val departureAt: String,
                val contactName: String,
                val contactPhone: String,
                val kind: String,
                val status: String,
                val reason: String,
                val rowVersion: Int,
                val latestPropVer: Int?,
                val latestAccepted: Boolean,
                val createdAt: String,
            )

            val rows = mutableListOf<RowData>()
            conn.prepareStatement(
                """
                SELECT cr.id, cr.booking_id, cr.kind, cr.status, cr.reason, cr.row_version, cr.created_at,
                       b.code AS booking_code, b.status AS booking_status, b.trip_id,
                       t.operator_id, t.code AS trip_code, t.departure_at,
                       lo.name AS origin_name, ld.name AS destination_name,
                       br.contact_name, br.contact_phone,
                       p.version_no AS latest_prop_ver, (p.accepted_at IS NOT NULL) AS latest_accepted
                FROM change_requests cr
                JOIN bookings b ON b.id = cr.booking_id
                JOIN trips t ON t.id = b.trip_id
                JOIN routes r ON r.id = t.route_id
                JOIN locations lo ON lo.id = r.origin_id
                JOIN locations ld ON ld.id = r.destination_id
                JOIN booking_revisions br ON br.id = b.current_revision_id
                LEFT JOIN LATERAL (
                    SELECT version_no, accepted_at FROM change_proposals cp
                    WHERE cp.change_request_id = cr.id ORDER BY cp.version_no DESC LIMIT 1
                ) p ON true
                WHERE ${where.joinToString(" AND ")}
                ORDER BY cr.created_at DESC
                """.trimIndent()
            ).use { stmt ->
                params.forEachIndexed { idx, p -> stmt.setObject(idx + 1, p) }
                stmt.executeQuery().use { row ->
                    while (row.next()) {
                        rows += RowData(
                            id = row.getObject("id", UUID::class.java),
                            bookingId = row.getObject("booking_id", UUID::class.java),
                            operatorId = row.getObject("operator_id", UUID::class.java),
                            bookingCode = row.getString("booking_code"),
                            bookingStatus = row.getString("booking_status"),
                            tripId = row.getObject("trip_id", UUID::class.java),
                            tripCode = row.getString("trip_code"),
                            originName = row.getString("origin_name"),
                            destinationName = row.getString("destination_name"),
                            departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                            contactName = row.getString("contact_name"),
                            contactPhone = row.getString("contact_phone"),
                            kind = row.getString("kind"),
                            status = row.getString("status"),
                            reason = row.getString("reason"),
                            rowVersion = row.getInt("row_version"),
                            latestPropVer = row.getObject("latest_prop_ver") as? Int,
                            latestAccepted = row.getBoolean("latest_accepted"),
                            createdAt = row.getTimestamp("created_at").toInstant().toString(),
                        )
                    }
                }
            }

            val items = rows.map { r ->
                val perms = assignments.first { a ->
                    a.operatorId == r.operatorId && (a.scope == "ALL_TRIPS" || r.tripId in a.assignedTripIds)
                }.permissions.toDto()
                StaffChangeRequestItemDto(
                    changeRequestId = r.id.toString(),
                    bookingId = r.bookingId.toString(),
                    bookingCode = r.bookingCode,
                    bookingStatus = r.bookingStatus,
                    tripId = r.tripId.toString(),
                    tripCode = r.tripCode,
                    originName = r.originName,
                    destinationName = r.destinationName,
                    departureAt = r.departureAt,
                    contactName = r.contactName,
                    contactPhone = r.contactPhone,
                    kind = r.kind,
                    status = r.status,
                    reason = r.reason,
                    rowVersion = r.rowVersion,
                    latestProposalVersionNo = r.latestPropVer,
                    isLatestProposalAccepted = r.latestAccepted,
                    moneySummary = BookingProjection.loadMoneySummary(conn, r.bookingId),
                    refundObligation = ChangeProjection.loadRefundObligationByChangeRequest(conn, r.id),
                    myPermissions = perms,
                    createdAt = r.createdAt,
                )
            }
            StaffChangeRequestsResponse(clock.instant().toString(), items)
        }
    }

    fun getStaffChangeRequestDetail(authSubject: String, changeRequestIdRaw: String?): StaffChangeRequestDetailDto {
        val changeRequestId = ChangeProjection.parseUuid(changeRequestIdRaw, "changeRequestId")
        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = ChangeProjection.findActiveUserId(conn, authSubject)
            val meta = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)
                ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
            val assignment = authorizationPolicy.requireStaffScope(conn, userId, tripId = meta.tripId).first()
            ChangeProjection.buildStaffDetail(conn, changeRequestId, assignment.permissions.toDto(), clock)
        }
    }

    fun createProposal(
        authSubject: String,
        changeRequestIdRaw: String?,
        key: UUID,
        request: CreateChangeProposalRequest,
    ): StaffChangeRequestDetailDto {
        val changeRequestId = ChangeProjection.parseUuid(changeRequestIdRaw, "changeRequestId")
        val terms = request.terms.trim()
        val replacementBookingId = request.replacementBookingId?.trim()?.takeIf { it.isNotEmpty() }?.let {
            ChangeProjection.parseUuid(it, "replacementBookingId")
        }
        val replacementQuoteId = request.replacementQuoteId?.trim()?.takeIf { it.isNotEmpty() }?.let {
            ChangeProjection.parseUuid(it, "replacementQuoteId")
        }
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) fields["expectedRowVersion"] = "Phiên bản phải lớn hơn 0."
        if (request.cancellationFeeVnd < 0L) fields["cancellationFeeVnd"] = "Phí hủy/đổi không được âm."
        if (terms.length !in 5..1000) fields["terms"] = "Điều khoản phương án phải từ 5–1000 ký tự."
        if ((replacementBookingId == null) != (replacementQuoteId == null)) {
            fields["replacementBookingId"] = "Phải truyền đủ cặp replacementBookingId và replacementQuoteId."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin phương án.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) {
            ChangeProjection.findActiveUserId(it, authSubject)
        }
        val normalizedPayload = buildJsonObject {
            put("changeRequestId", changeRequestId.toString())
            put(
                "body",
                json.encodeToJsonElement(
                    request.copy(
                        terms = terms,
                        replacementBookingId = replacementBookingId?.toString(),
                        replacementQuoteId = replacementQuoteId?.toString(),
                    )
                ),
            )
        }

        val element = operations.execute(
            actor = actorId,
            type = "CREATE_CHANGE_PROPOSAL",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val meta = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                authorizationPolicy.requireStaffScope(conn, actorId, tripId = meta.tripId, requiredPermission = StaffPermission.PROCESS_CHANGES)
            },
            business = { ctx ->
                val conn = ctx.connection
                val meta = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                conn.prepareStatement("SELECT 1 FROM change_requests WHERE id = ? FOR UPDATE").use { stmt ->
                    stmt.setObject(1, changeRequestId)
                    stmt.executeQuery().use { check(it.next()) }
                }
                val assignment = authorizationPolicy.requireStaffScope(
                    conn, actorId, tripId = meta.tripId, requiredPermission = StaffPermission.PROCESS_CHANGES
                ).first()

                val fresh = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)!!
                if (fresh.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Đề nghị vừa được cập nhật. Vui lòng tải lại.", 409)
                }
                if (fresh.status !in setOf("PENDING", "WAITING_CUSTOMER")) {
                    throw ApiException("CHANGE_REQUEST_NOT_ACTIONABLE", "Đề nghị hiện không cho phép lập phương án mới.", 409)
                }
                if (fresh.kind == "OPERATOR_CANCEL" && request.cancellationFeeVnd > 0L) {
                    throw ApiException(
                        "VALIDATION_ERROR",
                        "Chuyến bị nhà xe hủy áp dụng chính sách hoàn 100%, không được thu phí hủy.",
                        422,
                        mapOf("cancellationFeeVnd" to "Phải bằng 0 đối với OPERATOR_CANCEL."),
                    )
                }

                val (_, oldNetFunds) = ChangeProjection.loadBookingDueAndNetFunds(conn, fresh.bookingId)
                val reserved = ChangeProjection.loadReservedOpenRefunds(conn, fresh.bookingId)
                val availableAfterFee = maxOf(oldNetFunds - request.cancellationFeeVnd - reserved, 0L)

                val refundEstimateVnd: Long
                if (fresh.kind == "CHANGE") {
                    if (replacementBookingId == null || replacementQuoteId == null) {
                        throw ApiException("REPLACEMENT_BOOKING_INVALID", "Phương án đổi chuyến bắt buộc chọn đơn và báo giá thay thế.", 409)
                    }
                    val rep = ChangeProjection.validateReplacementEligibility(
                        conn = conn,
                        oldOwnerId = fresh.ownerId,
                        oldOperatorId = fresh.operatorId,
                        oldBookingId = fresh.bookingId,
                        replacementBookingId = replacementBookingId,
                        replacementQuoteId = replacementQuoteId,
                    )
                    val (_, newNetFunds) = ChangeProjection.loadBookingDueAndNetFunds(conn, replacementBookingId)
                    val newRemaining = maxOf(rep.quoteTotalVnd - newNetFunds, 0L)
                    val transferAmount = minOf(availableAfterFee, newRemaining)
                    refundEstimateVnd = maxOf(availableAfterFee - transferAmount, 0L)
                } else {
                    if (replacementBookingId != null || replacementQuoteId != null) {
                        throw ApiException("VALIDATION_ERROR", "Phương án hủy không nhận đơn thay thế.", 422, mapOf("replacementBookingId" to "Phải để trống cho CANCEL."))
                    }
                    refundEstimateVnd = maxOf(oldNetFunds - request.cancellationFeeVnd - reserved, 0L)
                }

                val nextVer = conn.prepareStatement(
                    "SELECT COALESCE(MAX(version_no), 0) + 1 FROM change_proposals WHERE change_request_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, changeRequestId)
                    stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
                }

                val proposalId = UUID.randomUUID()
                conn.prepareStatement(
                    """
                    INSERT INTO change_proposals(
                        id, change_request_id, version_no, replacement_booking_id, replacement_quote_id,
                        cancellation_fee_vnd, refund_estimate_vnd, terms, created_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, proposalId)
                    stmt.setObject(2, changeRequestId)
                    stmt.setInt(3, nextVer)
                    if (replacementBookingId == null) stmt.setNull(4, Types.OTHER) else stmt.setObject(4, replacementBookingId)
                    if (replacementQuoteId == null) stmt.setNull(5, Types.OTHER) else stmt.setObject(5, replacementQuoteId)
                    stmt.setLong(6, request.cancellationFeeVnd)
                    stmt.setLong(7, refundEstimateVnd)
                    stmt.setString(8, terms)
                    stmt.setObject(9, actorId)
                    stmt.executeUpdate()
                }
                conn.prepareStatement(
                    "UPDATE change_requests SET status = 'WAITING_CUSTOMER', row_version = row_version + 1 WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, changeRequestId)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "CREATE_CHANGE_PROPOSAL",
                    entityType = "change_proposals",
                    entity = proposalId,
                    after = buildJsonObject {
                        put("changeRequestId", changeRequestId.toString())
                        put("versionNo", nextVer)
                        put("cancellationFeeVnd", request.cancellationFeeVnd)
                        put("refundEstimateVnd", refundEstimateVnd)
                    },
                )
                json.encodeToJsonElement(ChangeProjection.buildStaffDetail(conn, changeRequestId, assignment.permissions.toDto(), clock))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    fun rejectChangeRequest(
        authSubject: String,
        changeRequestIdRaw: String?,
        key: UUID,
        request: RejectChangeRequestBody,
    ): StaffChangeRequestDetailDto {
        val changeRequestId = ChangeProjection.parseUuid(changeRequestIdRaw, "changeRequestId")
        val reason = request.reason.trim()
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) fields["expectedRowVersion"] = "Phiên bản phải lớn hơn 0."
        if (reason.length !in 5..300) fields["reason"] = "Lý do từ chối phải từ 5–300 ký tự."
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin từ chối.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) {
            ChangeProjection.findActiveUserId(it, authSubject)
        }
        val normalizedPayload = buildJsonObject {
            put("changeRequestId", changeRequestId.toString())
            put("body", json.encodeToJsonElement(request.copy(reason = reason)))
        }

        val element = operations.execute(
            actor = actorId,
            type = "REJECT_CHANGE_REQUEST",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val meta = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                authorizationPolicy.requireStaffScope(conn, actorId, tripId = meta.tripId, requiredPermission = StaffPermission.PROCESS_CHANGES)
            },
            business = { ctx ->
                val conn = ctx.connection
                val meta = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                conn.prepareStatement("SELECT 1 FROM change_requests WHERE id = ? FOR UPDATE").use { stmt ->
                    stmt.setObject(1, changeRequestId)
                    stmt.executeQuery().use { check(it.next()) }
                }
                val assignment = authorizationPolicy.requireStaffScope(
                    conn, actorId, tripId = meta.tripId, requiredPermission = StaffPermission.PROCESS_CHANGES
                ).first()

                val fresh = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)!!
                if (fresh.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Đề nghị vừa được cập nhật. Vui lòng tải lại.", 409)
                }
                if (fresh.status !in setOf("PENDING", "WAITING_CUSTOMER")) {
                    throw ApiException("CHANGE_REQUEST_NOT_ACTIONABLE", "Đề nghị hiện không ở trạng thái có thể từ chối.", 409)
                }

                conn.prepareStatement(
                    "UPDATE change_requests SET status = 'REJECTED', resolved_by = ?, resolved_at = CURRENT_TIMESTAMP, row_version = row_version + 1 WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, actorId)
                    stmt.setObject(2, changeRequestId)
                    stmt.executeUpdate()
                }
                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "REJECT_CHANGE_REQUEST",
                    entityType = "change_requests",
                    entity = changeRequestId,
                    after = buildJsonObject {
                        put("status", "REJECTED")
                        put("reason", reason)
                    },
                )
                json.encodeToJsonElement(ChangeProjection.buildStaffDetail(conn, changeRequestId, assignment.permissions.toDto(), clock))
            },
        )
        return json.decodeFromJsonElement(element)
    }
}
