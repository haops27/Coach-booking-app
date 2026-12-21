package com.veque.backend

import com.veque.backend.core.auth.JwtIssuer
import com.veque.backend.core.auth.SecurityConfig
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.db.database
import com.veque.backend.core.db.migrate
import com.veque.backend.feature.bookings.BookingDetailDto
import com.veque.backend.feature.bookings.CreateBookingRequest
import com.veque.backend.feature.bookings.LuggageItemInputDto
import com.veque.backend.feature.bookings.PassengerInputDto
import com.veque.backend.feature.staffreview.CreateQuoteRequest
import com.veque.backend.feature.staffreview.LuggageDecisionInputDto
import com.veque.backend.feature.staffreview.QuoteLineInputDto
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.staffreview.StaffBookingsResponse
import com.veque.backend.feature.staffreview.SubmitReviewRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class StaffReviewAndQuoteIntegrationTest {
    private val security = SecurityConfig("staff-review-secret-at-least-32-bytes!", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-21T05:00:00Z"), ZoneOffset.UTC)
    private val trip1Id = "50000000-0000-0000-0000-000000000001"
    private val trip1PolicyId = "51000000-0000-0000-0000-000000000001"
    private val trip1PickupId = "52000000-0000-0000-0000-000000000001"
    private val trip1DropoffId = "53000000-0000-0000-0000-000000000001"
    private val customer1Id = UUID.fromString("10000000-0000-0000-0000-000000000001")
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
    fun enforcesRbacDraftQuotesIncompleteOfferRejectionAndSuperseding() = testApplication {
        val source = testSource()
        seedFixtures(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken
        val s2Token = issuer.issue(staff2Id, "demo-staff-2").accessToken

        // Customer creates booking on Operator A's trip1
        val createResp = client.post("/bookings") {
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
                        contactName = "Khách Test Review",
                        contactPhone = "0911222333",
                        seatCount = 1,
                        passengers = listOf(PassengerInputDto("Khách Test Review", "ADULT", true)),
                        luggageItems = listOf(LuggageItemInputDto(3, "Bao gạo + vali")),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Created, createResp.status)
        val booking = json.decodeFromString<BookingDetailDto>(createResp.bodyAsText())
        val luggageId = booking.currentRevision.luggageItems[0].id

        // AT08: customer and cross-operator staff2 are forbidden
        assertEquals(HttpStatusCode.Forbidden, client.get("/staff/bookings") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/staff/bookings?tripId=$trip1Id") { header(HttpHeaders.Authorization, "Bearer $s2Token") }.status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/staff/bookings/${booking.bookingId}") { header(HttpHeaders.Authorization, "Bearer $s2Token") }.status)

        // Staff1 sees the booking
        val s1List = json.decodeFromString<StaffBookingsResponse>(
            client.get("/staff/bookings?tripId=$trip1Id") { header(HttpHeaders.Authorization, "Bearer $s1Token") }.bodyAsText()
        )
        assertTrue(s1List.items.any { it.bookingId == booking.bookingId })

        // Cannot quote before accepted review -> 409 REVIEW_REQUIRED
        val quoteBeforeReview = client.post("/staff/bookings/${booking.bookingId}/quotes") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateQuoteRequest(
                        expectedRevisionId = booking.currentRevision.revisionId,
                        expectedRowVersion = booking.rowVersion,
                        mode = "OFFERED",
                        prepayVnd = 0L,
                        termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                        lines = listOf(QuoteLineInputDto("FARE", "Vé", 100_000L)),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Conflict, quoteBeforeReview.status)
        assertEquals("REVIEW_REQUIRED", json.decodeFromString<ErrorResponse>(quoteBeforeReview.bodyAsText()).code)

        // Partial luggage without note -> 422
        val partialNoNote = client.post("/staff/bookings/${booking.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    SubmitReviewRequest(
                        expectedRevisionId = booking.currentRevision.revisionId,
                        expectedRowVersion = booking.rowVersion,
                        decision = "ACCEPTED",
                        luggageDecisions = listOf(LuggageDecisionInputDto(luggageId, 2, "PARTIAL", null)),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, partialNoNote.status)

        // Valid partial luggage review (2/3 pieces accepted)
        val reviewOk = client.post("/staff/bookings/${booking.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    SubmitReviewRequest(
                        expectedRevisionId = booking.currentRevision.revisionId,
                        expectedRowVersion = booking.rowVersion,
                        decision = "ACCEPTED",
                        reason = "Chỉ nhận tối đa 2 kiện",
                        luggageDecisions = listOf(LuggageDecisionInputDto(luggageId, 2, "PARTIAL", "Cốp xe hạn chế")),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, reviewOk.status)
        val reviewed = json.decodeFromString<StaffBookingDetailDto>(reviewOk.bodyAsText())
        assertEquals("PARTIAL", reviewed.luggageStatus)

        // DRAFT quote with null surcharge is allowed and hidden from customer
        val draftResp = client.post("/staff/bookings/${booking.bookingId}/quotes") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateQuoteRequest(
                        expectedRevisionId = reviewed.currentRevision.revisionId,
                        expectedRowVersion = reviewed.rowVersion,
                        mode = "DRAFT",
                        prepayVnd = null,
                        lines = listOf(
                            QuoteLineInputDto("FARE", "Vé 1 chỗ", 100_000L),
                            QuoteLineInputDto("SURCHARGE", "Phụ thu chưa chốt", null),
                        ),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, draftResp.status)
        val drafted = json.decodeFromString<StaffBookingDetailDto>(draftResp.bodyAsText())
        assertEquals("PENDING_REVIEW", drafted.status)
        assertTrue(drafted.quoteHistory.any { it.status == "DRAFT" })

        val custViewAfterDraft = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${booking.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertFalse(custViewAfterDraft.quoteHistory.any { it.status == "DRAFT" })

        // OFFERED quote with null line -> 409 QUOTE_INCOMPLETE
        val incompleteOffer = client.post("/staff/bookings/${booking.bookingId}/quotes") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateQuoteRequest(
                        expectedRevisionId = reviewed.currentRevision.revisionId,
                        expectedRowVersion = reviewed.rowVersion,
                        mode = "OFFERED",
                        prepayVnd = 50_000L,
                        termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                        lines = listOf(
                            QuoteLineInputDto("FARE", "Vé 1 chỗ", 100_000L),
                            QuoteLineInputDto("LUGGAGE", "Chưa xác định", null),
                        ),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Conflict, incompleteOffer.status)
        assertEquals("QUOTE_INCOMPLETE", json.decodeFromString<ErrorResponse>(incompleteOffer.bodyAsText()).code)

        // Offer v1 then offer v2 -> v1 becomes SUPERSEDED
        val offerV1 = json.decodeFromString<StaffBookingDetailDto>(
            client.post("/staff/bookings/${booking.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateQuoteRequest(
                            expectedRevisionId = reviewed.currentRevision.revisionId,
                            expectedRowVersion = reviewed.rowVersion,
                            mode = "OFFERED",
                            prepayVnd = 50_000L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé 1 chỗ", 100_000L)),
                        )
                    )
                )
            }.bodyAsText()
        )
        assertEquals("WAITING_CUSTOMER", offerV1.status)
        val v1Id = offerV1.currentQuote!!.quoteId

        val offerV2 = json.decodeFromString<StaffBookingDetailDto>(
            client.post("/staff/bookings/${booking.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateQuoteRequest(
                            expectedRevisionId = offerV1.currentRevision.revisionId,
                            expectedRowVersion = offerV1.rowVersion,
                            mode = "OFFERED",
                            prepayVnd = 50_000L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(
                                QuoteLineInputDto("FARE", "Vé 1 chỗ", 100_000L),
                                QuoteLineInputDto("LUGGAGE", "Phí 2 kiện", 20_000L),
                            ),
                        )
                    )
                )
            }.bodyAsText()
        )
        assertEquals("SUPERSEDED", offerV2.quoteHistory.first { it.quoteId == v1Id }.status)
        assertEquals("OFFERED", offerV2.currentQuote!!.status)
        assertEquals(120_000L, offerV2.currentQuote!!.totalVnd)

        // Immediate revocation test: revoke staff1 in DB -> next request returns 403 immediately
        source.connection.use { conn ->
            conn.createStatement().use {
                it.executeUpdate("UPDATE operator_staff SET status = 'REVOKED' WHERE id = '21000000-0000-0000-0000-000000000001'")
            }
        }
        try {
            assertEquals(HttpStatusCode.Forbidden, client.get("/staff/bookings/${booking.bookingId}") { header(HttpHeaders.Authorization, "Bearer $s1Token") }.status)
        } finally {
            source.connection.use { conn ->
                conn.createStatement().use {
                    it.executeUpdate("UPDATE operator_staff SET status = 'ACTIVE' WHERE id = '21000000-0000-0000-0000-000000000001'")
                }
            }
        }

        source.close()
    }
}
