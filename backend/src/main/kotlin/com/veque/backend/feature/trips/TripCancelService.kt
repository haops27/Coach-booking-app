package com.veque.backend.feature.trips

import com.veque.backend.core.audit.AuditWriter
import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.auth.StaffPermission
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.operation.ApiException
import com.veque.backend.core.operation.OperationService
import com.veque.backend.feature.changes.ChangeProjection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.sql.Connection
import java.time.Clock
import java.util.UUID

/**
 * Operator trip cancellation service (N01, SD16, AT12).
 * Atomically cancels trip, withdraws open change_requests (preventing uq_open_change conflict),
 * releases ACTIVE seat_allocations, sets bookings CANCELLED, zeroes due_vnd via CANCEL_ADJUSTMENT,
 * creates OPERATOR_CANCEL change_requests, and opens refund_obligations for net_funds > 0
 * WITHOUT ever auto-creating refund_payments (BR09).
 */
class TripCancelService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val cancellableStatuses = setOf("DRAFT", "OPEN", "CLOSED")
    private val affectedBookingStatuses = setOf(
        "PENDING_REVIEW",
        "NEEDS_EDIT",
        "WAITING_CUSTOMER",
        "WAITING_CONFIRMATION",
        "CONFIRMED",
    )

    fun cancelTrip(
        authSubject: String,
        tripIdRaw: String?,
        key: UUID,
        request: CancelTripRequest,
    ): CancelTripResponse {
        val tripId = TripValidation.parseUuid(tripIdRaw, "tripId")
        val reason = request.reason.trim()
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) fields["expectedRowVersion"] = "Phiên bản chuyến phải lớn hơn 0."
        if (reason.length !in 5..300) fields["reason"] = "Lý do hủy chuyến bắt buộc từ 5–300 ký tự."
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin hủy chuyến.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) {
            ChangeProjection.findActiveUserId(it, authSubject)
        }
        val normalizedPayload = buildJsonObject {
            put("tripId", tripId.toString())
            put("body", json.encodeToJsonElement(request.copy(reason = reason)))
        }

        val element = operations.execute(
            actor = actorId,
            type = "CANCEL_TRIP",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.MANAGE_TRIPS,
                )
            },
            business = { ctx ->
                val conn = ctx.connection
                val candidateBookingIds = mutableListOf<UUID>()
                conn.prepareStatement(
                    """
                    SELECT id FROM bookings
                    WHERE trip_id = ? AND status IN ('PENDING_REVIEW','NEEDS_EDIT','WAITING_CUSTOMER','WAITING_CONFIRMATION','CONFIRMED')
                    ORDER BY id ASC
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, tripId)
                    stmt.executeQuery().use { row ->
                        while (row.next()) candidateBookingIds += row.getObject("id", UUID::class.java)
                    }
                }

                // Lock trip -> affected bookings in deterministic ascending UUID order
                ctx.locks.acquire(trips = listOf(tripId), bookings = candidateBookingIds)

                authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.MANAGE_TRIPS,
                )

                val tripRow = conn.prepareStatement(
                    "SELECT code, status, row_version FROM trips WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, tripId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy chuyến xe.", 404)
                        Triple(row.getString("code"), row.getString("status"), row.getInt("row_version"))
                    }
                }
                if (tripRow.third != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Chuyến xe vừa được cập nhật. Vui lòng tải lại.", 409)
                }
                if (tripRow.second !in cancellableStatuses) {
                    throw ApiException(
                        "TRIP_NOT_CANCELLABLE",
                        "Không thể hủy chuyến ở trạng thái ${tripRow.second}.",
                        409,
                    )
                }

                conn.prepareStatement(
                    "UPDATE trips SET status = 'CANCELLED', row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, tripId)
                    stmt.executeUpdate()
                }

                var affectedCount = 0
                var releasedSeatCount = 0
                var createdOperatorCancelCount = 0
                var createdRefundObligationCount = 0
                var totalAuthorizedRefundVnd = 0L

                // Re-query bookings inside lock so nothing inserted concurrently is missed
                val affectedBookings = mutableListOf<Pair<UUID, UUID>>() // bookingId, ownerId
                conn.prepareStatement(
                    """
                    SELECT id, owner_id, status FROM bookings
                    WHERE trip_id = ? AND status IN ('PENDING_REVIEW','NEEDS_EDIT','WAITING_CUSTOMER','WAITING_CONFIRMATION','CONFIRMED')
                    ORDER BY id ASC
                    FOR UPDATE
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, tripId)
                    stmt.executeQuery().use { row ->
                        while (row.next()) {
                            if (row.getString("status") in affectedBookingStatuses) {
                                affectedBookings += row.getObject("id", UUID::class.java) to row.getObject("owner_id", UUID::class.java)
                            }
                        }
                    }
                }

                for ((bookingId, ownerId) in affectedBookings) {
                    affectedCount++

                    // Withdraw any open change_requests first to satisfy partial unique index uq_open_change
                    conn.prepareStatement(
                        """
                        UPDATE change_requests
                        SET status = 'WITHDRAWN', resolved_by = ?, resolved_at = CURRENT_TIMESTAMP, row_version = row_version + 1
                        WHERE booking_id = ? AND status IN ('PENDING', 'WAITING_CUSTOMER')
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, actorId)
                        stmt.setObject(2, bookingId)
                        stmt.executeUpdate()
                    }

                    // Release ACTIVE seat allocation if present
                    conn.prepareStatement(
                        """
                        UPDATE seat_allocations
                        SET status = 'RELEASED', released_at = CURRENT_TIMESTAMP
                        WHERE booking_id = ? AND status = 'ACTIVE'
                        RETURNING seat_count
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, bookingId)
                        stmt.executeQuery().use { row ->
                            if (row.next()) releasedSeatCount += row.getInt("seat_count")
                        }
                    }

                    // Cancel booking
                    conn.prepareStatement(
                        "UPDATE bookings SET status = 'CANCELLED', row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, bookingId)
                        stmt.executeUpdate()
                    }

                    // Create OPERATOR_CANCEL follow-up request
                    val crId = UUID.randomUUID()
                    conn.prepareStatement(
                        """
                        INSERT INTO change_requests(id, booking_id, requested_by, kind, reason, status, row_version)
                        VALUES (?, ?, ?, 'OPERATOR_CANCEL', ?, 'PENDING', 1)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, crId)
                        stmt.setObject(2, bookingId)
                        stmt.setObject(3, actorId)
                        stmt.setString(4, reason)
                        stmt.executeUpdate()
                    }
                    createdOperatorCancelCount++

                    // Zero out due_vnd via CANCEL_ADJUSTMENT
                    val (currentDue, netFunds) = ChangeProjection.loadBookingDueAndNetFunds(conn, bookingId)
                    if (currentDue != 0L) {
                        conn.prepareStatement(
                            """
                            INSERT INTO charge_entries(id, booking_id, delta_vnd, kind, change_request_id, reason, created_by)
                            VALUES (?, ?, ?, 'CANCEL_ADJUSTMENT', ?, ?, ?)
                            """.trimIndent()
                        ).use { stmt ->
                            stmt.setObject(1, UUID.randomUUID())
                            stmt.setObject(2, bookingId)
                            stmt.setLong(3, -currentDue)
                            stmt.setObject(4, crId)
                            stmt.setString(5, "Nhà xe hủy chuyến: $reason")
                            stmt.setObject(6, actorId)
                            stmt.executeUpdate()
                        }
                    }

                    // Create OPEN refund_obligation for net_funds > 0 (never auto-create refund_payments!)
                    if (netFunds > 0L) {
                        conn.prepareStatement(
                            """
                            INSERT INTO refund_obligations(id, booking_id, change_request_id, authorized_vnd, reason, authorized_by, status, row_version)
                            VALUES (?, ?, ?, ?, ?, ?, 'OPEN', 1)
                            """.trimIndent()
                        ).use { stmt ->
                            stmt.setObject(1, UUID.randomUUID())
                            stmt.setObject(2, bookingId)
                            stmt.setObject(3, crId)
                            stmt.setLong(4, netFunds)
                            stmt.setString(5, "Nhà xe hủy chuyến: $reason")
                            stmt.setObject(6, actorId)
                            stmt.executeUpdate()
                        }
                        createdRefundObligationCount++
                        totalAuthorizedRefundVnd += netFunds
                    }

                    AuditWriter.write(
                        connection = conn,
                        actor = actorId,
                        operation = ctx.id,
                        action = "OPERATOR_CANCEL_BOOKING",
                        entityType = "bookings",
                        entity = bookingId,
                        after = buildJsonObject {
                            put("ownerId", ownerId.toString())
                            put("changeRequestId", crId.toString())
                            put("authorizedRefundVnd", maxOf(netFunds, 0L))
                        },
                    )
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "CANCEL_TRIP",
                    entityType = "trips",
                    entity = tripId,
                    after = buildJsonObject {
                        put("status", "CANCELLED")
                        put("reason", reason)
                        put("affectedBookingCount", affectedCount)
                        put("releasedSeatCount", releasedSeatCount)
                        put("totalAuthorizedRefundVnd", totalAuthorizedRefundVnd)
                    },
                )

                val response = CancelTripResponse(
                    tripId = tripId.toString(),
                    tripCode = tripRow.first,
                    status = "CANCELLED",
                    rowVersion = tripRow.third + 1,
                    affectedBookingCount = affectedCount,
                    releasedSeatCount = releasedSeatCount,
                    createdOperatorCancelCount = createdOperatorCancelCount,
                    createdRefundObligationCount = createdRefundObligationCount,
                    totalAuthorizedRefundVnd = totalAuthorizedRefundVnd,
                    cancelledAt = clock.instant().toString(),
                )
                json.encodeToJsonElement(response)
            },
        )
        return json.decodeFromJsonElement(element)
    }
}
