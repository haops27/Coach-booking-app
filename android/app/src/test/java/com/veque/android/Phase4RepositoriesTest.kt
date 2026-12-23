package com.veque.android

import com.veque.android.core.local.AccountLocalStore
import com.veque.android.core.network.ApiClient
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.core.session.Principal
import com.veque.android.core.session.SessionStore
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.change.ChangeRepository
import com.veque.android.feature.change.CreateChangeRequestBody
import com.veque.android.feature.change.RespondChangeProposalRequest
import com.veque.android.feature.staff_changes.ResolveRescheduleRequest
import com.veque.android.feature.staff_changes.StaffChangeRepository
import com.veque.android.feature.staff_finance.RecordRefundPaymentRequest
import com.veque.android.feature.staff_finance.StaffRefundRepository
import com.veque.android.feature.staff_trips.CancelTripRequest
import com.veque.android.feature.staff_trips.StaffTripManagementRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class Phase4RepositoriesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun changeRepositoryTimeoutPersistsUnknownWithCorrelationIdsAndReconciles() = runTest {
        val dao = InMemoryLocalDao()
        val session = SessionStore().apply { login(Principal("c1", "demo-customer-1", "Khách A"), "tok-c1") }
        val localStore = AccountLocalStore(dao, session)
        var capturedKey: String? = null
        var callCount = 0

        val api = ApiClient(
            HttpClient(MockEngine { req ->
                callCount++
                when {
                    req.url.encodedPath == "/bookings/b-1/change-requests" -> {
                        capturedKey = req.headers["Idempotency-Key"]
                        throw IOException("Network dropped after send")
                    }
                    req.url.encodedPath.startsWith("/operations/CREATE_CHANGE_REQUEST/") -> {
                        val key = req.url.encodedPath.substringAfterLast("/")
                        respond(
                            content = """
                            {
                              "found": true,
                              "operationType": "CREATE_CHANGE_REQUEST",
                              "clientKey": "$key",
                              "status": "SUCCEEDED",
                              "resultPayload": {
                                "changeRequestId": "cr-1",
                                "bookingId": "b-1",
                                "bookingCode": "VQ-1",
                                "bookingStatus": "CONFIRMED",
                                "kind": "CANCEL",
                                "status": "PENDING",
                                "reason": "Đổi lịch về quê",
                                "rowVersion": 1,
                                "proposals": [],
                                "refundPayments": [],
                                "createdAt": "2026-12-23T10:00:00Z",
                                "fetchedAt": "2026-12-23T10:00:00Z"
                              }
                            }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                    else -> respond("{}", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }),
            session,
            "http://127.0.0.1:8080",
        )

        val repo = ChangeRepository(api, OperationCoordinator(localStore, api))
        val outcome = repo.createChangeRequest("b-1", CreateChangeRequestBody("CANCEL", "Đổi lịch về quê"))
        assertTrue(outcome is OperationOutcome.UnknownOutcome)

        val pending = repo.listPendingOperations()
        assertEquals(1, pending.size)
        assertEquals(SendState.UNKNOWN.name, pending[0].sendState)
        assertEquals(capturedKey, pending[0].clientKey)
        assertTrue(PendingOperationMatcher.matchesBookingId(pending[0], "b-1"))
        assertFalse(PendingOperationMatcher.matchesBookingId(pending[0], "b-2"))

        val reconciled = repo.reconcilePendingOperation(pending[0])
        assertTrue(reconciled is OperationOutcome.Succeeded)
        assertEquals("cr-1", (reconciled as OperationOutcome.Succeeded).data?.changeRequestId)
        assertTrue(repo.listPendingOperations().isEmpty())
        assertEquals(2, callCount) // 1 failed POST + 1 GET /operations
    }

    @Test
    fun phase4StaffRepositoriesPersistExtraCorrelationIdsAndIsolateAccountsAt13() = runTest {
        val dao = InMemoryLocalDao()
        val session = SessionStore().apply { login(Principal("s1", "demo-staff-1", "NV A"), "tok-s1") }
        val localStore = AccountLocalStore(dao, session)

        val api = ApiClient(
            HttpClient(MockEngine { _ -> throw IOException("Timeout") }),
            session,
            "http://127.0.0.1:8080",
        )
        val coordinator = OperationCoordinator(localStore, api)

        val changeRepo = ChangeRepository(api, coordinator)
        val staffChangeRepo = StaffChangeRepository(api, coordinator)
        val refundRepo = StaffRefundRepository(api, coordinator)
        val tripRepo = StaffTripManagementRepository(api, coordinator)

        changeRepo.respondToProposal("cr-10", "prop-1", RespondChangeProposalRequest(2, "ACCEPT"))
        staffChangeRepo.resolveReschedule("cr-20", ResolveRescheduleRequest(3, "prop-2", "Chốt đổi"))
        refundRepo.recordRefundPayment(
            "ob-30",
            RecordRefundPaymentRequest(100_000L, "BANK_TRANSFER", "VCB RF 01", "Khách A", "123456", "2026-12-23T12:00:00Z"),
        )
        tripRepo.cancelTrip("trip-40", CancelTripRequest(2, "Sự cố kỹ thuật đột xuất."))

        val ops = staffChangeRepo.listPendingOperations()
        assertEquals(4, ops.size)

        val respondOp = ops.first { it.operationType == "RESPOND_CHANGE_PROPOSAL" }
        val respondJson = json.parseToJsonElement(respondOp.payloadJson).jsonObject
        assertEquals("cr-10", respondJson["changeRequestId"]?.jsonPrimitive?.content)
        assertEquals("prop-1", respondJson["proposalId"]?.jsonPrimitive?.content)

        val rescheduleOp = ops.first { it.operationType == "RESOLVE_RESCHEDULE_REQUEST" }
        assertEquals("cr-20", json.parseToJsonElement(rescheduleOp.payloadJson).jsonObject["changeRequestId"]?.jsonPrimitive?.content)

        val refundOp = ops.first { it.operationType == "RECORD_REFUND_PAYMENT" }
        assertEquals("ob-30", json.parseToJsonElement(refundOp.payloadJson).jsonObject["obligationId"]?.jsonPrimitive?.content)

        val cancelTripOp = ops.first { it.operationType == "CANCEL_TRIP" }
        assertTrue(PendingOperationMatcher.matchesTripId(cancelTripOp, "trip-40"))

        // AT13: switching account hides all pending operations of previous account
        session.logout()
        session.login(Principal("c2", "demo-customer-2", "Khách B"), "tok-c2")
        assertTrue(staffChangeRepo.listPendingOperations().isEmpty())
    }

    @Test
    fun cancelTripReconcileDecodesCancelTripResponseWithoutResendingPost() = runTest {
        val dao = InMemoryLocalDao()
        val session = SessionStore().apply { login(Principal("s1", "demo-staff-1", "NV A"), "tok-s1") }
        val localStore = AccountLocalStore(dao, session)
        var calls = 0

        val api = ApiClient(
            HttpClient(MockEngine { req ->
                calls++
                when {
                    req.url.encodedPath == "/staff/trips/trip-99/cancel" -> throw IOException("Timeout after send")
                    req.url.encodedPath.startsWith("/operations/CANCEL_TRIP/") -> {
                        val key = req.url.encodedPath.substringAfterLast("/")
                        respond(
                            content = """
                            {
                              "found": true,
                              "operationType": "CANCEL_TRIP",
                              "clientKey": "$key",
                              "status": "SUCCEEDED",
                              "resultPayload": {
                                "tripId": "trip-99",
                                "tripCode": "DEMO-99",
                                "status": "CANCELLED",
                                "rowVersion": 3,
                                "affectedBookingCount": 2,
                                "releasedSeatCount": 2,
                                "createdOperatorCancelCount": 2,
                                "createdRefundObligationCount": 1,
                                "totalAuthorizedRefundVnd": 250000,
                                "cancelledAt": "2026-12-23T12:00:00Z"
                              }
                            }
                            """.trimIndent(),
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                    else -> respond("{}", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }),
            session,
            "http://127.0.0.1:8080",
        )
        val tripRepo = StaffTripManagementRepository(api, OperationCoordinator(localStore, api))
        val first = tripRepo.cancelTrip("trip-99", CancelTripRequest(2, "Hủy chuyến demo."))
        assertTrue(first is OperationOutcome.UnknownOutcome)

        val pending = tripRepo.listPendingOperations().single()
        val reconciled = tripRepo.reconcileCancelTripOperation(pending)
        assertTrue(reconciled is OperationOutcome.Succeeded)
        assertEquals("CANCELLED", (reconciled as OperationOutcome.Succeeded).data?.status)
        assertEquals(250_000L, reconciled.data?.totalAuthorizedRefundVnd)
        assertEquals(2, calls)
    }
}
