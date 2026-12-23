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
import com.veque.backend.feature.changes.CreateChangeProposalRequest
import com.veque.backend.feature.changes.CreateChangeRequestBody
import com.veque.backend.feature.changes.ResolveRescheduleRequest
import com.veque.backend.feature.changes.RespondChangeProposalRequest
import com.veque.backend.feature.changes.StaffChangeRequestDetailDto
import com.veque.backend.feature.payments.RecordPaymentReceiptRequest
import com.veque.backend.feature.staffreview.ConfirmSeatsRequest
import com.veque.backend.feature.staffreview.CreateQuoteRequest
import com.veque.backend.feature.staffreview.QuoteLineInputDto
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.staffreview.SubmitReviewRequest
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
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class RescheduleAtomicityIntegrationTest {
    private val security = SecurityConfig("reschedule-atomicity-secret-32-b!", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.systemUTC()

    private val operatorAId = "20000000-0000-0000-0000-000000000001"
    private val routeDemoId = "40000000-0000-0000-0000-000000000001"
    private val customer1Id = UUID.fromString("10000000-0000-0000-0000-000000000001")
    private val customer2Id = UUID.fromString("10000000-0000-0000-0000-000000000002")
    private val staff1Id = UUID.fromString("10000000-0000-0000-0000-000000000003")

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

    private suspend fun createOpenTrip(
        client: HttpClient,
        staffToken: String,
        capacity: Int,
        departureAt: String = "2027-02-14T01:00:00Z",
    ): StaffTripDetailDto = json.decodeFromString(
        client.post("/staff/trips") {
            header(HttpHeaders.Authorization, "Bearer $staffToken")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    CreateStaffTripRequest(
                        operatorId = operatorAId,
                        routeId = routeDemoId,
                        code = "RSC-${UUID.randomUUID().toString().take(8).uppercase()}",
                        departureAt = departureAt,
                        sellableCapacity = capacity,
                        baseFareVnd = 500_000L,
                        publishImmediately = true,
                        stops = listOf(
                            TripStopInputDto(sequenceNo = 1, name = "Đón HCM", addressText = "HCM", canPickup = true, canDropoff = false),
                            TripStopInputDto(sequenceNo = 2, name = "Trả NA", addressText = "Nghệ An", canPickup = false, canDropoff = true),
                        ),
                        policy = TripPolicyInputDto("DEMO", "DEMO", "Phí đổi 100.000đ", true, true, false),
                    )
                )
            )
        }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
    )

    private suspend fun createAcceptedBooking(
        client: HttpClient,
        customerToken: String,
        staffToken: String,
        trip: StaffTripDetailDto,
        totalVnd: Long,
        prepayVnd: Long,
        seats: Int = 1,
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
                            seatCount = seats,
                            passengers = (1..seats).map { PassengerInputDto("Khách $it", "ADULT", it == 1) },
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
                            prepayVnd = prepayVnd,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé demo", totalVnd)),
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
    fun at12TransfersFundsWithoutNewReceiptCreatesExcessRefundAndRollsBackWhenFull() = testApplication {
        val source = testSource()
        resetAndSeed(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val c2Token = issuer.issue(customer2Id, "demo-customer-2").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken

        val oldTrip = createOpenTrip(client, s1Token, capacity = 2, departureAt = "2027-02-14T01:00:00Z")
        val fullTrip = createOpenTrip(client, s1Token, capacity = 1, departureAt = "2027-02-15T01:00:00Z")
        val targetTrip = createOpenTrip(client, s1Token, capacity = 2, departureAt = "2027-02-16T01:00:00Z")

        // Fill fullTrip completely with customer2
        val filler = createAcceptedBooking(client, c2Token, s1Token, fullTrip, 500_000L, 0L)
        client.post("/staff/bookings/${filler.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(filler.currentRevision.revisionId, filler.currentQuote!!.quoteId, filler.rowVersion)))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        // Old booking A: total 1,000,000, paid 800,000, CONFIRMED
        val oldBooking = createAcceptedBooking(client, c1Token, s1Token, oldTrip, 1_000_000L, 500_000L)
        client.post("/staff/bookings/${oldBooking.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RecordPaymentReceiptRequest(null, 800_000L, "BANK_TRANSFER", "VCB AT12 800K", "2026-12-23T09:00:00Z")))
        }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }
        client.post("/staff/bookings/${oldBooking.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(oldBooking.currentRevision.revisionId, oldBooking.currentQuote!!.quoteId, oldBooking.rowVersion)))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        // 1. ROLLBACK CASE: replacement booking on FULL trip
        val fullReplacement = createAcceptedBooking(client, c1Token, s1Token, fullTrip, 1_200_000L, 500_000L)
        val crRollback = json.decodeFromString<ChangeRequestDetailDto>(
            client.post("/bookings/${oldBooking.bookingId}/change-requests") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeRequestBody("CHANGE", "Thử đổi sang chuyến đã hết chỗ.", fullTrip.tripId)))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val propFull = json.decodeFromString<StaffChangeRequestDetailDto>(
            client.post("/staff/change-requests/${crRollback.changeRequestId}/proposals") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeProposalRequest(1, 100_000L, "Đổi sang chuyến full", fullReplacement.bookingId, fullReplacement.currentQuote!!.quoteId)))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val propFullId = propFull.proposals.first().proposalId
        client.post("/change-requests/${crRollback.changeRequestId}/proposals/$propFullId/respond") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RespondChangeProposalRequest(2, "ACCEPT")))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        val rollbackResp = client.post("/staff/change-requests/${crRollback.changeRequestId}/resolve-reschedule") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ResolveRescheduleRequest(3, propFullId, "Thử chốt đổi")))
        }
        assertEquals(HttpStatusCode.Conflict, rollbackResp.status)
        assertEquals("INSUFFICIENT_CAPACITY", json.parseToJsonElement(rollbackResp.bodyAsText()).jsonObject["code"]?.jsonPrimitive?.content)

        // Old booking MUST stay CONFIRMED with 800,000 VND intact
        val oldAfterRollback = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${oldBooking.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals("CONFIRMED", oldAfterRollback.status)
        assertEquals(800_000L, oldAfterRollback.moneySummary.netFundsVnd)
        assertNotNull(oldAfterRollback.confirmationCode)

        // Replacement booking and ledgers MUST have zero leaked allocations/transfers/refund obligations
        val repAfterRollback = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${fullReplacement.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals("WAITING_CONFIRMATION", repAfterRollback.status)
        assertEquals(0L, repAfterRollback.moneySummary.netFundsVnd)
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("SELECT COUNT(*) FROM seat_allocations WHERE booking_id = ?").use { stmt ->
                stmt.setObject(1, UUID.fromString(fullReplacement.bookingId))
                stmt.executeQuery().use { assertTrue(it.next()); assertEquals(0, it.getInt(1)) }
            }
            conn.prepareStatement("SELECT COUNT(*) FROM fund_postings WHERE change_request_id = ? AND kind IN ('TRANSFER_IN','TRANSFER_OUT')").use { stmt ->
                stmt.setObject(1, UUID.fromString(crRollback.changeRequestId))
                stmt.executeQuery().use { assertTrue(it.next()); assertEquals(0, it.getInt(1)) }
            }
            conn.prepareStatement("SELECT COUNT(*) FROM refund_obligations WHERE change_request_id = ?").use { stmt ->
                stmt.setObject(1, UUID.fromString(crRollback.changeRequestId))
                stmt.executeQuery().use { assertTrue(it.next()); assertEquals(0, it.getInt(1)) }
            }
        }

        // 2. SUCCESS CASE WITH EXCESS REFUND (PR #25 formula):
        // targetReplacement total = 1,000,000, already paid 600,000 -> remaining = 400,000
        // oldBooking netFunds = 800,000, fee = 100,000 -> transferable = 700,000
        // MUST transfer ONLY 400,000 (TRANSFER_OUT/IN) and create refund_obligation OPEN = 300,000 on oldBooking!
        val goodReplacement = createAcceptedBooking(client, c1Token, s1Token, targetTrip, 1_000_000L, 500_000L)
        client.post("/staff/bookings/${goodReplacement.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RecordPaymentReceiptRequest(null, 600_000L, "BANK_TRANSFER", "VCB AT12 NEW 600K", "2026-12-23T09:15:00Z")))
        }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }

        // Repoint proposal v2 to goodReplacement (expectedRowVersion = 3)
        val propGood = json.decodeFromString<StaffChangeRequestDetailDto>(
            client.post("/staff/change-requests/${crRollback.changeRequestId}/proposals") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeProposalRequest(3, 100_000L, "Đổi sang chuyến còn chỗ.", goodReplacement.bookingId, goodReplacement.currentQuote!!.quoteId)))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val propGoodId = propGood.proposals.first().proposalId
        assertEquals(300_000L, propGood.proposals.first().refundEstimateVnd)

        client.post("/change-requests/${crRollback.changeRequestId}/proposals/$propGoodId/respond") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RespondChangeProposalRequest(4, "ACCEPT")))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        val receiptCountBefore = TransactionRunner(source).run { conn ->
            conn.createStatement().use { stmt -> stmt.executeQuery("SELECT COUNT(*) FROM payment_receipts").use { it.next(); it.getInt(1) } }
        }

        val resolved = json.decodeFromString<StaffChangeRequestDetailDto>(
            client.post("/staff/change-requests/${crRollback.changeRequestId}/resolve-reschedule") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ResolveRescheduleRequest(5, propGoodId, "Chốt đổi chuyến AT12.")))
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
        assertEquals("ACCEPTED", resolved.status)
        assertEquals("CANCELLED", resolved.bookingStatus)
        assertEquals(100_000L, resolved.moneySummary.dueVnd)
        assertEquals(400_000L, resolved.moneySummary.netFundsVnd) // 800k - 400k transferred (300k excess + 100k fee)
        assertEquals(300_000L, resolved.refundObligation?.authorizedVnd)
        assertEquals("OPEN", resolved.refundObligation?.status)

        // Old seat allocation MUST be RELEASED
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("SELECT status FROM seat_allocations WHERE booking_id = ?").use { stmt ->
                stmt.setObject(1, UUID.fromString(oldBooking.bookingId))
                stmt.executeQuery().use { assertTrue(it.next()); assertEquals("RELEASED", it.getString("status")) }
            }
        }

        val receiptCountAfter = TransactionRunner(source).run { conn ->
            conn.createStatement().use { stmt -> stmt.executeQuery("SELECT COUNT(*) FROM payment_receipts").use { it.next(); it.getInt(1) } }
        }
        assertEquals(receiptCountBefore, receiptCountAfter) // R04: NEVER creates new payment_receipts!

        // Check balanced TRANSFER_OUT / TRANSFER_IN sum == 0 sharing same movement_key & receipt_id (R04)
        TransactionRunner(source).run { conn ->
            conn.prepareStatement(
                """
                SELECT SUM(delta_vnd)::bigint, COUNT(DISTINCT movement_key), COUNT(DISTINCT receipt_id), COUNT(*)
                FROM fund_postings
                WHERE change_request_id = ? AND kind IN ('TRANSFER_IN','TRANSFER_OUT')
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, UUID.fromString(crRollback.changeRequestId))
                stmt.executeQuery().use { row ->
                    assertTrue(row.next())
                    assertEquals(0L, row.getLong(1))
                    assertEquals(1, row.getInt(2))
                    assertEquals(1, row.getInt(3))
                    assertEquals(2, row.getInt(4))
                }
            }
        }

        val newBookingFinal = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${goodReplacement.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals("CONFIRMED", newBookingFinal.status)
        assertNotNull(newBookingFinal.confirmationCode)
        assertEquals(1_000_000L, newBookingFinal.moneySummary.netFundsVnd) // 600k + 400k
        assertEquals(0L, newBookingFinal.moneySummary.remainingVnd)
    }

    @Test
    fun concurrentRescheduleAndConfirmForLastSeatAllowsExactlyOneWinner() = testApplication {
        val source = testSource()
        resetAndSeed(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val c2Token = issuer.issue(customer2Id, "demo-customer-2").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken

        val oldTrip = createOpenTrip(client, s1Token, capacity = 2, departureAt = "2027-02-17T01:00:00Z")
        val lastSeatTrip = createOpenTrip(client, s1Token, capacity = 1, departureAt = "2027-02-18T01:00:00Z")

        // Customer 1 confirmed on oldTrip, ready to reschedule to lastSeatTrip
        val oldBooking = createAcceptedBooking(client, c1Token, s1Token, oldTrip, 500_000L, 0L)
        client.post("/staff/bookings/${oldBooking.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(oldBooking.currentRevision.revisionId, oldBooking.currentQuote!!.quoteId, oldBooking.rowVersion)))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }
        val repBooking = createAcceptedBooking(client, c1Token, s1Token, lastSeatTrip, 500_000L, 0L)
        val cr = json.decodeFromString<ChangeRequestDetailDto>(
            client.post("/bookings/${oldBooking.bookingId}/change-requests") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeRequestBody("CHANGE", "Đổi sang chuyến còn đúng 1 chỗ.")))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val prop = json.decodeFromString<StaffChangeRequestDetailDto>(
            client.post("/staff/change-requests/${cr.changeRequestId}/proposals") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeProposalRequest(1, 0L, "Đổi miễn phí.", repBooking.bookingId, repBooking.currentQuote!!.quoteId)))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val propId = prop.proposals.first().proposalId
        client.post("/change-requests/${cr.changeRequestId}/proposals/$propId/respond") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RespondChangeProposalRequest(2, "ACCEPT")))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        // Customer 2 racing to confirm the same LAST seat directly
        val competitor = createAcceptedBooking(client, c2Token, s1Token, lastSeatTrip, 500_000L, 0L)

        val barrier = CyclicBarrier(2)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val f1 = executor.submit<Pair<HttpStatusCode, String>> {
                barrier.await(5, TimeUnit.SECONDS)
                runBlocking {
                    val resp = client.post("/staff/change-requests/${cr.changeRequestId}/resolve-reschedule") {
                        header(HttpHeaders.Authorization, "Bearer $s1Token")
                        header("Idempotency-Key", UUID.randomUUID().toString())
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(ResolveRescheduleRequest(3, propId, "Race reschedule")))
                    }
                    resp.status to resp.bodyAsText()
                }
            }
            val f2 = executor.submit<Pair<HttpStatusCode, String>> {
                barrier.await(5, TimeUnit.SECONDS)
                runBlocking {
                    val resp = client.post("/staff/bookings/${competitor.bookingId}/confirm") {
                        header(HttpHeaders.Authorization, "Bearer $s1Token")
                        header("Idempotency-Key", UUID.randomUUID().toString())
                        contentType(ContentType.Application.Json)
                        setBody(json.encodeToString(ConfirmSeatsRequest(competitor.currentRevision.revisionId, competitor.currentQuote!!.quoteId, competitor.rowVersion)))
                    }
                    resp.status to resp.bodyAsText()
                }
            }
            val rescheduleOutcome = f1.get(15, TimeUnit.SECONDS)
            val confirmOutcome = f2.get(15, TimeUnit.SECONDS)
            val statuses = listOf(rescheduleOutcome.first, confirmOutcome.first).sortedBy { it.value }
            assertEquals(listOf(HttpStatusCode.OK, HttpStatusCode.Conflict), statuses)

            // Verify loser failed STRICTLY due to INSUFFICIENT_CAPACITY and state matches winner/loser invariants
            val loserBody = if (rescheduleOutcome.first == HttpStatusCode.Conflict) rescheduleOutcome.second else confirmOutcome.second
            assertEquals(
                "INSUFFICIENT_CAPACITY",
                json.parseToJsonElement(loserBody).jsonObject["code"]?.jsonPrimitive?.content,
                "Expected INSUFFICIENT_CAPACITY on loser, got: $loserBody",
            )

            TransactionRunner(source).run { conn ->
                val usedOnLastSeatTrip = conn.prepareStatement(
                    "SELECT COALESCE(SUM(seat_count), 0)::int FROM seat_allocations WHERE trip_id = ? AND status IN ('ACTIVE','CONSUMED')"
                ).use { stmt ->
                    stmt.setObject(1, UUID.fromString(lastSeatTrip.tripId))
                    stmt.executeQuery().use { it.next(); it.getInt(1) }
                }
                assertEquals(1, usedOnLastSeatTrip)

                val oldBookingStatus = conn.prepareStatement("SELECT status FROM bookings WHERE id = ?").use { stmt ->
                    stmt.setObject(1, UUID.fromString(oldBooking.bookingId))
                    stmt.executeQuery().use { assertTrue(it.next()); it.getString("status") }
                }
                val oldSeatStatus = conn.prepareStatement("SELECT status FROM seat_allocations WHERE booking_id = ?").use { stmt ->
                    stmt.setObject(1, UUID.fromString(oldBooking.bookingId))
                    stmt.executeQuery().use { assertTrue(it.next()); it.getString("status") }
                }
                val repBookingStatus = conn.prepareStatement("SELECT status FROM bookings WHERE id = ?").use { stmt ->
                    stmt.setObject(1, UUID.fromString(repBooking.bookingId))
                    stmt.executeQuery().use { assertTrue(it.next()); it.getString("status") }
                }
                val compBookingStatus = conn.prepareStatement("SELECT status FROM bookings WHERE id = ?").use { stmt ->
                    stmt.setObject(1, UUID.fromString(competitor.bookingId))
                    stmt.executeQuery().use { assertTrue(it.next()); it.getString("status") }
                }
                val crStatus = conn.prepareStatement("SELECT status FROM change_requests WHERE id = ?").use { stmt ->
                    stmt.setObject(1, UUID.fromString(cr.changeRequestId))
                    stmt.executeQuery().use { assertTrue(it.next()); it.getString("status") }
                }
                val repAllocCount = conn.prepareStatement("SELECT COUNT(*) FROM seat_allocations WHERE booking_id = ?").use { stmt ->
                    stmt.setObject(1, UUID.fromString(repBooking.bookingId))
                    stmt.executeQuery().use { assertTrue(it.next()); it.getInt(1) }
                }
                val compAllocCount = conn.prepareStatement("SELECT COUNT(*) FROM seat_allocations WHERE booking_id = ?").use { stmt ->
                    stmt.setObject(1, UUID.fromString(competitor.bookingId))
                    stmt.executeQuery().use { assertTrue(it.next()); it.getInt(1) }
                }

                if (confirmOutcome.first == HttpStatusCode.OK) {
                    // Direct confirm won -> reschedule MUST have rolled back completely
                    assertEquals("CONFIRMED", oldBookingStatus)
                    assertEquals("ACTIVE", oldSeatStatus)
                    assertEquals("WAITING_CONFIRMATION", repBookingStatus)
                    assertEquals(0, repAllocCount)
                    assertEquals("WAITING_CUSTOMER", crStatus)
                    assertEquals("CONFIRMED", compBookingStatus)
                    assertEquals(1, compAllocCount)
                } else {
                    // Reschedule won -> old released, replacement confirmed, competitor untouched
                    assertEquals("CANCELLED", oldBookingStatus)
                    assertEquals("RELEASED", oldSeatStatus)
                    assertEquals("CONFIRMED", repBookingStatus)
                    assertEquals(1, repAllocCount)
                    assertEquals("ACCEPTED", crStatus)
                    assertEquals("WAITING_CONFIRMATION", compBookingStatus)
                    assertEquals(0, compAllocCount)
                }
            }
        } finally {
            executor.shutdownNow()
        }
    }
}
