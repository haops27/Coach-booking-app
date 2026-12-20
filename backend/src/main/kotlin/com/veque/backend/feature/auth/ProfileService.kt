package com.veque.backend.feature.auth

import com.veque.backend.core.audit.AuditWriter
import com.veque.backend.core.auth.AuthenticatedUser
import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.operation.ApiException
import com.veque.backend.core.operation.OperationService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.util.UUID

class ProfileService(
    private val transactions: TransactionRunner,
    private val operations: OperationService,
    private val authorizationPolicy: AuthorizationPolicy,
) {
    private val json = Json { encodeDefaults = true }

    fun getProfile(authSubject: String): UserProfileDto = transactions.run { connection ->
        val user = loadActiveUserBySubject(connection, authSubject)
        val assignments = authorizationPolicy.loadActiveStaffAssignments(connection, user.userId)
        user.toProfileDto(assignments)
    }

    fun updateProfile(
        authSubject: String,
        idempotencyKey: UUID,
        request: UpdateProfileRequest,
    ): UserProfileDto {
        val input = AuthValidation.validateProfileUpdate(request)
        val actorId = transactions.run { connection ->
            loadActiveUserBySubject(connection, authSubject).userId
        }
        val payload = buildJsonObject {
            put("displayName", input.displayName)
            put("phone", input.phone)
            put("expectedRowVersion", input.expectedRowVersion)
        }

        val resultJson = operations.execute(
            actor = actorId,
            type = "UPDATE_PROFILE",
            key = idempotencyKey,
            payload = payload,
            authorize = { connection -> authorizationPolicy.requireActiveUser(connection, actorId) },
            business = { context ->
                val connection = context.connection
                val current = lockUserRow(connection, actorId)
                if (current.rowVersion != input.expectedRowVersion) {
                    throw ApiException(
                        code = "VERSION_CONFLICT",
                        message = "Hồ sơ đã được cập nhật ở phiên khác. Vui lòng tải lại trước khi lưu.",
                        status = 409,
                    )
                }
                val newVersion = current.rowVersion + 1
                val updatedCount = connection.prepareStatement(
                    """
                    UPDATE users
                    SET display_name = ?, phone = ?, row_version = ?, updated_at = CURRENT_TIMESTAMP
                    WHERE id = ? AND row_version = ?
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setString(1, input.displayName)
                    stmt.setString(2, input.phone)
                    stmt.setInt(3, newVersion)
                    stmt.setObject(4, actorId)
                    stmt.setInt(5, input.expectedRowVersion)
                    stmt.executeUpdate()
                }
                if (updatedCount != 1) {
                    throw ApiException(
                        code = "VERSION_CONFLICT",
                        message = "Hồ sơ đã được cập nhật ở phiên khác. Vui lòng tải lại trước khi lưu.",
                        status = 409,
                    )
                }
                // Allowlisted profile fields only; never changes historical booking_revisions contact snapshots.
                val beforeData = buildJsonObject {
                    put("displayName", current.displayName)
                    put("phone", current.phone)
                    put("rowVersion", current.rowVersion)
                }
                val afterData = buildJsonObject {
                    put("displayName", input.displayName)
                    put("phone", input.phone)
                    put("rowVersion", newVersion)
                }
                AuditWriter.write(
                    connection = connection,
                    actor = actorId,
                    operation = context.id,
                    action = "UPDATE_PROFILE",
                    entityType = "users",
                    entity = actorId,
                    before = beforeData,
                    after = afterData,
                )
                val updated = current.copy(
                    displayName = input.displayName,
                    phone = input.phone,
                    rowVersion = newVersion,
                )
                val assignments = authorizationPolicy.loadActiveStaffAssignments(connection, actorId)
                json.encodeToJsonElement(updated.toProfileDto(assignments))
            },
        )
        return json.decodeFromJsonElement(resultJson)
    }

    private fun loadActiveUserBySubject(connection: java.sql.Connection, authSubject: String): AuthenticatedUser {
        connection.prepareStatement(
            "SELECT id, auth_subject, email_normalized, display_name, phone, status, row_version FROM users WHERE auth_subject = ?"
        ).use { stmt ->
            stmt.setString(1, authSubject)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("UNAUTHORIZED", "Vui lòng đăng nhập.", 401)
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

    private fun lockUserRow(connection: java.sql.Connection, userId: UUID): AuthenticatedUser {
        connection.prepareStatement(
            "SELECT id, auth_subject, email_normalized, display_name, phone, status, row_version FROM users WHERE id = ? FOR UPDATE"
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { row ->
                if (!row.next()) throw ApiException("UNAUTHORIZED", "Vui lòng đăng nhập.", 401)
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
}
