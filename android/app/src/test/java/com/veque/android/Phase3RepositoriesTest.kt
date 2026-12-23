package com.veque.android

import com.veque.android.core.local.AccountLocalStore
import com.veque.android.core.network.ApiClient
import com.veque.android.core.operation.OperationCoordinator
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.core.session.Principal
import com.veque.android.core.session.SessionStore
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.payments.CreatePaymentClaimRequest
import com.veque.android.feature.payments.PaymentRepository
import com.veque.android.feature.staff_finance.RecordPaymentReceiptRequest
import com.veque.android.feature.staff_finance.StaffFinanceRepository
import com.veque.android.feature.staff_requests.ConfirmSeatsRequest
import com.veque.android.feature.staff_requests.StaffSeatConfirmRepository
import com.veque.android.feature.staff_trips.ChangeTripStatusRequest
import com.veque.android.feature.staff_trips.StaffTripManagementRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class Phase3RepositoriesTest {

    @Test
    fun paymentClaimTimeoutStoresUnknownWithBookingCorrelationAndReconciles() = runTest {
        val dao = InMemoryLocalDao()
        val session = SessionStore().apply { login(Principal("u1", "demo-customer-1", "Khách A"), "tok-c1") }
        val localStore = AccountLocalStore(dao, session)
        var capturedKey: String? = null
        var callCount = 0

        val api = ApiClient(
            HttpClient(MockEngine { req ->
                callCount++
                when {
                    req.url.encodedPath == "/bookings/b-1/payment-claims" -> {
                        capturedKey = req.headers["Idempotency-Key"]
                        throw IOException("Network dropped after send")
                    }
                    req.url.encodedPath.startsWith("/operations/CREATE_PAYMENT_CLAIM/") -> {
                        val key = req.url.encodedPath.substringAfterLast("/")
                        respond(
                            content = """
                            {
                              "found": true,
                              "operationType": "CREATE_PAYMENT_CLAIM",
                              "clientKey": "$key",
                              "status": "SUCCEEDED",
                              "resultPayload": {
                                "bookingId": "b-1",
                                "bookingCode": "VQ-1",
                                "bookingStatus": "WAITING_CONFIRMATION",
                                "allowCashOnBoard": true,
                                "allowBankTransfer": true,
                                "prepayRequired": true,
                                "prepayVnd": 100000,
                                "payeeSnapshot": {},
                                "moneySummary": {"dueVnd":200000,"netFundsVnd":0,"remainingVnd":200000,"excessVnd":0,"pendingClaimVnd":100000},
                                "claims": [],
                                "receipts": [],
                                "fetchedAt": "2026-12-23T01:00:00Z"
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

        val repo = PaymentRepository(api, OperationCoordinator(localStore, api))
        val outcome = repo.createPaymentClaim(
            bookingId = "b-1",
            request = CreatePaymentClaimRequest(100_000L, "2026-12-23T00:50:00Z", "VCB 231226 DEMO"),
        )
        assertTrue(outcome is OperationOutcome.UnknownOutcome)
        val pending = repo.listPendingOperations()
        assertEquals(1, pending.size)
        assertEquals(SendState.UNKNOWN.name, pending[0].sendState)
        assertEquals(capturedKey, pending[0].clientKey)
        assertTrue(PendingOperationMatcher.matchesBookingId(pending[0], "b-1"))
        assertFalse(PendingOperationMatcher.matchesBookingId(pending[0], "b-2"))

        // Reconcile resolves SUCCEEDED without re-sending POST /payment-claims
        val reconciled = repo.reconcilePendingOperation(pending[0])
        assertTrue(reconciled is OperationOutcome.Succeeded)
        assertEquals(100_000L, (reconciled as OperationOutcome.Succeeded).data?.moneySummary?.pendingClaimVnd)
        assertEquals(0L, reconciled.data?.moneySummary?.netFundsVnd)
        assertTrue(repo.listPendingOperations().isEmpty())
        assertEquals(2, callCount) // 1 failed POST + 1 GET /operations
    }

    @Test
    fun confirmSeatsAndReceiptAndTripStatusPersistCorrelationIdsAndIsolateAccounts() = runTest {
        val dao = InMemoryLocalDao()
        val session = SessionStore().apply { login(Principal("s1", "demo-staff-1", "NV A"), "tok-s1") }
        val localStore = AccountLocalStore(dao, session)

        val api = ApiClient(
            HttpClient(MockEngine { _ -> throw IOException("Timeout") }),
            session,
            "http://127.0.0.1:8080",
        )
        val coordinator = OperationCoordinator(localStore, api)

        val confirmRepo = StaffSeatConfirmRepository(api, coordinator)
        val financeRepo = StaffFinanceRepository(api, coordinator)
        val tripRepo = StaffTripManagementRepository(api, coordinator)

        confirmRepo.confirmBookingSeats("b-10", ConfirmSeatsRequest("rev-1", "q-1", 4))
        financeRepo.recordPaymentReceipt(
            "b-20",
            RecordPaymentReceiptRequest(null, 100_000L, "CASH", "TIEN MAT 01", "2026-12-23T01:00:00Z"),
        )
        tripRepo.changeTripStatus("trip-30", ChangeTripStatusRequest(1, "CLOSED", "Đủ khách"))

        val staffOps = confirmRepo.listPendingOperations()
        assertEquals(3, staffOps.size)
        assertTrue(PendingOperationMatcher.matchesBookingId(staffOps.first { it.operationType == "CONFIRM_BOOKING_SEATS" }, "b-10"))
        assertTrue(PendingOperationMatcher.matchesBookingId(staffOps.first { it.operationType == "RECORD_PAYMENT_RECEIPT" }, "b-20"))
        assertTrue(PendingOperationMatcher.matchesTripId(staffOps.first { it.operationType == "CHANGE_TRIP_STATUS" }, "trip-30"))

        // AT13: switching account hides staff pending operations completely
        session.logout()
        session.login(Principal("c1", "demo-customer-1", "Khách A"), "tok-c1")
        assertTrue(confirmRepo.listPendingOperations().isEmpty())
    }
}
