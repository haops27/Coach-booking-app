package com.veque.backend.core.operation

import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.db.TransactionRunner
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.sql.Connection
import java.util.UUID

@Serializable
data class OperationLookupResponse(
    val found: Boolean,
    val operationType: String,
    val clientKey: String,
    val status: String,
    val resultPayload: JsonElement? = null,
    val completedAt: String? = null,
)

class OperationLookupService(
    private val transactions: TransactionRunner,
    private val authorizationPolicy: AuthorizationPolicy,
) {
    private val typeRegex = Regex("^[A-Z][A-Z0-9_]{0,79}$")
    private val json = Json { ignoreUnknownKeys = true }

    fun lookup(authSubject: String, typeRaw: String?, keyRaw: String?): OperationLookupResponse {
        val operationType = typeRaw?.trim().orEmpty()
        val clientKey = keyRaw?.trim().orEmpty()
        val fields = linkedMapOf<String, String>()
        if (!typeRegex.matches(operationType)) {
            fields["type"] = "Loại thao tác không hợp lệ."
        }
        val keyUuid = try {
            UUID.fromString(clientKey)
        } catch (_: IllegalArgumentException) {
            fields["key"] = "Mã thao tác phải là UUID hợp lệ."
            null
        }
        if (fields.isNotEmpty() || keyUuid == null) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra mã thao tác.", 422, fields)
        }

        return transactions.run(Connection.TRANSACTION_READ_COMMITTED) { connection ->
            val userId = findActiveUserId(connection, authSubject)
            authorizationPolicy.requireActiveUser(connection, userId)
            connection.prepareStatement(
                """
                SELECT status, result_payload, completed_at
                FROM operation_requests
                WHERE actor_id = ? AND operation_type = ? AND client_key = ?
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, userId)
                stmt.setString(2, operationType)
                stmt.setString(3, keyUuid.toString())
                stmt.executeQuery().use { row ->
                    if (!row.next()) {
                        OperationLookupResponse(
                            found = false,
                            operationType = operationType,
                            clientKey = keyUuid.toString(),
                            status = "NOT_FOUND",
                        )
                    } else {
                        val payloadStr = row.getString("result_payload")
                        OperationLookupResponse(
                            found = true,
                            operationType = operationType,
                            clientKey = keyUuid.toString(),
                            status = row.getString("status"),
                            resultPayload = payloadStr?.let { json.parseToJsonElement(it) },
                            completedAt = row.getTimestamp("completed_at")?.toInstant()?.toString(),
                        )
                    }
                }
            }
        }
    }

    private fun findActiveUserId(connection: Connection, authSubject: String): UUID {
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
