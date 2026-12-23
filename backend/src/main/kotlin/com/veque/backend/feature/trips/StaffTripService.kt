package com.veque.backend.feature.trips

import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.operation.ApiException
import com.veque.backend.feature.auth.toDto
import kotlinx.serialization.json.Json
import java.sql.Connection
import java.time.Clock
import java.util.UUID

class StaffTripService(
    private val transactions: TransactionRunner,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun listTrips(authSubject: String, statusRaw: String?): StaffTripsResponse {
        val statusFilter = TripValidation.validateStaffTripFilter(statusRaw)
        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { connection ->
            val userId = findActiveUserIdBySubject(connection, authSubject)
            val assignments = authorizationPolicy.requireStaffScope(connection, userId)
            val allTripsOperatorIds = assignments.filter { it.scope == "ALL_TRIPS" }.map { it.operatorId }.toSet()
            val assignedTripIds = assignments.filter { it.scope == "ASSIGNED_TRIPS" }.flatMap { it.assignedTripIds }.toSet()

            if (allTripsOperatorIds.isEmpty() && assignedTripIds.isEmpty()) {
                return@run StaffTripsResponse(fetchedAt = clock.instant().toString(), items = emptyList())
            }

            val scopeByOperator = assignments.associateBy { it.operatorId }
            val clauses = mutableListOf<String>()
            val params = mutableListOf<Any>()

            if (allTripsOperatorIds.isNotEmpty()) {
                clauses += "t.operator_id IN (${allTripsOperatorIds.joinToString(",") { "?" }})"
                params.addAll(allTripsOperatorIds)
            }
            if (assignedTripIds.isNotEmpty()) {
                clauses += "t.id IN (${assignedTripIds.joinToString(",") { "?" }})"
                params.addAll(assignedTripIds)
            }

            val whereParts = mutableListOf("(${clauses.joinToString(" OR ")})")
            val havingClause = when (statusFilter) {
                "FULL" -> {
                    whereParts += "t.status = 'OPEN'"
                    "HAVING GREATEST(t.sellable_capacity - COALESCE(SUM(sa.seat_count), 0), 0) = 0"
                }
                "OPEN" -> {
                    whereParts += "t.status = 'OPEN'"
                    "HAVING GREATEST(t.sellable_capacity - COALESCE(SUM(sa.seat_count), 0), 0) > 0"
                }
                null -> ""
                else -> {
                    whereParts += "t.status = ?"
                    params += statusFilter
                    ""
                }
            }

            val sql = """
                SELECT t.id AS trip_id, t.code, t.operator_id, o.name AS operator_name,
                       lo.name AS origin_name, ld.name AS destination_name,
                       t.departure_at, t.arrival_estimate_at,
                       t.base_fare_vnd, t.sellable_capacity,
                       COALESCE(SUM(sa.seat_count), 0)::int AS confirmed_seats,
                       GREATEST(t.sellable_capacity - COALESCE(SUM(sa.seat_count), 0), 0)::int AS available_seats,
                       t.status, t.row_version
                FROM trips t
                JOIN operators o ON o.id = t.operator_id
                JOIN routes r ON r.id = t.route_id
                JOIN locations lo ON lo.id = r.origin_id
                JOIN locations ld ON ld.id = r.destination_id
                LEFT JOIN seat_allocations sa ON sa.trip_id = t.id AND sa.status IN ('ACTIVE', 'CONSUMED')
                WHERE ${whereParts.joinToString(" AND ")}
                GROUP BY t.id, o.name, lo.name, ld.name
                $havingClause
                ORDER BY t.departure_at ASC, t.code ASC
            """.trimIndent()

            val items = mutableListOf<StaffTripSummaryDto>()
            connection.prepareStatement(sql).use { stmt ->
                params.forEachIndexed { index, param -> stmt.setObject(index + 1, param) }
                stmt.executeQuery().use { row ->
                    while (row.next()) {
                        val operatorId = row.getObject("operator_id", UUID::class.java)
                        val assignment = scopeByOperator[operatorId]
                        items += StaffTripSummaryDto(
                            tripId = row.getObject("trip_id", UUID::class.java).toString(),
                            code = row.getString("code"),
                            operatorId = operatorId.toString(),
                            operatorName = row.getString("operator_name"),
                            originName = row.getString("origin_name"),
                            destinationName = row.getString("destination_name"),
                            departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                            arrivalEstimateAt = row.getTimestamp("arrival_estimate_at")?.toInstant()?.toString(),
                            baseFareVnd = row.getLong("base_fare_vnd"),
                            sellableCapacity = row.getInt("sellable_capacity"),
                            confirmedSeats = row.getInt("confirmed_seats"),
                            availableSeats = row.getInt("available_seats"),
                            status = row.getString("status"),
                            rowVersion = row.getInt("row_version"),
                            accessScope = assignment?.scope ?: "ASSIGNED_TRIPS",
                        )
                    }
                }
            }
            StaffTripsResponse(fetchedAt = clock.instant().toString(), items = items)
        }
    }

    fun getTripDetail(authSubject: String, tripIdRaw: String?): StaffTripDetailDto {
        val tripId = TripValidation.parseUuid(tripIdRaw, "tripId")
        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { connection ->
            val userId = findActiveUserIdBySubject(connection, authSubject)
            // Always verify staff active + exact trip scope (ALL_TRIPS or trip_staff) directly from DB.
            val matching = authorizationPolicy.requireStaffScope(connection, userId, tripId = tripId)
            val assignment = matching.first()

            val detail = connection.prepareStatement(
                """
                SELECT t.code, t.operator_id, o.name AS operator_name, o.contact_phone,
                       lo.name AS origin_name, ld.name AS destination_name,
                       t.departure_at, t.arrival_estimate_at,
                       t.base_fare_vnd, t.sellable_capacity,
                       COALESCE(SUM(sa.seat_count), 0)::int AS confirmed_seats,
                       GREATEST(t.sellable_capacity - COALESCE(SUM(sa.seat_count), 0), 0)::int AS available_seats,
                       t.status, t.row_version, t.current_policy_id
                FROM trips t
                JOIN operators o ON o.id = t.operator_id
                JOIN routes r ON r.id = t.route_id
                JOIN locations lo ON lo.id = r.origin_id
                JOIN locations ld ON ld.id = r.destination_id
                LEFT JOIN seat_allocations sa ON sa.trip_id = t.id AND sa.status IN ('ACTIVE', 'CONSUMED')
                WHERE t.id = ?
                GROUP BY t.id, o.name, o.contact_phone, lo.name, ld.name
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, tripId)
                stmt.executeQuery().use { row ->
                    if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy chuyến xe.", 404)
                    val policyId = row.getObject("current_policy_id", UUID::class.java)
                    StaffTripDetailDto(
                        tripId = tripId.toString(),
                        code = row.getString("code"),
                        operator = TripOperatorDto(
                            id = row.getObject("operator_id", UUID::class.java).toString(),
                            name = row.getString("operator_name"),
                            contactPhone = row.getString("contact_phone"),
                        ),
                        originName = row.getString("origin_name"),
                        destinationName = row.getString("destination_name"),
                        departureAt = row.getTimestamp("departure_at").toInstant().toString(),
                        arrivalEstimateAt = row.getTimestamp("arrival_estimate_at")?.toInstant()?.toString(),
                        baseFareVnd = row.getLong("base_fare_vnd"),
                        sellableCapacity = row.getInt("sellable_capacity"),
                        confirmedSeats = row.getInt("confirmed_seats"),
                        availableSeats = row.getInt("available_seats"),
                        status = row.getString("status"),
                        rowVersion = row.getInt("row_version"),
                        accessScope = assignment.scope,
                        stops = loadTripStops(connection, tripId),
                        policy = policyId?.let { loadTripPolicy(connection, it, json) },
                        myPermissions = assignment.permissions.toDto(),
                        fetchedAt = clock.instant().toString(),
                    )
                }
            }
            detail
        }
    }

    private fun findActiveUserIdBySubject(connection: Connection, authSubject: String): UUID {
        connection.prepareStatement("SELECT id, status FROM users WHERE auth_subject = ?").use { stmt ->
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
}
