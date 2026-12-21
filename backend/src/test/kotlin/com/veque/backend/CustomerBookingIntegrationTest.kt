package com.veque.backend

import com.veque.backend.core.auth.JwtIssuer
import com.veque.backend.core.auth.SecurityConfig
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.db.database
import com.veque.backend.core.db.migrate
import com.veque.backend.core.operation.OperationLookupResponse
import com.veque.backend.feature.bookings.BookingDetailDto
import com.veque.backend.feature.bookings.CreateBookingRequest
import com.veque.backend.feature.bookings.CustomerBookingsResponse
import com.veque.backend.feature.bookings.LuggageItemInputDto
import com.veque.backend.feature.bookings.PassengerInputDto
import com.veque.backend.feature.bookings.QuoteResponseRequest
import com.veque.backend.feature.bookings.UpdateBookingRevisionRequest
import com.veque.backend.feature.staffreview.CreateQuoteRequest
import com.veque.backend.feature.staffreview.LuggageDecisionInputDto
import com.veque.backend.feature.staffreview.QuoteLineInputDto
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.staffreview.SubmitReviewRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class CustomerBookingIntegrationTest {
    private val security = SecurityConfig("booking-integration-secret-at-least-32-bytes", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-21T05:00:00Z"), ZoneOffset.UTC)
    private val trip1Id = "50000000-0000-0000-0000-000000000001"
    private val trip1PolicyId = "51000000-0000-0000-0000-000000000001"
    private val trip1PickupId = "52000000-0000-0000-0000-000000000001"
    private val trip1DropoffId = "53000000-0000-0000-0000-000000000001"
    private val customer1Id = UUID.fromString("10000000-0000-0000-0000-000000000001")
    private val customer2Id = UUID.fromString("10000000-0000-0000-0000-000000000002")
    private val staff1Id = UUID.fromString("10000000-0000-0000-0000-000000000003")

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
    fun createIdempotencyLookupRevisionAndQuoteAcceptanceEndToEnd() = testApplication {
        val source = testSource()
        seedFixtures(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val c2Token = issuer.issue(customer2Id, "demo-customer-2").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken

        val createKey = UUID.randomUUID().toString()
        val createReq = CreateBookingRequest(
            tripId = trip1Id,
            expectedPolicyId = trip1PolicyId,
            pickupStopId = trip1PickupId,
            dropoffStopId = trip1DropoffId,
            contactName = "Khách A",
            contactPhone = "0912345678",
            seatCount = 2,
            passengers = listOf(
                PassengerInputDto("Khách A", "ADULT", isBooker = true),
                PassengerInputDto("Bé Minh", "CHILD_UNDER_6", isBooker = false),
                PassengerInputDto("Bé An", "CHILD_6_11", isBooker = false),
            ),
            luggageItems = listOf(
                LuggageItemInputDto(2, "Vali quần áo ~20kg"),
                LuggageItemInputDto(1, "Thùng quà Tết"),
            ),
        )

        // AT02: Create booking (1 adult + 2 children, 2 seats, 3 luggage pieces) -> PENDING_REVIEW, no seat allocation
        val r1 = client.post("/bookings") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", createKey)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(createReq))
        }
        assertEquals(HttpStatusCode.Created, r1.status)
        val created = json.decodeFromString<BookingDetailDto>(r1.bodyAsText())
        assertEquals("PENDING_REVIEW", created.status)
        assertEquals(2, created.currentRevision.seatCount)
        assertEquals(3, created.currentRevision.passengers.size)
        assertEquals(3, created.currentRevision.luggageItems.sumOf { it.pieceCount })
        assertNull(created.confirmationCode)

        // Verify trip capacity did NOT decrease
        val confirmedOnTrip1 = source.connection.use { conn ->
            conn.prepareStatement("SELECT COALESCE(SUM(seat_count), 0) FROM seat_allocations WHERE trip_id = ? AND status IN ('ACTIVE','CONSUMED')").use { stmt ->
                stmt.setObject(1, UUID.fromString(trip1Id))
                stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
            }
        }
        assertEquals(0, confirmedOnTrip1)

        // Replay same Idempotency-Key + same payload returns exact same booking
        val replay = client.post("/bookings") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", createKey)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(createReq))
        }
        assertEquals(HttpStatusCode.Created, replay.status)
        val replayed = json.decodeFromString<BookingDetailDto>(replay.bodyAsText())
        assertEquals(created.bookingId, replayed.bookingId)

        // Same key + different payload -> 409 KEY_PAYLOAD_CONFLICT
        val conflict = client.post("/bookings") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", createKey)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(createReq.copy(seatCount = 3)))
        }
        assertEquals(HttpStatusCode.Conflict, conflict.status)
        assertEquals("KEY_PAYLOAD_CONFLICT", json.decodeFromString<ErrorResponse>(conflict.bodyAsText()).code)

        // SD08: Operation lookup returns SUCCEEDED for owner, NOT_FOUND for another user
        val lookupOwn = client.get("/operations/CREATE_BOOKING/$createKey") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
        }
        assertEquals(HttpStatusCode.OK, lookupOwn.status)
        val ownBody = json.decodeFromString<OperationLookupResponse>(lookupOwn.bodyAsText())
        assertTrue(ownBody.found)
        assertEquals("SUCCEEDED", ownBody.status)

        val lookupOther = client.get("/operations/CREATE_BOOKING/$createKey") {
            header(HttpHeaders.Authorization, "Bearer $c2Token")
        }
        assertEquals(HttpStatusCode.OK, lookupOther.status)
        val otherBody = json.decodeFromString<OperationLookupResponse>(lookupOther.bodyAsText())
        assertFalse(otherBody.found)
        assertEquals("NOT_FOUND", otherBody.status)

        // AT08: customer2 cannot view customer1's booking -> 404
        val otherBookingResp = client.get("/bookings/${created.bookingId}") {
            header(HttpHeaders.Authorization, "Bearer $c2Token")
        }
        assertEquals(HttpStatusCode.NotFound, otherBookingResp.status)

        // Staff accepts review (partial luggage) and offers quote v1 (250_000 VND)
        val reviewResp = client.post("/staff/bookings/${created.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    SubmitReviewRequest(
                        expectedRevisionId = created.currentRevision.revisionId,
                        expectedRowVersion = created.rowVersion,
                        decision = "ACCEPTED",
                        reason = "Nhận 2/3 kiện",
                        luggageDecisions = listOf(
                            LuggageDecisionInputDto(created.currentRevision.luggageItems[0].id, 2, "ACCEPTED"),
                            LuggageDecisionInputDto(created.currentRevision.luggageItems[1].id, 0, "REJECTED", "Quá cồng kềnh"),
                        ),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, reviewResp.status)
        val reviewed = json.decodeFromString<StaffBookingDetailDto>(reviewResp.bodyAsText())

        val offerV1Resp = client.post("/staff/bookings/${created.bookingId}/quotes") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateQuoteRequest(
                        expectedRevisionId = reviewed.currentRevision.revisionId,
                        expectedRowVersion = reviewed.rowVersion,
                        mode = "OFFERED",
                        prepayVnd = 100_000L,
                        termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A (Demo)") },
                        lines = listOf(
                            QuoteLineInputDto("FARE", "Tiền vé 2 chỗ", 200_000L),
                            QuoteLineInputDto("SURCHARGE", "Phụ thu Tết", 50_000L),
                        ),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, offerV1Resp.status)
        val offeredV1 = json.decodeFromString<StaffBookingDetailDto>(offerV1Resp.bodyAsText())
        val quoteV1Id = offeredV1.currentQuote!!.quoteId

        // Customer accepts v1 -> WAITING_CONFIRMATION, INITIAL_QUOTE = 250_000, still NO seat_allocation
        val acceptV1Resp = client.post("/bookings/${created.bookingId}/quote-response") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(QuoteResponseRequest(quoteV1Id, offeredV1.rowVersion, "ACCEPT")))
        }
        assertEquals(HttpStatusCode.OK, acceptV1Resp.status)
        val acceptedV1 = json.decodeFromString<BookingDetailDto>(acceptV1Resp.bodyAsText())
        assertEquals("WAITING_CONFIRMATION", acceptedV1.status)
        assertEquals(250_000L, acceptedV1.moneySummary.dueVnd)
        assertNull(acceptedV1.confirmationCode)

        // R03: Customer edits booking before confirmation -> new revision, quote cleared, PENDING_REVIEW
        val reviseResp = client.put("/bookings/${created.bookingId}/revisions") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    UpdateBookingRevisionRequest(
                        expectedRowVersion = acceptedV1.rowVersion,
                        expectedPolicyId = trip1PolicyId,
                        pickupStopId = trip1PickupId,
                        dropoffStopId = trip1DropoffId,
                        contactName = "Khách A",
                        contactPhone = "0912345678",
                        seatCount = 2,
                        passengers = createReq.passengers,
                        luggageItems = listOf(LuggageItemInputDto(2, "Vali quần áo ~20kg (đã bỏ thùng quà)")),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, reviseResp.status)
        val revised = json.decodeFromString<BookingDetailDto>(reviseResp.bodyAsText())
        assertEquals(2, revised.currentRevision.revisionNo)
        assertEquals("PENDING_REVIEW", revised.status)
        assertNull(revised.currentQuote)

        // Review rev2 + offer v2 (280_000 VND) -> accept v2 -> QUOTE_ADJUSTMENT brings due_vnd to 280_000
        val review2Resp = client.post("/staff/bookings/${created.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    SubmitReviewRequest(
                        expectedRevisionId = revised.currentRevision.revisionId,
                        expectedRowVersion = revised.rowVersion,
                        decision = "ACCEPTED",
                        luggageDecisions = listOf(
                            LuggageDecisionInputDto(revised.currentRevision.luggageItems[0].id, 2, "ACCEPTED"),
                        ),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, review2Resp.status)
        val reviewed2 = json.decodeFromString<StaffBookingDetailDto>(review2Resp.bodyAsText())

        val offerV2Resp = client.post("/staff/bookings/${created.bookingId}/quotes") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateQuoteRequest(
                        expectedRevisionId = reviewed2.currentRevision.revisionId,
                        expectedRowVersion = reviewed2.rowVersion,
                        mode = "OFFERED",
                        prepayVnd = 100_000L,
                        termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A (Demo)") },
                        lines = listOf(
                            QuoteLineInputDto("FARE", "Tiền vé 2 chỗ", 200_000L),
                            QuoteLineInputDto("SURCHARGE", "Phụ thu Tết", 50_000L),
                            QuoteLineInputDto("LUGGAGE", "Phí 2 kiện vali", 30_000L),
                        ),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, offerV2Resp.status)
        val offeredV2 = json.decodeFromString<StaffBookingDetailDto>(offerV2Resp.bodyAsText())
        val quoteV2Id = offeredV2.currentQuote!!.quoteId

        // Attempting to accept stale v1 must fail with 409 VERSION_CONFLICT
        val acceptStale = client.post("/bookings/${created.bookingId}/quote-response") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(QuoteResponseRequest(quoteV1Id, offeredV2.rowVersion, "ACCEPT")))
        }
        assertEquals(HttpStatusCode.Conflict, acceptStale.status)
        assertEquals("VERSION_CONFLICT", json.decodeFromString<ErrorResponse>(acceptStale.bodyAsText()).code)

        // Accepting v2 succeeds and updates ledger due_vnd cleanly via QUOTE_ADJUSTMENT
        val acceptV2 = client.post("/bookings/${created.bookingId}/quote-response") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(QuoteResponseRequest(quoteV2Id, offeredV2.rowVersion, "ACCEPT")))
        }
        assertEquals(HttpStatusCode.OK, acceptV2.status)
        val acceptedV2 = json.decodeFromString<BookingDetailDto>(acceptV2.bodyAsText())
        assertEquals("WAITING_CONFIRMATION", acceptedV2.status)
        assertEquals(280_000L, acceptedV2.moneySummary.dueVnd)

        val listResp = client.get("/bookings?bucket=ACTIVE") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
        }
        assertEquals(HttpStatusCode.OK, listResp.status)
        val list = json.decodeFromString<CustomerBookingsResponse>(listResp.bodyAsText())
        assertTrue(list.items.any { it.bookingId == created.bookingId })

        source.close()
    }
}
