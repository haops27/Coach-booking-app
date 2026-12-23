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
import com.veque.backend.feature.changes.ChangeRequestDetailDto
import com.veque.backend.feature.changes.CreateChangeRequestBody
import com.veque.backend.feature.changes.StaffChangeRequestsResponse
import com.veque.backend.feature.payments.RecordPaymentReceiptRequest
import com.veque.backend.feature.staffreview.ConfirmSeatsRequest
import com.veque.backend.feature.staffreview.CreateQuoteRequest
import com.veque.backend.feature.staffreview.QuoteLineInputDto
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.staffreview.SubmitReviewRequest
import com.veque.backend.feature.trips.CancelTripRequest
import com.veque.backend.feature.trips.CancelTripResponse
import com.veque.backend.feature.trips.CreateStaffTripRequest
import com.veque.backend.feature.trips.StaffTripDetailDto
import com.veque.backend.feature.trips.TripPolicyInputDto
import com.veque.backend.feature.trips.TripStopInputDto
import io.ktor.client.HttpClient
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
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.time.Clock
import java.util.UUID
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class TripCancelIntegrationTest {
    private val security = SecurityConfig("trip-cancel-integration-secret-32b!", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.systemUTC()

    private val operatorAId = "20000000-0000-0000-0000-000000000001"
    private val routeDemoId = "40000000-0000-0000-0000-000000000001"
    private val customer1Id = UUID.fromString("10000000-0000-0000-0000-000000000001")
    private val customer2Id = UUID.fromString("10000000-0000-0000-0000-000000000002")
    private val staff1Id = UUID.fromString("10000000-0000-0000-0000-000000000003")
    private val staff2Id = UUID.fromString("10000000-0000-0000-0000-000000000004")

    private val sharedSource by lazy {
        database(
            System.getenv("TEST_DB_URL"),
            System.getenv("TEST_DB_USER") ?: "veque",
            System.getenv("TEST_DB_PASSWORD") ?: "",
        )
    }

    private fun testSource(): DataSource = sharedSource

    @AfterAll
    fun closeSharedSource() = sharedSource.close()

    @AfterEach
    fun restoreSeed() = resetAndSeed(testSource())

    private fun resetAndSeed(source: DataSource) {
        migrate(source)
        TransactionRunner(source).run { conn ->
            conn.createStatement().use { stmt ->
                stmt.execute(
                    """
                    TRUNCATE TABLE
                        audit_events, operation_requests,
                        refund_payments, refund_obligations,
                        fund_postings, payment_receipts, payment_claims, charge_entries,
                        change_proposals, change_requests,
                        seat_allocations, quote_acceptances, quote_lines, quotes,
                        luggage_decisions, booking_reviews, luggage_items, passengers, booking_revisions, bookings,
                        trip_staff, trip_stops, trip_policies, trips, routes, locations,
                        operator_staff, operators, auth_credentials, users
                    RESTART IDENTITY CASCADE
                    """.trimIndent()
                )
            }
            val sql = checkNotNull(javaClass.getResource("/seed_demo.sql")).readText()
            conn.createStatement().use { it.execute(sql) }
        }
    }

    private suspend fun createWaitingBooking(
        client: HttpClient,
        customerToken: String,
        staffToken: String,
        trip: StaffTripDetailDto,
    ): BookingDetailDto {
        val pickupId = trip.stops.first { it.canPickup }.id
        val dropoffId = trip.stops.first { it.canDropoff }.id
        val created = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings") {
                header(HttpHeaders.Authorization, "Bearer $customerToken")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBookingRequest(
                            tripId = trip.tripId,
                            expectedPolicyId = trip.policy!!.id,
                            pickupStopId = pickupId,
                            dropoffStopId = dropoffId,
                            contactName = "Khách",
                            contactPhone = "0912345678",
                            seatCount = 1,
                            passengers = listOf(PassengerInputDto("Khách", "ADULT", true)),
                        )
                    )
                )
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val revId = created.currentRevision.revisionId
        client.post("/staff/bookings/${created.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $staffToken")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SubmitReviewRequest(revId, 1, "ACCEPTED")))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }
        val quoted = json.decodeFromString<StaffBookingDetailDto>(
            client.post("/staff/bookings/${created.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $staffToken")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateQuoteRequest(
                            expectedRevisionId = revId,
                            expectedRowVersion = 2,
                            mode = "OFFERED",
                            prepayVnd = 0L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé demo", 400_000L)),
                        )
                    )
                )
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
        return json.decodeFromString(
            client.post("/bookings/${created.bookingId}/quote-response") {
                header(HttpHeaders.Authorization, "Bearer $customerToken")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(QuoteResponseRequest(quoted.currentQuote!!.quoteId, 3, "ACCEPT")))
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
    }

    @Test
    fun sd16CancelTripWithdrawsOpenChangesCreatesOperatorCancelAndRefundWithoutAutoPay() = testApplication {
        val source = testSource()
        resetAndSeed(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val c2Token = issuer.issue(customer2Id, "demo-customer-2").accessToken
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
                            code = "TC-${UUID.randomUUID().toString().take(8).uppercase()}",
                            departureAt = "2027-02-20T01:00:00Z",
                            sellableCapacity = 4,
                            baseFareVnd = 400_000L,
                            publishImmediately = true,
                            stops = listOf(
                                TripStopInputDto(sequenceNo = 1, name = "Đón HCM", addressText = "HCM", canPickup = true, canDropoff = false),
                                TripStopInputDto(sequenceNo = 2, name = "Trả NA", addressText = "Nghệ An", canPickup = false, canDropoff = true),
                            ),
                            policy = TripPolicyInputDto("DEMO", "DEMO", "Hoàn 100% nếu nhà xe hủy", true, true, false),
                        )
                    )
                )
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val pickupId = trip.stops.first { it.canPickup }.id
        val dropoffId = trip.stops.first { it.canDropoff }.id

        // Booking 1: CONFIRMED + paid 250,000 VND + open PENDING change request
        val b1 = createWaitingBooking(client, c1Token, s1Token, trip)
        client.post("/staff/bookings/${b1.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RecordPaymentReceiptRequest(null, 250_000L, "BANK_TRANSFER", "VCB SD16 250K", "2026-12-23T09:00:00Z")))
        }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }
        client.post("/staff/bookings/${b1.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(b1.currentRevision.revisionId, b1.currentQuote!!.quoteId, b1.rowVersion)))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }
        val oldCr = json.decodeFromString<ChangeRequestDetailDto>(
            client.post("/bookings/${b1.bookingId}/change-requests") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeRequestBody("CANCEL", "Đề nghị hủy trước khi nhà xe hủy chuyến.")))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )

        // Booking 2: WAITING_CONFIRMATION + unpaid (0 VND)
        val b2 = createWaitingBooking(client, c2Token, s1Token, trip)

        // AT08: different operator (staff2), same operator with can_manage_trips = false, and REVOKED must all get 403
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/trips/${trip.tripId}/cancel") {
                header(HttpHeaders.Authorization, "Bearer $s2Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CancelTripRequest(trip.rowVersion, "Không đủ quyền hủy chuyến.")))
            }.status,
        )
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("UPDATE operator_staff SET can_manage_trips = false WHERE user_id = ?").use { stmt ->
                stmt.setObject(1, staff1Id)
                stmt.executeUpdate()
            }
        }
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/trips/${trip.tripId}/cancel") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CancelTripRequest(trip.rowVersion, "Thiếu cờ can_manage_trips.")))
            }.status,
        )
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("UPDATE operator_staff SET can_manage_trips = true, status = 'REVOKED' WHERE user_id = ?").use { stmt ->
                stmt.setObject(1, staff1Id)
                stmt.executeUpdate()
            }
        }
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/trips/${trip.tripId}/cancel") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CancelTripRequest(trip.rowVersion, "Nhân viên đã bị thu hồi quyền.")))
            }.status,
        )
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("UPDATE operator_staff SET status = 'ACTIVE' WHERE user_id = ?").use { stmt ->
                stmt.setObject(1, staff1Id)
                stmt.executeUpdate()
            }
        }

        val cancelReason = "Xe gặp sự cố kỹ thuật đột xuất, nhà xe chủ động hủy chuyến."
        val cancelResp = json.decodeFromString<CancelTripResponse>(
            client.post("/staff/trips/${trip.tripId}/cancel") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CancelTripRequest(trip.rowVersion, cancelReason)))
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
        assertEquals("CANCELLED", cancelResp.status)
        assertEquals(2, cancelResp.affectedBookingCount)
        assertEquals(1, cancelResp.releasedSeatCount)
        assertEquals(2, cancelResp.createdOperatorCancelCount)
        assertEquals(1, cancelResp.createdRefundObligationCount)
        assertEquals(250_000L, cancelResp.totalAuthorizedRefundVnd)

        // Old PENDING change request must be WITHDRAWN
        val oldCrStatus = TransactionRunner(source).run { conn ->
            conn.prepareStatement("SELECT status FROM change_requests WHERE id = ?").use { stmt ->
                stmt.setObject(1, UUID.fromString(oldCr.changeRequestId))
                stmt.executeQuery().use { assertTrue(it.next()); it.getString("status") }
            }
        }
        assertEquals("WITHDRAWN", oldCrStatus)

        // Zero refund_payments must have been auto-created (BR09)
        val refundPaymentCount = TransactionRunner(source).run { conn ->
            conn.createStatement().use { stmt -> stmt.executeQuery("SELECT COUNT(*) FROM refund_payments").use { it.next(); it.getInt(1) } }
        }
        assertEquals(0, refundPaymentCount)

        // Customer 1 sees tripCancellationReason + OPEN refundSummary 250,000 VND
        val b1Detail = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${b1.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals("CANCELLED", b1Detail.status)
        assertEquals(cancelReason, b1Detail.tripCancellationReason)
        assertEquals(0L, b1Detail.moneySummary.dueVnd)
        assertEquals(250_000L, b1Detail.moneySummary.netFundsVnd)
        assertEquals("OPEN", b1Detail.refundSummary?.status)
        assertEquals(250_000L, b1Detail.refundSummary?.refundRemainingVnd)

        // Customer 2 sees CANCELLED and no refundSummary (0 VND paid)
        val b2Detail = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${b2.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c2Token") }.bodyAsText()
        )
        assertEquals("CANCELLED", b2Detail.status)
        assertNull(b2Detail.refundSummary)

        // Staff queue lists 2 OPERATOR_CANCEL items
        val opQueue = json.decodeFromString<StaffChangeRequestsResponse>(
            client.get("/staff/change-requests?tripId=${trip.tripId}&kind=OPERATOR_CANCEL") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
            }.bodyAsText()
        )
        assertEquals(2, opQueue.items.size)

        // New bookings on CANCELLED trip are blocked
        val blockedResp = client.post("/bookings") {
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
                        contactName = "Khách mới",
                        contactPhone = "0912345678",
                        seatCount = 1,
                        passengers = listOf(PassengerInputDto("Khách mới", "ADULT", true)),
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Conflict, blockedResp.status)
        assertEquals("TRIP_NOT_OPEN", json.parseToJsonElement(blockedResp.bodyAsText()).jsonObject["code"]?.jsonPrimitive?.content)
        assertNotNull(b1Detail.activeChangeRequest)
    }
}
