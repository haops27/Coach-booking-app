package com.veque.android

import com.veque.android.core.network.*
import com.veque.android.core.session.*
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ApiClientTest {
    @Test fun healthIsAnonymousAndDecodesServerResult() = runTest {
        val store = SessionStore()
        store.login(Principal("a", "a", "A"), "private-test-token")
        val client = HttpClient(MockEngine { request ->
            assertEquals("/health", request.url.encodedPath)
            assertNull(request.headers[HttpHeaders.Authorization])
            respond("""{"status":"ok","database":"up"}""", HttpStatusCode.OK)
        })
        try {
            assertEquals(ApiResult.Success(HealthResponse("ok", "up")), ApiClient(client, store, "http://localhost:8080").health())
        } finally { client.close() }
    }

    @Test fun authHeaderAndIdempotencyKeyUseCurrentSession() = runTest {
        val store = SessionStore()
        store.login(Principal("a", "a", "A"), "test-token")
        val client = HttpClient(MockEngine { request ->
            assertEquals("Bearer test-token", request.headers[HttpHeaders.Authorization])
            assertEquals("stable-key", request.headers["Idempotency-Key"])
            respond("{}")
        })
        try {
            assertTrue(ApiClient(client, store, "https://example.test").request(HttpMethod.Post, "/bookings", operationKey = "stable-key") is ApiResult.Success)
        } finally { client.close() }
    }

    @Test fun responseAfterLogoutIsDiscarded() = runTest {
        val store = SessionStore()
        store.login(Principal("a", "a", "A"), "token-a")
        val client = HttpClient(MockEngine {
            store.logout()
            store.login(Principal("b", "b", "B"), "token-b")
            respond("private-data-a")
        })
        try {
            assertEquals(ApiResult.StaleSession, ApiClient(client, store, "https://example.test").request(HttpMethod.Get, "/bookings"))
        } finally { client.close() }
    }

    @Test fun validationAndConflictHaveTypedErrors() {
        assertTrue(mapError(422, ErrorEnvelope("VALIDATION_ERROR", "Sai trường", mapOf("seats" to "Lớn hơn 0"))) is AppError.Validation)
        assertTrue(mapError(409, ErrorEnvelope("VERSION_CONFLICT", "Tải lại")) is AppError.VersionConflict)
        assertTrue(mapError(409, ErrorEnvelope("INSUFFICIENT_CAPACITY", "Hết chỗ")) is AppError.BusinessRule)
        assertTrue(mapError(401, null) is AppError.Unauthorized)
        assertTrue(mapError(403, null) is AppError.Forbidden)
        assertTrue(mapError(404, null) is AppError.NotFound)
        assertTrue(mapError(503, null) is AppError.ServerFailure)
    }

    @Test fun absentSessionDoesNotCallNetwork() = runTest {
        val client = HttpClient(MockEngine { error("Must not call remote") })
        try {
            val result = ApiClient(client, SessionStore(), "https://example.test").request(HttpMethod.Get, "/bookings")
            assertTrue(result is ApiResult.Failure && result.error is AppError.Unauthorized)
        } finally { client.close() }
    }

    @Test fun coroutineCancellationPropagates() = runTest {
        val client = HttpClient(MockEngine { throw CancellationException("cancel") })
        try {
            try {
                ApiClient(client, SessionStore(), "https://example.test").health()
                fail("Cancellation must not be converted to server failure")
            } catch (_: CancellationException) { /* expected */ }
        } finally { client.close() }
    }
}
