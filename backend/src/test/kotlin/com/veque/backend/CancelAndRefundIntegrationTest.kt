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
import com.veque.backend.feature.changes.RecordRefundPaymentRequest
import com.veque.backend.feature.changes.ResolveCancelRequest
import com.veque.backend.feature.changes.RespondChangeProposalRequest
import com.veque.backend.feature.changes.StaffChangeRequestDetailDto
import com.veque.backend.feature.changes.StaffRefundObligationItemDto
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
import kotlin.test.assertTrue

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class CancelAndRefundIntegrationTest {
    private val security = SecurityConfig("cancel-refund-integration-secret-32b!", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.systemUTC()

    private val operatorAId = "20000000-0000-0000-0000-000000000001"
    private val routeDemoId = "40000000-0000-0000-0000-000000000001"
    private val customer1Id = UUID.fromString("10000000-0000-0000-0000-000000000001")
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

    private suspend fun createOpenTrip(
        client: HttpClient,
        staffToken: String,
        capacity: Int = 5,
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
                        code = "CNL-${UUID.randomUUID().toString().take(8).uppercase()}",
                        departureAt = "2027-02-12T01:00:00Z",
                        sellableCapacity = capacity,
                        baseFareVnd = 500_000L,
                        publishImmediately = true,
                        stops = listOf(
                            TripStopInputDto(sequenceNo = 1, name = "Đón HCM", addressText = "HCM", canPickup = true, canDropoff = false),
                            TripStopInputDto(sequenceNo = 2, name = "Trả NA", addressText = "Nghệ An", canPickup = false, canDropoff = true),
                        ),
                        policy = TripPolicyInputDto("DEMO", "DEMO", "Phí hủy 100.000đ", true, true, false),
                    )
                )
            )
        }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
    )

    @Test
    fun at11CancelReleasesSeatOnceSplitsRefundAndEnforcesPermissionsAndDedupe() = testApplication {
        val source = testSource()
        resetAndSeed(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken
        val s2Token = issuer.issue(staff2Id, "demo-staff-2").accessToken // operator B, no flags

        val trip = createOpenTrip(client, s1Token, capacity = 4)
        val pickupId = trip.stops.first { it.canPickup }.id
        val dropoffId = trip.stops.first { it.canDropoff }.id

        // Create booking for 2 seats, total 1,000,000 VND, pay 800,000 VND, confirm seats
        val created = json.decodeFromString<BookingDetailDto>(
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
                            contactPhone = "0912345678",
                            seatCount = 2,
                            passengers = listOf(PassengerInputDto("Khách A", "ADULT", true), PassengerInputDto("Người nhà", "ADULT", false)),
                        )
                    )
                )
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val revId = created.currentRevision.revisionId
        client.post("/staff/bookings/${created.bookingId}/reviews") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(SubmitReviewRequest(revId, 1, "ACCEPTED")))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        val quoted = json.decodeFromString<StaffBookingDetailDto>(
            client.post("/staff/bookings/${created.bookingId}/quotes") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateQuoteRequest(
                            expectedRevisionId = revId,
                            expectedRowVersion = 2,
                            mode = "OFFERED",
                            prepayVnd = 500_000L,
                            termsSnapshot = buildJsonObject { put("payeeName", "Nhà xe A") },
                            lines = listOf(QuoteLineInputDto("FARE", "Vé 2 chỗ", 1_000_000L)),
                        )
                    )
                )
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val accepted = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings/${created.bookingId}/quote-response") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(QuoteResponseRequest(quoted.currentQuote!!.quoteId, 3, "ACCEPT")))
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
        client.post("/staff/bookings/${created.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RecordPaymentReceiptRequest(null, 800_000L, "BANK_TRANSFER", "VCB AT11 800K", "2026-12-23T09:00:00Z")))
        }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }

        client.post("/staff/bookings/${created.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ConfirmSeatsRequest(revId, accepted.currentQuote!!.quoteId, accepted.rowVersion)))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        // Customer submits CANCEL request -> seat MUST stay CONFIRMED/ACTIVE
        val cr = json.decodeFromString<ChangeRequestDetailDto>(
            client.post("/bookings/${created.bookingId}/change-requests") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeRequestBody("CANCEL", "Thay đổi kế hoạch về quê dịp Tết.")))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val detailWhilePending = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${created.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals("CONFIRMED", detailWhilePending.status)
        assertNotNull(detailWhilePending.confirmationCode)

        // AT08: staff2 (different operator) AND staff1 with can_process_changes = false AND REVOKED must all get 403
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/change-requests/${cr.changeRequestId}/proposals") {
                header(HttpHeaders.Authorization, "Bearer $s2Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeProposalRequest(1, 100_000L, "Phí hủy 100.000đ", null, null)))
            }.status,
        )
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("UPDATE operator_staff SET can_process_changes = false WHERE user_id = ?").use { stmt ->
                stmt.setObject(1, staff1Id)
                stmt.executeUpdate()
            }
        }
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/change-requests/${cr.changeRequestId}/proposals") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeProposalRequest(1, 100_000L, "Thiếu cờ can_process_changes", null, null)))
            }.status,
        )
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("UPDATE operator_staff SET can_process_changes = true, status = 'REVOKED' WHERE user_id = ?").use { stmt ->
                stmt.setObject(1, staff1Id)
                stmt.executeUpdate()
            }
        }
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/change-requests/${cr.changeRequestId}/proposals") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeProposalRequest(1, 100_000L, "Nhân viên đã bị thu hồi", null, null)))
            }.status,
        )
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("UPDATE operator_staff SET status = 'ACTIVE' WHERE user_id = ?").use { stmt ->
                stmt.setObject(1, staff1Id)
                stmt.executeUpdate()
            }
        }

        // Staff1 creates proposal (fee 100,000 VND -> estimate refund 700,000 VND), customer ACCEPTs
        val proposed = json.decodeFromString<StaffChangeRequestDetailDto>(
            client.post("/staff/change-requests/${cr.changeRequestId}/proposals") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeProposalRequest(1, 100_000L, "Phí hủy 100.000đ theo chính sách v1.", null, null)))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val proposalId = proposed.proposals.first().proposalId
        assertEquals(700_000L, proposed.proposals.first().refundEstimateVnd)

        client.post("/change-requests/${cr.changeRequestId}/proposals/$proposalId/respond") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RespondChangeProposalRequest(2, "ACCEPT", "Đồng ý phí hủy 100.000đ")))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        // Resolve cancel atomically (DATABASE_DESIGN §5.3): due=100k, netFunds=800k, obligation=700k OPEN, 0 refund_payments
        val resolved = json.decodeFromString<StaffChangeRequestDetailDto>(
            client.post("/staff/change-requests/${cr.changeRequestId}/resolve-cancel") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ResolveCancelRequest(3, proposalId, "Chốt hủy đơn AT11.")))
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
        assertEquals("CANCELLED", resolved.bookingStatus)
        assertEquals("ACCEPTED", resolved.status)
        assertEquals(100_000L, resolved.moneySummary.dueVnd)
        assertEquals(800_000L, resolved.moneySummary.netFundsVnd)
        assertEquals(0, resolved.refundPayments.size)
        val ob = assertNotNull(resolved.refundObligation)
        assertEquals(700_000L, ob.authorizedVnd)
        assertEquals(0L, ob.refundedVnd)
        assertEquals(700_000L, ob.refundRemainingVnd)
        assertEquals("OPEN", ob.status)

        // Check seat RELEASED once and trip capacity restored to 4
        val releasedAt1 = TransactionRunner(source).run { conn ->
            conn.prepareStatement("SELECT status, released_at FROM seat_allocations WHERE booking_id = ?").use { stmt ->
                stmt.setObject(1, UUID.fromString(created.bookingId))
                stmt.executeQuery().use { row ->
                    assertTrue(row.next())
                    assertEquals("RELEASED", row.getString("status"))
                    row.getTimestamp("released_at")!!.toInstant()
                }
            }
        }
        val tripAfterCancel = json.decodeFromString<StaffTripDetailDto>(
            client.get("/staff/trips/${trip.tripId}") { header(HttpHeaders.Authorization, "Bearer $s1Token") }.bodyAsText()
        )
        assertEquals(0, tripAfterCancel.confirmedSeats)

        // AT08: revoke can_refund flag and test REVOKED status on same operator staff1 -> 403 FORBIDDEN
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("UPDATE operator_staff SET can_refund = false WHERE user_id = ?").use { stmt ->
                stmt.setObject(1, staff1Id)
                stmt.executeUpdate()
            }
        }
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/refund-obligations/${ob.obligationId}/payments") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(RecordRefundPaymentRequest(300_000L, "BANK_TRANSFER", "VCB AT11 RF 01", "Khách A", "123456", "2026-12-23T11:00:00Z")))
            }.status,
        )
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("UPDATE operator_staff SET can_refund = true, status = 'REVOKED' WHERE user_id = ?").use { stmt ->
                stmt.setObject(1, staff1Id)
                stmt.executeUpdate()
            }
        }
        assertEquals(
            HttpStatusCode.Forbidden,
            client.post("/staff/refund-obligations/${ob.obligationId}/payments") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(RecordRefundPaymentRequest(300_000L, "BANK_TRANSFER", "VCB AT11 RF REV", "Khách A", "123456", "2026-12-23T11:00:00Z")))
            }.status,
        )
        TransactionRunner(source).run { conn ->
            conn.prepareStatement("UPDATE operator_staff SET status = 'ACTIVE' WHERE user_id = ?").use { stmt ->
                stmt.setObject(1, staff1Id)
                stmt.executeUpdate()
            }
        }

        // Batch 1 refund: 300,000 VND -> still OPEN, remaining = 400,000 VND
        val batch1 = json.decodeFromString<StaffRefundObligationItemDto>(
            client.post("/staff/refund-obligations/${ob.obligationId}/payments") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(RecordRefundPaymentRequest(300_000L, "BANK_TRANSFER", "  vcb   at11 rf 01 ", "Khách A", "123456", "2026-12-23T11:00:00Z")))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        assertEquals("OPEN", batch1.status)
        assertEquals(300_000L, batch1.refundedVnd)
        assertEquals(400_000L, batch1.refundRemainingVnd)

        // Duplicate normalized dedupe_reference -> 409 DUPLICATE_REFUND_REFERENCE
        val dupResp = client.post("/staff/refund-obligations/${ob.obligationId}/payments") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RecordRefundPaymentRequest(100_000L, "BANK_TRANSFER", "VCB AT11 RF 01", "Khách A", "123456", "2026-12-23T11:05:00Z")))
        }
        assertEquals(HttpStatusCode.Conflict, dupResp.status)
        assertEquals("DUPLICATE_REFUND_REFERENCE", json.parseToJsonElement(dupResp.bodyAsText()).jsonObject["code"]?.jsonPrimitive?.content)

        // Over-refund -> 409 REFUND_EXCEEDS_OBLIGATION
        val overResp = client.post("/staff/refund-obligations/${ob.obligationId}/payments") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RecordRefundPaymentRequest(400_001L, "BANK_TRANSFER", "VCB AT11 RF OVER", "Khách A", "123456", "2026-12-23T11:10:00Z")))
        }
        assertEquals(HttpStatusCode.Conflict, overResp.status)
        assertEquals("REFUND_EXCEEDS_OBLIGATION", json.parseToJsonElement(overResp.bodyAsText()).jsonObject["code"]?.jsonPrimitive?.content)

        // Batch 2 refund: 400,000 VND -> CLOSED, netFunds == 100,000 == due, remaining == 0
        val batch2 = json.decodeFromString<StaffRefundObligationItemDto>(
            client.post("/staff/refund-obligations/${ob.obligationId}/payments") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(RecordRefundPaymentRequest(400_000L, "CASH", "TIEN MAT AT11 RF 02", "Khách A", null, "2026-12-23T12:00:00Z")))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        assertEquals("CLOSED", batch2.status)
        assertEquals(700_000L, batch2.refundedVnd)
        assertEquals(0L, batch2.refundRemainingVnd)

        val finalBooking = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${created.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals(100_000L, finalBooking.moneySummary.dueVnd)
        assertEquals(100_000L, finalBooking.moneySummary.netFundsVnd)
        assertEquals(0L, finalBooking.moneySummary.remainingVnd)

        // Seat released_at MUST be untouched (never released a second time)
        val releasedAt2 = TransactionRunner(source).run { conn ->
            conn.prepareStatement("SELECT released_at FROM seat_allocations WHERE booking_id = ?").use { stmt ->
                stmt.setObject(1, UUID.fromString(created.bookingId))
                stmt.executeQuery().use { row -> assertTrue(row.next()); row.getTimestamp("released_at")!!.toInstant() }
            }
        }
        assertEquals(releasedAt1, releasedAt2)
    }
}
