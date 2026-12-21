package com.veque.backend

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.exceptions.TokenExpiredException
import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.auth.JwtIssuer
import com.veque.backend.core.auth.SecurityConfig
import com.veque.backend.core.auth.StaffPermission
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.db.database
import com.veque.backend.core.db.migrate
import com.veque.backend.core.operation.ApiException
import com.veque.backend.feature.auth.AuthService
import com.veque.backend.feature.auth.AuthValidation
import com.veque.backend.feature.auth.LoginRequest
import com.veque.backend.feature.auth.LoginResponse
import com.veque.backend.feature.auth.RegisterRequest
import com.veque.backend.feature.auth.RegisterResponse
import com.veque.backend.feature.auth.UserProfileDto
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AuthUnitTest {
    private val secret = "unit-test-secret-with-at-least-32-bytes"
    private val security = SecurityConfig(secret, "veque", "veque-android")

    @Test
    fun jwtIssuerEncodesClaimsAndRespectsExpiration() {
        val now = Instant.now()
        val fixedClock = Clock.fixed(now, ZoneOffset.UTC)
        val userId = UUID.randomUUID()
        val issued = JwtIssuer(security, fixedClock, Duration.ofHours(12)).issue(userId, "subject-1")
        val decoded = JWT.require(Algorithm.HMAC256(secret))
            .withIssuer("veque")
            .withAudience("veque-android")
            .build()
            .verify(issued.accessToken)
        assertEquals("subject-1", decoded.subject)
        assertEquals(userId.toString(), decoded.getClaim("userId").asString())
        assertTrue(decoded.claims.keys.none { it in setOf("role", "permissions", "password", "passwordHash") })

        val expiredClock = Clock.fixed(now.minusSeconds(7200), ZoneOffset.UTC)
        val expired = JwtIssuer(security, expiredClock, Duration.ofHours(1)).issue(userId, "subject-1")
        assertFailsWith<TokenExpiredException> {
            JWT.require(Algorithm.HMAC256(secret))
                .withIssuer("veque")
                .withAudience("veque-android")
                .build()
                .verify(expired.accessToken)
        }
    }

    @Test
    fun authValidationChecksFieldsAndNormalizes() {
        val ok = AuthValidation.validateRegister(
            RegisterRequest(
                email = "  User.One@Example.TEST ",
                password = "ValidPassword123!",
                displayName = "  Nguyễn Văn A  ",
                phone = " 0912 345-678 ",
            )
        )
        assertEquals("user.one@example.test", ok.email)
        assertEquals("Nguyễn Văn A", ok.displayName)
        assertEquals("0912345678", ok.phone)

        val err = assertFailsWith<ApiException> {
            AuthValidation.validateRegister(
                RegisterRequest(
                    email = "bad-email",
                    password = "short",
                    displayName = "A",
                    phone = "12345",
                )
            )
        }
        assertEquals(422, err.status)
        assertEquals("VALIDATION_ERROR", err.code)
        assertEquals(setOf("email", "password", "displayName", "phone"), err.fieldErrors.keys)

        // Over 72 UTF-8 bytes must be rejected for BCrypt safety.
        val tooLong = assertFailsWith<ApiException> {
            AuthValidation.validateRegister(
                RegisterRequest(
                    email = "a@example.test",
                    password = "á".repeat(40),
                    displayName = "Nguyễn A",
                    phone = "0912345678",
                )
            )
        }
        assertTrue(tooLong.fieldErrors.containsKey("password"))
    }
}

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class AuthAndProfileIntegrationTest {
    private val security = SecurityConfig("integration-test-secret-at-least-32-bytes", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true }

    private fun source() = database(
        requiredEnv("TEST_DB_URL"),
        System.getenv("TEST_DB_USER") ?: "veque",
        System.getenv("TEST_DB_PASSWORD") ?: "",
    )

    private fun uniqueEmail() = "auth-${UUID.randomUUID()}@example.test"

    @Test
    fun registerCreatesCustomerWithoutStaffPrivilegesAndRejectsDuplicates() = testApplication {
        val db = source()
        migrate(db)
        application { module(db, security) }
        try {
            val email = uniqueEmail()
            val registerRes = client.post("/auth/register") {
                contentType(ContentType.Application.Json)
                setBody(
                    """{"email":"$email","password":"TestPassword123!","displayName":"Khách Mới","phone":"0912345678","role":"OPERATOR","operatorId":"20000000-0000-0000-0000-000000000001"}"""
                )
            }
            assertEquals(HttpStatusCode.Created, registerRes.status)
            val created = json.decodeFromString<RegisterResponse>(registerRes.bodyAsText())
            assertEquals(email, created.email)
            assertFalse(registerRes.bodyAsText().contains("TestPassword123!"))

            // Duplicate email rejected with 409 EMAIL_ALREADY_EXISTS.
            val dupRes = client.post("/auth/register") {
                contentType(ContentType.Application.Json)
                setBody("""{"email":"${email.uppercase()}","password":"TestPassword123!","displayName":"Trùng","phone":"0912345679"}""")
            }
            assertEquals(HttpStatusCode.Conflict, dupRes.status)
            assertTrue(dupRes.bodyAsText().contains("EMAIL_ALREADY_EXISTS"))

            // Login and verify zero staff privileges were granted.
            val loginRes = client.post("/auth/login") {
                contentType(ContentType.Application.Json)
                setBody("""{"email":"$email","password":"TestPassword123!"}""")
            }
            assertEquals(HttpStatusCode.OK, loginRes.status)
            val login = json.decodeFromString<LoginResponse>(loginRes.bodyAsText())
            assertTrue(login.user.staffAssignments.isEmpty())

            val meRes = client.get("/me") { header(HttpHeaders.Authorization, "Bearer ${login.accessToken}") }
            assertEquals(HttpStatusCode.OK, meRes.status)
            val me = json.decodeFromString<UserProfileDto>(meRes.bodyAsText())
            assertEquals(created.userId, me.userId)
            assertTrue(me.staffAssignments.isEmpty())

            // Invalid payload returns 422 VALIDATION_ERROR.
            val invalidRes = client.post("/auth/register") {
                contentType(ContentType.Application.Json)
                setBody("""{"email":"not-an-email","password":"123","displayName":"A","phone":"111"}""")
            }
            assertEquals(HttpStatusCode.UnprocessableEntity, invalidRes.status)
            assertTrue(invalidRes.bodyAsText().contains("VALIDATION_ERROR"))
        } finally {
            db.close()
        }
    }

    @Test
    fun loginLockoutExpiredTokenAndLogout() = testApplication {
        val db = source()
        migrate(db)
        application { module(db, security) }
        try {
            val email = uniqueEmail()
            val password = "StrongPassword123!"
            val runner = TransactionRunner(db)
            val policy = AuthorizationPolicy()
            val startInstant = Instant.now()
            val authBefore = AuthService(runner, JwtIssuer(security, Clock.fixed(startInstant, ZoneOffset.UTC)), policy, Clock.fixed(startInstant, ZoneOffset.UTC))
            val registered = authBefore.register(RegisterRequest(email, password, "Khách Lock", "0901234567"))

            // Wrong password and unknown email share generic 401 message.
            val unknownErr = assertFailsWith<ApiException> { authBefore.login(LoginRequest(uniqueEmail(), "wrong")) }
            val wrongErr = assertFailsWith<ApiException> { authBefore.login(LoginRequest(email, "wrong")) }
            assertEquals(401, unknownErr.status)
            assertEquals(401, wrongErr.status)
            assertEquals(unknownErr.message, wrongErr.message)

            // 4 more failures trigger 5-minute lockout on attempt #5.
            repeat(4) {
                val err = assertFailsWith<ApiException> { authBefore.login(LoginRequest(email, "wrong")) }
                assertEquals(401, err.status)
            }
            val lockedErr = assertFailsWith<ApiException> { authBefore.login(LoginRequest(email, password)) }
            assertEquals(429, lockedErr.status)
            assertEquals("RATE_LIMITED", lockedErr.code)

            // After lock window expires, correct password succeeds and resets failed_attempts.
            val afterLockClock = Clock.fixed(startInstant.plus(Duration.ofMinutes(6)), ZoneOffset.UTC)
            val authAfter = AuthService(runner, JwtIssuer(security, afterLockClock), policy, afterLockClock)
            val loginOk = authAfter.login(LoginRequest(email, password))
            assertEquals(registered.userId, loginOk.user.userId)

            runner.run { c ->
                c.prepareStatement("SELECT failed_attempts, locked_until FROM auth_credentials WHERE email_normalized = ?").use { stmt ->
                    stmt.setString(1, email)
                    stmt.executeQuery().use { row ->
                        assertTrue(row.next())
                        assertEquals(0, row.getInt("failed_attempts"))
                        assertEquals(null, row.getTimestamp("locked_until"))
                    }
                }
            }

            // Missing, tampered, and expired JWTs are rejected with 401.
            assertEquals(HttpStatusCode.Unauthorized, client.get("/me").status)
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.get("/me") { header(HttpHeaders.Authorization, "Bearer invalid.jwt.token") }.status,
            )
            val expiredToken = JwtIssuer(
                security,
                Clock.fixed(Instant.now().minusSeconds(7200), ZoneOffset.UTC),
                Duration.ofHours(1),
            ).issue(UUID.fromString(registered.userId), registered.authSubject).accessToken
            assertEquals(
                HttpStatusCode.Unauthorized,
                client.get("/me") { header(HttpHeaders.Authorization, "Bearer $expiredToken") }.status,
            )

            // Logout returns 204 even with expired/absent token.
            assertEquals(HttpStatusCode.NoContent, client.post("/auth/logout").status)
        } finally {
            db.close()
        }
    }

    @Test
    fun loginRouteEnforcesRateLimit() = testApplication {
        val db = source()
        migrate(db)
        application { module(db, security) }
        try {
            val statuses = (1..6).map {
                client.post("/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"email":"${uniqueEmail()}","password":"wrong-password"}""")
                }.status
            }
            assertEquals(HttpStatusCode.TooManyRequests, statuses.last())
        } finally {
            db.close()
        }
    }

    @Test
    fun profileUpdateSupportsIdempotencyConflictAndAudit() = testApplication {
        val db = source()
        migrate(db)
        application { module(db, security) }
        try {
            val email = uniqueEmail()
            val registerRes = client.post("/auth/register") {
                contentType(ContentType.Application.Json)
                setBody("""{"email":"$email","password":"TestPassword123!","displayName":"Tên Gốc","phone":"0911111111"}""")
            }
            assertEquals(HttpStatusCode.Created, registerRes.status)
            val loginRes = client.post("/auth/login") {
                contentType(ContentType.Application.Json)
                setBody("""{"email":"$email","password":"TestPassword123!"}""")
            }
            val login = json.decodeFromString<LoginResponse>(loginRes.bodyAsText())
            val token = login.accessToken
            val userId = UUID.fromString(login.user.userId)

            // Missing Idempotency-Key -> 422.
            val missingKey = client.patch("/me") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody("""{"displayName":"Tên Mới","phone":"0922222222","expectedRowVersion":1}""")
            }
            assertEquals(HttpStatusCode.UnprocessableEntity, missingKey.status)

            // Valid PATCH /me -> 200 and rowVersion incremented.
            val key1 = UUID.randomUUID().toString()
            val updateBody = """{"displayName":"Tên Mới","phone":"0922222222","expectedRowVersion":1}"""
            val updatedRes = client.patch("/me") {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("Idempotency-Key", key1)
                contentType(ContentType.Application.Json)
                setBody(updateBody)
            }
            assertEquals(HttpStatusCode.OK, updatedRes.status)
            val updated = json.decodeFromString<UserProfileDto>(updatedRes.bodyAsText())
            assertEquals("Tên Mới", updated.displayName)
            assertEquals("0922222222", updated.phone)
            assertEquals(2, updated.rowVersion)

            // Replay same key & payload returns same result without extra audit row.
            val replayRes = client.patch("/me") {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("Idempotency-Key", key1)
                contentType(ContentType.Application.Json)
                setBody(updateBody)
            }
            assertEquals(HttpStatusCode.OK, replayRes.status)
            assertEquals(updated, json.decodeFromString<UserProfileDto>(replayRes.bodyAsText()))

            // Same key with different payload -> 409 KEY_PAYLOAD_CONFLICT.
            val conflictKeyRes = client.patch("/me") {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("Idempotency-Key", key1)
                contentType(ContentType.Application.Json)
                setBody("""{"displayName":"Khác Nội Dung","phone":"0922222222","expectedRowVersion":1}""")
            }
            assertEquals(HttpStatusCode.Conflict, conflictKeyRes.status)
            assertTrue(conflictKeyRes.bodyAsText().contains("KEY_PAYLOAD_CONFLICT"))

            // New key with stale expectedRowVersion -> 409 VERSION_CONFLICT.
            val staleRes = client.patch("/me") {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody("""{"displayName":"Ghi Đè Cũ","phone":"0933333333","expectedRowVersion":1}""")
            }
            assertEquals(HttpStatusCode.Conflict, staleRes.status)
            assertTrue(staleRes.bodyAsText().contains("VERSION_CONFLICT"))

            // Audit table recorded exactly one UPDATE_PROFILE event with allowlisted fields.
            TransactionRunner(db).run { c ->
                c.prepareStatement("SELECT count(*), min(after_data::text) FROM audit_events WHERE entity_type='users' AND entity_id=? AND action='UPDATE_PROFILE'").use { stmt ->
                    stmt.setObject(1, userId)
                    stmt.executeQuery().use { row ->
                        assertTrue(row.next())
                        assertEquals(1, row.getInt(1))
                        val after = row.getString(2)
                        assertTrue(after.contains("Tên Mới"))
                        assertFalse(after.contains("password"))
                    }
                }
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun authorizationPolicyEnforcesSeededScopesFlagsAndImmediateRevocation() {
        source().use { db ->
            migrate(db)
            val runner = TransactionRunner(db)
            runner.run { c ->
                c.createStatement().use { it.execute(checkNotNull(javaClass.getResource("/seed_demo.sql")).readText()) }
            }
            val policy = AuthorizationPolicy()
            val customer1 = UUID.fromString("10000000-0000-0000-0000-000000000001")
            val customer2 = UUID.fromString("10000000-0000-0000-0000-000000000002")
            val staff1 = UUID.fromString("10000000-0000-0000-0000-000000000003")
            val staff2 = UUID.fromString("10000000-0000-0000-0000-000000000004")
            val trip1 = UUID.fromString("50000000-0000-0000-0000-000000000001")
            val trip2 = UUID.fromString("50000000-0000-0000-0000-000000000002")
            val booking3 = UUID.fromString("60000000-0000-0000-0000-000000000003") // owned by customer1

            runner.run { c ->
                // Customer has no staff scope.
                assertEquals(403, assertFailsWith<ApiException> { policy.requireStaffScope(c, customer1) }.status)

                // Customer owner check returns 404 for another user's booking.
                policy.requireCustomerOwner(c, customer1, booking3)
                assertEquals(404, assertFailsWith<ApiException> { policy.requireCustomerOwner(c, customer2, booking3) }.status)

                // staff1 ALL_TRIPS on Operator A: allowed on trip1, denied on trip2 (Operator B).
                assertEquals(1, policy.requireStaffScope(c, staff1, tripId = trip1, requiredPermission = StaffPermission.MANAGE_TRIPS).size)
                assertEquals(403, assertFailsWith<ApiException> { policy.requireStaffScope(c, staff1, tripId = trip2) }.status)

                // staff2 ASSIGNED_TRIPS on Operator B: allowed on trip2 for REVIEW/CONFIRM_SEATS/UPDATE_TRIP only.
                assertEquals(1, policy.requireStaffScope(c, staff2, tripId = trip2, requiredPermission = StaffPermission.REVIEW).size)
                assertEquals(1, policy.requireStaffScope(c, staff2, tripId = trip2, requiredPermission = StaffPermission.CONFIRM_SEATS).size)
                assertEquals(403, assertFailsWith<ApiException> { policy.requireStaffScope(c, staff2, tripId = trip2, requiredPermission = StaffPermission.RECEIVE_MONEY) }.status)
                assertEquals(403, assertFailsWith<ApiException> { policy.requireStaffScope(c, staff2, tripId = trip2, requiredPermission = StaffPermission.MANAGE_TRIPS) }.status)
                assertEquals(403, assertFailsWith<ApiException> { policy.requireStaffScope(c, staff2, tripId = trip1) }.status)
            }

            // Revoking a staff member takes effect immediately on the next DB check.
            val tempUser = UUID.randomUUID()
            val tempStaff = UUID.randomUUID()
            val opA = UUID.fromString("20000000-0000-0000-0000-000000000001")
            runner.run { c ->
                c.prepareStatement("INSERT INTO users(id,auth_subject,email_normalized,display_name,phone) VALUES (?,?,?,'Temp Staff','0909999999')").use {
                    it.setObject(1, tempUser); it.setString(2, tempUser.toString()); it.setString(3, "$tempUser@example.test"); it.executeUpdate()
                }
                c.prepareStatement("INSERT INTO operator_staff(id,operator_id,user_id,scope,can_review) VALUES (?,?,?,'ALL_TRIPS',true)").use {
                    it.setObject(1, tempStaff); it.setObject(2, opA); it.setObject(3, tempUser); it.executeUpdate()
                }
            }
            runner.run { c -> assertEquals(1, policy.requireStaffScope(c, tempUser, tripId = trip1, requiredPermission = StaffPermission.REVIEW).size) }
            runner.run { c ->
                c.prepareStatement("UPDATE operator_staff SET status='REVOKED' WHERE id=?").use { it.setObject(1, tempStaff); it.executeUpdate() }
            }
            runner.run { c ->
                assertEquals(403, assertFailsWith<ApiException> { policy.requireStaffScope(c, tempUser, tripId = trip1, requiredPermission = StaffPermission.REVIEW) }.status)
            }
        }
    }
}
