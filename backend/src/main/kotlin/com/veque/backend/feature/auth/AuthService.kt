package com.veque.backend.feature.auth

import at.favre.lib.crypto.bcrypt.BCrypt
import com.veque.backend.core.auth.AuthenticatedUser
import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.auth.JwtIssuer
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.operation.ApiException
import java.sql.SQLException
import java.sql.Timestamp
import java.time.Clock
import java.time.Duration
import java.util.UUID

object AuthValidation {
    private val emailRegex = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")
    private val phoneRegex = Regex("^0[0-9]{9,10}$")

    fun normalizeEmail(raw: String): String = raw.trim().lowercase()

    fun normalizePhone(raw: String): String = raw.trim().replace(Regex("[\\s\\-]"), "")

    fun validateRegister(request: RegisterRequest): ValidatedRegister {
        val fields = linkedMapOf<String, String>()
        val email = normalizeEmail(request.email)
        if (email.isEmpty() || email.length > 254 || !emailRegex.matches(email)) {
            fields["email"] = "Email không đúng định dạng."
        }
        val passwordBytes = request.password.toByteArray(Charsets.UTF_8).size
        if (passwordBytes !in 8..72) {
            fields["password"] = "Mật khẩu phải dài từ 8 đến 72 byte UTF-8."
        }
        val displayName = request.displayName.trim()
        if (displayName.length !in 2..100) {
            fields["displayName"] = "Tên hiển thị phải dài từ 2 đến 100 ký tự."
        }
        val phone = normalizePhone(request.phone)
        if (!phoneRegex.matches(phone)) {
            fields["phone"] = "Số điện thoại phải gồm 10–11 chữ số bắt đầu bằng 0."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin đã nhập.", 422, fields)
        }
        return ValidatedRegister(email, request.password, displayName, phone)
    }

    fun validateLogin(request: LoginRequest): Pair<String, String> {
        val fields = linkedMapOf<String, String>()
        val email = normalizeEmail(request.email)
        if (email.isEmpty()) fields["email"] = "Vui lòng nhập email."
        if (request.password.isEmpty()) fields["password"] = "Vui lòng nhập mật khẩu."
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin đã nhập.", 422, fields)
        }
        return email to request.password
    }

    fun validateProfileUpdate(request: UpdateProfileRequest): ValidatedProfileUpdate {
        val fields = linkedMapOf<String, String>()
        val displayName = request.displayName.trim()
        if (displayName.length !in 2..100) {
            fields["displayName"] = "Tên hiển thị phải dài từ 2 đến 100 ký tự."
        }
        val phone = normalizePhone(request.phone)
        if (!phoneRegex.matches(phone)) {
            fields["phone"] = "Số điện thoại phải gồm 10–11 chữ số bắt đầu bằng 0."
        }
        if (request.expectedRowVersion <= 0) {
            fields["expectedRowVersion"] = "Phiên bản hồ sơ không hợp lệ."
        }
        if (fields.isNotEmpty()) {
            throw ApiException("VALIDATION_ERROR", "Vui lòng kiểm tra thông tin đã nhập.", 422, fields)
        }
        return ValidatedProfileUpdate(displayName, phone, request.expectedRowVersion)
    }
}

data class ValidatedRegister(
    val email: String,
    val password: String,
    val displayName: String,
    val phone: String,
)

data class ValidatedProfileUpdate(
    val displayName: String,
    val phone: String,
    val expectedRowVersion: Int,
)

class AuthService(
    private val transactions: TransactionRunner,
    private val jwtIssuer: JwtIssuer,
    private val authorizationPolicy: AuthorizationPolicy,
    private val clock: Clock = Clock.systemUTC(),
    private val maxFailedAttempts: Int = 5,
    private val lockDuration: Duration = Duration.ofMinutes(5),
) {
    private val bcryptCost = 12
    private val dummyHash: String by lazy {
        BCrypt.withDefaults().hashToString(bcryptCost, "dummy-timing-guard-password".toCharArray())
    }

    private sealed interface LoginOutcome {
        data class Success(val response: LoginResponse) : LoginOutcome
        data class Rejected(val error: ApiException) : LoginOutcome
    }

    fun register(request: RegisterRequest): RegisterResponse {
        val input = AuthValidation.validateRegister(request)
        val chars = input.password.toCharArray()
        val passwordHash = try {
            BCrypt.withDefaults().hashToString(bcryptCost, chars)
        } finally {
            chars.fill('\u0000')
        }
        val userId = UUID.randomUUID()
        val authSubject = userId.toString()

        try {
            transactions.run { connection ->
                // Customers always start without any operator_staff row; client roles are never accepted.
                connection.prepareStatement(
                    """
                    INSERT INTO users(id, auth_subject, email_normalized, display_name, phone, status, row_version)
                    VALUES (?, ?, ?, ?, ?, 'ACTIVE', 1)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, userId)
                    stmt.setString(2, authSubject)
                    stmt.setString(3, input.email)
                    stmt.setString(4, input.displayName)
                    stmt.setString(5, input.phone)
                    stmt.executeUpdate()
                }
                connection.prepareStatement(
                    """
                    INSERT INTO auth_credentials(auth_subject, email_normalized, password_hash, status, failed_attempts)
                    VALUES (?, ?, ?, 'ACTIVE', 0)
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setString(1, authSubject)
                    stmt.setString(2, input.email)
                    stmt.setString(3, passwordHash)
                    stmt.executeUpdate()
                }
            }
        } catch (error: SQLException) {
            if (error.sqlState == "23505") {
                throw ApiException("EMAIL_ALREADY_EXISTS", "Email đã được đăng ký. Vui lòng đăng nhập.", 409)
            }
            throw error
        }

        return RegisterResponse(
            userId = userId.toString(),
            authSubject = authSubject,
            email = input.email,
            displayName = input.displayName,
            phone = input.phone,
        )
    }

    fun login(request: LoginRequest): LoginResponse {
        val (email, rawPassword) = AuthValidation.validateLogin(request)
        val now = clock.instant()

        // Return Rejected outcomes rather than throwing inside the tx so failed_attempts updates commit.
        val outcome = transactions.run { connection ->
            var authSubject: String? = null
            var passwordHash: String? = null
            var credentialStatus: String? = null
            var failedAttempts = 0
            var lockedUntil: java.time.Instant? = null
            var userId: UUID? = null
            var userStatus: String? = null
            var displayName: String? = null
            var phone: String? = null
            var rowVersion = 1

            connection.prepareStatement(
                """
                SELECT ac.auth_subject, ac.password_hash, ac.status AS credential_status,
                       ac.failed_attempts, ac.locked_until,
                       u.id AS user_id, u.status AS user_status, u.display_name, u.phone, u.row_version
                FROM auth_credentials ac
                JOIN users u ON u.auth_subject = ac.auth_subject
                WHERE ac.email_normalized = ?
                FOR UPDATE OF ac
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, email)
                stmt.executeQuery().use { row ->
                    if (row.next()) {
                        authSubject = row.getString("auth_subject")
                        passwordHash = row.getString("password_hash")
                        credentialStatus = row.getString("credential_status")
                        failedAttempts = row.getInt("failed_attempts")
                        lockedUntil = row.getTimestamp("locked_until")?.toInstant()
                        userId = row.getObject("user_id", UUID::class.java)
                        userStatus = row.getString("user_status")
                        displayName = row.getString("display_name")
                        phone = row.getString("phone")
                        rowVersion = row.getInt("row_version")
                    }
                }
            }

            if (authSubject == null || passwordHash == null || userId == null) {
                verifyPassword(rawPassword, dummyHash)
                return@run LoginOutcome.Rejected(
                    ApiException("UNAUTHORIZED", "Email hoặc mật khẩu không đúng.", 401)
                )
            }

            if (lockedUntil != null && lockedUntil!!.isAfter(now)) {
                return@run LoginOutcome.Rejected(
                    ApiException("RATE_LIMITED", "Tài khoản tạm thời bị khóa do đăng nhập sai nhiều lần. Vui lòng thử lại sau.", 429)
                )
            }

            if (credentialStatus != "ACTIVE" || userStatus != "ACTIVE") {
                return@run LoginOutcome.Rejected(
                    ApiException("FORBIDDEN", "Tài khoản hiện không thể truy cập.", 403)
                )
            }

            if (!verifyPassword(rawPassword, passwordHash!!)) {
                // Start a fresh failure window after a previous lock expired.
                val previousAttempts = if (lockedUntil != null && !lockedUntil!!.isAfter(now)) 0 else failedAttempts
                val nextAttempts = previousAttempts + 1
                val nextLockedUntil = if (nextAttempts >= maxFailedAttempts) now.plus(lockDuration) else null
                connection.prepareStatement(
                    "UPDATE auth_credentials SET failed_attempts = ?, locked_until = ? WHERE auth_subject = ?"
                ).use { stmt ->
                    stmt.setInt(1, nextAttempts)
                    if (nextLockedUntil != null) stmt.setTimestamp(2, Timestamp.from(nextLockedUntil))
                    else stmt.setNull(2, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                    stmt.setString(3, authSubject)
                    stmt.executeUpdate()
                }
                return@run LoginOutcome.Rejected(
                    ApiException("UNAUTHORIZED", "Email hoặc mật khẩu không đúng.", 401)
                )
            }

            if (failedAttempts > 0 || lockedUntil != null) {
                connection.prepareStatement(
                    "UPDATE auth_credentials SET failed_attempts = 0, locked_until = NULL WHERE auth_subject = ?"
                ).use { stmt ->
                    stmt.setString(1, authSubject)
                    stmt.executeUpdate()
                }
            }

            val user = AuthenticatedUser(
                userId = userId!!,
                authSubject = authSubject!!,
                email = email,
                displayName = displayName!!,
                phone = phone!!,
                rowVersion = rowVersion,
            )
            val staffAssignments = authorizationPolicy.loadActiveStaffAssignments(connection, user.userId)
            val issued = jwtIssuer.issue(user.userId, user.authSubject)
            LoginOutcome.Success(
                LoginResponse(
                    accessToken = issued.accessToken,
                    expiresAt = issued.expiresAt.toString(),
                    user = user.toProfileDto(staffAssignments),
                )
            )
        }

        return when (outcome) {
            is LoginOutcome.Success -> outcome.response
            is LoginOutcome.Rejected -> throw outcome.error
        }
    }

    private fun verifyPassword(raw: String, hash: String): Boolean {
        val chars = raw.toCharArray()
        return try {
            BCrypt.verifyer().verify(chars, hash).verified
        } finally {
            chars.fill('\u0000')
        }
    }
}
