package com.veque.backend.feature.changes

import com.veque.backend.core.operation.ApiException
import com.veque.backend.feature.auth.StaffPermissionsDto
import com.veque.backend.feature.bookings.BookingProjection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.sql.Connection
import java.time.Clock
import java.util.UUID

internal object ChangeProjection {
    private val json = Json { ignoreUnknownKeys = true }

    fun findActiveUserId(conn: Connection, authSubject: String): UUID {
        conn.prepareStatement("SELECT id, status FROM users WHERE auth_subject = ?").use { stmt ->
            stmt.setString(1, authSubject)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("UNAUTHORIZED", "Vui lòng đăng nhập.", 401)
                if (row.getString("status") != "ACTIVE") {
                    throw ApiException("FORBIDDEN", "Tài khoản hiện không thể truy cập.", 403)
                }
                return row.getObject("id", UUID::class.java)
            }
        }
    }

    fun parseUuid(raw: String?, field: String): UUID = try {
        UUID.fromString(requireNotNull(raw?.trim()?.takeIf { it.isNotEmpty() }))
    } catch (_: Exception) {
        throw ApiException("VALIDATION_ERROR", "Mã $field không hợp lệ.", 422, mapOf(field to "Phải là UUID hợp lệ."))
    }

    fun normalizeReference(raw: String): String =
        raw.trim().uppercase().replace(Regex("\\s+"), " ")

    fun loadBookingDueAndNetFunds(conn: Connection, bookingId: UUID): Pair<Long, Long> {
        val due = conn.prepareStatement(
            "SELECT COALESCE(SUM(delta_vnd), 0)::bigint FROM charge_entries WHERE booking_id = ?"
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row -> row.next(); row.getLong(1) }
        }
        val netFunds = conn.prepareStatement(
            "SELECT COALESCE(SUM(delta_vnd), 0)::bigint FROM fund_postings WHERE booking_id = ?"
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row -> row.next(); row.getLong(1) }
        }
        return due to netFunds
    }

    fun loadReservedOpenRefunds(conn: Connection, bookingId: UUID): Long =
        conn.prepareStatement(
            """
            SELECT COALESCE(SUM(
                GREATEST(ro.authorized_vnd - COALESCE((
                    SELECT SUM(rp.amount_vnd) FROM refund_payments rp WHERE rp.obligation_id = ro.id
                ), 0), 0)
            ), 0)::bigint
            FROM refund_obligations ro
            WHERE ro.booking_id = ? AND ro.status = 'OPEN'
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row -> row.next(); row.getLong(1) }
        }

    data class RefundObligationRow(
        val id: UUID,
        val changeRequestId: UUID?,
        val status: String,
        val authorizedVnd: Long,
        val refundedVnd: Long,
    )

    /** Locks all refund_obligations for a booking in deterministic id ASC order and loads their refunded totals. */
    fun lockAndLoadRefundObligations(conn: Connection, bookingId: UUID): List<RefundObligationRow> {
        val locked = mutableListOf<RefundObligationRow>()
        conn.prepareStatement(
            """
            SELECT id, change_request_id, status, authorized_vnd
            FROM refund_obligations
            WHERE booking_id = ?
            ORDER BY id ASC
            FOR UPDATE
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    locked += RefundObligationRow(
                        id = row.getObject("id", UUID::class.java),
                        changeRequestId = row.getObject("change_request_id", UUID::class.java),
                        status = row.getString("status"),
                        authorizedVnd = row.getLong("authorized_vnd"),
                        refundedVnd = 0L,
                    )
                }
            }
        }
        return locked.map { ob ->
            val refunded = conn.prepareStatement(
                "SELECT COALESCE(SUM(amount_vnd), 0)::bigint FROM refund_payments WHERE obligation_id = ?"
            ).use { stmt ->
                stmt.setObject(1, ob.id)
                stmt.executeQuery().use { row -> row.next(); row.getLong(1) }
            }
            ob.copy(refundedVnd = refunded)
        }
    }

    /** Returns ordered positive receipt balances for a booking: list of (receiptId, availableVnd). */
    fun loadPositiveReceiptBalances(conn: Connection, bookingId: UUID): List<Pair<UUID, Long>> {
        val result = mutableListOf<Pair<UUID, Long>>()
        conn.prepareStatement(
            """
            SELECT fp.receipt_id, SUM(fp.delta_vnd)::bigint AS balance_vnd
            FROM fund_postings fp
            WHERE fp.booking_id = ?
            GROUP BY fp.receipt_id
            HAVING SUM(fp.delta_vnd) > 0
            ORDER BY fp.receipt_id ASC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    result += row.getObject("receipt_id", UUID::class.java) to row.getLong("balance_vnd")
                }
            }
        }
        return result
    }

    fun findChangeRequestMeta(conn: Connection, changeRequestId: UUID): ChangeRequestMeta? =
        conn.prepareStatement(
            """
            SELECT cr.id, cr.booking_id, cr.kind, cr.status, cr.row_version, cr.reason,
                   cr.accepted_proposal_id, cr.resolved_at, cr.created_at,
                   b.owner_id, b.trip_id, b.code AS booking_code, b.status AS booking_status,
                   t.operator_id
            FROM change_requests cr
            JOIN bookings b ON b.id = cr.booking_id
            JOIN trips t ON t.id = b.trip_id
            WHERE cr.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, changeRequestId)
            stmt.executeQuery().use { row ->
                if (!row.next()) return null
                ChangeRequestMeta(
                    id = row.getObject("id", UUID::class.java),
                    bookingId = row.getObject("booking_id", UUID::class.java),
                    ownerId = row.getObject("owner_id", UUID::class.java),
                    tripId = row.getObject("trip_id", UUID::class.java),
                    operatorId = row.getObject("operator_id", UUID::class.java),
                    bookingCode = row.getString("booking_code"),
                    bookingStatus = row.getString("booking_status"),
                    kind = row.getString("kind"),
                    status = row.getString("status"),
                    rowVersion = row.getInt("row_version"),
                    reason = row.getString("reason"),
                    acceptedProposalId = row.getObject("accepted_proposal_id", UUID::class.java),
                    resolvedAt = row.getTimestamp("resolved_at")?.toInstant()?.toString(),
                    createdAt = row.getTimestamp("created_at").toInstant().toString(),
                )
            }
        }

    data class ChangeRequestMeta(
        val id: UUID,
        val bookingId: UUID,
        val ownerId: UUID,
        val tripId: UUID,
        val operatorId: UUID,
        val bookingCode: String,
        val bookingStatus: String,
        val kind: String,
        val status: String,
        val rowVersion: Int,
        val reason: String,
        val acceptedProposalId: UUID?,
        val resolvedAt: String?,
        val createdAt: String,
    )

    fun loadProposals(conn: Connection, changeRequestId: UUID): List<ChangeProposalDto> {
        val rows = mutableListOf<ProposalRow>()
        conn.prepareStatement(
            """
            SELECT id, change_request_id, version_no, replacement_booking_id, replacement_quote_id,
                   cancellation_fee_vnd, refund_estimate_vnd, terms, accepted_at, created_at
            FROM change_proposals
            WHERE change_request_id = ?
            ORDER BY version_no DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, changeRequestId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    rows += ProposalRow(
                        id = row.getObject("id", UUID::class.java),
                        changeRequestId = row.getObject("change_request_id", UUID::class.java),
                        versionNo = row.getInt("version_no"),
                        replacementBookingId = row.getObject("replacement_booking_id", UUID::class.java),
                        replacementQuoteId = row.getObject("replacement_quote_id", UUID::class.java),
                        cancellationFeeVnd = row.getLong("cancellation_fee_vnd"),
                        refundEstimateVnd = row.getLong("refund_estimate_vnd"),
                        terms = row.getString("terms"),
                        acceptedAt = row.getTimestamp("accepted_at")?.toInstant()?.toString(),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return rows.map { p ->
            val replacement = if (p.replacementBookingId != null && p.replacementQuoteId != null) {
                loadReplacementBookingSummary(conn, p.replacementBookingId, p.replacementQuoteId)
            } else {
                null
            }
            ChangeProposalDto(
                proposalId = p.id.toString(),
                changeRequestId = p.changeRequestId.toString(),
                versionNo = p.versionNo,
                replacementBookingId = p.replacementBookingId?.toString(),
                replacementQuoteId = p.replacementQuoteId?.toString(),
                replacementBooking = replacement,
                cancellationFeeVnd = p.cancellationFeeVnd,
                refundEstimateVnd = p.refundEstimateVnd,
                terms = p.terms,
                acceptedAt = p.acceptedAt,
                createdAt = p.createdAt,
            )
        }
    }

    private data class ProposalRow(
        val id: UUID,
        val changeRequestId: UUID,
        val versionNo: Int,
        val replacementBookingId: UUID?,
        val replacementQuoteId: UUID?,
        val cancellationFeeVnd: Long,
        val refundEstimateVnd: Long,
        val terms: String,
        val acceptedAt: String?,
        val createdAt: String,
    )

    fun loadReplacementBookingSummary(
        conn: Connection,
        bookingId: UUID,
        quoteId: UUID,
    ): ReplacementBookingSummaryDto? = conn.prepareStatement(
        """
        SELECT b.id, b.code, b.status, b.trip_id, b.current_revision_id,
               t.code AS trip_code, lo.name AS origin_name, ld.name AS destination_name,
               t.departure_at, t.sellable_capacity,
               br.seat_count,
               COALESCE((SELECT SUM(sa.seat_count) FROM seat_allocations sa WHERE sa.trip_id = t.id AND sa.status IN ('ACTIVE','CONSUMED')), 0)::int AS used_seats,
               q.total_vnd, q.prepay_vnd,
               EXISTS (SELECT 1 FROM quote_acceptances qa WHERE qa.quote_id = q.id AND qa.accepted_by = b.owner_id) AS quote_accepted
        FROM bookings b
        JOIN trips t ON t.id = b.trip_id
        JOIN routes r ON r.id = t.route_id
        JOIN locations lo ON lo.id = r.origin_id
        JOIN locations ld ON ld.id = r.destination_id
        JOIN booking_revisions br ON br.id = b.current_revision_id
        JOIN quotes q ON q.id = ? AND q.booking_id = b.id
        WHERE b.id = ?
        """.trimIndent()
    ).use { stmt ->
        stmt.setObject(1, quoteId)
        stmt.setObject(2, bookingId)
        stmt.executeQuery().use { row ->
            if (!row.next()) return null
            val revId = row.getObject("current_revision_id", UUID::class.java)
            val luggage = BookingProjection.loadLuggageItems(conn, revId)
            val latestRev = BookingProjection.loadReviewsForRevision(conn, revId).firstOrNull()
            val luggageStatus = BookingProjection.computeLuggageStatus(luggage, latestRev)
            val available = maxOf(row.getInt("sellable_capacity") - row.getInt("used_seats"), 0)
            ReplacementBookingSummaryDto(
                bookingId = row.getObject("id", UUID::class.java).toString(),
                bookingCode = row.getString("code"),
                bookingStatus = row.getString("status"),
                tripId = row.getObject("trip_id", UUID::class.java).toString(),
                tripCode = row.getString("trip_code"),
                originName = row.getString("origin_name"),
                destinationName = row.getString("destination_name"),
                departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                seatCount = row.getInt("seat_count"),
                tripAvailableSeats = available,
                luggageStatus = luggageStatus,
                quoteId = quoteId.toString(),
                quoteTotalVnd = row.getLong("total_vnd"),
                quotePrepayVnd = row.getLong("prepay_vnd"),
                quoteAccepted = row.getBoolean("quote_accepted"),
            )
        }
    }

    fun loadRefundObligationByChangeRequest(conn: Connection, changeRequestId: UUID): RefundSummaryDto? =
        conn.prepareStatement(
            """
            SELECT ro.id, ro.authorized_vnd, ro.status, ro.reason, ro.created_at,
                   COALESCE((SELECT SUM(rp.amount_vnd) FROM refund_payments rp WHERE rp.obligation_id = ro.id), 0)::bigint AS refunded_vnd
            FROM refund_obligations ro
            WHERE ro.change_request_id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, changeRequestId)
            stmt.executeQuery().use { row ->
                if (!row.next()) return null
                val authorized = row.getLong("authorized_vnd")
                val refunded = row.getLong("refunded_vnd")
                RefundSummaryDto(
                    obligationId = row.getObject("id", UUID::class.java).toString(),
                    authorizedVnd = authorized,
                    refundedVnd = refunded,
                    refundRemainingVnd = maxOf(authorized - refunded, 0L),
                    status = row.getString("status"),
                    reason = row.getString("reason"),
                    createdAt = row.getTimestamp("created_at").toInstant().toString(),
                )
            }
        }

    fun loadLatestRefundSummaryForBooking(conn: Connection, bookingId: UUID): RefundSummaryDto? =
        loadRefundObligationsForBooking(conn, bookingId).firstOrNull()

    fun loadRefundObligationsForBooking(conn: Connection, bookingId: UUID): List<RefundSummaryDto> {
        val result = mutableListOf<RefundSummaryDto>()
        conn.prepareStatement(
            """
            SELECT ro.id, ro.authorized_vnd, ro.status, ro.reason, ro.created_at,
                   COALESCE((SELECT SUM(rp.amount_vnd) FROM refund_payments rp WHERE rp.obligation_id = ro.id), 0)::bigint AS refunded_vnd
            FROM refund_obligations ro
            WHERE ro.booking_id = ?
            ORDER BY CASE WHEN ro.status = 'OPEN' THEN 0 ELSE 1 END, ro.created_at DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val authorized = row.getLong("authorized_vnd")
                    val refunded = row.getLong("refunded_vnd")
                    result += RefundSummaryDto(
                        obligationId = row.getObject("id", UUID::class.java).toString(),
                        authorizedVnd = authorized,
                        refundedVnd = refunded,
                        refundRemainingVnd = maxOf(authorized - refunded, 0L),
                        status = row.getString("status"),
                        reason = row.getString("reason"),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return result
    }

    fun loadSupplementalRefundObligationsForBooking(conn: Connection, bookingId: UUID): List<RefundSummaryDto> {
        val result = mutableListOf<RefundSummaryDto>()
        conn.prepareStatement(
            """
            SELECT ro.id, ro.authorized_vnd, ro.status, ro.reason, ro.created_at,
                   COALESCE((SELECT SUM(rp.amount_vnd) FROM refund_payments rp WHERE rp.obligation_id = ro.id), 0)::bigint AS refunded_vnd
            FROM refund_obligations ro
            WHERE ro.booking_id = ? AND ro.change_request_id IS NULL
            ORDER BY CASE WHEN ro.status = 'OPEN' THEN 0 ELSE 1 END, ro.created_at DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val authorized = row.getLong("authorized_vnd")
                    val refunded = row.getLong("refunded_vnd")
                    result += RefundSummaryDto(
                        obligationId = row.getObject("id", UUID::class.java).toString(),
                        authorizedVnd = authorized,
                        refundedVnd = refunded,
                        refundRemainingVnd = maxOf(authorized - refunded, 0L),
                        status = row.getString("status"),
                        reason = row.getString("reason"),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return result
    }

    private fun findLatestRefundOwnerChangeRequestId(conn: Connection, bookingId: UUID): UUID? =
        conn.prepareStatement(
            """
            SELECT id FROM change_requests
            WHERE booking_id = ?
              AND (status = 'ACCEPTED' OR (kind = 'OPERATOR_CANCEL' AND status IN ('PENDING', 'WAITING_CUSTOMER')))
            ORDER BY CASE WHEN kind IN ('OPERATOR_CANCEL', 'CANCEL') THEN 0 ELSE 1 END,
                     CASE WHEN status = 'ACCEPTED' THEN 0 ELSE 1 END,
                     COALESCE(resolved_at, created_at) DESC,
                     created_at DESC
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row -> if (row.next()) row.getObject("id", UUID::class.java) else null }
        }

    fun loadActiveChangeSummaryForBooking(conn: Connection, bookingId: UUID): ChangeRequestSummaryDto? =
        conn.prepareStatement(
            """
            SELECT cr.id, cr.booking_id, cr.kind, cr.status, cr.reason, cr.row_version,
                   COALESCE(cr.resolved_at, cr.created_at) AS updated_at,
                   p.id AS latest_proposal_id, p.version_no AS latest_proposal_version,
                   (p.accepted_at IS NOT NULL) AS latest_accepted
            FROM change_requests cr
            LEFT JOIN LATERAL (
                SELECT id, version_no, accepted_at
                FROM change_proposals cp
                WHERE cp.change_request_id = cr.id
                ORDER BY cp.version_no DESC
                LIMIT 1
            ) p ON true
            WHERE cr.booking_id = ? AND cr.status IN ('PENDING', 'WAITING_CUSTOMER')
            ORDER BY cr.created_at DESC
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                if (!row.next()) return null
                val latestPropId = row.getObject("latest_proposal_id", UUID::class.java)
                val latestPropVer = row.getObject("latest_proposal_version") as? Int
                ChangeRequestSummaryDto(
                    changeRequestId = row.getObject("id", UUID::class.java).toString(),
                    bookingId = row.getObject("booking_id", UUID::class.java).toString(),
                    kind = row.getString("kind"),
                    status = row.getString("status"),
                    reason = row.getString("reason"),
                    rowVersion = row.getInt("row_version"),
                    latestProposalId = latestPropId?.toString(),
                    latestProposalVersionNo = latestPropVer,
                    isLatestProposalAccepted = row.getBoolean("latest_accepted"),
                    updatedAt = row.getTimestamp("updated_at").toInstant().toString(),
                )
            }
        }

    fun loadTripCancellationReason(conn: Connection, bookingId: UUID, tripStatus: String): String? {
        if (tripStatus != "CANCELLED") return null
        return conn.prepareStatement(
            """
            SELECT reason FROM change_requests
            WHERE booking_id = ? AND kind = 'OPERATOR_CANCEL'
            ORDER BY created_at DESC LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                if (row.next()) row.getString("reason") else null
            }
        }
    }

    fun loadRefundPayments(conn: Connection, obligationId: UUID): List<RefundPaymentDto> {
        val result = mutableListOf<RefundPaymentDto>()
        conn.prepareStatement(
            """
            SELECT id, obligation_id, amount_vnd, method, dedupe_reference, recipient_snapshot, paid_at, created_at
            FROM refund_payments
            WHERE obligation_id = ?
            ORDER BY paid_at DESC, created_at DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, obligationId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val snapshot = runCatching {
                        json.parseToJsonElement(row.getString("recipient_snapshot")).jsonObject
                    }.getOrElse { JsonObject(emptyMap()) }
                    result += RefundPaymentDto(
                        refundPaymentId = row.getObject("id", UUID::class.java).toString(),
                        obligationId = row.getObject("obligation_id", UUID::class.java).toString(),
                        amountVnd = row.getLong("amount_vnd"),
                        method = row.getString("method"),
                        referenceText = row.getString("dedupe_reference"),
                        recipientSnapshot = snapshot,
                        paidAt = row.getTimestamp("paid_at").toInstant().toString(),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return result
    }

    fun loadRefundPaymentsForBooking(conn: Connection, bookingId: UUID): List<RefundPaymentDto> {
        val result = mutableListOf<RefundPaymentDto>()
        conn.prepareStatement(
            """
            SELECT rp.id, rp.obligation_id, rp.amount_vnd, rp.method, rp.dedupe_reference,
                   rp.recipient_snapshot, rp.paid_at, rp.created_at
            FROM refund_payments rp
            JOIN refund_obligations ro ON ro.id = rp.obligation_id
            WHERE ro.booking_id = ?
            ORDER BY rp.paid_at DESC, rp.created_at DESC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val snapshot = runCatching {
                        json.parseToJsonElement(row.getString("recipient_snapshot")).jsonObject
                    }.getOrElse { JsonObject(emptyMap()) }
                    result += RefundPaymentDto(
                        refundPaymentId = row.getObject("id", UUID::class.java).toString(),
                        obligationId = row.getObject("obligation_id", UUID::class.java).toString(),
                        amountVnd = row.getLong("amount_vnd"),
                        method = row.getString("method"),
                        referenceText = row.getString("dedupe_reference"),
                        recipientSnapshot = snapshot,
                        paidAt = row.getTimestamp("paid_at").toInstant().toString(),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return result
    }

    private fun loadRefundPaymentsForObligations(conn: Connection, obligationIds: List<UUID>): List<RefundPaymentDto> {
        if (obligationIds.isEmpty()) return emptyList()
        val result = mutableListOf<RefundPaymentDto>()
        val placeholders = obligationIds.joinToString(",") { "?" }
        conn.prepareStatement(
            """
            SELECT id, obligation_id, amount_vnd, method, dedupe_reference, recipient_snapshot, paid_at, created_at
            FROM refund_payments
            WHERE obligation_id IN ($placeholders)
            ORDER BY paid_at DESC, created_at DESC
            """.trimIndent()
        ).use { stmt ->
            obligationIds.forEachIndexed { idx, id -> stmt.setObject(idx + 1, id) }
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val snapshot = runCatching {
                        json.parseToJsonElement(row.getString("recipient_snapshot")).jsonObject
                    }.getOrElse { JsonObject(emptyMap()) }
                    result += RefundPaymentDto(
                        refundPaymentId = row.getObject("id", UUID::class.java).toString(),
                        obligationId = row.getObject("obligation_id", UUID::class.java).toString(),
                        amountVnd = row.getLong("amount_vnd"),
                        method = row.getString("method"),
                        referenceText = row.getString("dedupe_reference"),
                        recipientSnapshot = snapshot,
                        paidAt = row.getTimestamp("paid_at").toInstant().toString(),
                        createdAt = row.getTimestamp("created_at").toInstant().toString(),
                    )
                }
            }
        }
        return result
    }

    fun buildCustomerDetail(conn: Connection, changeRequestId: UUID, clock: Clock): ChangeRequestDetailDto {
        val meta = findChangeRequestMeta(conn, changeRequestId)
            ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
        val proposals = loadProposals(conn, changeRequestId)
        val primaryObligation = loadRefundObligationByChangeRequest(conn, changeRequestId)
        val supplementalObligations = if (findLatestRefundOwnerChangeRequestId(conn, meta.bookingId) == changeRequestId) {
            loadSupplementalRefundObligationsForBooking(conn, meta.bookingId)
        } else {
            emptyList()
        }
        val combinedObligations = (listOfNotNull(primaryObligation) + supplementalObligations)
            .sortedWith(
                compareBy<RefundSummaryDto> { if (it.status == "OPEN") 0 else 1 }
                    .thenByDescending { it.createdAt }
            )
        val obligation = combinedObligations.firstOrNull()
        val payments = loadRefundPaymentsForObligations(
            conn,
            combinedObligations.map { UUID.fromString(it.obligationId) },
        )
        return ChangeRequestDetailDto(
            changeRequestId = meta.id.toString(),
            bookingId = meta.bookingId.toString(),
            bookingCode = meta.bookingCode,
            bookingStatus = meta.bookingStatus,
            kind = meta.kind,
            status = meta.status,
            reason = meta.reason,
            acceptedProposalId = meta.acceptedProposalId?.toString(),
            rowVersion = meta.rowVersion,
            proposals = proposals,
            refundObligation = obligation,
            refundPayments = payments,
            resolvedAt = meta.resolvedAt,
            createdAt = meta.createdAt,
            fetchedAt = clock.instant().toString(),
        )
    }

    fun buildStaffDetail(
        conn: Connection,
        changeRequestId: UUID,
        permissions: StaffPermissionsDto,
        clock: Clock,
    ): StaffChangeRequestDetailDto {
        val meta = findChangeRequestMeta(conn, changeRequestId)
            ?: throw ApiException("NOT_FOUND", "Không tìm thấy đề nghị đổi/hủy.", 404)
        val info = conn.prepareStatement(
            """
            SELECT t.code AS trip_code, lo.name AS origin_name, ld.name AS destination_name, t.departure_at,
                   br.contact_name, br.contact_phone, tp.change_cancel_rules
            FROM bookings b
            JOIN trips t ON t.id = b.trip_id
            JOIN routes r ON r.id = t.route_id
            JOIN locations lo ON lo.id = r.origin_id
            JOIN locations ld ON ld.id = r.destination_id
            JOIN booking_revisions br ON br.id = b.current_revision_id
            JOIN trip_policies tp ON tp.id = br.policy_id
            WHERE b.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, meta.bookingId)
            stmt.executeQuery().use { row ->
                check(row.next())
                arrayOf(
                    row.getString("trip_code"),
                    row.getString("origin_name"),
                    row.getString("destination_name"),
                    row.getTimestamp("departure_at").toInstant().toString(),
                    row.getString("contact_name"),
                    row.getString("contact_phone"),
                    row.getString("change_cancel_rules"),
                )
            }
        }
        val proposals = loadProposals(conn, changeRequestId)
        val obligation = loadRefundObligationByChangeRequest(conn, changeRequestId)
        val payments = obligation?.let { loadRefundPayments(conn, UUID.fromString(it.obligationId)) }.orEmpty()
        val money = BookingProjection.loadMoneySummary(conn, meta.bookingId)
        val confirmCode = BookingProjection.loadActiveConfirmationCode(conn, meta.bookingId)
        return StaffChangeRequestDetailDto(
            changeRequestId = meta.id.toString(),
            bookingId = meta.bookingId.toString(),
            bookingCode = meta.bookingCode,
            bookingStatus = meta.bookingStatus,
            confirmationCode = confirmCode,
            tripId = meta.tripId.toString(),
            tripCode = info[0],
            originName = info[1],
            destinationName = info[2],
            departureAt = info[3],
            contactName = info[4],
            contactPhone = info[5],
            changeCancelRules = info[6],
            kind = meta.kind,
            status = meta.status,
            reason = meta.reason,
            acceptedProposalId = meta.acceptedProposalId?.toString(),
            rowVersion = meta.rowVersion,
            moneySummary = money,
            proposals = proposals,
            refundObligation = obligation,
            refundPayments = payments,
            myPermissions = permissions,
            resolvedAt = meta.resolvedAt,
            createdAt = meta.createdAt,
            fetchedAt = clock.instant().toString(),
        )
    }

    fun buildStaffRefundItem(
        conn: Connection,
        obligationId: UUID,
        permissions: StaffPermissionsDto,
    ): StaffRefundObligationItemDto {
        return conn.prepareStatement(
            """
            SELECT ro.id, ro.booking_id, ro.change_request_id, ro.authorized_vnd, ro.status,
                   ro.reason, ro.row_version, ro.created_at,
                   b.code AS booking_code, b.status AS booking_status,
                   b.trip_id, t.code AS trip_code, lo.name AS origin_name, ld.name AS destination_name, t.departure_at,
                   br.contact_name, br.contact_phone,
                   COALESCE((SELECT SUM(rp.amount_vnd) FROM refund_payments rp WHERE rp.obligation_id = ro.id), 0)::bigint AS refunded_vnd
            FROM refund_obligations ro
            JOIN bookings b ON b.id = ro.booking_id
            JOIN trips t ON t.id = b.trip_id
            JOIN routes r ON r.id = t.route_id
            JOIN locations lo ON lo.id = r.origin_id
            JOIN locations ld ON ld.id = r.destination_id
            JOIN booking_revisions br ON br.id = b.current_revision_id
            WHERE ro.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, obligationId)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy nghĩa vụ hoàn tiền.", 404)
                val authorized = row.getLong("authorized_vnd")
                val refunded = row.getLong("refunded_vnd")
                StaffRefundObligationItemDto(
                    obligationId = obligationId.toString(),
                    bookingId = row.getObject("booking_id", UUID::class.java).toString(),
                    bookingCode = row.getString("booking_code"),
                    bookingStatus = row.getString("booking_status"),
                    changeRequestId = row.getObject("change_request_id", UUID::class.java)?.toString(),
                    tripId = row.getObject("trip_id", UUID::class.java).toString(),
                    tripCode = row.getString("trip_code"),
                    originName = row.getString("origin_name"),
                    destinationName = row.getString("destination_name"),
                    departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                    contactName = row.getString("contact_name"),
                    contactPhone = row.getString("contact_phone"),
                    authorizedVnd = authorized,
                    refundedVnd = refunded,
                    refundRemainingVnd = maxOf(authorized - refunded, 0L),
                    status = row.getString("status"),
                    reason = row.getString("reason"),
                    rowVersion = row.getInt("row_version"),
                    payments = loadRefundPayments(conn, obligationId),
                    myPermissions = permissions,
                    createdAt = row.getTimestamp("created_at").toInstant().toString(),
                )
            }
        }
    }

    /** Validates that a replacement booking is eligible for CHANGE proposal/resolution. */
    fun validateReplacementEligibility(
        conn: Connection,
        oldOwnerId: UUID,
        oldOperatorId: UUID,
        oldBookingId: UUID,
        replacementBookingId: UUID,
        replacementQuoteId: UUID,
    ): ReplacementCheck {
        if (replacementBookingId == oldBookingId) {
            throw ApiException("REPLACEMENT_BOOKING_INVALID", "Đơn thay thế phải khác đơn gốc.", 409)
        }
        val row = conn.prepareStatement(
            """
            SELECT b.owner_id, b.trip_id, b.status, b.current_revision_id, b.current_quote_id,
                   t.operator_id, t.status AS trip_status, t.sellable_capacity,
                   br.seat_count,
                   COALESCE((SELECT SUM(sa.seat_count) FROM seat_allocations sa WHERE sa.trip_id = t.id AND sa.status IN ('ACTIVE','CONSUMED')), 0)::int AS used_seats,
                   q.revision_id AS quote_revision_id, q.status AS quote_status, q.total_vnd, q.prepay_vnd,
                   tp.prepay_required, tp.allow_cash_on_board,
                   EXISTS (SELECT 1 FROM quote_acceptances qa WHERE qa.quote_id = q.id AND qa.accepted_by = b.owner_id) AS quote_accepted
            FROM bookings b
            JOIN trips t ON t.id = b.trip_id
            JOIN booking_revisions br ON br.id = b.current_revision_id
            JOIN trip_policies tp ON tp.id = br.policy_id
            LEFT JOIN quotes q ON q.id = ? AND q.booking_id = b.id
            WHERE b.id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, replacementQuoteId)
            stmt.setObject(2, replacementBookingId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) {
                    throw ApiException("REPLACEMENT_BOOKING_INVALID", "Không tìm thấy đơn thay thế.", 409)
                }
                ReplacementRow(
                    ownerId = rs.getObject("owner_id", UUID::class.java),
                    operatorId = rs.getObject("operator_id", UUID::class.java),
                    tripId = rs.getObject("trip_id", UUID::class.java),
                    tripStatus = rs.getString("trip_status"),
                    bookingStatus = rs.getString("status"),
                    revisionId = rs.getObject("current_revision_id", UUID::class.java),
                    currentQuoteId = rs.getObject("current_quote_id", UUID::class.java),
                    quoteRevisionId = rs.getObject("quote_revision_id", UUID::class.java),
                    quoteStatus = rs.getString("quote_status"),
                    quoteTotalVnd = rs.getLong("total_vnd"),
                    quotePrepayVnd = rs.getLong("prepay_vnd"),
                    prepayRequired = rs.getBoolean("prepay_required"),
                    allowCashOnBoard = rs.getBoolean("allow_cash_on_board"),
                    quoteAccepted = rs.getBoolean("quote_accepted"),
                    seatCount = rs.getInt("seat_count"),
                    sellableCapacity = rs.getInt("sellable_capacity"),
                    usedSeats = rs.getInt("used_seats"),
                )
            }
        }
        if (row.ownerId != oldOwnerId) {
            throw ApiException("REPLACEMENT_BOOKING_INVALID", "Đơn thay thế phải thuộc cùng hành khách.", 409)
        }
        if (row.operatorId != oldOperatorId) {
            throw ApiException("CROSS_OPERATOR_RESCHEDULE_NOT_ALLOWED", "Không hỗ trợ đổi chuyến chéo nhà xe khác.", 409)
        }
        if (row.bookingStatus != "WAITING_CONFIRMATION") {
            throw ApiException("REPLACEMENT_BOOKING_INVALID", "Đơn thay thế phải ở trạng thái WAITING_CONFIRMATION.", 409)
        }
        if (row.currentQuoteId != replacementQuoteId || row.quoteRevisionId != row.revisionId || row.quoteStatus != "OFFERED" || !row.quoteAccepted) {
            throw ApiException("REPLACEMENT_BOOKING_INVALID", "Đơn thay thế chưa có báo giá hiện hành được khách đồng ý.", 409)
        }
        val luggage = BookingProjection.loadLuggageItems(conn, row.revisionId)
        val latestRev = BookingProjection.loadReviewsForRevision(conn, row.revisionId).firstOrNull()
        val luggageAccepted = latestRev != null &&
            latestRev.decision == "ACCEPTED" &&
            luggage.all { item -> latestRev.luggageDecisions.any { d -> d.luggageItemId == item.id && d.decision == "ACCEPTED" } }
        if (!luggageAccepted) {
            throw ApiException("LUGGAGE_NOT_ACCEPTED", "Đơn thay thế chưa duyệt ACCEPTED đủ 100% hành lý.", 409)
        }
        return ReplacementCheck(
            tripId = row.tripId,
            tripStatus = row.tripStatus,
            revisionId = row.revisionId,
            seatCount = row.seatCount,
            sellableCapacity = row.sellableCapacity,
            usedSeats = row.usedSeats,
            quoteTotalVnd = row.quoteTotalVnd,
            quotePrepayVnd = row.quotePrepayVnd,
            prepayRequired = row.prepayRequired,
            allowCashOnBoard = row.allowCashOnBoard,
        )
    }

    private data class ReplacementRow(
        val ownerId: UUID,
        val operatorId: UUID,
        val tripId: UUID,
        val tripStatus: String,
        val bookingStatus: String,
        val revisionId: UUID,
        val currentQuoteId: UUID?,
        val quoteRevisionId: UUID?,
        val quoteStatus: String?,
        val quoteTotalVnd: Long,
        val quotePrepayVnd: Long,
        val prepayRequired: Boolean,
        val allowCashOnBoard: Boolean,
        val quoteAccepted: Boolean,
        val seatCount: Int,
        val sellableCapacity: Int,
        val usedSeats: Int,
    )

    data class ReplacementCheck(
        val tripId: UUID,
        val tripStatus: String,
        val revisionId: UUID,
        val seatCount: Int,
        val sellableCapacity: Int,
        val usedSeats: Int,
        val quoteTotalVnd: Long,
        val quotePrepayVnd: Long,
        val prepayRequired: Boolean,
        val allowCashOnBoard: Boolean,
    )
}
