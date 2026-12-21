package com.veque.backend.core.auth

import com.veque.backend.core.operation.ApiException
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import java.sql.Connection
import java.util.UUID

data class AuthenticatedUser(
    val userId: UUID,
    val authSubject: String,
    val email: String,
    val displayName: String,
    val phone: String,
    val rowVersion: Int,
)

fun ApplicationCall.requireAuthSubject(): String =
    principal<JWTPrincipal>()?.payload?.subject?.takeIf { it.isNotBlank() }
        ?: throw ApiException("UNAUTHORIZED", "Vui lòng đăng nhập.", 401)

fun ApplicationCall.requireIdempotencyKey(): UUID {
    val raw = request.headers["Idempotency-Key"]?.trim()
    if (raw.isNullOrEmpty()) {
        throw ApiException(
            code = "VALIDATION_ERROR",
            message = "Thiếu mã thao tác Idempotency-Key.",
            status = 422,
            fieldErrors = mapOf("Idempotency-Key" to "Bắt buộc gửi header Idempotency-Key dạng UUID."),
        )
    }
    return try {
        UUID.fromString(raw)
    } catch (_: IllegalArgumentException) {
        throw ApiException(
            code = "VALIDATION_ERROR",
            message = "Mã thao tác Idempotency-Key không hợp lệ.",
            status = 422,
            fieldErrors = mapOf("Idempotency-Key" to "Idempotency-Key phải là UUID hợp lệ."),
        )
    }
}

/** Resolves the current principal directly from PostgreSQL on every request. */
fun ApplicationCall.requirePrincipal(connection: Connection): AuthenticatedUser {
    val authSubject = requireAuthSubject()
    connection.prepareStatement(
        "SELECT id, auth_subject, email_normalized, display_name, phone, status, row_version FROM users WHERE auth_subject = ?"
    ).use { stmt ->
        stmt.setString(1, authSubject)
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
