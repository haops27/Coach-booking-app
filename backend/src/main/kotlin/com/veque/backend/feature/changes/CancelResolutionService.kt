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
import java.sql.Types
import java.time.Clock
import java.util.UUID

/**
 * Atomic cancel resolution service (N09, SD13, AT11).
 * Releases seat_allocations AT MOST ONCE, adjusts charge_entries (CANCEL_ADJUSTMENT),
 * and creates or REUSES refund_obligations (never auto-creates refund_payments per BR09).
 */
class CancelResolutionService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    fun resolveCancel(
        authSubject: String,
        changeRequestIdRaw: String?,
        key: UUID,
        request: ResolveCancelRequest,
    ): StaffChangeRequestDetailDto {
        val changeRequestId = ChangeProjection.parseUuid(changeRequestIdRaw, "changeRequestId")
        val proposalId = request.proposalId?.trim()?.takeIf { it.isNotEmpty() }?.let {
            ChangeProjection.parseUuid(it, "proposalId")
        }
        val reason = request.reason?.trim()?.takeIf { it.isNotEmpty() }
        if (request.expectedRowVersion <= 0) {
            throw ApiException("VALIDATION_ERROR", "Phiên bản phải lớn hơn 0.", 422, mapOf("expectedRowVersion" to "Phải > 0."))
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) {
            ChangeProjection.findActiveUserId(it, authSubject)
        }
        val normalizedPayload = buildJsonObject {
            put("changeRequestId", changeRequestId.toString())
            put(
                "body",
                json.encodeToJsonElement(
                    request.copy(proposalId = proposalId?.toString(), reason = reason)
                ),
            )
        }

        val element = operations.execute(
            actor = actorId,
            type = "RESOLVE_CANCEL_REQUEST",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val meta = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                authorizationPolicy.requireStaffScope(conn, actorId, tripId = meta.tripId, requiredPermission = StaffPermission.PROCESS_CHANGES)
            },
            business = { ctx ->
                val conn = ctx.connection
                val initial = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)

                // Lock order: operation_requests -> change_requests -> trips -> bookings -> seat_allocations
                conn.prepareStatement("SELECT 1 FROM change_requests WHERE id = ? FOR UPDATE").use { stmt ->
                    stmt.setObject(1, changeRequestId)
                    stmt.executeQuery().use { check(it.next()) }
                }
                ctx.locks.acquire(trips = listOf(initial.tripId), bookings = listOf(initial.bookingId))

                val assignment = authorizationPolicy.requireStaffScope(
                    conn, actorId, tripId = initial.tripId, requiredPermission = StaffPermission.PROCESS_CHANGES
                ).first()

                val fresh = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)!!
                if (fresh.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Đề nghị đổi/hủy vừa được cập nhật. Vui lòng tải lại.", 409)
                }
                if (fresh.kind !in setOf("CANCEL", "OPERATOR_CANCEL")) {
                    throw ApiException("CHANGE_REQUEST_NOT_ACTIONABLE", "Loại đề nghị không phải hủy đơn.", 409)
                }
                if (fresh.kind == "CANCEL" && fresh.status != "WAITING_CUSTOMER") {
                    throw ApiException(
                        "CHANGE_REQUEST_NOT_ACTIONABLE",
                        "Đề nghị hủy không ở trạng thái chờ khách đồng ý (hiện tại: ${fresh.status}).",
                        409,
                    )
                }
                if (fresh.kind == "OPERATOR_CANCEL" && fresh.status !in setOf("PENDING", "WAITING_CUSTOMER")) {
                    throw ApiException("CHANGE_REQUEST_NOT_ACTIONABLE", "Đề nghị đã được xử lý hoặc đã rút.", 409)
                }

                // Determine accepted proposal & retained fee
                var retainedFeeVnd = 0L
                var acceptedProposalId: UUID? = null
                if (fresh.kind == "CANCEL") {
                    if (proposalId == null) {
                        throw ApiException("PROPOSAL_NOT_ACCEPTED", "Chốt hủy đơn cần phương án đã được khách đồng ý.", 409)
                    }
                    val latestProp = conn.prepareStatement(
                        """
                        SELECT id, cancellation_fee_vnd, accepted_by, accepted_at
                        FROM change_proposals
                        WHERE change_request_id = ?
                        ORDER BY version_no DESC LIMIT 1
                        FOR UPDATE
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, changeRequestId)
                        stmt.executeQuery().use { row ->
                            if (!row.next()) throw ApiException("PROPOSAL_NOT_ACCEPTED", "Chưa có phương án hủy.", 409)
                            ProposalCheck(
                                id = row.getObject("id", UUID::class.java),
                                fee = row.getLong("cancellation_fee_vnd"),
                                acceptedBy = row.getObject("accepted_by", UUID::class.java),
                                acceptedAtPresent = row.getTimestamp("accepted_at") != null,
                            )
                        }
                    }
                    if (latestProp.id != proposalId || !latestProp.acceptedAtPresent || latestProp.acceptedBy != fresh.ownerId) {
                        throw ApiException("PROPOSAL_NOT_ACCEPTED", "Phương án hủy mới nhất chưa được khách đồng ý.", 409)
                    }
                    retainedFeeVnd = latestProp.fee
                    acceptedProposalId = latestProp.id
                } else {
                    // OPERATOR_CANCEL strictly enforces 100% refund (retainedFeeVnd = 0L)
                    if (proposalId != null) {
                        val propFee = conn.prepareStatement(
                            "SELECT cancellation_fee_vnd FROM change_proposals WHERE id = ? AND change_request_id = ?"
                        ).use { stmt ->
                            stmt.setObject(1, proposalId)
                            stmt.setObject(2, changeRequestId)
                            stmt.executeQuery().use { row ->
                                if (!row.next()) throw ApiException("PROPOSAL_NOT_ACCEPTED", "Không tìm thấy phương án hợp lệ.", 409)
                                row.getLong("cancellation_fee_vnd")
                            }
                        }
                        if (propFee > 0L) {
                            throw ApiException(
                                "VALIDATION_ERROR",
                                "Chuyến bị nhà xe hủy áp dụng chính sách hoàn 100%, không được áp dụng phương án có phí hủy.",
                                422,
                                mapOf("proposalId" to "Phương án OPERATOR_CANCEL không được có phí hủy."),
                            )
                        }
                        acceptedProposalId = proposalId
                    }
                    retainedFeeVnd = 0L
                }

                // Release ACTIVE seat allocation at most once
                val releasedRows = conn.prepareStatement(
                    """
                    UPDATE seat_allocations
                    SET status = 'RELEASED', released_at = CURRENT_TIMESTAMP
                    WHERE booking_id = ? AND status = 'ACTIVE'
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, fresh.bookingId)
                    stmt.executeUpdate()
                }

                // Cancel booking if not already CANCELLED (e.g., from cancelTrip)
                if (fresh.bookingStatus != "CANCELLED") {
                    conn.prepareStatement(
                        "UPDATE bookings SET status = 'CANCELLED', row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, fresh.bookingId)
                        stmt.executeUpdate()
                    }
                }

                // Mark change_request ACCEPTED
                conn.prepareStatement(
                    """
                    UPDATE change_requests
                    SET status = 'ACCEPTED', accepted_proposal_id = ?, resolved_by = ?, resolved_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE id = ?
                    """.trimIndent()
                ).use { stmt ->
                    if (acceptedProposalId == null) stmt.setNull(1, Types.OTHER) else stmt.setObject(1, acceptedProposalId)
                    stmt.setObject(2, actorId)
                    stmt.setObject(3, changeRequestId)
                    stmt.executeUpdate()
                }

                // Adjust charge_entries (skip when delta == 0, e.g., already zeroed by cancelTrip)
                val (currentDue, netFunds) = ChangeProjection.loadBookingDueAndNetFunds(conn, fresh.bookingId)
                val delta = retainedFeeVnd - currentDue
                if (delta != 0L) {
                    conn.prepareStatement(
                        """
                        INSERT INTO charge_entries(id, booking_id, delta_vnd, kind, change_request_id, reason, created_by)
                        VALUES (?, ?, ?, 'CANCEL_ADJUSTMENT', ?, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, fresh.bookingId)
                        stmt.setLong(3, delta)
                        stmt.setObject(4, changeRequestId)
                        stmt.setString(5, reason ?: "Điều chỉnh phí hủy đơn.")
                        stmt.setObject(6, actorId)
                        stmt.executeUpdate()
                    }
                }

                // Reconcile refund_obligations against current netFunds, retainedFeeVnd, already refunded amounts,
                // and any other OPEN obligations on the same booking (never double-count or strand late receipts).
                val allObligations = ChangeProjection.lockAndLoadRefundObligations(conn, fresh.bookingId)
                val existing = allObligations.firstOrNull { it.changeRequestId == changeRequestId }
                val otherOpenRemaining = allObligations
                    .filter { it.id != existing?.id && it.status == "OPEN" }
                    .sumOf { maxOf(it.authorizedVnd - it.refundedVnd, 0L) }
                val neededForThis = maxOf(netFunds - retainedFeeVnd - otherOpenRemaining, 0L)

                var createdObligationId: UUID? = null
                var reconciledObligationId: UUID? = null
                var reconciledAction: String? = null
                var reconciledFromAuthorizedVnd: Long? = null
                var reconciledToAuthorizedVnd: Long? = null
                var reconciledToStatus: String? = null

                when {
                    existing == null -> {
                        if (neededForThis > 0L) {
                            createdObligationId = UUID.randomUUID()
                            conn.prepareStatement(
                                """
                                INSERT INTO refund_obligations(id, booking_id, change_request_id, authorized_vnd, reason, authorized_by, status, row_version)
                                VALUES (?, ?, ?, ?, ?, ?, 'OPEN', 1)
                                """.trimIndent()
                            ).use { stmt ->
                                stmt.setObject(1, createdObligationId)
                                stmt.setObject(2, fresh.bookingId)
                                stmt.setObject(3, changeRequestId)
                                stmt.setLong(4, neededForThis)
                                stmt.setString(5, reason ?: "Khoản phải hoàn sau khi chốt hủy đơn.")
                                stmt.setObject(6, actorId)
                                stmt.executeUpdate()
                            }
                        }
                    }
                    existing.status == "OPEN" -> {
                        val targetAuthorized = existing.refundedVnd + neededForThis
                        when {
                            targetAuthorized == 0L -> {
                                conn.prepareStatement(
                                    "UPDATE refund_obligations SET status = 'VOID', row_version = row_version + 1 WHERE id = ?"
                                ).use { stmt ->
                                    stmt.setObject(1, existing.id)
                                    stmt.executeUpdate()
                                }
                                reconciledObligationId = existing.id
                                reconciledAction = "VOIDED"
                                reconciledFromAuthorizedVnd = existing.authorizedVnd
                                reconciledToAuthorizedVnd = existing.authorizedVnd
                                reconciledToStatus = "VOID"
                            }
                            neededForThis == 0L -> {
                                conn.prepareStatement(
                                    "UPDATE refund_obligations SET authorized_vnd = ?, status = 'CLOSED', row_version = row_version + 1 WHERE id = ?"
                                ).use { stmt ->
                                    stmt.setLong(1, existing.refundedVnd)
                                    stmt.setObject(2, existing.id)
                                    stmt.executeUpdate()
                                }
                                reconciledObligationId = existing.id
                                reconciledAction = "CLOSED_RECONCILED"
                                reconciledFromAuthorizedVnd = existing.authorizedVnd
                                reconciledToAuthorizedVnd = existing.refundedVnd
                                reconciledToStatus = "CLOSED"
                            }
                            targetAuthorized != existing.authorizedVnd -> {
                                conn.prepareStatement(
                                    "UPDATE refund_obligations SET authorized_vnd = ?, row_version = row_version + 1 WHERE id = ?"
                                ).use { stmt ->
                                    stmt.setLong(1, targetAuthorized)
                                    stmt.setObject(2, existing.id)
                                    stmt.executeUpdate()
                                }
                                reconciledObligationId = existing.id
                                reconciledAction = "RECONCILED_AMOUNT"
                                reconciledFromAuthorizedVnd = existing.authorizedVnd
                                reconciledToAuthorizedVnd = targetAuthorized
                                reconciledToStatus = "OPEN"
                            }
                        }
                    }
                    existing.status == "CLOSED" && neededForThis > 0L -> {
                        val targetAuthorized = existing.refundedVnd + neededForThis
                        conn.prepareStatement(
                            "UPDATE refund_obligations SET authorized_vnd = ?, status = 'OPEN', row_version = row_version + 1 WHERE id = ?"
                        ).use { stmt ->
                            stmt.setLong(1, targetAuthorized)
                            stmt.setObject(2, existing.id)
                            stmt.executeUpdate()
                        }
                        reconciledObligationId = existing.id
                        reconciledAction = "REOPENED_RECONCILED"
                        reconciledFromAuthorizedVnd = existing.authorizedVnd
                        reconciledToAuthorizedVnd = targetAuthorized
                        reconciledToStatus = "OPEN"
                    }
                    existing.status == "VOID" && neededForThis > 0L -> {
                        createdObligationId = UUID.randomUUID()
                        conn.prepareStatement(
                            """
                            INSERT INTO refund_obligations(id, booking_id, change_request_id, authorized_vnd, reason, authorized_by, status, row_version)
                            VALUES (?, ?, NULL, ?, ?, ?, 'OPEN', 1)
                            """.trimIndent()
                        ).use { stmt ->
                            stmt.setObject(1, createdObligationId)
                            stmt.setObject(2, fresh.bookingId)
                            stmt.setLong(3, neededForThis)
                            stmt.setString(4, reason ?: "Khoản phải hoàn bổ sung khi đối soát chốt hủy đơn.")
                            stmt.setObject(5, actorId)
                            stmt.executeUpdate()
                        }
                    }
                }

                if (reconciledObligationId != null) {
                    AuditWriter.write(
                        connection = conn,
                        actor = actorId,
                        operation = ctx.id,
                        action = "RECONCILE_REFUND_OBLIGATION",
                        entityType = "refund_obligations",
                        entity = reconciledObligationId,
                        before = buildJsonObject {
                            put("authorizedVnd", reconciledFromAuthorizedVnd ?: 0L)
                            put("status", existing?.status.orEmpty())
                        },
                        after = buildJsonObject {
                            put("reconcileAction", reconciledAction.orEmpty())
                            put("authorizedVnd", reconciledToAuthorizedVnd ?: 0L)
                            put("status", reconciledToStatus.orEmpty())
                            put("alreadyRefundedVnd", existing?.refundedVnd ?: 0L)
                            put("neededForThisVnd", neededForThis)
                        },
                    )
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "RESOLVE_CANCEL_REQUEST",
                    entityType = "change_requests",
                    entity = changeRequestId,
                    after = buildJsonObject {
                        put("bookingId", fresh.bookingId.toString())
                        put("releasedSeatsRows", releasedRows)
                        put("retainedFeeVnd", retainedFeeVnd)
                        put("chargeDeltaVnd", delta)
                        put("reusedRefundObligation", existing != null)
                        if (reconciledObligationId != null) put("reconciledRefundObligationId", reconciledObligationId.toString())
                        if (reconciledAction != null) put("reconciledAction", reconciledAction)
                        if (createdObligationId != null) put("createdRefundObligationId", createdObligationId.toString())
                    },
                )
                json.encodeToJsonElement(ChangeProjection.buildStaffDetail(conn, changeRequestId, assignment.permissions.toDto(), clock))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    private data class ProposalCheck(
        val id: UUID,
        val fee: Long,
        val acceptedBy: UUID?,
        val acceptedAtPresent: Boolean,
    )
}
