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
import java.security.SecureRandom
import java.sql.Connection
import java.sql.SQLException
import java.time.Clock
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Atomic reschedule resolution service (N09, SD14, AT12, R04).
 * Lock order: operation_requests -> change_requests -> trips(ASC) -> bookings(ASC) -> payment_receipts(ASC).
 * Transfers funds strictly via balanced TRANSFER_OUT / TRANSFER_IN postings with the same movement_key & receipt_id.
 * Never creates new payment_receipts (R04). Rolls back completely on any failure (e.g., INSUFFICIENT_CAPACITY).
 */
class RescheduleResolutionService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val codeDateFmt = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
    private val codeChars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val secureRandom = SecureRandom()

    fun resolveReschedule(
        authSubject: String,
        changeRequestIdRaw: String?,
        key: UUID,
        request: ResolveRescheduleRequest,
    ): StaffChangeRequestDetailDto {
        val changeRequestId = ChangeProjection.parseUuid(changeRequestIdRaw, "changeRequestId")
        val proposalId = ChangeProjection.parseUuid(request.proposalId, "proposalId")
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
                    request.copy(proposalId = proposalId.toString(), reason = reason)
                ),
            )
        }

        val element = operations.execute(
            actor = actorId,
            type = "RESOLVE_RESCHEDULE_REQUEST",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val meta = ChangeProjection.findChangeRequestMeta(conn, changeRequestId)
                    ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                authorizationPolicy.requireStaffScope(conn, actorId, tripId = meta.tripId, requiredPermission = StaffPermission.PROCESS_CHANGES)
                // Also authorize target trip if proposal specifies replacement booking
                findProposalReplacementTripId(conn, changeRequestId, proposalId)?.let { newTripId ->
                    authorizationPolicy.requireStaffScope(conn, actorId, tripId = newTripId, requiredPermission = StaffPermission.PROCESS_CHANGES)
                }
            },
            business = { ctx ->
                val conn = ctx.connection

                // 1. Lock change_requests first and validate state/kind/rowVersion (PR #25 P1 fix!)
                val lockedCr = conn.prepareStatement(
                    """
                    SELECT cr.booking_id, cr.kind, cr.status, cr.row_version,
                           b.owner_id, b.trip_id, b.status AS old_booking_status, t.operator_id
                    FROM change_requests cr
                    JOIN bookings b ON b.id = cr.booking_id
                    JOIN trips t ON t.id = b.trip_id
                    WHERE cr.id = ?
                    FOR UPDATE OF cr
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, changeRequestId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
                        LockedChangeRow(
                            oldBookingId = row.getObject("booking_id", UUID::class.java),
                            oldTripId = row.getObject("trip_id", UUID::class.java),
                            ownerId = row.getObject("owner_id", UUID::class.java),
                            operatorId = row.getObject("operator_id", UUID::class.java),
                            oldBookingStatus = row.getString("old_booking_status"),
                            kind = row.getString("kind"),
                            status = row.getString("status"),
                            rowVersion = row.getInt("row_version"),
                        )
                    }
                }
                if (lockedCr.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Đề nghị đổi chuyến vừa được cập nhật. Vui lòng tải lại.", 409)
                }
                if (lockedCr.kind != "CHANGE") {
                    throw ApiException("CHANGE_REQUEST_NOT_ACTIONABLE", "Đề nghị này không phải loại đổi chuyến (CHANGE).", 409)
                }
                if (lockedCr.status != "WAITING_CUSTOMER") {
                    throw ApiException(
                        "CHANGE_REQUEST_NOT_ACTIONABLE",
                        "Đề nghị không còn hiệu lực để chốt đổi (trạng thái hiện tại: ${lockedCr.status}).",
                        409,
                    )
                }

                // Verify proposalId is latest version_no & accepted by booking owner
                val latestProp = conn.prepareStatement(
                    """
                    SELECT id, replacement_booking_id, replacement_quote_id, cancellation_fee_vnd, accepted_by, accepted_at
                    FROM change_proposals
                    WHERE change_request_id = ?
                    ORDER BY version_no DESC LIMIT 1
                    FOR UPDATE
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, changeRequestId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("PROPOSAL_NOT_ACCEPTED", "Chưa có phương án đổi chuyến.", 409)
                        LockedProposal(
                            id = row.getObject("id", UUID::class.java),
                            replacementBookingId = row.getObject("replacement_booking_id", UUID::class.java),
                            replacementQuoteId = row.getObject("replacement_quote_id", UUID::class.java),
                            cancellationFeeVnd = row.getLong("cancellation_fee_vnd"),
                            acceptedBy = row.getObject("accepted_by", UUID::class.java),
                            acceptedAtPresent = row.getTimestamp("accepted_at") != null,
                        )
                    }
                }
                if (latestProp.id != proposalId || !latestProp.acceptedAtPresent || latestProp.acceptedBy != lockedCr.ownerId) {
                    throw ApiException("PROPOSAL_NOT_ACCEPTED", "Phương án đổi chuyến mới nhất chưa được khách đồng ý.", 409)
                }
                val newBookingId = latestProp.replacementBookingId
                    ?: throw ApiException("REPLACEMENT_BOOKING_INVALID", "Phương án thiếu đơn thay thế.", 409)
                val newQuoteId = latestProp.replacementQuoteId
                    ?: throw ApiException("REPLACEMENT_BOOKING_INVALID", "Phương án thiếu báo giá thay thế.", 409)

                val newTripId = conn.prepareStatement("SELECT trip_id FROM bookings WHERE id = ?").use { stmt ->
                    stmt.setObject(1, newBookingId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("REPLACEMENT_BOOKING_INVALID", "Không tìm thấy đơn thay thế.", 409)
                        row.getObject("trip_id", UUID::class.java)
                    }
                }

                // Collect candidate receipt IDs for deterministic lock ordering (trips ASC -> bookings ASC -> receipts ASC)
                val candidateReceipts = ChangeProjection.loadPositiveReceiptBalances(conn, lockedCr.oldBookingId).map { it.first }

                // Acquire ALL locks in a single OrderedLocks call to prevent deadlocks!
                ctx.locks.acquire(
                    trips = listOf(lockedCr.oldTripId, newTripId),
                    bookings = listOf(lockedCr.oldBookingId, newBookingId),
                    receipts = candidateReceipts,
                )

                // Recheck RBAC inside transaction for BOTH old and new trips
                val assignment = authorizationPolicy.requireStaffScope(
                    conn, actorId, tripId = lockedCr.oldTripId, requiredPermission = StaffPermission.PROCESS_CHANGES
                ).first()
                authorizationPolicy.requireStaffScope(
                    conn, actorId, tripId = newTripId, requiredPermission = StaffPermission.PROCESS_CHANGES
                )

                // Validate replacement booking conditions & capacity AFTER locking both trips/bookings
                val rep = ChangeProjection.validateReplacementEligibility(
                    conn = conn,
                    oldOwnerId = lockedCr.ownerId,
                    oldOperatorId = lockedCr.operatorId,
                    oldBookingId = lockedCr.oldBookingId,
                    replacementBookingId = newBookingId,
                    replacementQuoteId = newQuoteId,
                )
                if (rep.tripStatus != "OPEN") {
                    throw ApiException("TRIP_NOT_OPEN", "Chuyến thay thế hiện không ở trạng thái OPEN.", 409)
                }
                if (rep.usedSeats + rep.seatCount > rep.sellableCapacity) {
                    throw ApiException(
                        "INSUFFICIENT_CAPACITY",
                        "Chuyến thay thế không còn đủ chỗ (cần ${rep.seatCount}, còn ${maxOf(rep.sellableCapacity - rep.usedSeats, 0)}). Chỗ cũ và tiền cũ được giữ nguyên.",
                        409,
                    )
                }

                // 2. Adjust old booking charge_entries (CHANGE_ADJUSTMENT) so due_old == cancellation_fee_vnd
                val (oldDue, oldNetFunds) = ChangeProjection.loadBookingDueAndNetFunds(conn, lockedCr.oldBookingId)
                val retainedFee = latestProp.cancellationFeeVnd
                val oldChargeDelta = retainedFee - oldDue
                if (oldChargeDelta != 0L) {
                    conn.prepareStatement(
                        """
                        INSERT INTO charge_entries(id, booking_id, delta_vnd, kind, change_request_id, reason, created_by)
                        VALUES (?, ?, ?, 'CHANGE_ADJUSTMENT', ?, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, lockedCr.oldBookingId)
                        stmt.setLong(3, oldChargeDelta)
                        stmt.setObject(4, changeRequestId)
                        stmt.setString(5, reason ?: "Điều chỉnh phí giữ lại khi đổi chuyến.")
                        stmt.setObject(6, actorId)
                        stmt.executeUpdate()
                    }
                }

                // 3. Calculate transferable funds & transfer ONLY the remaining amount needed by replacement booking (PR #25 P2 fix!)
                val reservedOpenRefunds = ChangeProjection.loadReservedOpenRefunds(conn, lockedCr.oldBookingId)
                val transferable = maxOf(oldNetFunds - retainedFee - reservedOpenRefunds, 0L)
                val (newDue, newNetFundsBefore) = ChangeProjection.loadBookingDueAndNetFunds(conn, newBookingId)
                val effectiveNewDue = maxOf(newDue, rep.quoteTotalVnd)
                val newRemaining = maxOf(effectiveNewDue - newNetFundsBefore, 0L)
                val transferAmount = minOf(transferable, newRemaining)

                // 4. Post balanced TRANSFER_OUT / TRANSFER_IN pairs sharing movement_key & receipt_id (no new payment_receipts!)
                val movementKey = UUID.randomUUID()
                var leftToTransfer = transferAmount
                val positiveReceipts = ChangeProjection.loadPositiveReceiptBalances(conn, lockedCr.oldBookingId)
                for ((receiptId, balance) in positiveReceipts) {
                    if (leftToTransfer <= 0L) break
                    val part = minOf(balance, leftToTransfer)
                    conn.prepareStatement(
                        """
                        INSERT INTO fund_postings(id, receipt_id, booking_id, delta_vnd, kind, movement_key, change_request_id, created_by)
                        VALUES (?, ?, ?, ?, 'TRANSFER_OUT', ?, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, receiptId)
                        stmt.setObject(3, lockedCr.oldBookingId)
                        stmt.setLong(4, -part)
                        stmt.setObject(5, movementKey)
                        stmt.setObject(6, changeRequestId)
                        stmt.setObject(7, actorId)
                        stmt.executeUpdate()
                    }
                    conn.prepareStatement(
                        """
                        INSERT INTO fund_postings(id, receipt_id, booking_id, delta_vnd, kind, movement_key, change_request_id, created_by)
                        VALUES (?, ?, ?, ?, 'TRANSFER_IN', ?, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, receiptId)
                        stmt.setObject(3, newBookingId)
                        stmt.setLong(4, part)
                        stmt.setObject(5, movementKey)
                        stmt.setObject(6, changeRequestId)
                        stmt.setObject(7, actorId)
                        stmt.executeUpdate()
                    }
                    leftToTransfer -= part
                }
                if (leftToTransfer > 0L) {
                    throw ApiException("INSUFFICIENT_RECEIPT_BALANCE", "Số dư nguồn biên nhận không đủ để chuyển tiền đổi chuyến.", 409)
                }

                // 5. Verify replacement booking prepayment condition after transfer using shared N07 rule
                val newNetFundsAfter = newNetFundsBefore + transferAmount
                val paymentMet = BookingProjection.isPaymentConditionMet(
                    requiredPrepayVnd = rep.quotePrepayVnd,
                    prepayRequired = rep.prepayRequired,
                    allowCashOnBoard = rep.allowCashOnBoard,
                    netFundsVnd = newNetFundsAfter,
                )
                if (!paymentMet) {
                    throw ApiException(
                        "PREPAY_NOT_MET",
                        "Đơn thay thế chưa đạt điều kiện thanh toán trước sau khi chuyển ($newNetFundsAfter đ / yêu cầu trả trước: ${rep.quotePrepayVnd} đ). Chỗ cũ và tiền cũ được giữ nguyên.",
                        409,
                    )
                }

                // 6. Release old allocation & create new ACTIVE allocation atomically (protected by trg_allocation_capacity)
                conn.prepareStatement(
                    "UPDATE seat_allocations SET status = 'RELEASED', released_at = CURRENT_TIMESTAMP WHERE booking_id = ? AND status = 'ACTIVE'"
                ).use { stmt ->
                    stmt.setObject(1, lockedCr.oldBookingId)
                    stmt.executeUpdate()
                }
                val newConfirmCode = generateConfirmationCode()
                try {
                    conn.prepareStatement(
                        """
                        INSERT INTO seat_allocations(
                            id, booking_id, trip_id, revision_id, quote_id, seat_count,
                            confirmation_code, status, confirmed_by, confirmed_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, CURRENT_TIMESTAMP)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, newBookingId)
                        stmt.setObject(3, rep.tripId)
                        stmt.setObject(4, rep.revisionId)
                        stmt.setObject(5, newQuoteId)
                        stmt.setInt(6, rep.seatCount)
                        stmt.setString(7, newConfirmCode)
                        stmt.setObject(8, actorId)
                        stmt.executeUpdate()
                    }
                } catch (ex: SQLException) {
                    if (ex.message?.contains("Trip capacity exceeded", ignoreCase = true) == true) {
                        throw ApiException("INSUFFICIENT_CAPACITY", "Chuyến thay thế không còn đủ chỗ. Chỗ cũ và tiền cũ được giữ nguyên.", 409)
                    }
                    throw ex
                }

                conn.prepareStatement(
                    "UPDATE bookings SET status = 'CANCELLED', row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, lockedCr.oldBookingId)
                    stmt.executeUpdate()
                }
                conn.prepareStatement(
                    "UPDATE bookings SET status = 'CONFIRMED', row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, newBookingId)
                    stmt.executeUpdate()
                }
                conn.prepareStatement(
                    """
                    UPDATE change_requests
                    SET status = 'ACCEPTED', accepted_proposal_id = ?, resolved_by = ?, resolved_at = CURRENT_TIMESTAMP,
                        row_version = row_version + 1
                    WHERE id = ?
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, proposalId)
                    stmt.setObject(2, actorId)
                    stmt.setObject(3, changeRequestId)
                    stmt.executeUpdate()
                }

                // 7. Create refund obligation on OLD booking for remaining_excess (never both transfer and refund same money!)
                val remainingExcess = maxOf(transferable - transferAmount, 0L)
                var createdObligationId: UUID? = null
                if (remainingExcess > 0L) {
                    createdObligationId = UUID.randomUUID()
                    conn.prepareStatement(
                        """
                        INSERT INTO refund_obligations(id, booking_id, change_request_id, authorized_vnd, reason, authorized_by, status, row_version)
                        VALUES (?, ?, ?, ?, ?, ?, 'OPEN', 1)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, createdObligationId)
                        stmt.setObject(2, lockedCr.oldBookingId)
                        stmt.setObject(3, changeRequestId)
                        stmt.setLong(4, remainingExcess)
                        stmt.setString(5, reason ?: "Tiền dư còn lại sau khi đổi chuyến sang đơn thay thế.")
                        stmt.setObject(6, actorId)
                        stmt.executeUpdate()
                    }
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "RESOLVE_RESCHEDULE_REQUEST",
                    entityType = "change_requests",
                    entity = changeRequestId,
                    after = buildJsonObject {
                        put("oldBookingId", lockedCr.oldBookingId.toString())
                        put("newBookingId", newBookingId.toString())
                        put("newConfirmationCode", newConfirmCode)
                        put("retainedFeeVnd", retainedFee)
                        put("transferAmountVnd", transferAmount)
                        put("remainingExcessVnd", remainingExcess)
                        put("movementKey", movementKey.toString())
                        if (createdObligationId != null) put("createdRefundObligationId", createdObligationId.toString())
                    },
                )
                json.encodeToJsonElement(ChangeProjection.buildStaffDetail(conn, changeRequestId, assignment.permissions.toDto(), clock))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    private fun generateConfirmationCode(): String {
        val datePart = codeDateFmt.format(clock.instant())
        val suffix = buildString {
            repeat(6) { append(codeChars[secureRandom.nextInt(codeChars.length)]) }
        }
        return "CF-$datePart-$suffix"
    }

    private fun findProposalReplacementTripId(conn: Connection, changeRequestId: UUID, proposalId: UUID): UUID? =
        conn.prepareStatement(
            """
            SELECT b.trip_id
            FROM change_proposals cp
            JOIN bookings b ON b.id = cp.replacement_booking_id
            WHERE cp.id = ? AND cp.change_request_id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, proposalId)
            stmt.setObject(2, changeRequestId)
            stmt.executeQuery().use { row -> if (row.next()) row.getObject("trip_id", UUID::class.java) else null }
        }

    private data class LockedChangeRow(
        val oldBookingId: UUID,
        val oldTripId: UUID,
        val ownerId: UUID,
        val operatorId: UUID,
        val oldBookingStatus: String,
        val kind: String,
        val status: String,
        val rowVersion: Int,
    )

    private data class LockedProposal(
        val id: UUID,
        val replacementBookingId: UUID?,
        val replacementQuoteId: UUID?,
        val cancellationFeeVnd: Long,
        val acceptedBy: UUID?,
        val acceptedAtPresent: Boolean,
    )
}
