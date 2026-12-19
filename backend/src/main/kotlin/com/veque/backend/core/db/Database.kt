package com.veque.backend.core.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import java.sql.Connection
import java.sql.SQLException
import java.util.UUID
import javax.sql.DataSource

fun database(url: String, user: String, password: String) = HikariDataSource(HikariConfig().apply {
    jdbcUrl = url; username = user; this.password = password
    maximumPoolSize = 8; connectionTimeout = 3000; validationTimeout = 2000
    initializationFailTimeout = -1
})

fun migrate(source: DataSource) { Flyway.configure().dataSource(source).load().migrate() }

/** Callbacks may be replayed: perform no network, email or other external effects here. */
class TransactionRunner(private val source: DataSource, private val maxAttempts: Int = 3) {
    init { require(maxAttempts in 1..5) }
    fun <T> run(isolation: Int = Connection.TRANSACTION_SERIALIZABLE, block: (Connection) -> T): T {
        for (attempt in 1..maxAttempts) {
            try {
                source.connection.use { connection ->
                    connection.transactionIsolation = isolation
                    connection.autoCommit = false
                    try {
                        val result = block(connection)
                        connection.commit()
                        return result
                    } catch (error: Throwable) {
                        try { connection.rollback() } catch (rollback: Throwable) { error.addSuppressed(rollback) }
                        throw error
                    }
                }
            } catch (error: SQLException) {
                if (error.sqlState !in setOf("40001", "40P01") || attempt == maxAttempts) throw error
                Thread.sleep(20L * attempt)
            }
        }
        error("Unreachable")
    }
}

/** Submit the complete lock set once, before other business locks. Operation lock precedes this.
 * Table ordering is trips -> bookings -> receipts, then PostgreSQL UUID byte ordering.
 */
class OrderedLocks(private val connection: Connection) {
    private var used = false
    fun acquire(trips: Collection<UUID> = emptyList(), bookings: Collection<UUID> = emptyList(), receipts: Collection<UUID> = emptyList()) {
        check(!used) { "Supply all locks in a single acquire call" }; used = true
        for ((table, ids) in listOf("trips" to trips, "bookings" to bookings, "payment_receipts" to receipts)) {
            for (id in ids.distinct().sortedBy(UUID::toString)) {
                connection.prepareStatement("SELECT id FROM $table WHERE id = ? FOR UPDATE").use { query ->
                    query.setObject(1, id)
                    query.executeQuery().use { check(it.next()) { "Lock target missing" } }
                }
            }
        }
    }
}
