package com.veque.backend.feature.trips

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

class StaffTripManagementService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val tripCodeRegex = Regex("^[A-Z0-9_-]{3,40}$")
    private val editableStatuses = setOf("DRAFT", "OPEN", "CLOSED")

    fun getCreationMetadata(authSubject: String): StaffRoutesMetadataResponse =
        transactions.run(Connection.TRANSACTION_READ_COMMITTED) { conn ->
            val userId = findActiveUserId(conn, authSubject)
            val assignments = authorizationPolicy.requireStaffScope(conn, userId)
            val operators = mutableListOf<StaffOperatorOptionDto>()
            val phoneByOp = mutableMapOf<UUID, String>()
            val opIds = assignments.map { it.operatorId }.distinct()
            if (opIds.isNotEmpty()) {
                val placeholders = opIds.joinToString(",") { "?" }
                conn.prepareStatement("SELECT id, contact_phone FROM operators WHERE id IN ($placeholders)").use { stmt ->
                    opIds.forEachIndexed { i, id -> stmt.setObject(i + 1, id) }
                    stmt.executeQuery().use { row ->
                        while (row.next()) {
                            phoneByOp[row.getObject("id", UUID::class.java)] = row.getString("contact_phone")
                        }
                    }
                }
            }
            assignments.forEach { a ->
                operators += StaffOperatorOptionDto(
                    operatorId = a.operatorId.toString(),
                    name = a.operatorName,
                    contactPhone = phoneByOp[a.operatorId].orEmpty(),
                    scope = a.scope,
                    canManageTrips = a.permissions.canManageTrips,
                )
            }

            val routes = mutableListOf<StaffRouteOptionDto>()
            conn.prepareStatement(
                """
                SELECT r.id, r.name, r.origin_id, lo.name AS origin_name, r.destination_id, ld.name AS destination_name
                FROM routes r
                JOIN locations lo ON lo.id = r.origin_id
                JOIN locations ld ON ld.id = r.destination_id
                ORDER BY lo.name ASC, ld.name ASC, r.name ASC
                """.trimIndent()
            ).use { stmt ->
                stmt.executeQuery().use { row ->
                    while (row.next()) {
                        routes += StaffRouteOptionDto(
                            routeId = row.getObject("id", UUID::class.java).toString(),
                            name = row.getString("name"),
                            originId = row.getObject("origin_id", UUID::class.java).toString(),
                            originName = row.getString("origin_name"),
                            destinationId = row.getObject("destination_id", UUID::class.java).toString(),
                            destinationName = row.getString("destination_name"),
                        )
                    }
                }
            }

            val locations = mutableListOf<LocationDto>()
            conn.prepareStatement(
                "SELECT id, code, name, parent_id FROM locations WHERE status = 'ACTIVE' ORDER BY name ASC"
            ).use { stmt ->
                stmt.executeQuery().use { row ->
                    while (row.next()) {
                        locations += LocationDto(
                            id = row.getObject("id", UUID::class.java).toString(),
                            code = row.getString("code"),
                            name = row.getString("name"),
                            parentId = row.getObject("parent_id", UUID::class.java)?.toString(),
                        )
                    }
                }
            }

            StaffRoutesMetadataResponse(
                fetchedAt = clock.instant().toString(),
                operators = operators,
                routes = routes,
                locations = locations,
            )
        }

    fun createTrip(authSubject: String, key: UUID, request: CreateStaffTripRequest): StaffTripDetailDto {
        val operatorId = TripValidation.parseUuid(request.operatorId, "operatorId")
        val routeId = TripValidation.parseUuid(request.routeId, "routeId")
        val code = request.code.trim().uppercase()
        val fields = linkedMapOf<String, String>()

        if (!tripCodeRegex.matches(code)) {
            fields["code"] = "Mã chuyến phải gồm 3–40 ký tự chữ in hoa, số, '-' hoặc '_'."
        }
        val departureAt = parseInstant(request.departureAt, "departureAt", fields)
        val arrivalEstimateAt = request.arrivalEstimateAt?.takeIf { it.isNotBlank() }?.let {
            parseInstant(it, "arrivalEstimateAt", fields)
        }
        val now = clock.instant()
        if (departureAt != null && !departureAt.isAfter(now)) {
            fields["departureAt"] = "Giờ khởi hành của chuyến mới phải ở tương lai."
        }
        if (departureAt != null && arrivalEstimateAt != null && arrivalEstimateAt.isBefore(departureAt)) {
            fields["arrivalEstimateAt"] = "Giờ đến dự kiến không được trước giờ khởi hành."
        }
        if (request.sellableCapacity !in 1..100) {
            fields["sellableCapacity"] = "Sức chứa bán phải từ 1 đến 100 chỗ."
        }
        if (request.baseFareVnd < 0L) {
            fields["baseFareVnd"] = "Giá cơ sở không được âm."
        }

        val parsedStops = validateStops(request.stops, fields, prefix = "stops")
        validatePolicy(request.policy, fields, prefix = "policy")

        if (fields.isNotEmpty() || departureAt == null) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin chuyến xe.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val normalizedPayload = json.encodeToJsonElement(
            request.copy(
                code = code,
                stops = request.stops.sortedBy { it.sequenceNo },
            )
        )

        val element = operations.execute(
            actor = actorId,
            type = "CREATE_TRIP",
            key = key,
            payload = normalizedPayload,
            authorize = { conn ->
                val matching = authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    operatorId = operatorId,
                    requiredPermission = StaffPermission.MANAGE_TRIPS,
                )
                if (matching.none { it.scope == "ALL_TRIPS" }) {
                    throw ApiException("FORBIDDEN", "Chỉ nhân viên phạm vi ALL_TRIPS mới được tạo chuyến mới.", 403)
                }
            },
            business = { ctx ->
                val conn = ctx.connection
                val assignment = authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    operatorId = operatorId,
                    requiredPermission = StaffPermission.MANAGE_TRIPS,
                ).first { it.scope == "ALL_TRIPS" }

                // Verify route exists
                conn.prepareStatement("SELECT 1 FROM routes WHERE id = ?").use { stmt ->
                    stmt.setObject(1, routeId)
                    stmt.executeQuery().use { row ->
                        if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy tuyến đường.", 404)
                    }
                }

                val tripId = UUID.randomUUID()
                val policyId = UUID.randomUUID()
                val finalStatus = if (request.publishImmediately) "OPEN" else "DRAFT"

                try {
                    // Insert as DRAFT with null current_policy_id first to satisfy composite FK fkc_001.
                    conn.prepareStatement(
                        """
                        INSERT INTO trips(
                            id, operator_id, route_id, code, departure_at, arrival_estimate_at,
                            sellable_capacity, base_fare_vnd, current_policy_id, status, row_version
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, 'DRAFT', 1)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, tripId)
                        stmt.setObject(2, operatorId)
                        stmt.setObject(3, routeId)
                        stmt.setString(4, code)
                        stmt.setTimestamp(5, Timestamp.from(departureAt))
                        if (arrivalEstimateAt == null) stmt.setNull(6, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                        else stmt.setTimestamp(6, Timestamp.from(arrivalEstimateAt))
                        stmt.setInt(7, request.sellableCapacity)
                        stmt.setLong(8, request.baseFareVnd)
                        stmt.executeUpdate()
                    }
                } catch (ex: SQLException) {
                    if (ex.sqlState == "23505") {
                        throw ApiException("VERSION_CONFLICT", "Mã chuyến $code đã tồn tại.", 409, mapOf("code" to "Mã chuyến đã được sử dụng."))
                    }
                    throw ex
                }

                parsedStops.forEach { s ->
                    conn.prepareStatement(
                        """
                        INSERT INTO trip_stops(id, trip_id, sequence_no, name, address_text, can_pickup, can_dropoff, planned_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setObject(1, UUID.randomUUID())
                        stmt.setObject(2, tripId)
                        stmt.setInt(3, s.sequenceNo)
                        stmt.setString(4, s.name)
                        stmt.setString(5, s.addressText)
                        stmt.setBoolean(6, s.canPickup)
                        stmt.setBoolean(7, s.canDropoff)
                        if (s.plannedAt == null) stmt.setNull(8, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                        else stmt.setTimestamp(8, Timestamp.from(s.plannedAt))
                        stmt.executeUpdate()
                    }
                }

                insertTripPolicy(
                    conn = conn,
                    policyId = policyId,
                    tripId = tripId,
                    versionNo = 1,
                    policy = request.policy,
                    createdBy = actorId,
                    publishedAt = if (request.publishImmediately) clock.instant() else null,
                )

                conn.prepareStatement(
                    "UPDATE trips SET current_policy_id = ?, status = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, policyId)
                    stmt.setString(2, finalStatus)
                    stmt.setObject(3, tripId)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "CREATE_TRIP",
                    entityType = "trips",
                    entity = tripId,
                    after = buildJsonObject {
                        put("code", code)
                        put("status", finalStatus)
                        put("sellableCapacity", request.sellableCapacity)
                        put("baseFareVnd", request.baseFareVnd)
                    },
                )

                json.encodeToJsonElement(loadStaffTripDetail(conn, tripId, assignment.scope, assignment.permissions.toDto()))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    fun updateTrip(
        authSubject: String,
        tripIdRaw: String?,
        key: UUID,
        request: UpdateStaffTripRequest,
    ): StaffTripDetailDto {
        val tripId = TripValidation.parseUuid(tripIdRaw, "tripId")
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) {
            fields["expectedRowVersion"] = "Phiên bản chuyến phải lớn hơn 0."
        }
        val newDepartureAt = request.departureAt?.takeIf { it.isNotBlank() }?.let {
            parseInstant(it, "departureAt", fields)
        }
        val newArrivalAt = request.arrivalEstimateAt?.takeIf { it.isNotBlank() }?.let {
            parseInstant(it, "arrivalEstimateAt", fields)
        }
        if (request.sellableCapacity != null && request.sellableCapacity !in 1..100) {
            fields["sellableCapacity"] = "Sức chứa bán phải từ 1 đến 100 chỗ."
        }
        if (request.baseFareVnd != null && request.baseFareVnd < 0L) {
            fields["baseFareVnd"] = "Giá cơ sở không được âm."
        }
        val parsedStops = request.stops?.let { validateStops(it, fields, prefix = "stops") }

        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin cập nhật chuyến.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val normalizedPayload = json.encodeToJsonElement(request)

        val element = operations.execute(
            actor = actorId,
            type = "UPDATE_TRIP",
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
                ctx.locks.acquire(trips = listOf(tripId))
                val assignment = authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.MANAGE_TRIPS,
                ).first()

                val cur = loadTripRowForUpdate(conn, tripId)
                if (cur.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Chuyến xe vừa được cập nhật. Vui lòng tải phiên bản mới.", 409)
                }
                if (cur.status !in editableStatuses) {
                    throw ApiException("INVALID_TRIP_TRANSITION", "Không thể sửa chuyến ở trạng thái ${cur.status}.", 409)
                }

                val targetDeparture = newDepartureAt ?: cur.departureAt
                val targetArrival = if (request.arrivalEstimateAt != null) newArrivalAt else cur.arrivalEstimateAt
                if (targetArrival != null && targetArrival.isBefore(targetDeparture)) {
                    throw ApiException(
                        "VALIDATION_ERROR",
                        "Giờ đến dự kiến không được trước giờ khởi hành.",
                        422,
                        mapOf("arrivalEstimateAt" to "Phải sau hoặc bằng giờ khởi hành."),
                    )
                }

                val usedSeats = loadUsedSeats(conn, tripId)
                val targetCapacity = request.sellableCapacity ?: cur.sellableCapacity
                if (targetCapacity < usedSeats) {
                    throw ApiException(
                        "CAPACITY_BELOW_CONFIRMED",
                        "Không thể giảm sức chứa xuống $targetCapacity chỗ vì đã có $usedSeats chỗ xác nhận.",
                        409,
                    )
                }
                val targetFare = request.baseFareVnd ?: cur.baseFareVnd

                try {
                    conn.prepareStatement(
                        """
                        UPDATE trips
                        SET departure_at = ?, arrival_estimate_at = ?, sellable_capacity = ?, base_fare_vnd = ?,
                            row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP
                        WHERE id = ?
                        """.trimIndent()
                    ).use { stmt ->
                        stmt.setTimestamp(1, Timestamp.from(targetDeparture))
                        if (targetArrival == null) stmt.setNull(2, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                        else stmt.setTimestamp(2, Timestamp.from(targetArrival))
                        stmt.setInt(3, targetCapacity)
                        stmt.setLong(4, targetFare)
                        stmt.setObject(5, tripId)
                        stmt.executeUpdate()
                    }
                } catch (ex: SQLException) {
                    if (ex.message?.contains("Capacity below confirmed seats", ignoreCase = true) == true) {
                        throw ApiException(
                            "CAPACITY_BELOW_CONFIRMED",
                            "Không thể giảm sức chứa xuống dưới số chỗ đã xác nhận.",
                            409,
                        )
                    }
                    throw ex
                }

                if (parsedStops != null) {
                    reconcileTripStops(conn, tripId, parsedStops)
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "UPDATE_TRIP",
                    entityType = "trips",
                    entity = tripId,
                    before = buildJsonObject {
                        put("sellableCapacity", cur.sellableCapacity)
                        put("baseFareVnd", cur.baseFareVnd)
                        put("rowVersion", cur.rowVersion)
                    },
                    after = buildJsonObject {
                        put("sellableCapacity", targetCapacity)
                        put("baseFareVnd", targetFare)
                        put("rowVersion", cur.rowVersion + 1)
                    },
                )

                json.encodeToJsonElement(loadStaffTripDetail(conn, tripId, assignment.scope, assignment.permissions.toDto()))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    fun publishPolicy(
        authSubject: String,
        tripIdRaw: String?,
        key: UUID,
        request: PublishTripPolicyRequest,
    ): StaffTripDetailDto {
        val tripId = TripValidation.parseUuid(tripIdRaw, "tripId")
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) {
            fields["expectedRowVersion"] = "Phiên bản chuyến phải lớn hơn 0."
        }
        validatePolicy(request.policy, fields, prefix = "policy")
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin chính sách.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val normalizedPayload = json.encodeToJsonElement(request)

        val element = operations.execute(
            actor = actorId,
            type = "PUBLISH_TRIP_POLICY",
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
                ctx.locks.acquire(trips = listOf(tripId))
                val assignment = authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.MANAGE_TRIPS,
                ).first()

                val cur = loadTripRowForUpdate(conn, tripId)
                if (cur.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Chuyến xe vừa được cập nhật. Vui lòng tải phiên bản mới.", 409)
                }
                if (cur.status !in editableStatuses) {
                    throw ApiException("INVALID_TRIP_TRANSITION", "Không thể ban hành chính sách ở trạng thái ${cur.status}.", 409)
                }

                val nextVersion = conn.prepareStatement(
                    "SELECT COALESCE(MAX(version_no), 0) + 1 FROM trip_policies WHERE trip_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, tripId)
                    stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
                }

                val policyId = UUID.randomUUID()
                insertTripPolicy(
                    conn = conn,
                    policyId = policyId,
                    tripId = tripId,
                    versionNo = nextVersion,
                    policy = request.policy,
                    createdBy = actorId,
                    publishedAt = clock.instant(),
                )

                conn.prepareStatement(
                    "UPDATE trips SET current_policy_id = ?, row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                ).use { stmt ->
                    stmt.setObject(1, policyId)
                    stmt.setObject(2, tripId)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "PUBLISH_TRIP_POLICY",
                    entityType = "trip_policies",
                    entity = policyId,
                    after = buildJsonObject {
                        put("tripId", tripId.toString())
                        put("versionNo", nextVersion)
                        put("allowCashOnBoard", request.policy.allowCashOnBoard)
                        put("allowBankTransfer", request.policy.allowBankTransfer)
                        put("prepayRequired", request.policy.prepayRequired)
                    },
                )

                json.encodeToJsonElement(loadStaffTripDetail(conn, tripId, assignment.scope, assignment.permissions.toDto()))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    fun changeTripStatus(
        authSubject: String,
        tripIdRaw: String?,
        key: UUID,
        request: ChangeTripStatusRequest,
    ): StaffTripDetailDto {
        val tripId = TripValidation.parseUuid(tripIdRaw, "tripId")
        val target = request.targetStatus.trim().uppercase()
        val reason = request.reason?.trim()?.takeIf { it.isNotEmpty() }
        val fields = linkedMapOf<String, String>()
        if (request.expectedRowVersion <= 0) {
            fields["expectedRowVersion"] = "Phiên bản chuyến phải lớn hơn 0."
        }
        if (target !in setOf("OPEN", "CLOSED")) {
            throw ApiException(
                "INVALID_TRIP_TRANSITION",
                "Phase 3 chỉ hỗ trợ chuyển trạng thái OPEN hoặc CLOSED (hủy chuyến thuộc Phase 6).",
                409,
            )
        }
        if (reason != null && reason.length > 300) {
            fields["reason"] = "Lý do không được quá 300 ký tự."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra dữ liệu yêu cầu.", 422, fields)
        }

        val actorId = transactions.run(Connection.TRANSACTION_READ_COMMITTED) { findActiveUserId(it, authSubject) }
        val normalizedPayload = json.encodeToJsonElement(request.copy(targetStatus = target, reason = reason))

        val element = operations.execute(
            actor = actorId,
            type = "CHANGE_TRIP_STATUS",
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
                ctx.locks.acquire(trips = listOf(tripId))
                val assignment = authorizationPolicy.requireStaffScope(
                    connection = conn,
                    userId = actorId,
                    tripId = tripId,
                    requiredPermission = StaffPermission.MANAGE_TRIPS,
                ).first()

                val cur = loadTripRowForUpdate(conn, tripId)
                if (cur.rowVersion != request.expectedRowVersion) {
                    throw ApiException("VERSION_CONFLICT", "Chuyến xe vừa được cập nhật. Vui lòng tải phiên bản mới.", 409)
                }

                val allowed = (cur.status == "DRAFT" && target == "OPEN") ||
                    (cur.status == "OPEN" && target == "CLOSED") ||
                    (cur.status == "CLOSED" && target == "OPEN")
                if (!allowed) {
                    throw ApiException(
                        "INVALID_TRIP_TRANSITION",
                        "Không thể chuyển trạng thái chuyến từ ${cur.status} sang $target.",
                        409,
                    )
                }

                if (target == "OPEN") {
                    if (cur.currentPolicyId == null) {
                        throw ApiException("INVALID_TRIP_TRANSITION", "Cần thiết lập chính sách trước khi công bố chuyến.", 409)
                    }
                    if (!cur.departureAt.isAfter(clock.instant())) {
                        throw ApiException("INVALID_TRIP_TRANSITION", "Không thể mở bán chuyến đã quá giờ khởi hành.", 409)
                    }
                    val stops = loadTripStops(conn, tripId)
                    val hasValidPair = stops.any { p ->
                        p.canPickup && stops.any { d -> d.canDropoff && d.sequenceNo > p.sequenceNo }
                    }
                    if (stops.size < 2 || !hasValidPair) {
                        throw ApiException("INVALID_TRIP_TRANSITION", "Chuyến cần ít nhất 1 điểm đón trước 1 điểm trả trước khi công bố.", 409)
                    }
                    conn.prepareStatement(
                        "UPDATE trip_policies SET published_at = COALESCE(published_at, CURRENT_TIMESTAMP) WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, cur.currentPolicyId)
                        stmt.executeUpdate()
                    }
                }

                conn.prepareStatement(
                    "UPDATE trips SET status = ?, row_version = row_version + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?"
                ).use { stmt ->
                    stmt.setString(1, target)
                    stmt.setObject(2, tripId)
                    stmt.executeUpdate()
                }

                AuditWriter.write(
                    connection = conn,
                    actor = actorId,
                    operation = ctx.id,
                    action = "CHANGE_TRIP_STATUS",
                    entityType = "trips",
                    entity = tripId,
                    before = buildJsonObject { put("status", cur.status) },
                    after = buildJsonObject {
                        put("status", target)
                        if (reason != null) put("reason", reason)
                    },
                )

                json.encodeToJsonElement(loadStaffTripDetail(conn, tripId, assignment.scope, assignment.permissions.toDto()))
            },
        )
        return json.decodeFromJsonElement(element)
    }

    private fun reconcileTripStops(conn: Connection, tripId: UUID, stops: List<ParsedStop>) {
        val existingIds = mutableSetOf<UUID>()
        conn.prepareStatement("SELECT id FROM trip_stops WHERE trip_id = ?").use { stmt ->
            stmt.setObject(1, tripId)
            stmt.executeQuery().use { row ->
                while (row.next()) existingIds += row.getObject("id", UUID::class.java)
            }
        }
        val referencedIds = mutableSetOf<UUID>()
        conn.prepareStatement(
            """
            SELECT pickup_stop_id AS sid FROM booking_revisions WHERE trip_id = ?
            UNION
            SELECT dropoff_stop_id AS sid FROM booking_revisions WHERE trip_id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, tripId)
            stmt.setObject(2, tripId)
            stmt.executeQuery().use { row ->
                while (row.next()) referencedIds += row.getObject("sid", UUID::class.java)
            }
        }

        val incomingIds = stops.mapNotNull { it.id }.toSet()
        val unknownIds = incomingIds - existingIds
        if (unknownIds.isNotEmpty()) {
            throw ApiException(
                "VALIDATION_ERROR",
                "Có điểm dừng không thuộc chuyến xe này.",
                422,
                mapOf("stops" to "Mã điểm dừng không hợp lệ."),
            )
        }
        val deletedReferenced = referencedIds - incomingIds
        if (deletedReferenced.isNotEmpty()) {
            throw ApiException(
                "CAPACITY_BELOW_CONFIRMED",
                "Không thể xóa điểm dừng đã có yêu cầu đặt chỗ tham chiếu.",
                409,
            )
        }

        // Delete unreferenced removed stops first
        val toDelete = existingIds - incomingIds
        toDelete.forEach { id ->
            conn.prepareStatement("DELETE FROM trip_stops WHERE id = ? AND trip_id = ?").use { stmt ->
                stmt.setObject(1, id)
                stmt.setObject(2, tripId)
                stmt.executeUpdate()
            }
        }

        // Temporarily shift sequence_no on kept stops to avoid UNIQUE(trip_id, sequence_no) collisions during reorder.
        val tempStart = 1_000_000
        incomingIds.forEachIndexed { idx, id ->
            conn.prepareStatement("UPDATE trip_stops SET sequence_no = ? WHERE id = ? AND trip_id = ?").use { stmt ->
                stmt.setInt(1, tempStart + idx)
                stmt.setObject(2, id)
                stmt.setObject(3, tripId)
                stmt.executeUpdate()
            }
        }

        stops.forEach { s ->
            if (s.id != null) {
                conn.prepareStatement(
                    """
                    UPDATE trip_stops
                    SET sequence_no = ?, name = ?, address_text = ?, can_pickup = ?, can_dropoff = ?, planned_at = ?
                    WHERE id = ? AND trip_id = ?
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setInt(1, s.sequenceNo)
                    stmt.setString(2, s.name)
                    stmt.setString(3, s.addressText)
                    stmt.setBoolean(4, s.canPickup)
                    stmt.setBoolean(5, s.canDropoff)
                    if (s.plannedAt == null) stmt.setNull(6, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                    else stmt.setTimestamp(6, Timestamp.from(s.plannedAt))
                    stmt.setObject(7, s.id)
                    stmt.setObject(8, tripId)
                    stmt.executeUpdate()
                }
            } else {
                conn.prepareStatement(
                    """
                    INSERT INTO trip_stops(id, trip_id, sequence_no, name, address_text, can_pickup, can_dropoff, planned_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, UUID.randomUUID())
                    stmt.setObject(2, tripId)
                    stmt.setInt(3, s.sequenceNo)
                    stmt.setString(4, s.name)
                    stmt.setString(5, s.addressText)
                    stmt.setBoolean(6, s.canPickup)
                    stmt.setBoolean(7, s.canDropoff)
                    if (s.plannedAt == null) stmt.setNull(8, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                    else stmt.setTimestamp(8, Timestamp.from(s.plannedAt))
                    stmt.executeUpdate()
                }
            }
        }
    }

    private fun insertTripPolicy(
        conn: Connection,
        policyId: UUID,
        tripId: UUID,
        versionNo: Int,
        policy: TripPolicyInputDto,
        createdBy: UUID,
        publishedAt: Instant?,
    ) {
        conn.prepareStatement(
            """
            INSERT INTO trip_policies(
                id, trip_id, version_no, child_rules, luggage_rules, change_cancel_rules,
                allow_cash_on_board, allow_bank_transfer, prepay_required, payee_snapshot,
                created_by, published_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, policyId)
            stmt.setObject(2, tripId)
            stmt.setInt(3, versionNo)
            stmt.setString(4, policy.childRules.trim())
            stmt.setString(5, policy.luggageRules.trim())
            stmt.setString(6, policy.changeCancelRules.trim())
            stmt.setBoolean(7, policy.allowCashOnBoard)
            stmt.setBoolean(8, policy.allowBankTransfer)
            stmt.setBoolean(9, policy.prepayRequired)
            stmt.setString(10, policy.payeeSnapshot.toString())
            stmt.setObject(11, createdBy)
            if (publishedAt == null) stmt.setNull(12, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
            else stmt.setTimestamp(12, Timestamp.from(publishedAt))
            stmt.executeUpdate()
        }
    }

    private fun loadStaffTripDetail(
        conn: Connection,
        tripId: UUID,
        accessScope: String,
        permissions: com.veque.backend.feature.auth.StaffPermissionsDto,
    ): StaffTripDetailDto {
        conn.prepareStatement(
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
                return StaffTripDetailDto(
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
                    accessScope = accessScope,
                    stops = loadTripStops(conn, tripId),
                    policy = policyId?.let { loadTripPolicy(conn, it, json) },
                    myPermissions = permissions,
                    fetchedAt = clock.instant().toString(),
                )
            }
        }
    }

    private data class TripLockRow(
        val status: String,
        val rowVersion: Int,
        val sellableCapacity: Int,
        val baseFareVnd: Long,
        val departureAt: Instant,
        val arrivalEstimateAt: Instant?,
        val currentPolicyId: UUID?,
    )

    private fun loadTripRowForUpdate(conn: Connection, tripId: UUID): TripLockRow {
        conn.prepareStatement(
            """
            SELECT status, row_version, sellable_capacity, base_fare_vnd, departure_at, arrival_estimate_at, current_policy_id
            FROM trips
            WHERE id = ?
            FOR UPDATE
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, tripId)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("NOT_FOUND", "Không tìm thấy chuyến xe.", 404)
                return TripLockRow(
                    status = row.getString("status"),
                    rowVersion = row.getInt("row_version"),
                    sellableCapacity = row.getInt("sellable_capacity"),
                    baseFareVnd = row.getLong("base_fare_vnd"),
                    departureAt = row.getTimestamp("departure_at").toInstant(),
                    arrivalEstimateAt = row.getTimestamp("arrival_estimate_at")?.toInstant(),
                    currentPolicyId = row.getObject("current_policy_id", UUID::class.java),
                )
            }
        }
    }

    private fun loadUsedSeats(conn: Connection, tripId: UUID): Int =
        conn.prepareStatement(
            "SELECT COALESCE(SUM(seat_count), 0)::int FROM seat_allocations WHERE trip_id = ? AND status IN ('ACTIVE', 'CONSUMED')"
        ).use { stmt ->
            stmt.setObject(1, tripId)
            stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
        }

    private data class ParsedStop(
        val id: UUID?,
        val sequenceNo: Int,
        val name: String,
        val addressText: String,
        val canPickup: Boolean,
        val canDropoff: Boolean,
        val plannedAt: Instant?,
    )

    private fun validateStops(
        stops: List<TripStopInputDto>,
        fields: MutableMap<String, String>,
        prefix: String,
    ): List<ParsedStop> {
        if (stops.size < 2) {
            fields[prefix] = "Chuyến xe cần ít nhất 2 điểm đón/trả."
            return emptyList()
        }
        val seenSeq = mutableSetOf<Int>()
        val parsed = mutableListOf<ParsedStop>()
        stops.forEachIndexed { idx, s ->
            val p = "$prefix[$idx]"
            val id = s.id?.takeIf { it.isNotBlank() }?.let { raw ->
                try {
                    UUID.fromString(raw.trim())
                } catch (_: IllegalArgumentException) {
                    fields["$p.id"] = "Mã điểm dừng không hợp lệ."
                    null
                }
            }
            if (s.sequenceNo <= 0 || !seenSeq.add(s.sequenceNo)) {
                fields["$p.sequenceNo"] = "Thứ tự điểm dừng phải dương và không trùng nhau."
            }
            val name = s.name.trim()
            if (name.length !in 2..120) {
                fields["$p.name"] = "Tên điểm dừng phải từ 2–120 ký tự."
            }
            val addr = s.addressText.trim()
            if (addr.length !in 2..300) {
                fields["$p.addressText"] = "Địa chỉ điểm dừng phải từ 2–300 ký tự."
            }
            if (!s.canPickup && !s.canDropoff) {
                fields["$p.canPickup"] = "Điểm dừng phải cho phép đón hoặc trả khách."
            }
            val planned = s.plannedAt?.takeIf { it.isNotBlank() }?.let {
                parseInstant(it, "$p.plannedAt", fields)
            }
            parsed += ParsedStop(id, s.sequenceNo, name, addr, s.canPickup, s.canDropoff, planned)
        }
        val hasValidPair = parsed.any { p ->
            p.canPickup && parsed.any { d -> d.canDropoff && d.sequenceNo > p.sequenceNo }
        }
        if (!hasValidPair && fields[prefix] == null) {
            fields[prefix] = "Phải có ít nhất 1 điểm đón trước 1 điểm trả."
        }
        return parsed.sortedBy { it.sequenceNo }
    }

    private fun validatePolicy(
        policy: TripPolicyInputDto,
        fields: MutableMap<String, String>,
        prefix: String,
    ) {
        if (policy.childRules.trim().length !in 2..1000) {
            fields["$prefix.childRules"] = "Quy tắc trẻ em phải từ 2–1000 ký tự."
        }
        if (policy.luggageRules.trim().length !in 2..1000) {
            fields["$prefix.luggageRules"] = "Quy tắc hành lý phải từ 2–1000 ký tự."
        }
        if (policy.changeCancelRules.trim().length !in 2..1000) {
            fields["$prefix.changeCancelRules"] = "Quy tắc đổi/hủy phải từ 2–1000 ký tự."
        }
        if (!policy.allowCashOnBoard && !policy.allowBankTransfer) {
            fields["$prefix.allowCashOnBoard"] = "Phải cho phép ít nhất 1 phương thức thanh toán."
        }
        if (policy.prepayRequired && !policy.allowBankTransfer) {
            fields["$prefix.prepayRequired"] = "Chuyến yêu cầu trả trước phải cho phép chuyển khoản."
        }
    }

    private fun parseInstant(raw: String, field: String, fields: MutableMap<String, String>): Instant? = try {
        Instant.parse(raw.trim())
    } catch (_: DateTimeParseException) {
        fields[field] = "Thời điểm phải theo định dạng ISO-8601 UTC."
        null
    }

    private fun findActiveUserId(conn: Connection, authSubject: String): UUID {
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
}
