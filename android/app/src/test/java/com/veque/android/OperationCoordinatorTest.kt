package com.veque.android

import com.veque.android.core.local.AccountLocalStore
import com.veque.android.core.local.LocalCacheEntity
import com.veque.android.core.local.LocalDao
import com.veque.android.core.local.LocalDraftEntity
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.operation.ClientPayloadHash
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.core.session.Principal
import com.veque.android.core.session.SessionStore
import com.veque.android.feature.booking.PendingOperationMatcher
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class InMemoryLocalDao : LocalDao {
    val drafts = mutableListOf<LocalDraftEntity>()
    val caches = mutableListOf<LocalCacheEntity>()
    val operations = mutableListOf<PendingOperationEntity>()

    override suspend fun saveDraft(draft: LocalDraftEntity) {
        drafts.removeAll { it.ownerAuthSubject == draft.ownerAuthSubject && it.draftId == draft.draftId }
        drafts += draft
    }

    override suspend fun draft(owner: String, id: String): LocalDraftEntity? =
        drafts.firstOrNull { it.ownerAuthSubject == owner && it.draftId == id }

    override suspend fun draftCount(owner: String): Int =
        drafts.count { it.ownerAuthSubject == owner }

    override suspend fun deleteDraft(owner: String, id: String) {
        drafts.removeAll { it.ownerAuthSubject == owner && it.draftId == id }
    }

    override suspend fun saveCache(cache: LocalCacheEntity) {
        caches.removeAll { it.ownerAuthSubject == cache.ownerAuthSubject && it.entityType == cache.entityType && it.entityId == cache.entityId }
        caches += cache
    }

    override suspend fun cache(owner: String, type: String, id: String): LocalCacheEntity? =
        caches.firstOrNull { it.ownerAuthSubject == owner && it.entityType == type && it.entityId == id }

    override suspend fun prepare(operation: PendingOperationEntity) {
        check(operations.none {
            it.ownerAuthSubject == operation.ownerAuthSubject &&
                it.operationType == operation.operationType &&
                it.clientKey == operation.clientKey
        }) { "Duplicate operation key prepared" }
        operations += operation
    }

    override suspend fun operation(owner: String, type: String, key: String): PendingOperationEntity? =
        operations.firstOrNull { it.ownerAuthSubject == owner && it.operationType == type && it.clientKey == key }

    override suspend fun listOperations(owner: String): List<PendingOperationEntity> =
        operations.filter { it.ownerAuthSubject == owner }

    override suspend fun pendingOperationCount(owner: String): Int =
        operations.count { it.ownerAuthSubject == owner && it.sendState in setOf("NOT_SENT", "SENDING", "UNKNOWN") }

    override suspend fun updateOperation(owner: String, type: String, key: String, state: String, at: Long) {
        val idx = operations.indexOfFirst { it.ownerAuthSubject == owner && it.operationType == type && it.clientKey == key }
        if (idx >= 0) operations[idx] = operations[idx].copy(sendState = state, lastAttemptAt = at)
    }

    override suspend fun deleteOperation(owner: String, type: String, key: String) {
        operations.removeAll { it.ownerAuthSubject == owner && it.operationType == type && it.clientKey == key }
    }

    override suspend fun clearPrivateCache(owner: String) {
        caches.removeAll { it.ownerAuthSubject == owner }
    }
}

class OperationCoordinatorTest {
    @Test
    fun canonicalHashMatchesSortedKeysAndNormalizedNumbers() {
        val a = buildJsonObject {
            put("b", JsonPrimitive(10.00))
            put("a", "hello")
        }
        val b = buildJsonObject {
            put("a", "hello")
            put("b", JsonPrimitive(10))
        }
        assertEquals("{\"a\":\"hello\",\"b\":10}", ClientPayloadHash.canonical(a))
        assertEquals(ClientPayloadHash.sha256(a), ClientPayloadHash.sha256(b))
    }

    @Test
    fun timeoutTransitionsToUnknownKeepingClientKeyAndCorrelationIds() = runTest {
        val dao = InMemoryLocalDao()
        val session = SessionStore().apply { login(Principal("u1", "owner-a", "Khách A"), "token-a") }
        val sharedApi = ApiClient(HttpClient(MockEngine {
            respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }), session, "http://127.0.0.1:8080")
        val localStore = AccountLocalStore(dao, session)
        val coordinator = OperationCoordinator(localStore, sharedApi)

        val quotePayload = buildJsonObject {
            put("quoteId", "q-1")
            put("expectedRowVersion", 2)
            put("action", "ACCEPT")
        }
        var seenSendingBeforeHttp = false
        val outcome = coordinator.execute<String>(
            operationType = "RESPOND_QUOTE",
            payload = quotePayload,
            targetBookingId = "booking-123",
            clientKey = "91000000-0000-4000-8000-000000000001",
            nowMillis = 1_000L,
            send = { key ->
                val persisted = dao.operation("owner-a", "RESPOND_QUOTE", key)
                seenSendingBeforeHttp = persisted?.sendState == SendState.SENDING.name
                ApiResult.Failure(AppError.Connectivity("Timeout"))
            },
        )

        assertTrue(seenSendingBeforeHttp)
        assertTrue(outcome is OperationOutcome.UnknownOutcome)
        val saved = dao.operation("owner-a", "RESPOND_QUOTE", "91000000-0000-4000-8000-000000000001")!!
        assertEquals(SendState.UNKNOWN.name, saved.sendState)
        assertTrue(PendingOperationMatcher.matchesBookingId(saved, "booking-123"))
        assertFalse(PendingOperationMatcher.matchesBookingId(saved, "booking-999"))
    }

    @Test
    fun reconcileSucceededDecodesAndDeletesPendingAndNotFoundClearsSafely() = runTest {
        val dao = InMemoryLocalDao()
        val session = SessionStore().apply { login(Principal("u1", "owner-a", "Khách A"), "token-a") }
        val localStore = AccountLocalStore(dao, session)
        val key = "91000000-0000-4000-8000-000000000002"
        localStore.prepareSending("CREATE_BOOKING", key, "h", """{"tripId":"trip-1"}""", 1_000L)
        val pending = dao.operation("owner-a", "CREATE_BOOKING", key)!!

        val succeededApi = ApiClient(HttpClient(MockEngine {
            respond(
                content = """{"found":true,"operationType":"CREATE_BOOKING","clientKey":"$key","status":"SUCCEEDED","resultPayload":{"bookingId":"b-1"}}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }), session, "http://127.0.0.1:8080")
        val okOutcome = OperationCoordinator(localStore, succeededApi).reconcile(pending) { elem ->
            elem.jsonObject["bookingId"]!!.jsonPrimitive.content
        }
        assertTrue(okOutcome is OperationOutcome.Succeeded && okOutcome.data == "b-1")
        assertTrue(dao.listOperations("owner-a").isEmpty())

        // NOT_FOUND case
        localStore.prepareSending("CREATE_BOOKING", key, "h", """{"tripId":"trip-1"}""", 2_000L)
        val notFoundApi = ApiClient(HttpClient(MockEngine {
            respond(
                content = """{"found":false,"operationType":"CREATE_BOOKING","clientKey":"$key","status":"NOT_FOUND"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }), session, "http://127.0.0.1:8080")
        val nfOutcome = OperationCoordinator(localStore, notFoundApi).reconcile(pending) { it.toString() }
        assertTrue(nfOutcome is OperationOutcome.Succeeded && nfOutcome.data == null)
        assertTrue(dao.listOperations("owner-a").isEmpty())
    }

    @Test
    fun reconcileProcessingKeepsUnknownAndAccountSwitchIsolatesOperations() = runTest {
        val dao = InMemoryLocalDao()
        val session = SessionStore().apply { login(Principal("u1", "owner-a", "Khách A"), "token-a") }
        val localStore = AccountLocalStore(dao, session)
        val key = "91000000-0000-4000-8000-000000000003"
        localStore.prepareSending("CREATE_BOOKING", key, "h", """{"tripId":"trip-1"}""", 1_000L)
        localStore.saveDraft("BOOKING_DRAFT:trip-1", "BOOKING_DRAFT", """{"tripId":"trip-1"}""", 1_000L)
        val pending = dao.operation("owner-a", "CREATE_BOOKING", key)!!

        val processingApi = ApiClient(HttpClient(MockEngine {
            respond(
                content = """{"found":true,"operationType":"CREATE_BOOKING","clientKey":"$key","status":"PROCESSING"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }), session, "http://127.0.0.1:8080")
        val procOutcome = OperationCoordinator(localStore, processingApi).reconcile(pending) { it.toString() }
        assertTrue(procOutcome is OperationOutcome.UnknownOutcome)
        assertEquals(SendState.UNKNOWN.name, dao.operation("owner-a", "CREATE_BOOKING", key)?.sendState)

        // AT13: switching to owner-b must completely hide owner-a's pending ops and drafts
        session.logout()
        session.login(Principal("u2", "owner-b", "Khách B"), "token-b")
        assertTrue(localStore.listPendingOperations().isEmpty())
        assertNull(localStore.draft("BOOKING_DRAFT:trip-1"))
    }
}
