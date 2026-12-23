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
import com.veque.backend.feature.staffreview.CreateQuoteRequest
import com.veque.backend.feature.staffreview.QuoteLineInputDto
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.staffreview.SubmitReviewRequest
import com.veque.backend.feature.trips.ChangeTripStatusRequest
import com.veque.backend.feature.trips.CreateStaffTripRequest
import com.veque.backend.feature.trips.PublishTripPolicyRequest
import com.veque.backend.feature.trips.StaffRoutesMetadataResponse
import com.veque.backend.feature.trips.StaffTripDetailDto
import com.veque.backend.feature.trips.TripPolicyInputDto
import com.veque.backend.feature.trips.TripStopInputDto
import com.veque.backend.feature.trips.UpdateStaffTripRequest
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
class StaffTripManagementIntegrationTest {
    private val security = SecurityConfig("staff-trip-mgmt-secret-at-least-32b!", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.systemUTC()
    private val operatorAId = "20000000-0000-0000-0000-000000000001"
    private val routeDemoId = "40000000-0000-0000-0000-000000000001"
    private val trip4Id = "50000000-0000-0000-0000-000000000004" // capacity=2, confirmed=2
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
    fun managesTripLifecycleProtectsCapacityAndAcceptedQuotesAndEnforcesRbac() = testApplication {
        val source = testSource()
        seedFixtures(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken
        val s2Token = issuer.issue(staff2Id, "demo-staff-2").accessToken

        // 1. Metadata endpoint
        val metaResp = client.get("/staff/routes") { header(HttpHeaders.Authorization, "Bearer $s1Token") }
        assertEquals(HttpStatusCode.OK, metaResp.status)
        val meta = json.decodeFromString<StaffRoutesMetadataResponse>(metaResp.bodyAsText())
        assertTrue(meta.routes.any { it.routeId == routeDemoId })
        assertTrue(meta.operators.any { it.operatorId == operatorAId && it.canManageTrips })

        val tripCode = "T3-${UUID.randomUUID().toString().take(8).uppercase()}"
        val createReq = CreateStaffTripRequest(
            operatorId = operatorAId,
            routeId = routeDemoId,
            code = tripCode,
            departureAt = "2027-02-10T01:00:00Z",
            arrivalEstimateAt = "2027-02-11T02:00:00Z",
            sellableCapacity = 10,
            baseFareVnd = 300_000L,
            publishImmediately = false,
            stops = listOf(
                TripStopInputDto(sequenceNo = 1, name = "Bến xe Miền Đông", addressText = "TP Thủ Đức", canPickup = true, canDropoff = false),
                TripStopInputDto(sequenceNo = 2, name = "Bến xe Bắc Vinh", addressText = "TP Vinh", canPickup = false, canDropoff = true),
            ),
            policy = TripPolicyInputDto(
                childRules = "DEMO: 1 người 1 chỗ",
                luggageRules = "DEMO: duyệt theo kiện",
                changeCancelRules = "DEMO: báo trước 24h",
                allowCashOnBoard = true,
                allowBankTransfer = true,
                prepayRequired = false,
                payeeSnapshot = buildJsonObject {
                    put("payeeName", "Nhà xe A")
                    put("payeeAccount", "ACC-001")
                    put("bankName", "Ngân hàng Demo")
                },
            ),
        )

        // 2. AT08: customer & staff2 (can_manage_trips=false) forbidden
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/trips") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(createReq))
            }.status,
        )
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/trips") {
                header(HttpHeaders.Authorization, "Bearer $s2Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(createReq))
            }.status,
        )

        // 3. Create as DRAFT -> publish OPEN
        val createResp = client.post("/staff/trips") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(createReq))
        }
        assertEquals(HttpStatusCode.Created, createResp.status)
        val draftTrip = json.decodeFromString<StaffTripDetailDto>(createResp.bodyAsText())
        assertEquals("DRAFT", draftTrip.status)
        assertEquals(1, draftTrip.policy?.versionNo)

        val publishResp = client.post("/staff/trips/${draftTrip.tripId}/status") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ChangeTripStatusRequest(expectedRowVersion = 1, targetStatus = "OPEN")))
        }
        assertEquals(HttpStatusCode.OK, publishResp.status)
        val openTrip = json.decodeFromString<StaffTripDetailDto>(publishResp.bodyAsText())
        assertEquals("OPEN", openTrip.status)
        assertEquals(2, openTrip.rowVersion)

        // 4. Customer creates booking, accepts quote at 300_000L
        val pickupId = openTrip.stops.first().id
        val dropoffId = openTrip.stops.last().id
        val booking = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBookingRequest(
                            tripId = openTrip.tripId,
                            expectedPolicyId = openTrip.policy!!.id,
                            pickupStopId = pickupId,
                            dropoffStopId = dropoffId,
                            contactName = "Khách A",
                            contactPhone = "0912345678",
                            seatCount = 1,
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
            setBody(json.encodeToString(SubmitReviewRequest(booking.currentRevision.revisionId, booking.rowVersion, "ACCEPTED")))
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
                            prepayVnd = 0L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé 1 chỗ", 300_000L)),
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

        // 5. Update baseFareVnd + publish policy v2 -> accepted quote & dueVnd MUST remain untouched (AND03)
        val patchResp = client.patch("/staff/trips/${openTrip.tripId}") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateStaffTripRequest(expectedRowVersion = 2, baseFareVnd = 500_000L, sellableCapacity = 12)))
        }
        assertEquals(HttpStatusCode.OK, patchResp.status)
        val updatedTrip = json.decodeFromString<StaffTripDetailDto>(patchResp.bodyAsText())
        assertEquals(500_000L, updatedTrip.baseFareVnd)
        assertEquals(12, updatedTrip.sellableCapacity)

        val policyV2Resp = client.post("/staff/trips/${openTrip.tripId}/policies") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    PublishTripPolicyRequest(
                        expectedRowVersion = 3,
                        policy = createReq.policy.copy(childRules = "DEMO v2: cập nhật mới", prepayRequired = true, allowCashOnBoard = false),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, policyV2Resp.status)
        assertEquals(2, json.decodeFromString<StaffTripDetailDto>(policyV2Resp.bodyAsText()).policy?.versionNo)

        val reloadedBooking = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${booking.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals(300_000L, reloadedBooking.currentQuote?.totalVnd)
        assertEquals(300_000L, reloadedBooking.moneySummary.dueVnd)
        assertEquals(openTrip.policy!!.id, reloadedBooking.currentRevision.policyId)

        // 6. Close trip blocks new bookings; CANCELLED transition blocked in Phase 3
        val closeResp = client.post("/staff/trips/${openTrip.tripId}/status") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ChangeTripStatusRequest(expectedRowVersion = 4, targetStatus = "CLOSED")))
        }
        assertEquals(HttpStatusCode.OK, closeResp.status)
        assertEquals(
            HttpStatusCode.Conflict,
            client.post("/staff/trips/${openTrip.tripId}/status") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ChangeTripStatusRequest(expectedRowVersion = 5, targetStatus = "CANCELLED")))
            }.status,
        )

        // 7. Cannot reduce capacity below confirmed seats on DEMO-TRIP-4 (2/2 confirmed)
        val trip4Version = json.decodeFromString<StaffTripDetailDto>(
            client.get("/staff/trips/$trip4Id") { header(HttpHeaders.Authorization, "Bearer $s1Token") }.bodyAsText()
        ).rowVersion
        val reduceResp = client.patch("/staff/trips/$trip4Id") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(UpdateStaffTripRequest(expectedRowVersion = trip4Version, sellableCapacity = 1)))
        }
        assertEquals(HttpStatusCode.Conflict, reduceResp.status)
        assertEquals("CAPACITY_BELOW_CONFIRMED", json.decodeFromString<ErrorResponse>(reduceResp.bodyAsText()).code)
    }
}
