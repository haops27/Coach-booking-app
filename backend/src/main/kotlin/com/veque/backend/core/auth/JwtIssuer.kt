package com.veque.backend.core.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.UUID

data class IssuedToken(
    val accessToken: String,
    val expiresAt: Instant,
)

class JwtIssuer(
    private val security: SecurityConfig,
    private val clock: Clock = Clock.systemUTC(),
    private val tokenTtl: Duration = Duration.ofHours(12),
) {
    private val algorithm = Algorithm.HMAC256(security.secret)

    init {
        require(!tokenTtl.isZero && !tokenTtl.isNegative) { "tokenTtl must be positive" }
    }

    /** Never embed passwords, roles or static staff permissions as authorization truth. */
    fun issue(userId: UUID, authSubject: String): IssuedToken {
        require(authSubject.isNotBlank()) { "authSubject must not be blank" }
        val issuedAt = clock.instant()
        val expiresAt = issuedAt.plus(tokenTtl)
        val token = JWT.create()
            .withIssuer(security.issuer)
            .withAudience(security.audience)
            .withSubject(authSubject)
            .withClaim("userId", userId.toString())
            .withIssuedAt(Date.from(issuedAt))
            .withExpiresAt(Date.from(expiresAt))
            .sign(algorithm)
        return IssuedToken(accessToken = token, expiresAt = expiresAt)
    }
}
