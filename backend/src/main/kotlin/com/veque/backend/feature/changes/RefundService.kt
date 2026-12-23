package com.veque.backend.feature.changes

import com.veque.backend.core.audit.AuditWriter
import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.auth.StaffPermission
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.operation.ApiException
import com.veque.backend.core.operation.OperationService
import com.veque.backend.feature.auth.toDto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.sql.Connection
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID

/**
 * Manual refund recording service (N10, SD15, AT11).
 * Never releases seats; deducts from positive receipt balances using kind='REFUND' postings.
 */
class RefundService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val validStatuses = setOf("OPEN", "CLOSED", "VOID")
    private val validMethods = setOf("BANK_TRANSFER", "CASH")

    fun listRefundObligations(
        authSubject: String,
        tripIdRaw: String?,
        statusRaw: String?,
    ): StaffRefundObligationsResponse {
        val tripIdFilter = tripIdRaw?.trim()?.takeIf { it.isNotEmpty() }?.let { ChangeProjection.parseUuid(it, "tripId") }
        val statusFilter = statusRaw?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        if (statusFilter != null && statusFilter !in validStatuses) {
            throw ApiException("VALIDATION_ERROR", "Trạng thái hoàn tiền không hợp lệ.", 422, mapOf("status" to "Chỉ chấp nhận OPEN, CLOSED, VOID."))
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
                return@run StaffRefundObligationsResponse(clock.instant().toString(), emptyList())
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
            if (statusFilter != null) { where += "ro.status = ?"; params.add(statusFilter) }

            val rows = mutableListOf<Triple<UUID, UUID, UUID>>() // obligationId, operatorId, tripId
            conn.prepareStatement(
                """
                SELECT ro.id, t.operator_id, b.trip_id
                FROM refund_obligations ro
                JOIN bookings b ON b.id = ro.booking_id
                JOIN trips t ON t.id = b.trip_id
                WHERE ${where.joinToString(" AND ")}
                ORDER BY ro.created_at DESC
                """.trimIndent()
            ).use { stmt ->
                params.forEachIndexed { idx, p -> stmt.setObject(idx + 1, p) }
                stmt.executeQuery().use { row ->
                    while (row.next()) {
                        rows += Triple(
                            row.getObject("id", UUID::class.java),
                            row.getObject("operator_id", UUID::class.java),
                            row.getObject("trip_id", UUID::class.java),
                        )
                    }
                }
            }

            val items = rows.map { (obId, opId, tripId) ->
                val perms = assignments.first { a ->
                    a.operatorId == opId && (a.scope == "ALL_TRIPS" || tripId in a.assignedTripIds)
                }.permissions.toDto()
                ChangeProjection.buildStaffRefundItem(conn, obId, perms)
            }
            StaffRefundObligationsResponse(clock.instant().toString(), items)
        }
    }

    fun recordRefundPayment(
        authSubject: String,
        obligationIdRaw: String?,
        key: UUID,
        request: RecordRefundPaymentRequest,
    ): StaffRefundObligationItemDto {
        val obligationId = ChangeProjection.parseUuid(obligationIdRaw, "obligationId")
        val method = request.method.trim().uppercase()
        val refNormalized = ChangeProjection.normalizeReference(request.referenceText)
        val recipientName = request.recipientName.trim()
        val recipientAccount = request.recipientAccount?.trim()?.takeIf { it.isNotEmpty() }
        val fields = linkedMapOf<String, String>()
        if (request.amountVnd <= 0L) fields["amountVnd"] = "Số tiền hoàn phải lớn hơn 0."
        if (method !in validMethods) fields["method"] = "Chỉ chấp nhận BANK_TRANSFER hoặc CASH."
        if (refNormalized.length !in 2..120) fields["referenceText"] = "Mã tham chiếu hoàn tiền phải từ 2–120 ký tự."
        if (recipientName.length !in 2..120) fields["recipientName"] = "Tên người nhận hoàn tiền phải từ 2–120 ký tự."
        val paidAt = try {
            Instant.parse(request.paidAt.trim())
        } catch (_: DateTimeParseException) {
            fields["paidAt"] = "Thời điểm hoàn tiền phải theo định dạng ISO-8601 UTC."
            null
        }
        if (fields.isNotEmpty() || paidAt == null) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin phiếu hoàn tiền.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) {
            ChangeProjection.findActiveUserId(it, authSubject)
        }
        val normalizedPayload = buildJsonObject {
            put("obligationId", obligationId.toString())
            put(
                "body",
                json.encodeToJsonElement(
                    request.copy(
                        method = method,
                        referenceText = refNormalized,
                        recipientName = recipientName,
                        recipientAccount = recipientAccount,
                    )
                ),
            )
        }

        val element = operations.execute(
            actor = actorId,
            type = "RECORD_REFUND_PAYMENT",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val target = findObligationTarget(conn, obligationId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy nghĩa vụ hoàn tiền.", 404)
                authorizationPolicy.requireStaffScope(conn, actorId, tripId = target.tripId, requiredPermission = StaffPermission.REFUND)
            },
            business = { ctx ->
                val conn = ctx.connection
                val target = findObligationTarget(conn, obligationId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy nghĩa vụ hoàn tiền.", 404)

                // Lock obligation -> booking -> positive receipts in deterministic order
                val obRow = conn.prepareStatement(
                    "SELECT status, authorized_vnd FROM refund_obligations WHERE id = ? FOR UPDATE"
                ).use { stmt ->
                    stmt.setObject(1, obligationId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy nghĩa vụ hoàn tiền.", 404)
                        row.getString("status") to row.getLong("authorized_vnd")
                    }
                }
                val receiptIds = ChangeProjection.loadPositiveReceiptBalances(conn, target.bookingId).map { it.first }
                ctx.locks.acquire(bookings = listOf(target.bookingId), receipts = receiptIds)

                val assignment = authorizationPolicy.requireStaffScope(
                    conn, actorId, tripId = target.tripId, requiredPermission = StaffPermission.REFUND
                ).first()

                if (obRow.first != "OPEN") {
                    throw ApiException("REFUND_EXCEEDS_OBLIGATION", "Nghĩa vụ hoàn tiền không còn ở trạng thái OPEN (${obRow.first}).", 409)
                }
                val refundedSoFar = conn.prepareStatement(
                    "SELECT COALESCE(SUM(amount_vnd), 0)::bigint FROM refund_payments WHERE obligation_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, obligationId)
                    stmt.executeQuery().use { row -> row.next(); row.getLong(1) }
                }
                val remaining = maxOf(obRow.second - refundedSoFar, 0L)
                if (request.amountVnd > remaining) {
                    throw ApiException(
                        "REFUND_EXCEEDS_OBLIGATION",
                        "Số tiền hoàn (${request.amountVnd} đ) vượt quá phần còn phải hoàn ($remaining đ).",
                        409,
                    )
                }

                // Check total positive receipt balance before inserting refund payment
                val positiveReceipts = ChangeProjection.loadPositiveReceiptBalances(conn, target.bookingId)
                val totalPositive = positiveReceipts.sumOf { it.second }
                if (totalPositive < request.amountVnd) {
                    throw ApiException(
                        "INSUFFICIENT_RECEIPT_BALANCE",
                        "Số dư nguồn biên nhận trên đơn ($totalPositive đ) không đủ để hoàn ${request.amountVnd} đ.",
                        409,
                    )
                }

                val refundPaymentId = UUID.randomUUID()
                val recipientSnapshot = buildJsonObject {
                    put("recipientName", recipientName)
                    if (recipientAccount != null) put("recipientAccount", recipientAccount)
                }
                try {
                    conn.prepareStatement(
                        """
                        INSERT INTO refund_payments(
                            id, obligation_id, operator_id, amount_vnd, method,
                            dedupe_reference, recipient_snapshot, paid_at, confirmed_by
                        ) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, refundPaymentId)
                        stmt.setObject(2, obligationId)
                        stmt.setObject(3, assignment.operatorId)
                        stmt.setLong(4, request.amountVnd)
                        stmt.setString(5, method)
                        stmt.setString(6, refNormalized)
                        stmt.setString(7, recipientSnapshot.toString())
                        stmt.setTimestamp(8, Timestamp.from(paidAt))
                        stmt.setObject(9, actorId)
                        stmt.executeUpdate()
                    }
                } catch (ex: SQLException) {
                    if (ex.sqlState == "23505") {
                        throw ApiException(
                            "DUPLICATE_REFUND_REFERENCE",
                            "Mã tham chiếu hoàn tiền '$refNormalized' đã tồn tại cho phương thức $method của nhà xe.",
                            409,
                        )
                    }
                    throw ex
                }

                var left = request.amountVnd
                for ((receiptId, balance) in positiveReceipts) {
                    if (left <= 0L) break
                    val part = minOf(balance, left)
                    conn.prepareStatement(
                        """
                        INSERT INTO fund_postings(id, receipt_id, booking_id, delta_vnd, kind, refund_payment_id, created_by)
                        VALUES (?, ?, ?, ?, 'REFUND', ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, receiptId)
                        stmt.setObject(3, target.bookingId)
                        stmt.setLong(4, -part)
                        stmt.setObject(5, refundPaymentId)
                        stmt.setObject(6, actorId)
                        stmt.executeUpdate()
                    }
                    left -= part
                }

                val newRemaining = remaining - request.amountVnd
                if (newRemaining == 0L) {
                    conn.prepareStatement(
                        "UPDATE refund_obligations SET status = 'CLOSED', row_version = row_version + 1 WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, obligationId)
                        stmt.executeUpdate()
                    }
                } else {
                    conn.prepareStatement(
                        "UPDATE refund_obligations SET row_version = row_version + 1 WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, obligationId)
                        stmt.executeUpdate()
                    }
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "RECORD_REFUND_PAYMENT",
                    entityType = "refund_payments",
                    entity = refundPaymentId,
                    after = buildJsonObject {
                        put("obligationId", obligationId.toString())
                        put("amountVnd", request.amountVnd)
                        put("method", method)
                        put("newStatus", if (newRemaining == 0L) "CLOSED" else "OPEN")
                    },
                )
                json.encodeToJsonElement(ChangeProjection.buildStaffRefundItem(conn, obligationId, assignment.permissions.toDto()))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    private fun findObligationTarget(conn: Connection, obligationId: UUID): ObligationTarget? =
        conn.prepareStatement(
            """
            SELECT ro.booking_id, b.trip_id
            FROM refund_obligations ro
            JOIN bookings b ON b.id = ro.booking_id
            WHERE ro.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, obligationId)
            stmt.executeQuery().use { row ->
                if (!row.next()) null
                else ObligationTarget(row.getObject("booking_id", UUID::class.java), row.getObject("trip_id", UUID::class.java))
            }
        }

    private data class ObligationTarget(val bookingId: UUID, val tripId: UUID)
}
