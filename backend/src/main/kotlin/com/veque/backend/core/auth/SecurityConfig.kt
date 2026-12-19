package com.veque.backend.core.auth

data class SecurityConfig(val secret: String, val issuer: String = "veque", val audience: String = "veque-android", val origins: List<String> = emptyList()) {
    init { require(secret.toByteArray().size >= 32) { "JWT_SECRET must contain at least 32 bytes" } }
    override fun toString() = "SecurityConfig(secret=[REDACTED], issuer=$issuer, audience=$audience)"
}
