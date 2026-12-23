package com.veque.backend.feature.payments

import com.veque.backend.core.audit.AuditWriter
import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.auth.StaffPermission
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.operation.ApiException
import com.veque.backend.core.operation.OperationService
import com.veque.backend.feature.auth.toDto
import com.veque.backend.feature.bookings.BookingProjection
import com.veque.backend.feature.changes.ChangeProjection
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.sql.Connection
import java.sql.SQLException
import java.sql.Timestamp
import java.sql.Types
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID

class PaymentService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val validClaimStatuses = setOf("PENDING", "NEEDS_REVIEW", "MATCHED", "REJECTED")
    private val validReceiptMethods = setOf("BANK_TRANSFER", "CASH")
    private val validReviewDecisions = setOf("NEEDS_REVIEW", "REJECTED")

    fun getCustomerBookingPayments(authSubject: String, bookingIdRaw: String?): BookingPaymentsDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = findActiveUserId(conn, authSubject)
            authorizationPolicy.requireCustomerOwner(conn, userId, bookingId)
            loadBookingPaymentsDto(conn, bookingId)
        }
    }

    fun createPaymentClaim(
        authSubject: String,
        bookingIdRaw: String?,
        key: UUID,
        request: CreatePaymentClaimRequest,
    ): BookingPaymentsDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        val fields = linkedMapOf<String, String>()
        if (request.claimedVnd <= 0L) {
            fields["claimedVnd"] = "Số tiền khai báo phải lớn hơn 0."
        }
        val ref = request.referenceText.trim()
        if (ref.length !in 2..120) {
            fields["referenceText"] = "Mã tham chiếu giao dịch phải từ 2–120 ký tự."
        }
        val paidAt = try {
            Instant.parse(request.claimedPaidAt.trim())
        } catch (_: DateTimeParseException) {
            fields["claimedPaidAt"] = "Thời điểm chuyển tiền phải theo định dạng ISO-8601 UTC."
            null
        }
        if (paidAt != null && paidAt.isAfter(clock.instant().plus(Duration.ofMinutes(10)))) {
            fields["claimedPaidAt"] = "Thời điểm chuyển tiền không được vượt quá hiện tại."
        }
        if (fields.isNotEmpty() || paidAt == null) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin khai báo chuyển tiền.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val normalizedPayload = json.encodeToJsonElement(request.copy(referenceText = ref))

        val element = operations.execute(
            actor = actorId,
            type = "CREATE_PAYMENT_CLAIM",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                authorizationPolicy.requireCustomerOwner(conn, actorId, bookingId)
            },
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
                        "QUOTE_NOT_ACCEPTED",
                        "Cần đồng ý báo giá hiện hành trước khi khai báo đã chuyển tiền.",
                        409,
                    )
                }
                val quoteId = header.currentQuoteId
                    ?: throw ApiException("QUOTE_NOT_ACCEPTED", "Đơn chưa có báo giá đã đồng ý.", 409)
                val accepted = conn.prepareStatement(
                    "SELECT 1 FROM quote_acceptances WHERE quote_id = ? AND accepted_by = ?"
                ).use { stmt ->
                    stmt.setObject(1, quoteId)
                    stmt.setObject(2, actorId)
                    stmt.executeQuery().use { it.next() }
                }
                if (!accepted) {
                    throw ApiException("QUOTE_NOT_ACCEPTED", "Cần đồng ý báo giá hiện hành trước khi khai báo chuyển tiền.", 409)
                }

                val allowBank = conn.prepareStatement(
                    """
                    SELECT tp.allow_bank_transfer
                    FROM booking_revisions br
                    JOIN trip_policies tp ON tp.id = br.policy_id
                    WHERE br.id = ?
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, header.currentRevisionId)
                    stmt.executeQuery().use { row ->
                        if (row.next()) row.getBoolean("allow_bank_transfer") else false
                    }
                }
                if (!allowBank) {
                    throw ApiException(
                        "BANK_TRANSFER_NOT_ALLOWED",
                        "Chính sách chuyến này không áp dụng chuyển khoản ngân hàng.",
                        409,
                    )
                }

                val claimId = UUID.randomUUID()
                conn.prepareStatement(
                    """
                    INSERT INTO payment_claims(id, booking_id, claimed_by, claimed_vnd, claimed_paid_at, reference_text, status)
                    VALUES (?, ?, ?, ?, ?, ?, 'PENDING')
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, claimId)
                    stmt.setObject(2, bookingId)
                    stmt.setObject(3, actorId)
                    stmt.setLong(4, request.claimedVnd)
                    stmt.setTimestamp(5, Timestamp.from(paidAt))
                    stmt.setString(6, ref)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "CREATE_PAYMENT_CLAIM",
                    entityType = "payment_claims",
                    entity = claimId,
                    after = buildJsonObject {
                        put("bookingId", bookingId.toString())
                        put("claimedVnd", request.claimedVnd)
                        put("status", "PENDING")
                    },
                )

                json.encodeToJsonElement(loadBookingPaymentsDto(conn, bookingId))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    fun listStaffPaymentClaims(
        authSubject: String,
        tripIdRaw: String?,
        statusRaw: String?,
        bookingIdRaw: String?,
    ): StaffPaymentClaimsResponse {
        val tripIdFilter = tripIdRaw?.trim()?.takeIf { it.isNotEmpty() }?.let { parseUuid(it, "tripId") }
        val bookingIdFilter = bookingIdRaw?.trim()?.takeIf { it.isNotEmpty() }?.let { parseUuid(it, "bookingId") }
        val statusFilter = statusRaw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        if (statusFilter != null && statusFilter !in validClaimStatuses) {
            throw ApiException("VALIDATION_ERROR", "Trạng thái khai báo không hợp lệ.", 422, mapOf("status" to "Chỉ chấp nhận PENDING, NEEDS_REVIEW, MATCHED, REJECTED."))
        }

        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = findActiveUserId(conn, authSubject)
            val effectiveTripFilter = tripIdFilter ?: bookingIdFilter?.let { bid ->
                findBookingTripId(conn, bid) ?: return@run StaffPaymentClaimsResponse(clock.instant().toString(), emptyList())
            }
            val assignments = if (effectiveTripFilter != null) {
                authorizationPolicy.requireStaffScope(conn, userId, tripId = effectiveTripFilter)
            } else {
                authorizationPolicy.requireStaffScope(conn, userId)
            }

            val allTripsOpIds = assignments.filter { it.scope == "ALL_TRIPS" }.map { it.operatorId }.toSet()
            val assignedTripIds = assignments.filter { it.scope == "ASSIGNED_TRIPS" }.flatMap { it.assignedTripIds }.toSet()
            if (allTripsOpIds.isEmpty() && assignedTripIds.isEmpty()) {
                return@run StaffPaymentClaimsResponse(clock.instant().toString(), emptyList())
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

            val whereParts = mutableListOf("(${scopeClauses.joinToString(" OR ")})")
            if (tripIdFilter != null) {
                whereParts += "b.trip_id = ?"
                params.add(tripIdFilter)
            }
            if (bookingIdFilter != null) {
                whereParts += "b.id = ?"
                params.add(bookingIdFilter)
            }
            if (statusFilter != null) {
                whereParts += "pc.status = ?"
                params.add(statusFilter)
            }

            val rows = mutableListOf<Pair<UUID, StaffPaymentClaimItemBase>>()
            conn.prepareStatement(
                """
                SELECT pc.id AS claim_id, pc.booking_id, b.code AS booking_code, b.status AS booking_status,
                       b.trip_id, t.operator_id, t.code AS trip_code,
                       lo.name AS origin_name, ld.name AS destination_name, t.departure_at,
                       br.contact_name, br.contact_phone,
                       pc.claimed_vnd, pc.claimed_paid_at, pc.reference_text, pc.status, pc.review_note, pc.created_at,
                       q.prepay_vnd
                FROM payment_claims pc
                JOIN bookings b ON b.id = pc.booking_id
                JOIN trips t ON t.id = b.trip_id
                JOIN routes r ON r.id = t.route_id
                JOIN locations lo ON lo.id = r.origin_id
                JOIN locations ld ON ld.id = r.destination_id
                LEFT JOIN booking_revisions br ON br.id = b.current_revision_id
                LEFT JOIN quotes q ON q.id = b.current_quote_id
                WHERE ${whereParts.joinToString(" AND ")}
                ORDER BY pc.created_at DESC
                """.trimIndent()
            ).use { stmt ->
                params.forEachIndexed { idx, p -> stmt.setObject(idx + 1, p) }
                stmt.executeQuery().use { row ->
                    while (row.next()) {
                        val opId = row.getObject("operator_id", UUID::class.java)
                        val prepayObj = row.getObject("prepay_vnd")
                        rows += opId to StaffPaymentClaimItemBase(
                            claimId = row.getObject("claim_id", UUID::class.java).toString(),
                            bookingId = row.getObject("booking_id", UUID::class.java),
                            bookingCode = row.getString("booking_code"),
                            bookingStatus = row.getString("booking_status"),
                            tripId = row.getObject("trip_id", UUID::class.java).toString(),
                            tripCode = row.getString("trip_code"),
                            originName = row.getString("origin_name"),
                            destinationName = row.getString("destination_name"),
                            departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                            contactName = row.getString("contact_name").orEmpty(),
                            contactPhone = row.getString("contact_phone").orEmpty(),
                            claimedVnd = row.getLong("claimed_vnd"),
                            claimedPaidAt = row.getTimestamp("claimed_paid_at").toInstant().toString(),
                            referenceText = row.getString("reference_text"),
                            status = row.getString("status"),
                            reviewNote = row.getString("review_note"),
                            createdAt = row.getTimestamp("created_at").toInstant().toString(),
                            prepayVnd = (prepayObj as? Number)?.toLong(),
                        )
                    }
                }
            }

            val permByOp = assignments.associate { it.operatorId to it.permissions.toDto() }
            val items = rows.mapNotNull { (opId, b) ->
                val perm = permByOp[opId] ?: return@mapNotNull null
                StaffPaymentClaimItemDto(
                    claimId = b.claimId,
                    bookingId = b.bookingId.toString(),
                    bookingCode = b.bookingCode,
                    bookingStatus = b.bookingStatus,
                    tripId = b.tripId,
                    tripCode = b.tripCode,
                    originName = b.originName,
                    destinationName = b.destinationName,
                    departureAt = b.departureAt,
                    contactName = b.contactName,
                    contactPhone = b.contactPhone,
                    claimedVnd = b.claimedVnd,
                    claimedPaidAt = b.claimedPaidAt,
                    referenceText = b.referenceText,
                    status = b.status,
                    reviewNote = b.reviewNote,
                    createdAt = b.createdAt,
                    prepayVnd = b.prepayVnd,
                    moneySummary = BookingProjection.loadMoneySummary(conn, b.bookingId),
                    myPermissions = perm,
                )
            }
            StaffPaymentClaimsResponse(fetchedAt = clock.instant().toString(), items = items)
        }
    }

    fun recordPaymentReceipt(
        authSubject: String,
        bookingIdRaw: String?,
        key: UUID,
        request: RecordPaymentReceiptRequest,
    ): StaffBookingDetailDto {
        val bookingId = parseUuid(bookingIdRaw, "bookingId")
        val claimId = request.claimId?.takeIf { it.isNotBlank() }?.let { parseUuid(it, "claimId") }
        val method = request.method.trim().uppercase()
        val refNormalized = normalizeReference(request.referenceText)
        val fields = linkedMapOf<String, String>()

        if (request.amountVnd <= 0L) {
            fields["amountVnd"] = "Số tiền thực nhận phải lớn hơn 0."
        }
        if (method !in validReceiptMethods) {
            fields["method"] = "Phương thức thu phải là BANK_TRANSFER hoặc CASH."
        }
        if (refNormalized.length !in 2..120) {
            fields["referenceText"] = "Mã tham chiếu đối chiếu phải từ 2–120 ký tự."
        }
        val receivedAt = try {
            Instant.parse(request.receivedAt.trim())
        } catch (_: DateTimeParseException) {
            fields["receivedAt"] = "Thời điểm thực nhận phải theo định dạng ISO-8601 UTC."
            null
        }
        if (fields.isNotEmpty() || receivedAt == null) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin phiếu thu.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val normalizedPayload = json.encodeToJsonElement(
            request.copy(
                claimId = claimId?.toString(),
                method = method,
                referenceText = refNormalized,
            )
        )

        val element = operations.execute(
            actor = actorId,
            type = "RECORD_PAYMENT_RECEIPT",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val tripId = findBookingTripId(conn, bookingId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.RECEIVE_MONEY,
                )
            },
            business = { ctx ->
                val conn = ctx.connection
                val tripId = findBookingTripId(conn, bookingId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                ctx.locks.acquire(trips = listOf(tripId), bookings = listOf(bookingId))
                val assignment = authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.RECEIVE_MONEY,
                ).first()

                // Verify claim if matching a customer declaration
                if (claimId != null) {
                    conn.prepareStatement(
                        "SELECT booking_id, status FROM payment_claims WHERE id = ? FOR UPDATE"
                    ).use { stmt ->
                        stmt.setObject(1, claimId)
                        stmt.executeQuery().use { row ->
                            if (!row.next()) {
                                throw ApiException("NOT_FOUND", "Không tìm thấy khai báo chuyển tiền.", 404)
                            }
                            if (row.getObject("booking_id", UUID::class.java) != bookingId) {
                                throw ApiException("VALIDATION_ERROR", "Khai báo không thuộc đơn đặt chỗ này.", 422, mapOf("claimId" to "Không khớp đơn đặt chỗ."))
                            }
                            when (row.getString("status")) {
                                "MATCHED" -> throw ApiException("CLAIM_ALREADY_MATCHED", "Khai báo này đã được đối soát trước đó.", 409)
                                "REJECTED" -> throw ApiException("CLAIM_NOT_REVIEWABLE", "Khai báo đã bị từ chối không thể đối soát trực tiếp.", 409)
                            }
                        }
                    }
                }

                val receiptId = UUID.randomUUID()
                try {
                    conn.prepareStatement(
                        """
                        INSERT INTO payment_receipts(
                            id, operator_id, original_booking_id, claim_id, amount_vnd,
                            method, dedupe_reference, received_at, confirmed_by
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, receiptId)
                        stmt.setObject(2, assignment.operatorId)
                        stmt.setObject(3, bookingId)
                        if (claimId == null) stmt.setNull(4, Types.OTHER) else stmt.setObject(4, claimId)
                        stmt.setLong(5, request.amountVnd)
                        stmt.setString(6, method)
                        stmt.setString(7, refNormalized)
                        stmt.setTimestamp(8, Timestamp.from(receivedAt))
                        stmt.setObject(9, actorId)
                        stmt.executeUpdate()
                    }
                } catch (ex: SQLException) {
                    if (ex.sqlState == "23505") {
                        val isClaimDup = ex.message?.contains("claim_id", ignoreCase = true) == true
                        if (isClaimDup) {
                            throw ApiException("CLAIM_ALREADY_MATCHED", "Khai báo này đã được ghi nhận phiếu thu trước đó.", 409)
                        }
                        throw ApiException(
                            "DUPLICATE_PAYMENT_REFERENCE",
                            "Mã tham chiếu '$refNormalized' đã tồn tại cho phương thức $method của nhà xe.",
                            409,
                        )
                    }
                    throw ex
                }

                // Append exactly one positive ALLOCATE posting in the same transaction (uq_receipt_allocation).
                conn.prepareStatement(
                    """
                    INSERT INTO fund_postings(id, receipt_id, booking_id, delta_vnd, kind, created_by)
                    VALUES (?, ?, ?, ?, 'ALLOCATE', ?)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, UUID.randomUUID())
                    stmt.setObject(2, receiptId)
                    stmt.setObject(3, bookingId)
                    stmt.setLong(4, request.amountVnd)
                    stmt.setObject(5, actorId)
                    stmt.executeUpdate()
                }

                if (claimId != null) {
                    conn.prepareStatement(
                        "UPDATE payment_claims SET status = 'MATCHED' WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, claimId)
                        stmt.executeUpdate()
                    }
                }

                // Reconcile refund_obligations if a real late receipt is recorded on an already CANCELLED booking.
                // Never auto-creates refund_payments (BR09); ensures excess funds are always covered by an OPEN obligation.
                val bookingStatus = conn.prepareStatement("SELECT status FROM bookings WHERE id = ?").use { stmt ->
                    stmt.setObject(1, bookingId)
                    stmt.executeQuery().use { row -> if (row.next()) row.getString("status") else "" }
                }
                var reconciledObligationId: UUID? = null
                var reconciledAction: String? = null
                if (bookingStatus == "CANCELLED") {
                    val (currentDue, netFunds) = ChangeProjection.loadBookingDueAndNetFunds(conn, bookingId)
                    val allObligations = ChangeProjection.lockAndLoadRefundObligations(conn, bookingId)
                    val totalOpenRemaining = allObligations
                        .filter { it.status == "OPEN" }
                        .sumOf { maxOf(it.authorizedVnd - it.refundedVnd, 0L) }
                    val uncoveredExcess = maxOf(netFunds - currentDue - totalOpenRemaining, 0L)
                    if (uncoveredExcess > 0L) {
                        val openTarget = allObligations
                            .filter { it.status == "OPEN" }
                            .maxByOrNull { if (it.changeRequestId != null) 1 else 0 }
                        if (openTarget != null) {
                            val newAuthorizedVnd = openTarget.authorizedVnd + uncoveredExcess
                            conn.prepareStatement(
                                "UPDATE refund_obligations SET authorized_vnd = ?, row_version = row_version + 1 WHERE id = ?"
                            ).use { stmt ->
                                stmt.setLong(1, newAuthorizedVnd)
                                stmt.setObject(2, openTarget.id)
                                stmt.executeUpdate()
                            }
                            reconciledObligationId = openTarget.id
                            reconciledAction = "EXTENDED"
                            AuditWriter.write(
                                connection = conn,
                                actor = actorId,
                                operation = ctx.id,
                                action = "RECONCILE_REFUND_OBLIGATION",
                                entityType = "refund_obligations",
                                entity = openTarget.id,
                                before = buildJsonObject {
                                    put("authorizedVnd", openTarget.authorizedVnd)
                                    put("status", openTarget.status)
                                },
                                after = buildJsonObject {
                                    put("reconcileAction", "EXTENDED")
                                    put("authorizedVnd", newAuthorizedVnd)
                                    put("addedVnd", uncoveredExcess)
                                    put("receiptId", receiptId.toString())
                                    put("status", "OPEN")
                                },
                            )
                        } else {
                            val newObligationId = UUID.randomUUID()
                            conn.prepareStatement(
                                """
                                INSERT INTO refund_obligations(
                                    id, booking_id, change_request_id, authorized_vnd, reason, authorized_by, status, row_version
                                ) VALUES (?, ?, NULL, ?, ?, ?, 'OPEN', 1)
                                """.trimIndent()
                            ).use { stmt ->
                                stmt.setObject(1, newObligationId)
                                stmt.setObject(2, bookingId)
                                stmt.setLong(3, uncoveredExcess)
                                stmt.setString(4, "Khoản thu phát sinh sau khi hủy đơn (mã tham chiếu: $refNormalized).")
                                stmt.setObject(5, actorId)
                                stmt.executeUpdate()
                            }
                            reconciledObligationId = newObligationId
                            reconciledAction = "CREATED"
                            AuditWriter.write(
                                connection = conn,
                                actor = actorId,
                                operation = ctx.id,
                                action = "RECONCILE_REFUND_OBLIGATION",
                                entityType = "refund_obligations",
                                entity = newObligationId,
                                after = buildJsonObject {
                                    put("reconcileAction", "CREATED")
                                    put("bookingId", bookingId.toString())
                                    put("authorizedVnd", uncoveredExcess)
                                    put("receiptId", receiptId.toString())
                                    put("status", "OPEN")
                                },
                            )
                        }
                    }
                }

                // NOTE (SD10): Recording a payment NEVER auto-confirms seats or changes bookings.status.
                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "RECORD_PAYMENT_RECEIPT",
                    entityType = "payment_receipts",
                    entity = receiptId,
                    after = buildJsonObject {
                        put("bookingId", bookingId.toString())
                        put("amountVnd", request.amountVnd)
                        put("method", method)
                        if (claimId != null) put("claimId", claimId.toString())
                        if (reconciledObligationId != null) put("reconciledRefundObligationId", reconciledObligationId.toString())
                        if (reconciledAction != null) put("reconciledRefundAction", reconciledAction)
                    },
                )

                val detail = BookingProjection.buildStaffBookingDetail(conn, bookingId, tripId, assignment.permissions.toDto(), clock)
                json.encodeToJsonElement(detail)
            },
        )
        return json.decodeFromJsonElement(element)
    }

    fun reviewPaymentClaim(
        authSubject: String,
        claimIdRaw: String?,
        key: UUID,
        request: ReviewPaymentClaimRequest,
    ): StaffPaymentClaimItemDto {
        val claimId = parseUuid(claimIdRaw, "claimId")
        val decision = request.decision.trim().uppercase()
        val note = request.reviewNote.trim()
        val fields = linkedMapOf<String, String>()
        if (decision !in validReviewDecisions) {
            fields["decision"] = "Quyết định chỉ chấp nhận NEEDS_REVIEW hoặc REJECTED."
        }
        if (note.length !in 2..300) {
            fields["reviewNote"] = "Ghi chú phản hồi bắt buộc từ 2–300 ký tự."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra kết quả đối soát khai báo.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val normalizedPayload = json.encodeToJsonElement(request.copy(decision = decision, reviewNote = note))

        val element = operations.execute(
            actor = actorId,
            type = "REVIEW_PAYMENT_CLAIM",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val target = findClaimBookingAndTrip(conn, claimId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy khai báo chuyển tiền.", 404)
                authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = target.second,
                    requiredPermission = StaffPermission.RECEIVE_MONEY,
                )
            },
            business = { ctx ->
                val conn = ctx.connection
                val target = findClaimBookingAndTrip(conn, claimId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy khai báo chuyển tiền.", 404)
                val (bookingId, tripId) = target
                ctx.locks.acquire(bookings = listOf(bookingId))
                val assignment = authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.RECEIVE_MONEY,
                ).first()

                val curStatus = conn.prepareStatement(
                    "SELECT status FROM payment_claims WHERE id = ? FOR UPDATE"
                ).use { stmt ->
                    stmt.setObject(1, claimId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy khai báo chuyển tiền.", 404)
                        row.getString("status")
                    }
                }
                if (curStatus !in setOf("PENDING", "NEEDS_REVIEW")) {
                    throw ApiException("CLAIM_NOT_REVIEWABLE", "Không thể cập nhật khai báo đang ở trạng thái $curStatus.", 409)
                }

                conn.prepareStatement(
                    "UPDATE payment_claims SET status = ?, review_note = ? WHERE id = ?"
                ).use { stmt ->
                    stmt.setString(1, decision)
                    stmt.setString(2, note)
                    stmt.setObject(3, claimId)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "REVIEW_PAYMENT_CLAIM",
                    entityType = "payment_claims",
                    entity = claimId,
                    before = buildJsonObject { put("status", curStatus) },
                    after = buildJsonObject {
                        put("status", decision)
                        put("reviewNote", note)
                    },
                )

                val item = loadSingleStaffClaimItem(conn, claimId, assignment.permissions.toDto())
                json.encodeToJsonElement(item)
            },
        )
        return json.decodeFromJsonElement(element)
    }

    private fun loadBookingPaymentsDto(conn: Connection, bookingId: UUID): BookingPaymentsDto {
        val header = conn.prepareStatement(
            """
            SELECT b.code, b.status,
                   tp.allow_cash_on_board, tp.allow_bank_transfer, tp.prepay_required, tp.payee_snapshot,
                   q.prepay_vnd
            FROM bookings b
            JOIN booking_revisions br ON br.id = b.current_revision_id
            JOIN trip_policies tp ON tp.id = br.policy_id
            LEFT JOIN quotes q ON q.id = b.current_quote_id
            WHERE b.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                val payeeText = row.getString("payee_snapshot")
                val payeeObj = runCatching {
                    if (payeeText.isNullOrBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(payeeText).jsonObject
                }.getOrDefault(JsonObject(emptyMap()))
                val prepayObj = row.getObject("prepay_vnd")
                BookingPaymentsHeader(
                    code = row.getString("code"),
                    status = row.getString("status"),
                    allowCash = row.getBoolean("allow_cash_on_board"),
                    allowBank = row.getBoolean("allow_bank_transfer"),
                    prepayRequired = row.getBoolean("prepay_required"),
                    prepayVnd = (prepayObj as? Number)?.toLong(),
                    payeeSnapshot = payeeObj,
                )
            }
        }
        return BookingPaymentsDto(
            bookingId = bookingId.toString(),
            bookingCode = header.code,
            bookingStatus = header.status,
            allowCashOnBoard = header.allowCash,
            allowBankTransfer = header.allowBank,
            prepayRequired = header.prepayRequired,
            prepayVnd = header.prepayVnd,
            payeeSnapshot = header.payeeSnapshot,
            moneySummary = BookingProjection.loadMoneySummary(conn, bookingId),
            claims = BookingProjection.loadPaymentClaims(conn, bookingId),
            receipts = BookingProjection.loadPaymentReceipts(conn, bookingId),
            fetchedAt = clock.instant().toString(),
        )
    }

    private fun loadSingleStaffClaimItem(
        conn: Connection,
        claimId: UUID,
        perms: com.veque.backend.feature.auth.StaffPermissionsDto,
    ): StaffPaymentClaimItemDto {
        conn.prepareStatement(
            """
            SELECT pc.id AS claim_id, pc.booking_id, b.code AS booking_code, b.status AS booking_status,
                   b.trip_id, t.code AS trip_code, lo.name AS origin_name, ld.name AS destination_name, t.departure_at,
                   br.contact_name, br.contact_phone,
                   pc.claimed_vnd, pc.claimed_paid_at, pc.reference_text, pc.status, pc.review_note, pc.created_at,
                   q.prepay_vnd
            FROM payment_claims pc
            JOIN bookings b ON b.id = pc.booking_id
            JOIN trips t ON t.id = b.trip_id
            JOIN routes r ON r.id = t.route_id
            JOIN locations lo ON lo.id = r.origin_id
            JOIN locations ld ON ld.id = r.destination_id
            LEFT JOIN booking_revisions br ON br.id = b.current_revision_id
            LEFT JOIN quotes q ON q.id = b.current_quote_id
            WHERE pc.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, claimId)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy khai báo chuyển tiền.", 404)
                val bid = row.getObject("booking_id", UUID::class.java)
                val prepayObj = row.getObject("prepay_vnd")
                return StaffPaymentClaimItemDto(
                    claimId = row.getObject("claim_id", UUID::class.java).toString(),
                    bookingId = bid.toString(),
                    bookingCode = row.getString("booking_code"),
                    bookingStatus = row.getString("booking_status"),
                    tripId = row.getObject("trip_id", UUID::class.java).toString(),
                    tripCode = row.getString("trip_code"),
                    originName = row.getString("origin_name"),
                    destinationName = row.getString("destination_name"),
                    departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                    contactName = row.getString("contact_name").orEmpty(),
                    contactPhone = row.getString("contact_phone").orEmpty(),
                    claimedVnd = row.getLong("claimed_vnd"),
                    claimedPaidAt = row.getTimestamp("claimed_paid_at").toInstant().toString(),
                    referenceText = row.getString("reference_text"),
                    status = row.getString("status"),
                    reviewNote = row.getString("review_note"),
                    createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    prepayVnd = (prepayObj as? Number)?.toLong(),
                    moneySummary = BookingProjection.loadMoneySummary(conn, bid),
                    myPermissions = perms,
                )
            }
        }
    }

    private data class BookingPaymentsHeader(
        val code: String,
        val status: String,
        val allowCash: Boolean,
        val allowBank: Boolean,
        val prepayRequired: Boolean,
        val prepayVnd: Long?,
        val payeeSnapshot: JsonObject,
    )

    private data class StaffPaymentClaimItemBase(
        val claimId: String,
        val bookingId: UUID,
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
        val reviewNote: String?,
        val createdAt: String,
        val prepayVnd: Long?,
    )

    private fun findBookingTripId(conn: Connection, bookingId: UUID): UUID? =
        conn.prepareStatement("SELECT trip_id FROM bookings WHERE id = ?").use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row -> if (row.next()) row.getObject("trip_id", UUID::class.java) else null }
        }

    private fun findClaimBookingAndTrip(conn: Connection, claimId: UUID): Pair<UUID, UUID>? =
        conn.prepareStatement(
            """
            SELECT pc.booking_id, b.trip_id
            FROM payment_claims pc
            JOIN bookings b ON b.id = pc.booking_id
            WHERE pc.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, claimId)
            stmt.executeQuery().use { row ->
                if (row.next()) row.getObject("booking_id", UUID::class.java) to row.getObject("trip_id", UUID::class.java)
                else null
            }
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

    companion object {
        fun normalizeReference(raw: String): String =
            raw.trim().uppercase().replace(Regex("\\s+"), " ")
    }
}
