package com.veque.backend

import com.veque.backend.core.db.database
import com.veque.backend.core.auth.SecurityConfig

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import io.ktor.server.routing.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import kotlin.test.*
import java.lang.reflect.Proxy
import java.sql.SQLException
import javax.sql.DataSource

class HealthTest {
    @Test fun unavailableDatabaseIsSanitized() = testApplication {
        val source = Proxy.newProxyInstance(DataSource::class.java.classLoader,arrayOf(DataSource::class.java)) { _,_,_ -> throw SQLException("password=must-not-leak") } as DataSource
        application { module(source,SecurityConfig("unit-test-secret-with-at-least-32-bytes")) }
        val response = client.get("/health?password=also-must-not-leak")
        assertEquals(HttpStatusCode.ServiceUnavailable,response.status)
        assertContains(response.bodyAsText(),"SERVICE_UNAVAILABLE")
        assertFalse(response.bodyAsText().contains("must-not-leak"))
        assertContains(response.bodyAsText(),"fieldErrors")
        val missing = client.get("/missing")
        assertEquals(HttpStatusCode.NotFound,missing.status)
        assertContains(missing.bodyAsText(),"NOT_FOUND")
    }
    @Test fun malformedJsonIsValidationError() = testApplication {
        val source = Proxy.newProxyInstance(DataSource::class.java.classLoader,arrayOf(DataSource::class.java)) { _,_,_ -> throw SQLException("unused") } as DataSource
        application {
            module(source,SecurityConfig("unit-test-secret-with-at-least-32-bytes"))
            routing { post("/test-json") { call.respond(call.receive<JsonObject>()) } }
        }
        val response = client.post("/test-json") { contentType(ContentType.Application.Json); setBody("{broken") }
        assertEquals(HttpStatusCode.BadRequest,response.status)
        assertContains(response.bodyAsText(),"VALIDATION_ERROR")
        assertFalse(response.bodyAsText().contains("broken"))
    }
    @Test @EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches=".+")
    fun healthyDatabase() = testApplication {
        val source = database(requiredEnv("TEST_DB_URL"),System.getenv("TEST_DB_USER") ?: "veque",System.getenv("TEST_DB_PASSWORD") ?: "")
        application { module(source,SecurityConfig("unit-test-secret-with-at-least-32-bytes")) }
        try {
            val response = client.get("/health")
            assertEquals(HttpStatusCode.OK,response.status)
            assertEquals("{\"status\":\"ok\",\"database\":\"up\"}",response.bodyAsText())
        } finally { source.close() }
    }
}
