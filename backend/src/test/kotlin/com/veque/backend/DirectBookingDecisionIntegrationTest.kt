package com.veque.backend

import com.veque.backend.core.auth.JwtIssuer
import com.veque.backend.core.auth.SecurityConfig
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.db.database
import com.veque.backend.core.db.migrate
import com.veque.backend.feature.bookings.BookingDetailDto
import com.veque.backend.feature.bookings.CreateBookingRequest
import com.veque.backend.feature.bookings.PassengerInputDto
import com.veque.backend.feature.staffreview.BookingDecisionRequest
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.trips.CreateStaffTripRequest
import com.veque.backend.feature.trips.StaffTripDetailDto
import com.veque.backend.feature.trips.TripPolicyInputDto
import com.veque.backend.feature.trips.TripStopInputDto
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
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.time.Clock
import java.util.UUID
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class DirectBookingDecisionIntegrationTest {
    private val security = SecurityConfig("direct-booking-secret-at-least-32!", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.systemUTC()
    private val operatorAId = "20000000-0000-0000-0000-000000000001"
    private val routeDemoId = "40000000-0000-0000-0000-000000000001"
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
    fun directAcceptRejectAndDisabledPaymentRoutesWorkEndToEnd() = testApplication {
        val source = testSource()
        seedFixtures(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken
        val s2Token = issuer.issue(staff2Id, "demo-staff-2").accessToken

        val trip = json.decodeFromString<StaffTripDetailDto>(
            client.post("/staff/trips") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateStaffTripRequest(
                            operatorId = operatorAId,
                            routeId = routeDemoId,
                            code = "DIR-${UUID.randomUUID().toString().take(8).uppercase()}",
                            departureAt = "2027-02-15T01:00:00Z",
                            sellableCapacity = 3,
                            baseFareVnd = 250_000L,
                            publishImmediately = true,
                            stops = listOf(
                                TripStopInputDto(sequenceNo = 1, name = "Đón", addressText = "HCM", canPickup = true, canDropoff = false),
                                TripStopInputDto(sequenceNo = 2, name = "Trả", addressText = "Nghệ An", canPickup = false, canDropoff = true),
                            ),
                            policy = TripPolicyInputDto(),
                        )
                    )
                )
            }.bodyAsText()
        )
        val pickupId = trip.stops.first { it.canPickup }.id
        val dropoffId = trip.stops.first { it.canDropoff }.id

        // Create booking with 2 passengers and deliberately mismatched seatCount=1 (server syncs to passengers.size=2)
        val booking = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBookingRequest(
                            tripId = trip.tripId,
                            expectedPolicyId = trip.policy!!.id,
                            pickupStopId = pickupId,
                            dropoffStopId = dropoffId,
                            contactName = "Khách A",
                            contactPhone = "0900000001",
                            seatCount = 1,
                            passengers = listOf(
                                PassengerInputDto("Khách A", isBooker = true),
                                PassengerInputDto("Khách A2"),
                            ),
                        )
                    )
                )
            }.bodyAsText()
        )
        assertEquals(2, booking.currentRevision.seatCount)
        assertEquals(500_000L, booking.totalFareVnd)
        assertEquals("PENDING_REVIEW", booking.status)

        // Out-of-scope staff rejected with 403
        val forbidden = client.post("/staff/bookings/${booking.bookingId}/decision") {
            header(HttpHeaders.Authorization, "Bearer $s2Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    BookingDecisionRequest(
                        expectedRevisionId = booking.currentRevision.revisionId,
                        expectedRowVersion = booking.rowVersion,
                        decision = "ACCEPT",
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Forbidden, forbidden.status)

        // Direct ACCEPT with idempotency key
        val acceptKey = UUID.randomUUID().toString()
        val acceptPayload = json.encodeToString(
            BookingDecisionRequest(
                expectedRevisionId = booking.currentRevision.revisionId,
                expectedRowVersion = booking.rowVersion,
                decision = "ACCEPT",
            )
        )
        val acceptResp = client.post("/staff/bookings/${booking.bookingId}/decision") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", acceptKey)
            contentType(ContentType.Application.Json)
            setBody(acceptPayload)
        }
        assertEquals(HttpStatusCode.OK, acceptResp.status, acceptResp.bodyAsText())
        val accepted = json.decodeFromString<StaffBookingDetailDto>(acceptResp.bodyAsText())
        assertEquals("CONFIRMED", accepted.status)
        assertNotNull(accepted.confirmationCode)
        assertEquals(500_000L, accepted.totalFareVnd)
        assertEquals(2, accepted.tripConfirmedSeats)

        // Replay returns cached result
        val replayResp = client.post("/staff/bookings/${booking.bookingId}/decision") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", acceptKey)
            contentType(ContentType.Application.Json)
            setBody(acceptPayload)
        }
        assertEquals(HttpStatusCode.OK, replayResp.status)

        // Different payload with same key -> 409 KEY_PAYLOAD_CONFLICT
        val conflictResp = client.post("/staff/bookings/${booking.bookingId}/decision") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", acceptKey)
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    BookingDecisionRequest(
                        expectedRevisionId = booking.currentRevision.revisionId,
                        expectedRowVersion = booking.rowVersion,
                        decision = "REJECT",
                        reason = "Đổi ý",
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Conflict, conflictResp.status)

        // Create second booking to test REJECT
        val b2 = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBookingRequest(
                            tripId = trip.tripId,
                            expectedPolicyId = trip.policy!!.id,
                            pickupStopId = pickupId,
                            dropoffStopId = dropoffId,
                            contactName = "Khách A",
                            contactPhone = "0900000001",
                            seatCount = 1,
                            passengers = listOf(PassengerInputDto("Khách A", isBooker = true)),
                        )
                    )
                )
            }.bodyAsText()
        )
        // Missing reason -> 422
        val badReject = client.post("/staff/bookings/${b2.bookingId}/decision") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    BookingDecisionRequest(
                        expectedRevisionId = b2.currentRevision.revisionId,
                        expectedRowVersion = b2.rowVersion,
                        decision = "REJECT",
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, badReject.status)

        val goodReject = client.post("/staff/bookings/${b2.bookingId}/decision") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    BookingDecisionRequest(
                        expectedRevisionId = b2.currentRevision.revisionId,
                        expectedRowVersion = b2.rowVersion,
                        decision = "REJECT",
                        reason = "Hết chỗ ưu tiên đoàn.",
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, goodReject.status)
        val rejected = json.decodeFromString<StaffBookingDetailDto>(goodReject.bodyAsText())
        assertEquals("REJECTED", rejected.status)
        assertNull(rejected.confirmationCode)

        // Disabled quote, refund, and payment endpoints
        assertEquals(
            HttpStatusCode.Gone,
            client.post("/staff/bookings/${b2.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
            }.status,
        )
        assertEquals(
            HttpStatusCode.Gone,
            client.post("/bookings/${b2.bookingId}/quote-response") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
            }.status,
        )
        assertEquals(
            HttpStatusCode.Gone,
            client.get("/staff/refund-obligations") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
            }.status,
        )
        assertEquals(
            HttpStatusCode.NotFound,
            client.get("/staff/payment-claims") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
            }.status,
        )
    }

    @Test
    fun concurrentLastSeatAcceptAllowsExactlyOneWinner() = testApplication {
        val source = testSource()
        seedFixtures(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val c2Token = issuer.issue(customer2Id, "demo-customer-2").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken

        val trip = json.decodeFromString<StaffTripDetailDto>(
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
                            departureAt = "2027-02-16T01:00:00Z",
                            sellableCapacity = 1,
                            baseFareVnd = 200_000L,
                            publishImmediately = true,
                            stops = listOf(
                                TripStopInputDto(sequenceNo = 1, name = "Đón", addressText = "HCM", canPickup = true, canDropoff = false),
                                TripStopInputDto(sequenceNo = 2, name = "Trả", addressText = "Nghệ An", canPickup = false, canDropoff = true),
                            ),
                            policy = TripPolicyInputDto(),
                        )
                    )
                )
            }.bodyAsText()
        )
        val pickupId = trip.stops.first { it.canPickup }.id
        val dropoffId = trip.stops.first { it.canDropoff }.id

        suspend fun createOne(token: String, name: String): BookingDetailDto =
            json.decodeFromString(
                client.post("/bookings") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header("Idempotency-Key", UUID.randomUUID().toString())
                    contentType(ContentType.Application.Json)
                    setBody(
                        json.encodeToString(
                            CreateBookingRequest(
                                tripId = trip.tripId,
                                expectedPolicyId = trip.policy!!.id,
                                pickupStopId = pickupId,
                                dropoffStopId = dropoffId,
                                contactName = name,
                                contactPhone = "0900000001",
                                seatCount = 1,
                                passengers = listOf(PassengerInputDto(name, isBooker = true)),
                            )
                        )
                    )
                }.bodyAsText()
            )

        val b1 = createOne(c1Token, "Khách 1")
        val b2 = createOne(c2Token, "Khách 2")
        val barrier = CyclicBarrier(2)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val f1 = pool.submit<HttpStatusCode> {
                runBlocking {
                    barrier.await(5, TimeUnit.SECONDS)
                    client.post("/staff/bookings/${b1.bookingId}/decision") {
                        header(HttpHeaders.Authorization, "Bearer $s1Token")
                        header("Idempotency-Key", UUID.randomUUID().toString())
                        contentType(ContentType.Application.Json)
                        setBody(
                            json.encodeToString(
                                BookingDecisionRequest(b1.currentRevision.revisionId, b1.rowVersion, "ACCEPT")
                            )
                        )
                    }.status
                }
            }
            val f2 = pool.submit<HttpStatusCode> {
                runBlocking {
                    barrier.await(5, TimeUnit.SECONDS)
                    client.post("/staff/bookings/${b2.bookingId}/decision") {
                        header(HttpHeaders.Authorization, "Bearer $s1Token")
                        header("Idempotency-Key", UUID.randomUUID().toString())
                        contentType(ContentType.Application.Json)
                        setBody(
                            json.encodeToString(
                                BookingDecisionRequest(b2.currentRevision.revisionId, b2.rowVersion, "ACCEPT")
                            )
                        )
                    }.status
                }
            }
            val statuses = listOf(f1.get(15, TimeUnit.SECONDS), f2.get(15, TimeUnit.SECONDS))
            assertEquals(1, statuses.count { it == HttpStatusCode.OK }, "Expected 1 winner, got $statuses")
            assertEquals(1, statuses.count { it == HttpStatusCode.Conflict }, "Expected 1 conflict, got $statuses")
            assertTrue(statuses.all { it == HttpStatusCode.OK || it == HttpStatusCode.Conflict })
        } finally {
            pool.shutdownNow()
        }
    }
}
