package com.veque.backend

import com.veque.backend.core.db.*

import at.favre.lib.crypto.bcrypt.BCrypt

fun main() {
    val password = requiredEnv("DEMO_PASSWORD").toCharArray()
    require(String(password).toByteArray().size in 8..72) { "DEMO_PASSWORD must contain 8..72 UTF-8 bytes" }
    val hash = try { BCrypt.withDefaults().hashToString(12,password) } finally { password.fill('\u0000') }
    database(requiredEnv("DB_URL"),requiredEnv("DB_USER"),System.getenv("DB_PASSWORD") ?: "").use { source ->
        migrate(source)
        TransactionRunner(source).run { connection ->
            val sql = checkNotNull(object {}.javaClass.getResource("/seed_demo.sql")).readText()
            connection.createStatement().use { it.execute(sql) }
            connection.prepareStatement("INSERT INTO auth_credentials(auth_subject,email_normalized,password_hash) SELECT auth_subject,email_normalized,? FROM users WHERE auth_subject IN ('demo-customer-1','demo-customer-2','demo-staff-1','demo-staff-2') ON CONFLICT (auth_subject) DO NOTHING").use {
                it.setString(1,hash); it.executeUpdate()
            }
        }
    }
    println("Demo fixtures ready. Existing credentials were preserved.")
}
