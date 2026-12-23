package com.veque.backend

import com.veque.backend.core.auth.JwtIssuer
import com.veque.backend.core.auth.SecurityConfig
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.db.database
import com.veque.backend.core.db.migrate
import com.veque.backend.feature.bookings.BookingDetailDto
import com.veque.backend.feature.bookings.CreateBookingRequest
import com.veque.backend.feature.bookings.PassengerInputDto
import com.veque.backend.feature.bookings.QuoteResponseRequest
import com.veque.backend.feature.payments.BookingPaymentsDto
import com.veque.backend.feature.payments.CreatePaymentClaimRequest
import com.veque.backend.feature.payments.RecordPaymentReceiptRequest
import com.veque.backend.feature.payments.ReviewPaymentClaimRequest
import com.veque.backend.feature.payments.StaffPaymentClaimItemDto
import com.veque.backend.feature.payments.StaffPaymentClaimsResponse
import com.veque.backend.feature.staffreview.CreateQuoteRequest
import com.veque.backend.feature.staffreview.QuoteLineInputDto
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.staffreview.SubmitReviewRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class PaymentLedgerIntegrationTest {
    private val security = SecurityConfig("payment-ledger-secret-at-least-32b!", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.systemUTC()
    private val trip1Id = "50000000-0000-0000-0000-000000000001"
    private val trip1PolicyId = "51000000-0000-0000-0000-000000000001"
    private val trip1PickupId = "52000000-0000-0000-0000-000000000001"
    private val trip1DropoffId = "53000000-0000-0000-0000-000000000001"
    private val customer1Id = UUID.fromString("10000000-0000-0000-0000-000000000001")
    private val customer2Id = UUID.fromString("10000000-0000-0000-0000-000000000002")
    private val staff1Id = UUID.fromString("10000000-0000-0000-0000-000000000003")
    private val staff2Id = UUID.fromString("10000000-0000-0000-0000-000000000004")

    private fun testSource() = database(
        System.getenv("TEST_DB_URL"),
        System.getenv("TEST_DB_USER") ?: "veque",
        System.getenv("TEST_DB_PASSWORD") ?: "",
    )

    private fun seedFixtures(source: javax.sql.DataSource) {
        migrate(source)
        TransactionRunner(source).run { conn ->
            val sql = checkNotNull(javaClass.getResource("/seed_demo.sql")).readText()
            conn.createStatement().use { it.execute(sql) }
        }
    }

    @Test
    fun claimDoesNotIncreaseNetFundsPreventsDuplicateReceiptsAndEnforcesRbac() = testApplication {
        val source = testSource()
        seedFixtures(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val c2Token = issuer.issue(customer2Id, "demo-customer-2").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken
        val s2Token = issuer.issue(staff2Id, "demo-staff-2").accessToken

        // Setup booking -> accepted review -> quote (prepay 100k, total 200k) -> customer accepted
        val booking = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBookingRequest(
                            tripId = trip1Id,
                            expectedPolicyId = trip1PolicyId,
                            pickupStopId = trip1PickupId,
                            dropoffStopId = trip1DropoffId,
                            contactName = "Khách A",
                            contactPhone = "0912345678",
                            seatCount = 2,
                            passengers = listOf(PassengerInputDto("Khách A", "ADULT", true)),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/staff/bookings/${booking.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SubmitReviewRequest(booking.currentRevision.revisionId, 1, "ACCEPTED")))
        }
        val quoted = json.decodeFromString<StaffBookingDetailDto>(
            client.post("/staff/bookings/${booking.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateQuoteRequest(
                            expectedRevisionId = booking.currentRevision.revisionId,
                            expectedRowVersion = 2,
                            mode = "OFFERED",
                            prepayVnd = 100_000L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé 2 chỗ", 200_000L)),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/bookings/${booking.bookingId}/quote-response") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(QuoteResponseRequest(quoted.currentQuote!!.quoteId, 3, "ACCEPT")))
        }

        val uniqueRef = "VCB-${UUID.randomUUID().toString().take(8).uppercase()}"

        // 1. AT04: Customer submits claim -> PENDING, pendingClaimVnd=100k, netFundsVnd=0
        val claimResp = client.post("/bookings/${booking.bookingId}/payment-claims") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CreatePaymentClaimRequest(100_000L, "2026-12-23T01:55:00Z", uniqueRef)))
        }
        assertEquals(HttpStatusCode.Created, claimResp.status)
        val payments = json.decodeFromString<BookingPaymentsDto>(claimResp.bodyAsText())
        assertEquals(100_000L, payments.moneySummary.pendingClaimVnd)
        assertEquals(0L, payments.moneySummary.netFundsVnd)
        assertEquals(200_000L, payments.moneySummary.remainingVnd)
        val claimId = payments.claims.first().claimId
        assertEquals("PENDING", payments.claims.first().status)

        // 2. AT08: customer2 cannot read payments (404), customer1/staff2 cannot record receipt (403)
        assertEquals(
            HttpStatusCode.NotFound,
            client.get("/bookings/${booking.bookingId}/payments") { header(HttpHeaders.Authorization, "Bearer $c2Token") }.status,
        )
        val receiptReq = RecordPaymentReceiptRequest(
            claimId = claimId,
            amountVnd = 100_000L,
            method = "BANK_TRANSFER",
            referenceText = "  ${uniqueRef.lowercase()}  ",
            receivedAt = "2026-12-23T01:55:00Z",
        )
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/bookings/${booking.bookingId}/receipts") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(receiptReq))
            }.status,
        )
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/bookings/${booking.bookingId}/receipts") {
                header(HttpHeaders.Authorization, "Bearer $s2Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(receiptReq))
            }.status,
        )

        // 3. Staff1 lists claims and records verified receipt
        val queue = json.decodeFromString<StaffPaymentClaimsResponse>(
            client.get("/staff/payment-claims?bookingId=${booking.bookingId}&status=PENDING") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
            }.bodyAsText()
        )
        assertEquals(1, queue.items.size)

        val receiptKey = UUID.randomUUID().toString()
        val r1 = client.post("/staff/bookings/${booking.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", receiptKey)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(receiptReq))
        }
        assertEquals(HttpStatusCode.Created, r1.status)
        val detailAfterReceipt = json.decodeFromString<StaffBookingDetailDto>(r1.bodyAsText())
        assertEquals(100_000L, detailAfterReceipt.moneySummary.netFundsVnd)
        assertEquals(0L, detailAfterReceipt.moneySummary.pendingClaimVnd)
        assertEquals(100_000L, detailAfterReceipt.moneySummary.remainingVnd)
        assertEquals("WAITING_CONFIRMATION", detailAfterReceipt.status) // Never auto-confirms seats!
        assertEquals("MATCHED", detailAfterReceipt.paymentClaims.first().status)

        // 4. Replay same Idempotency-Key -> same result, no double credit
        val rReplay = client.post("/staff/bookings/${booking.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", receiptKey)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(receiptReq))
        }
        assertEquals(HttpStatusCode.Created, rReplay.status)
        assertEquals(100_000L, json.decodeFromString<StaffBookingDetailDto>(rReplay.bodyAsText()).moneySummary.netFundsVnd)

        // 5. Different Idempotency-Key + same normalized reference -> 409 DUPLICATE_PAYMENT_REFERENCE
        val rDupRef = client.post("/staff/bookings/${booking.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(receiptReq.copy(claimId = null, referenceText = uniqueRef)))
        }
        assertEquals(HttpStatusCode.Conflict, rDupRef.status)
        assertEquals("DUPLICATE_PAYMENT_REFERENCE", json.decodeFromString<ErrorResponse>(rDupRef.bodyAsText()).code)

        // 6. Same claimId with different ref -> 409 CLAIM_ALREADY_MATCHED
        val rDupClaim = client.post("/staff/bookings/${booking.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(receiptReq.copy(referenceText = "$uniqueRef-ALT")))
        }
        assertEquals(HttpStatusCode.Conflict, rDupClaim.status)
        assertEquals("CLAIM_ALREADY_MATCHED", json.decodeFromString<ErrorResponse>(rDupClaim.bodyAsText()).code)

        // 7. PATCH already MATCHED claim -> 409 CLAIM_NOT_REVIEWABLE
        val patchMatched = client.patch("/staff/payment-claims/$claimId") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ReviewPaymentClaimRequest("REJECTED", "Thử từ chối lại")))
        }
        assertEquals(HttpStatusCode.Conflict, patchMatched.status)
        assertEquals("CLAIM_NOT_REVIEWABLE", json.decodeFromString<ErrorResponse>(patchMatched.bodyAsText()).code)

        // 8. Second claim marked NEEDS_REVIEW -> REJECTED leaves netFundsVnd unchanged
        val claim2 = json.decodeFromString<BookingPaymentsDto>(
            client.post("/bookings/${booking.bookingId}/payment-claims") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreatePaymentClaimRequest(50_000L, "2026-12-23T01:56:00Z", "$uniqueRef-BAD")))
            }.bodyAsText()
        ).claims.first { it.claimId != claimId }

        val needsReview = json.decodeFromString<StaffPaymentClaimItemDto>(
            client.patch("/staff/payment-claims/${claim2.claimId}") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ReviewPaymentClaimRequest("NEEDS_REVIEW", "Chưa thấy tiền trên sao kê")))
            }.bodyAsText()
        )
        assertEquals("NEEDS_REVIEW", needsReview.status)

        val rejected = json.decodeFromString<StaffPaymentClaimItemDto>(
            client.patch("/staff/payment-claims/${claim2.claimId}") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ReviewPaymentClaimRequest("REJECTED", "Sai tài khoản nhận")))
            }.bodyAsText()
        )
        assertEquals("REJECTED", rejected.status)

        val finalPayments = json.decodeFromString<BookingPaymentsDto>(
            client.get("/bookings/${booking.bookingId}/payments") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals(100_000L, finalPayments.moneySummary.netFundsVnd)
        assertEquals(0L, finalPayments.moneySummary.pendingClaimVnd)
        assertTrue(finalPayments.receipts.size == 1)
    }
}
