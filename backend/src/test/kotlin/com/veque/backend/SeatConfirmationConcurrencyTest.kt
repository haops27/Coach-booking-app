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
import com.veque.backend.feature.bookings.QuoteResponseRequest
import com.veque.backend.feature.bookings.UpdateBookingRevisionRequest
import com.veque.backend.feature.payments.RecordPaymentReceiptRequest
import com.veque.backend.feature.staffreview.ConfirmSeatsRequest
import com.veque.backend.feature.staffreview.CreateQuoteRequest
import com.veque.backend.feature.staffreview.LuggageDecisionInputDto
import com.veque.backend.feature.staffreview.QuoteLineInputDto
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.staffreview.SubmitReviewRequest
import com.veque.backend.feature.trips.CreateStaffTripRequest
import com.veque.backend.feature.trips.StaffTripDetailDto
import com.veque.backend.feature.trips.TripPolicyInputDto
import com.veque.backend.feature.trips.TripStopInputDto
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
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class SeatConfirmationConcurrencyTest {
    private val security = SecurityConfig("seat-confirm-secret-at-least-32-b!", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.systemUTC()
    private val operatorAId = "20000000-0000-0000-0000-000000000001"
    private val routeDemoId = "40000000-0000-0000-0000-000000000001"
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
    fun confirmsCashOnBoardBlocksPrepayAndPartialLuggageAndEnforcesRbac() = testApplication {
        val source = testSource()
        seedFixtures(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken
        val s2Token = issuer.issue(staff2Id, "demo-staff-2").accessToken

        // Use a dedicated trip so DEMO-TRIP-1 capacity stays untouched for other tests
        val confirmTrip = json.decodeFromString<StaffTripDetailDto>(
            client.post("/staff/trips") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateStaffTripRequest(
                            operatorId = operatorAId,
                            routeId = routeDemoId,
                            code = "CFM-${UUID.randomUUID().toString().take(8).uppercase()}",
                            departureAt = "2027-02-11T01:00:00Z",
                            sellableCapacity = 10,
                            baseFareVnd = 100_000L,
                            publishImmediately = true,
                            stops = listOf(
                                TripStopInputDto(sequenceNo = 1, name = "Đón", addressText = "HCM", canPickup = true, canDropoff = false),
                                TripStopInputDto(sequenceNo = 2, name = "Trả", addressText = "Nghệ An", canPickup = false, canDropoff = true),
                            ),
                            policy = TripPolicyInputDto("DEMO", "DEMO", "DEMO", true, true, false),
                        )
                    )
                )
            }.bodyAsText()
        )
        val cTripId = confirmTrip.tripId
        val cPolicyId = confirmTrip.policy!!.id
        val cPickupId = confirmTrip.stops.first().id
        val cDropoffId = confirmTrip.stops.last().id

        // 1. AT03: cash-on-board with prepayVnd=0 confirms with netFundsVnd=0
        val bCash = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBookingRequest(
                            tripId = cTripId,
                            expectedPolicyId = cPolicyId,
                            pickupStopId = cPickupId,
                            dropoffStopId = cDropoffId,
                            contactName = "Khách AT03",
                            contactPhone = "0912345678",
                            seatCount = 1,
                            passengers = listOf(PassengerInputDto("Khách AT03", "ADULT", true)),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/staff/bookings/${bCash.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SubmitReviewRequest(bCash.currentRevision.revisionId, 1, "ACCEPTED")))
        }
        val qCash = json.decodeFromString<StaffBookingDetailDto>(
            client.post("/staff/bookings/${bCash.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateQuoteRequest(
                            expectedRevisionId = bCash.currentRevision.revisionId,
                            expectedRowVersion = 2,
                            mode = "OFFERED",
                            prepayVnd = 0L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé", 100_000L)),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/bookings/${bCash.bookingId}/quote-response") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(QuoteResponseRequest(qCash.currentQuote!!.quoteId, 3, "ACCEPT")))
        }

        // AT08: staff2 (Op B) cannot confirm Op A booking
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/bookings/${bCash.bookingId}/confirm") {
                header(HttpHeaders.Authorization, "Bearer $s2Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ConfirmSeatsRequest(bCash.currentRevision.revisionId, qCash.currentQuote!!.quoteId, 4)))
            }.status,
        )

        val confirmCash = client.post("/staff/bookings/${bCash.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(bCash.currentRevision.revisionId, qCash.currentQuote!!.quoteId, 4)))
        }
        assertEquals(HttpStatusCode.OK, confirmCash.status)
        val confirmedCash = json.decodeFromString<StaffBookingDetailDto>(confirmCash.bodyAsText())
        assertEquals("CONFIRMED", confirmedCash.status)
        assertNotNull(confirmedCash.confirmationCode)
        assertTrue(confirmedCash.confirmationCode!!.startsWith("CF-"))
        assertEquals(0L, confirmedCash.moneySummary.netFundsVnd)
        assertEquals(100_000L, confirmedCash.moneySummary.remainingVnd)

        // 2. N07: PREPAY_NOT_MET then confirm succeeds after receipt
        val bPrepay = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBookingRequest(
                            tripId = cTripId,
                            expectedPolicyId = cPolicyId,
                            pickupStopId = cPickupId,
                            dropoffStopId = cDropoffId,
                            contactName = "Khách Prepay",
                            contactPhone = "0912345678",
                            seatCount = 1,
                            passengers = listOf(PassengerInputDto("Khách Prepay", "ADULT", true)),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/staff/bookings/${bPrepay.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SubmitReviewRequest(bPrepay.currentRevision.revisionId, 1, "ACCEPTED")))
        }
        val qPrepay = json.decodeFromString<StaffBookingDetailDto>(
            client.post("/staff/bookings/${bPrepay.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateQuoteRequest(
                            expectedRevisionId = bPrepay.currentRevision.revisionId,
                            expectedRowVersion = 2,
                            mode = "OFFERED",
                            prepayVnd = 100_000L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé", 150_000L)),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/bookings/${bPrepay.bookingId}/quote-response") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(QuoteResponseRequest(qPrepay.currentQuote!!.quoteId, 3, "ACCEPT")))
        }

        val prepayFail = client.post("/staff/bookings/${bPrepay.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(bPrepay.currentRevision.revisionId, qPrepay.currentQuote!!.quoteId, 4)))
        }
        assertEquals(HttpStatusCode.Conflict, prepayFail.status)
        assertEquals("PREPAY_NOT_MET", json.decodeFromString<ErrorResponse>(prepayFail.bodyAsText()).code)

        client.post("/staff/bookings/${bPrepay.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    RecordPaymentReceiptRequest(
                        claimId = null,
                        amountVnd = 100_000L,
                        method = "CASH",
                        referenceText = "CASH-${UUID.randomUUID().toString().take(8)}",
                        receivedAt = "2026-12-23T01:58:00Z",
                    )
                )
            )
        }
        val prepayOk = client.post("/staff/bookings/${bPrepay.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(bPrepay.currentRevision.revisionId, qPrepay.currentQuote!!.quoteId, 4)))
        }
        assertEquals(HttpStatusCode.OK, prepayOk.status)
        assertEquals("CONFIRMED", json.decodeFromString<StaffBookingDetailDto>(prepayOk.bodyAsText()).status)

        // 3. N07: LUGGAGE_NOT_ACCEPTED when luggage decision is PARTIAL until revised & 100% ACCEPTED
        val bLug = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBookingRequest(
                            tripId = cTripId,
                            expectedPolicyId = cPolicyId,
                            pickupStopId = cPickupId,
                            dropoffStopId = cDropoffId,
                            contactName = "Khách Luggage",
                            contactPhone = "0912345678",
                            seatCount = 1,
                            passengers = listOf(PassengerInputDto("Khách Luggage", "ADULT", true)),
                            luggageItems = listOf(LuggageItemInputDto(3, "Thùng đồ")),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/staff/bookings/${bLug.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    SubmitReviewRequest(
                        expectedRevisionId = bLug.currentRevision.revisionId,
                        expectedRowVersion = 1,
                        decision = "ACCEPTED",
                        luggageDecisions = listOf(
                            LuggageDecisionInputDto(bLug.currentRevision.luggageItems[0].id, 2, "PARTIAL", "Chỉ nhận 2/3 kiện"),
                        ),
                    )
                )
            )
        }
        val qLug = json.decodeFromString<StaffBookingDetailDto>(
            client.post("/staff/bookings/${bLug.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateQuoteRequest(
                            expectedRevisionId = bLug.currentRevision.revisionId,
                            expectedRowVersion = 2,
                            mode = "OFFERED",
                            prepayVnd = 0L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé", 100_000L)),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/bookings/${bLug.bookingId}/quote-response") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(QuoteResponseRequest(qLug.currentQuote!!.quoteId, 3, "ACCEPT")))
        }
        val lugFail = client.post("/staff/bookings/${bLug.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(bLug.currentRevision.revisionId, qLug.currentQuote!!.quoteId, 4)))
        }
        assertEquals(HttpStatusCode.Conflict, lugFail.status)
        assertEquals("LUGGAGE_NOT_ACCEPTED", json.decodeFromString<ErrorResponse>(lugFail.bodyAsText()).code)

        // Customer revises to 2 pieces (R03), staff accepts 100%, quote v2 accepted -> confirm succeeds
        val rev2 = json.decodeFromString<BookingDetailDto>(
            client.put("/bookings/${bLug.bookingId}/revisions") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        UpdateBookingRevisionRequest(
                            expectedRowVersion = 4,
                            expectedPolicyId = cPolicyId,
                            pickupStopId = cPickupId,
                            dropoffStopId = cDropoffId,
                            contactName = "Khách Luggage",
                            contactPhone = "0912345678",
                            seatCount = 1,
                            passengers = listOf(PassengerInputDto("Khách Luggage", "ADULT", true)),
                            luggageItems = listOf(LuggageItemInputDto(2, "Thùng đồ đã giảm")),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/staff/bookings/${bLug.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    SubmitReviewRequest(
                        expectedRevisionId = rev2.currentRevision.revisionId,
                        expectedRowVersion = 5,
                        decision = "ACCEPTED",
                        luggageDecisions = listOf(
                            LuggageDecisionInputDto(rev2.currentRevision.luggageItems[0].id, 2, "ACCEPTED", null),
                        ),
                    )
                )
            )
        }
        val qLugV2 = json.decodeFromString<StaffBookingDetailDto>(
            client.post("/staff/bookings/${bLug.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateQuoteRequest(
                            expectedRevisionId = rev2.currentRevision.revisionId,
                            expectedRowVersion = 6,
                            mode = "OFFERED",
                            prepayVnd = 0L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé", 100_000L)),
                        )
                    )
                )
            }.bodyAsText()
        )
        client.post("/bookings/${bLug.bookingId}/quote-response") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(QuoteResponseRequest(qLugV2.currentQuote!!.quoteId, 7, "ACCEPT")))
        }
        val lugOk = client.post("/staff/bookings/${bLug.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(rev2.currentRevision.revisionId, qLugV2.currentQuote!!.quoteId, 8)))
        }
        assertEquals(HttpStatusCode.OK, lugOk.status)
        assertEquals("CONFIRMED", json.decodeFromString<StaffBookingDetailDto>(lugOk.bodyAsText()).status)
    }

    @Test
    fun concurrentLastSeatConfirmationAllowsExactlyOneWinner() = testApplication {
        val source = testSource()
        seedFixtures(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val c2Token = issuer.issue(customer2Id, "demo-customer-2").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken

        // Create a dedicated trip with sellableCapacity = 1 for deterministic AT05 race
        val raceTrip = json.decodeFromString<StaffTripDetailDto>(
            client.post("/staff/trips") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateStaffTripRequest(
                            operatorId = operatorAId,
                            routeId = routeDemoId,
                            code = "RACE-${UUID.randomUUID().toString().take(8).uppercase()}",
                            departureAt = "2027-02-12T01:00:00Z",
                            sellableCapacity = 1,
                            baseFareVnd = 100_000L,
                            publishImmediately = true,
                            stops = listOf(
                                TripStopInputDto(sequenceNo = 1, name = "Đón", addressText = "HCM", canPickup = true, canDropoff = false),
                                TripStopInputDto(sequenceNo = 2, name = "Trả", addressText = "Nghệ An", canPickup = false, canDropoff = true),
                            ),
                            policy = TripPolicyInputDto("DEMO", "DEMO", "DEMO", true, true, false),
                        )
                    )
                )
            }.bodyAsText()
        )

        suspend fun prepareWaitingBooking(token: String, name: String): Triple<String, String, String> {
            val b = json.decodeFromString<BookingDetailDto>(
                client.post("/bookings") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header("Idempotency-Key", UUID.randomUUID().toString())
                    contentType(ContentType.Application.Json)
                    setBody(
                        json.encodeToString(
                            CreateBookingRequest(
                                tripId = raceTrip.tripId,
                                expectedPolicyId = raceTrip.policy!!.id,
                                pickupStopId = raceTrip.stops.first().id,
                                dropoffStopId = raceTrip.stops.last().id,
                                contactName = name,
                                contactPhone = "0912345678",
                                seatCount = 1,
                                passengers = listOf(PassengerInputDto(name, "ADULT", true)),
                            )
                        )
                    )
                }.bodyAsText()
            )
            client.post("/staff/bookings/${b.bookingId}/reviews") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(SubmitReviewRequest(b.currentRevision.revisionId, 1, "ACCEPTED")))
            }
            val q = json.decodeFromString<StaffBookingDetailDto>(
                client.post("/staff/bookings/${b.bookingId}/quotes") {
                    header(HttpHeaders.Authorization, "Bearer $s1Token")
                    header("Idempotency-Key", UUID.randomUUID().toString())
                    contentType(ContentType.Application.Json)
                    setBody(
                        json.encodeToString(
                            CreateQuoteRequest(
                                expectedRevisionId = b.currentRevision.revisionId,
                                expectedRowVersion = 2,
                                mode = "OFFERED",
                                prepayVnd = 0L,
                                termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                                lines = listOf(QuoteLineInputDto("FARE", "Vé", 100_000L)),
                            )
                        )
                    )
                }.bodyAsText()
            )
            client.post("/bookings/${b.bookingId}/quote-response") {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(QuoteResponseRequest(q.currentQuote!!.quoteId, 3, "ACCEPT")))
            }
            return Triple(b.bookingId, b.currentRevision.revisionId, q.currentQuote!!.quoteId)
        }

        val b1 = prepareWaitingBooking(c1Token, "Khách Race 1")
        val b2 = prepareWaitingBooking(c2Token, "Khách Race 2")

        // Synchronize 2 real OS threads hitting PostgreSQL simultaneously for the last 1 seat (AT05)
        val barrier = CyclicBarrier(2)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val f1 = pool.submit<Pair<HttpStatusCode, String>> {
                barrier.await(5, TimeUnit.SECONDS)
                runBlocking {
                    val r = client.post("/staff/bookings/${b1.first}/confirm") {
                        header(HttpHeaders.Authorization, "Bearer $s1Token")
                        header("Idempotency-Key", UUID.randomUUID().toString())
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(ConfirmSeatsRequest(b1.second, b1.third, 4)))
                    }
                    r.status to r.bodyAsText()
                }
            }
            val f2 = pool.submit<Pair<HttpStatusCode, String>> {
                barrier.await(5, TimeUnit.SECONDS)
                runBlocking {
                    val r = client.post("/staff/bookings/${b2.first}/confirm") {
                        header(HttpHeaders.Authorization, "Bearer $s1Token")
                        header("Idempotency-Key", UUID.randomUUID().toString())
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(ConfirmSeatsRequest(b2.second, b2.third, 4)))
                    }
                    r.status to r.bodyAsText()
                }
            }
            val results = listOf(f1.get(15, TimeUnit.SECONDS), f2.get(15, TimeUnit.SECONDS))
            val winners = results.filter { it.first == HttpStatusCode.OK }
            val losers = results.filter { it.first == HttpStatusCode.Conflict }

            assertEquals(1, winners.size, "Expected exactly 1 winner, got: ${results.map { it.first }}")
            assertEquals(1, losers.size, "Expected exactly 1 conflict loser, got: ${results.map { it.first }}")
            assertEquals("INSUFFICIENT_CAPACITY", json.decodeFromString<ErrorResponse>(losers[0].second).code)
        } finally {
            pool.shutdownNow()
        }

        // Verify PostgreSQL invariant directly
        val totalAllocated = TransactionRunner(source).run { conn ->
            conn.prepareStatement(
                "SELECT COALESCE(SUM(seat_count), 0)::int FROM seat_allocations WHERE trip_id = ? AND status IN ('ACTIVE', 'CONSUMED')"
            ).use { stmt ->
                stmt.setObject(1, UUID.fromString(raceTrip.tripId))
                stmt.executeQuery().use { row -> row.next(); row.getInt(1) }
            }
        }
        assertEquals(1, totalAllocated)
    }
}
