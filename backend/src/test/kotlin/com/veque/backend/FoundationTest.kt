package com.veque.backend

import com.veque.backend.core.db.*
import com.veque.backend.core.operation.*
import com.veque.backend.core.audit.AuditWriter
import com.veque.backend.core.auth.SecurityConfig

import kotlinx.serialization.json.*
import kotlin.test.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.util.UUID
import java.sql.SQLException
import java.util.concurrent.Executors
import java.util.concurrent.Callable
import java.util.concurrent.atomic.AtomicInteger

class FoundationTest {
    @Test fun canonicalPayload() {
        assertEquals(PayloadHash.sha256(Json.parseToJsonElement("{\"b\":2,\"a\":1.0}")), PayloadHash.sha256(Json.parseToJsonElement("{\"a\":1,\"b\":2}")))
        assertNotEquals(PayloadHash.sha256(Json.parseToJsonElement("[1,2]")), PayloadHash.sha256(Json.parseToJsonElement("[2,1]")))
    }
    @Test fun secretMustBeStrongEnough() { assertFailsWith<IllegalArgumentException> { SecurityConfig("short") } }
}

@EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches=".+")
class DatabaseIntegrationTest {
    private fun source() = database(requiredEnv("TEST_DB_URL"), System.getenv("TEST_DB_USER") ?: "veque",System.getenv("TEST_DB_PASSWORD") ?: "")
    @Test fun seedIsIdempotentAndCapacityIsReal() {
        source().use { db ->
            migrate(db)
            val runner = TransactionRunner(db)
            repeat(2) { runner.run { c -> c.createStatement().use { it.execute(checkNotNull(javaClass.getResource("/seed_demo.sql")).readText()) } } }
            runner.run { c ->
                c.createStatement().use { statement ->
                    statement.executeQuery("SELECT t.code,t.sellable_capacity-COALESCE(sum(a.seat_count),0) remaining FROM trips t LEFT JOIN seat_allocations a ON a.trip_id=t.id AND a.status IN ('ACTIVE','CONSUMED') WHERE t.code LIKE 'DEMO-TRIP-%' GROUP BY t.id ORDER BY t.code").use { rows ->
                        for (remaining in listOf(40,40,1,0)) { assertTrue(rows.next()); assertEquals(remaining,rows.getInt("remaining")) }
                        assertFalse(rows.next())
                    }
                    statement.executeQuery("SELECT count(*) FROM quotes q JOIN quote_acceptances a ON a.quote_id=q.id JOIN charge_entries c ON c.quote_id=q.id JOIN seat_allocations s ON s.quote_id=q.id WHERE s.confirmation_code LIKE 'DEMO-CONFIRM-%' AND c.delta_vnd=q.total_vnd").use { it.next(); assertEquals(2,it.getInt(1)) }
                }
                val locks = OrderedLocks(c)
                locks.acquire(trips=listOf(UUID.fromString("50000000-0000-0000-0000-000000000004"),UUID.fromString("50000000-0000-0000-0000-000000000003")))
                assertFailsWith<IllegalStateException> { locks.acquire() }
            }
        }
    }
    @Test fun atomicIdempotencyConcurrencyAndRollback() {
        source().use { db ->
            migrate(db)
            val actor = UUID.randomUUID()
            val runner = TransactionRunner(db,5)
            runner.run { c -> c.prepareStatement("INSERT INTO users(id,auth_subject,email_normalized,display_name,phone) VALUES (?,?,?,'Integration','000')").use {
                it.setObject(1,actor); it.setString(2,actor.toString()); it.setString(3,"$actor@example.test"); it.executeUpdate()
            } }
            val service = OperationService(runner)
            val key = UUID.randomUUID()
            val count = AtomicInteger()
            val payload = buildJsonObject { put("value",1) }
            fun execute() = service.execute(actor,"TEST",key,payload,{}) { context ->
                count.incrementAndGet()
                AuditWriter.write(context.connection,actor,context.id,"TEST","users",actor)
                payload
            }
            val pool = Executors.newFixedThreadPool(4)
            try { pool.invokeAll((1..4).map { Callable { execute() } }).forEach { assertEquals(payload,it.get()) } }
            finally { pool.shutdownNow() }
            assertEquals(1,count.get())
            assertEquals(payload,execute())
            assertFailsWith<ApiException> {
                service.execute(actor,"TEST",key,payload,{ throw ApiException("FORBIDDEN","Access revoked",403) }) { error("must not run") }
            }
            assertEquals("KEY_PAYLOAD_CONFLICT",assertFailsWith<ApiException> {
                service.execute(actor,"TEST",key,JsonObject(emptyMap()),{}) { error("must not run") }
            }.code)
            val failedKey = UUID.randomUUID()
            assertFailsWith<IllegalStateException> {
                service.execute(actor,"TEST",failedKey,payload,{}) { context ->
                    AuditWriter.write(context.connection,actor,context.id,"ROLLBACK","users",actor)
                    context.connection.prepareStatement("UPDATE users SET display_name='ROLLBACK' WHERE id=?").use { it.setObject(1,actor); it.executeUpdate() }
                    error("rollback")
                }
            }
            runner.run { c ->
                c.prepareStatement("SELECT count(*) FROM audit_events WHERE actor_id=?").use { it.setObject(1,actor); it.executeQuery().use { r -> r.next(); assertEquals(1,r.getInt(1)) } }
                c.prepareStatement("SELECT count(*) FROM operation_requests WHERE actor_id=?").use { it.setObject(1,actor); it.executeQuery().use { r -> r.next(); assertEquals(1,r.getInt(1)) } }
                c.prepareStatement("SELECT display_name FROM users WHERE id=?").use { it.setObject(1,actor); it.executeQuery().use { r -> r.next(); assertEquals("Integration",r.getString(1)) } }
            }
            for (state in listOf("40001","40P01")) {
                var attempts = 0
                assertEquals(2,runner.run { c ->
                    attempts++
                    if (attempts == 1) c.createStatement().use { it.execute("DO $$ BEGIN RAISE EXCEPTION 'retry fixture' USING ERRCODE = '$state'; END $$") }
                    attempts
                })
            }
            var attempts = 0
            assertFailsWith<SQLException> { runner.run { attempts++; throw SQLException("bounded","40001") } }
            assertEquals(5,attempts)
        }
    }
}
