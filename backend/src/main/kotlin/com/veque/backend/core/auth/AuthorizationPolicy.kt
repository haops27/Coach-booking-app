package com.veque.backend.core.auth

import com.veque.backend.core.operation.ApiException
import java.sql.Connection
import java.util.UUID

/** Maps 1-to-1 to the 7 independent boolean columns on operator_staff. */
enum class StaffPermission(val columnName: String) {
    MANAGE_TRIPS("can_manage_trips"),
    REVIEW("can_review"),
    CONFIRM_SEATS("can_confirm_seats"),
    RECEIVE_MONEY("can_receive_money"),
    REFUND("can_refund"),
    PROCESS_CHANGES("can_process_changes"),
    UPDATE_TRIP("can_update_trip"),
}

data class StaffPermissions(
    val canManageTrips: Boolean,
    val canReview: Boolean,
    val canConfirmSeats: Boolean,
    val canReceiveMoney: Boolean,
    val canRefund: Boolean,
    val canProcessChanges: Boolean,
    val canUpdateTrip: Boolean,
) {
    fun has(permission: StaffPermission): Boolean = when (permission) {
        StaffPermission.MANAGE_TRIPS -> canManageTrips
        StaffPermission.REVIEW -> canReview
        StaffPermission.CONFIRM_SEATS -> canConfirmSeats
        StaffPermission.RECEIVE_MONEY -> canReceiveMoney
        StaffPermission.REFUND -> canRefund
        StaffPermission.PROCESS_CHANGES -> canProcessChanges
        StaffPermission.UPDATE_TRIP -> canUpdateTrip
    }
}

data class StaffAssignment(
    val staffId: UUID,
    val operatorId: UUID,
    val operatorName: String,
    val scope: String,
    val assignedTripIds: List<UUID>,
    val permissions: StaffPermissions,
)

/** Always reads current status and flags from PostgreSQL; never trusts client roles or cached JWT claims. */
class AuthorizationPolicy {

    fun requireActiveUser(connection: Connection, userId: UUID): AuthenticatedUser {
        connection.prepareStatement(
            "SELECT id, auth_subject, email_normalized, display_name, phone, status, row_version FROM users WHERE id = ?"
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { row ->
                if (!row.next()) {
                    throw ApiException("UNAUTHORIZED", "Vui lòng đăng nhập.", 401)
                }
                if (row.getString("status") != "ACTIVE") {
                    throw ApiException("FORBIDDEN", "Tài khoản hiện không thể truy cập.", 403)
                }
                return AuthenticatedUser(
                    userId = row.getObject("id", UUID::class.java),
                    authSubject = row.getString("auth_subject"),
                    email = row.getString("email_normalized"),
                    displayName = row.getString("display_name"),
                    phone = row.getString("phone"),
                    rowVersion = row.getInt("row_version"),
                )
            }
        }
    }

    fun loadActiveStaffAssignments(connection: Connection, userId: UUID): List<StaffAssignment> {
        val raw = mutableListOf<StaffAssignment>()
        connection.prepareStatement(
            """
            SELECT os.id, os.operator_id, o.name AS operator_name, os.scope,
                   os.can_manage_trips, os.can_review, os.can_confirm_seats,
                   os.can_receive_money, os.can_refund, os.can_process_changes, os.can_update_trip
            FROM operator_staff os
            JOIN operators o ON o.id = os.operator_id
            WHERE os.user_id = ?
              AND os.status = 'ACTIVE'
              AND o.status = 'ACTIVE'
            ORDER BY o.name ASC, os.id ASC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val staffId = row.getObject("id", UUID::class.java)
                    val scope = row.getString("scope")
                    raw += StaffAssignment(
                        staffId = staffId,
                        operatorId = row.getObject("operator_id", UUID::class.java),
                        operatorName = row.getString("operator_name"),
                        scope = scope,
                        assignedTripIds = emptyList(),
                        permissions = StaffPermissions(
                            canManageTrips = row.getBoolean("can_manage_trips"),
                            canReview = row.getBoolean("can_review"),
                            canConfirmSeats = row.getBoolean("can_confirm_seats"),
                            canReceiveMoney = row.getBoolean("can_receive_money"),
                            canRefund = row.getBoolean("can_refund"),
                            canProcessChanges = row.getBoolean("can_process_changes"),
                            canUpdateTrip = row.getBoolean("can_update_trip"),
                        ),
                    )
                }
            }
        }

        val assignedStaffIds = raw.filter { it.scope == "ASSIGNED_TRIPS" }.map { it.staffId }
        if (assignedStaffIds.isEmpty()) return raw

        val tripIdsByStaff = mutableMapOf<UUID, MutableList<UUID>>()
        val placeholders = assignedStaffIds.joinToString(",") { "?" }
        connection.prepareStatement(
            "SELECT staff_id, trip_id FROM trip_staff WHERE staff_id IN ($placeholders) ORDER BY trip_id ASC"
        ).use { stmt ->
            assignedStaffIds.forEachIndexed { index, id -> stmt.setObject(index + 1, id) }
            stmt.executeQuery().use { row ->
                while (row.next()) {
                    val sid = row.getObject("staff_id", UUID::class.java)
                    val tid = row.getObject("trip_id", UUID::class.java)
                    tripIdsByStaff.getOrPut(sid) { mutableListOf() }.add(tid)
                }
            }
        }

        return raw.map { assignment ->
            if (assignment.scope == "ASSIGNED_TRIPS") {
                assignment.copy(assignedTripIds = tripIdsByStaff[assignment.staffId].orEmpty())
            } else {
                assignment
            }
        }
    }

    fun requireStaffScope(
        connection: Connection,
        userId: UUID,
        operatorId: UUID? = null,
        tripId: UUID? = null,
        requiredPermission: StaffPermission? = null,
    ): List<StaffAssignment> {
        requireActiveUser(connection, userId)
        val assignments = loadActiveStaffAssignments(connection, userId)
        if (assignments.isEmpty()) {
            throw ApiException("FORBIDDEN", "Bạn không có quyền truy cập khu vực nhà xe.", 403)
        }

        val targetOperatorId = if (tripId != null) {
            val tripOperatorId = findTripOperatorId(connection, tripId)
                ?: throw ApiException("NOT_FOUND", "Không tìm thấy chuyến xe.", 404)
            if (operatorId != null && operatorId != tripOperatorId) {
                throw ApiException("FORBIDDEN", "Bạn không có quyền truy cập chuyến xe này.", 403)
            }
            tripOperatorId
        } else {
            operatorId
        }

        val matching = assignments.filter { assignment ->
            val operatorMatches = targetOperatorId == null || assignment.operatorId == targetOperatorId
            val tripMatches = tripId == null ||
                assignment.scope == "ALL_TRIPS" ||
                (assignment.scope == "ASSIGNED_TRIPS" && tripId in assignment.assignedTripIds)
            val permissionMatches = requiredPermission == null || assignment.permissions.has(requiredPermission)
            operatorMatches && tripMatches && permissionMatches
        }

        if (matching.isEmpty()) {
            throw ApiException("FORBIDDEN", "Bạn không có quyền thực hiện thao tác này.", 403)
        }
        return matching
    }

    /** Prepared for Phase 2 booking endpoints; returns 404 to avoid leaking other users' bookings. */
    fun requireCustomerOwner(connection: Connection, userId: UUID, bookingId: UUID) {
        requireActiveUser(connection, userId)
        connection.prepareStatement(
            "SELECT owner_id FROM bookings WHERE id = ?"
        ).use { stmt ->
            stmt.setObject(1, bookingId)
            stmt.executeQuery().use { row ->
                if (!row.next() || row.getObject("owner_id", UUID::class.java) != userId) {
                    throw ApiException("NOT_FOUND", "Không tìm thấy yêu cầu đặt chỗ.", 404)
                }
            }
        }
    }

    private fun findTripOperatorId(connection: Connection, tripId: UUID): UUID? {
        connection.prepareStatement("SELECT operator_id FROM trips WHERE id = ?").use { stmt ->
            stmt.setObject(1, tripId)
            stmt.executeQuery().use { row ->
                return if (row.next()) row.getObject("operator_id", UUID::class.java) else null
            }
        }
    }
}
