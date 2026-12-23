package com.veque.backend.feature.trips

import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.operation.ApiException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.sql.Connection
import java.sql.Timestamp
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeParseException
import java.util.UUID

val VIETNAM_ZONE: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")

object TripValidation {
    val allowedTripStatuses = setOf("DRAFT", "OPEN", "CLOSED", "DEPARTED", "COMPLETED", "CANCELLED")
    val allowedStaffTripFilters = allowedTripStatuses + "FULL"

    fun parseUuid(raw: String?, fieldName: String): UUID {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin đã nhập.", 422, mapOf(fieldName to "Trường bắt buộc."))
        }
        return try {
            UUID.fromString(value)
        } catch (_: IllegalArgumentException) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin đã nhập.", 422, mapOf(fieldName to "Mã UUID không hợp lệ."))
        }
    }

    fun validateSearchParams(
        originRaw: String?,
        destinationRaw: String?,
        dateRaw: String?,
        clock: Clock,
    ): TripSearchQuery {
        val fields = linkedMapOf<String, String>()
        val originId = try {
            if (originRaw.isNullOrBlank()) {
                fields["originId"] = "Vui lòng chọn nơi đi."
                null
            } else UUID.fromString(originRaw.trim())
        } catch (_: IllegalArgumentException) {
            fields["originId"] = "Mã nơi đi không hợp lệ."
            null
        }
        val destinationId = try {
            if (destinationRaw.isNullOrBlank()) {
                fields["destinationId"] = "Vui lòng chọn nơi đến."
                null
            } else UUID.fromString(destinationRaw.trim())
        } catch (_: IllegalArgumentException) {
            fields["destinationId"] = "Mã nơi đến không hợp lệ."
            null
        }
        if (originId != null && destinationId != null && originId == destinationId) {
            fields["destinationId"] = "Nơi đến phải khác nơi đi."
        }
        val date = try {
            if (dateRaw.isNullOrBlank()) {
                fields["date"] = "Vui lòng chọn ngày đi."
                null
            } else {
                val parsed = LocalDate.parse(dateRaw.trim())
                val todayVn = LocalDate.now(clock.withZone(VIETNAM_ZONE))
                if (parsed.isBefore(todayVn)) {
                    fields["date"] = "Không thể chọn ngày khởi hành đã qua."
                    null
                } else parsed
            }
        } catch (_: DateTimeParseException) {
            fields["date"] = "Ngày phải có định dạng YYYY-MM-DD."
            null
        }

        if (fields.isNotEmpty() || originId == null || destinationId == null || date == null) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra điều kiện tìm chuyến.", 422, fields)
        }
        return TripSearchQuery(originId, destinationId, date)
    }

    fun validateOptionalStatus(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val normalized = raw.trim().uppercase()
        if (normalized !in allowedTripStatuses) {
            throw ApiException(
                "VALIDATION_ERROR",
                "Trạng thái chuyến không hợp lệ.",
                422,
                mapOf("status" to "Chỉ chấp nhận: ${allowedTripStatuses.joinToString(", ")}."),
            )
        }
        return normalized
    }

    /** Supports derived "FULL" filter (OPEN trips with 0 remaining seats) on staff trip list. */
    fun validateStaffTripFilter(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val normalized = raw.trim().uppercase()
        if (normalized !in allowedStaffTripFilters) {
            throw ApiException(
                "VALIDATION_ERROR",
                "Trạng thái chuyến không hợp lệ.",
                422,
                mapOf("status" to "Chỉ chấp nhận: ${allowedStaffTripFilters.joinToString(", ")}."),
            )
        }
        return normalized
    }
}

data class TripSearchQuery(
    val originId: UUID,
    val destinationId: UUID,
    val date: LocalDate,
)

class PublicTripService(
    private val transactions: TransactionRunner,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun getLocations(): LocationsResponse = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { connection ->
        val items = mutableListOf<LocationDto>()
        connection.prepareStatement(
            "SELECT id, code, name, parent_id FROM locations WHERE status = 'ACTIVE' ORDER BY name ASC, code ASC"
        ).use { stmt ->
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    items += LocationDto(
                        id = row.getObject("id", UUID::class.java).toString(),
                        code = row.getString("code"),
                        name = row.getString("name"),
                        parentId = row.getObject("parent_id", UUID::class.java)?.toString(),
                    )
                }
            }
        }
        LocationsResponse(fetchedAt = clock.instant().toString(), items = items)
    }

    fun searchTrips(originRaw: String?, destinationRaw: String?, dateRaw: String?): PublicTripsResponse {
        val query = TripValidation.validateSearchParams(originRaw, destinationRaw, dateRaw, clock)
        val startUtc = query.date.atStartOfDay(VIETNAM_ZONE).toInstant()
        val endUtc = query.date.plusDays(1).atStartOfDay(VIETNAM_ZONE).toInstant()

        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { connection ->
            val items = mutableListOf<PublicTripSummaryDto>()
            connection.prepareStatement(
                """
                SELECT t.id AS trip_id, t.code, t.operator_id, o.name AS operator_name,
                       r.origin_id, lo.name AS origin_name,
                       r.destination_id, ld.name AS destination_name,
                       t.departure_at, t.arrival_estimate_at,
                       t.base_fare_vnd, t.sellable_capacity,
                       GREATEST(t.sellable_capacity - COALESCE(SUM(sa.seat_count), 0), 0)::int AS available_seats,
                       p.allow_cash_on_board, p.allow_bank_transfer, p.prepay_required,
                       t.status, t.row_version
                FROM trips t
                JOIN operators o ON o.id = t.operator_id
                JOIN routes r ON r.id = t.route_id
                JOIN locations lo ON lo.id = r.origin_id
                JOIN locations ld ON ld.id = r.destination_id
                JOIN trip_policies p ON p.id = t.current_policy_id AND p.trip_id = t.id
                LEFT JOIN seat_allocations sa ON sa.trip_id = t.id AND sa.status IN ('ACTIVE', 'CONSUMED')
                WHERE r.origin_id = ?
                  AND r.destination_id = ?
                  AND t.departure_at >= ?
                  AND t.departure_at < ?
                  AND t.status = 'OPEN'
                  AND o.status = 'ACTIVE'
                GROUP BY t.id, o.name, r.origin_id, lo.name, r.destination_id, ld.name,
                         p.allow_cash_on_board, p.allow_bank_transfer, p.prepay_required
                ORDER BY t.departure_at ASC, t.code ASC
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, query.originId)
                stmt.setObject(2, query.destinationId)
                stmt.setTimestamp(3, Timestamp.from(startUtc))
                stmt.setTimestamp(4, Timestamp.from(endUtc))
                stmt.executeQuery().use { row ->
                    while (row.next()) {
                        items += PublicTripSummaryDto(
                            tripId = row.getObject("trip_id", UUID::class.java).toString(),
                            code = row.getString("code"),
                            operatorId = row.getObject("operator_id", UUID::class.java).toString(),
                            operatorName = row.getString("operator_name"),
                            originId = row.getObject("origin_id", UUID::class.java).toString(),
                            originName = row.getString("origin_name"),
                            destinationId = row.getObject("destination_id", UUID::class.java).toString(),
                            destinationName = row.getString("destination_name"),
                            departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                            arrivalEstimateAt = row.getTimestamp("arrival_estimate_at")?.toInstant()?.toString(),
                            baseFareVnd = row.getLong("base_fare_vnd"),
                            sellableCapacity = row.getInt("sellable_capacity"),
                            availableSeats = row.getInt("available_seats"),
                            allowCashOnBoard = row.getBoolean("allow_cash_on_board"),
                            allowBankTransfer = row.getBoolean("allow_bank_transfer"),
                            prepayRequired = row.getBoolean("prepay_required"),
                            status = row.getString("status"),
                            rowVersion = row.getInt("row_version"),
                        )
                    }
                }
            }
            PublicTripsResponse(fetchedAt = clock.instant().toString(), items = items)
        }
    }

    fun getTripDetail(tripIdRaw: String?): PublicTripDetailDto {
        val tripId = TripValidation.parseUuid(tripIdRaw, "tripId")
        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { connection ->
            val header = loadPublicTripHeader(connection, tripId)
                ?: throw ApiException("NOT_FOUND", "Không tìm thấy chuyến xe.", 404)
            val stops = loadTripStops(connection, tripId)
            val policy = loadTripPolicy(connection, header.policyId, json)
                ?: throw ApiException("NOT_FOUND", "Không tìm thấy chính sách chuyến xe.", 404)

            PublicTripDetailDto(
                tripId = tripId.toString(),
                code = header.code,
                operator = TripOperatorDto(
                    id = header.operatorId.toString(),
                    name = header.operatorName,
                    contactPhone = header.operatorPhone,
                ),
                originName = header.originName,
                destinationName = header.destinationName,
                departureAt = header.departureAt,
                arrivalEstimateAt = header.arrivalEstimateAt,
                baseFareVnd = header.baseFareVnd,
                sellableCapacity = header.sellableCapacity,
                availableSeats = header.availableSeats,
                status = header.status,
                rowVersion = header.rowVersion,
                stops = stops,
                policy = policy,
                fetchedAt = clock.instant().toString(),
            )
        }
    }

    private data class PublicHeaderRow(
        val code: String,
        val operatorId: UUID,
        val operatorName: String,
        val operatorPhone: String,
        val originName: String,
        val destinationName: String,
        val departureAt: String,
        val arrivalEstimateAt: String?,
        val baseFareVnd: Long,
        val sellableCapacity: Int,
        val availableSeats: Int,
        val status: String,
        val rowVersion: Int,
        val policyId: UUID,
    )

    private fun loadPublicTripHeader(connection: Connection, tripId: UUID): PublicHeaderRow? {
        connection.prepareStatement(
            """
            SELECT t.code, t.operator_id, o.name AS operator_name, o.contact_phone,
                   lo.name AS origin_name, ld.name AS destination_name,
                   t.departure_at, t.arrival_estimate_at,
                   t.base_fare_vnd, t.sellable_capacity,
                   GREATEST(t.sellable_capacity - COALESCE(SUM(sa.seat_count), 0), 0)::int AS available_seats,
                   t.status, t.row_version, t.current_policy_id
            FROM trips t
            JOIN operators o ON o.id = t.operator_id
            JOIN routes r ON r.id = t.route_id
            JOIN locations lo ON lo.id = r.origin_id
            JOIN locations ld ON ld.id = r.destination_id
            LEFT JOIN seat_allocations sa ON sa.trip_id = t.id AND sa.status IN ('ACTIVE', 'CONSUMED')
            WHERE t.id = ?
              AND t.status = 'OPEN'
              AND t.current_policy_id IS NOT NULL
              AND o.status = 'ACTIVE'
            GROUP BY t.id, o.name, o.contact_phone, lo.name, ld.name
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, tripId)
            stmt.executeQuery().use { row ->
                if (!row.next()) return null
                return PublicHeaderRow(
                    code = row.getString("code"),
                    operatorId = row.getObject("operator_id", UUID::class.java),
                    operatorName = row.getString("operator_name"),
                    operatorPhone = row.getString("contact_phone"),
                    originName = row.getString("origin_name"),
                    destinationName = row.getString("destination_name"),
                    departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                    arrivalEstimateAt = row.getTimestamp("arrival_estimate_at")?.toInstant()?.toString(),
                    baseFareVnd = row.getLong("base_fare_vnd"),
                    sellableCapacity = row.getInt("sellable_capacity"),
                    availableSeats = row.getInt("available_seats"),
                    status = row.getString("status"),
                    rowVersion = row.getInt("row_version"),
                    policyId = row.getObject("current_policy_id", UUID::class.java),
                )
            }
        }
    }
}

internal fun loadTripStops(connection: Connection, tripId: UUID): List<TripStopDto> {
    val stops = mutableListOf<TripStopDto>()
    connection.prepareStatement(
        """
        SELECT id, sequence_no, name, address_text, can_pickup, can_dropoff, planned_at
        FROM trip_stops
        WHERE trip_id = ?
        ORDER BY sequence_no ASC
        """.trimIndent()
    ).use { stmt ->
        stmt.setObject(1, tripId)
        stmt.executeQuery().use { row ->
            while (row.next()) {
                stops += TripStopDto(
                    id = row.getObject("id", UUID::class.java).toString(),
                    sequenceNo = row.getInt("sequence_no"),
                    name = row.getString("name"),
                    addressText = row.getString("address_text"),
                    canPickup = row.getBoolean("can_pickup"),
                    canDropoff = row.getBoolean("can_dropoff"),
                    plannedAt = row.getTimestamp("planned_at")?.toInstant()?.toString(),
                )
            }
        }
    }
    return stops
}

internal fun loadTripPolicy(connection: Connection, policyId: UUID, json: Json): TripPolicyDto? {
    connection.prepareStatement(
        """
        SELECT id, version_no, child_rules, luggage_rules, change_cancel_rules,
               allow_cash_on_board, allow_bank_transfer, prepay_required,
               payee_snapshot::text AS payee_text, published_at
        FROM trip_policies
        WHERE id = ?
        """.trimIndent()
    ).use { stmt ->
        stmt.setObject(1, policyId)
        stmt.executeQuery().use { row ->
            if (!row.next()) return null
            val payee = runCatching { json.parseToJsonElement(row.getString("payee_text")).jsonObject }
                .getOrElse { JsonObject(emptyMap()) }
            return TripPolicyDto(
                id = row.getObject("id", UUID::class.java).toString(),
                versionNo = row.getInt("version_no"),
                childRules = row.getString("child_rules"),
                luggageRules = row.getString("luggage_rules"),
                changeCancelRules = row.getString("change_cancel_rules"),
                allowCashOnBoard = row.getBoolean("allow_cash_on_board"),
                allowBankTransfer = row.getBoolean("allow_bank_transfer"),
                prepayRequired = row.getBoolean("prepay_required"),
                payeeSnapshot = payee,
                publishedAt = row.getTimestamp("published_at")?.toInstant()?.toString(),
            )
        }
    }
}
