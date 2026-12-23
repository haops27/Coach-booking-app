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
import com.veque.backend.feature.changes.RejectChangeRequestBody
import com.veque.backend.feature.changes.ResolveCancelRequest
import com.veque.backend.feature.changes.ResolveRescheduleRequest
import com.veque.backend.feature.changes.RespondChangeProposalRequest
import com.veque.backend.feature.changes.StaffChangeRequestDetailDto
import com.veque.backend.feature.changes.StaffChangeRequestsResponse
import com.veque.backend.feature.changes.StaffRefundObligationItemDto
import com.veque.backend.feature.payments.RecordPaymentReceiptRequest
import com.veque.backend.feature.staffreview.ConfirmSeatsRequest
import com.veque.backend.feature.staffreview.CreateQuoteRequest
import com.veque.backend.feature.staffreview.QuoteLineInputDto
import com.veque.backend.feature.staffreview.StaffBookingDetailDto
import com.veque.backend.feature.staffreview.SubmitReviewRequest
import com.veque.backend.feature.trips.CancelTripRequest
import com.veque.backend.feature.trips.CancelTripResponse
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
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.time.Clock
import java.util.UUID
import javax.sql.DataSource
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class Phase4ReviewRegressionTest {
    private val security = SecurityConfig("phase4-review-regression-secret-32b!", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val fixedClock = Clock.systemUTC()

    private val trip1Id = "50000000-0000-0000-0000-000000000001"
    private val trip1PolicyId = "51000000-0000-0000-0000-000000000001"
    private val trip1PickupId = "52000000-0000-0000-0000-000000000001"
    private val trip1DropoffId = "53000000-0000-0000-0000-000000000001"

    private val trip3Id = "50000000-0000-0000-0000-000000000003"
    private val trip3PolicyId = "51000000-0000-0000-0000-000000000003"
    private val trip3PickupId = "52000000-0000-0000-0000-000000000003"
    private val trip3DropoffId = "53000000-0000-0000-0000-000000000003"

    private val trip4Id = "50000000-0000-0000-0000-000000000004"

    private val customer1Id = UUID.fromString("10000000-0000-0000-0000-000000000001")
    private val staff1Id = UUID.fromString("10000000-0000-0000-0000-000000000003")

    private fun testSource(): DataSource = database(
        System.getenv("TEST_DB_URL"),
        System.getenv("TEST_DB_USER") ?: "veque",
        System.getenv("TEST_DB_PASSWORD") ?: "",
    )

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

    @AfterEach
    fun restoreCleanSeedForOtherSuites() {
        resetAndSeed(testSource())
    }

    private suspend fun createWaitingConfirmationBooking(
        client: HttpClient,
        customerToken: String,
        staffToken: String,
        tripId: String,
        policyId: String,
        pickupId: String,
        dropoffId: String,
        totalVnd: Long = 200_000L,
        prepayVnd: Long = 0L,
    ): BookingDetailDto {
        val created = json.decodeFromString<BookingDetailDto>(
            client.post("/bookings") {
                header(HttpHeaders.Authorization, "Bearer $customerToken")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateBookingRequest(
                            tripId = tripId,
                            expectedPolicyId = policyId,
                            pickupStopId = pickupId,
                            dropoffStopId = dropoffId,
                            contactName = "Khách A",
                            contactPhone = "0912345678",
                            seatCount = 1,
                            passengers = listOf(PassengerInputDto("Khách A", "ADULT", true)),
                            luggageItems = emptyList(),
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
        val quoteId = quoted.currentQuote!!.quoteId

        return json.decodeFromString(
            client.post("/bookings/${created.bookingId}/quote-response") {
                header(HttpHeaders.Authorization, "Bearer $customerToken")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(QuoteResponseRequest(quoteId, 3, "ACCEPT")))
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
    }

    private suspend fun confirmBooking(
        client: HttpClient,
        staffToken: String,
        booking: BookingDetailDto,
    ): StaffBookingDetailDto = json.decodeFromString(
        client.post("/staff/bookings/${booking.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $staffToken")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    ConfirmSeatsRequest(
                        expectedRevisionId = booking.currentRevision.revisionId,
                        expectedQuoteId = booking.currentQuote!!.quoteId,
                        expectedRowVersion = booking.rowVersion,
                    )
                )
            )
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
    )

    @Test
    fun p1CancelRejectedAfterAcceptCannotBeResolvedAndRejectedRequestNotInActiveChangeRequest() = testApplication {
        val source = testSource()
        resetAndSeed(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken

        val waiting = createWaitingConfirmationBooking(client, c1Token, s1Token, trip1Id, trip1PolicyId, trip1PickupId, trip1DropoffId)
        confirmBooking(client, s1Token, waiting)

        // 1. Customer creates CANCEL request (rowVersion = 1)
        val cr = json.decodeFromString<ChangeRequestDetailDto>(
            client.post("/bookings/${waiting.bookingId}/change-requests") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeRequestBody("CANCEL", "Đổi kế hoạch về quê Tết.", null)))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )

        // 2. Staff creates proposal v1 (rowVersion = 2)
        val proposed = json.decodeFromString<StaffChangeRequestDetailDto>(
            client.post("/staff/change-requests/${cr.changeRequestId}/proposals") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeProposalRequest(1, 50_000L, "Phí hủy 50.000đ theo chính sách.", null, null)))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val proposalId = proposed.proposals.first().proposalId
        assertEquals(2, proposed.rowVersion)

        // 3. Customer ACCEPTs (rowVersion = 3)
        val accepted = json.decodeFromString<ChangeRequestDetailDto>(
            client.post("/change-requests/${cr.changeRequestId}/proposals/$proposalId/respond") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(RespondChangeProposalRequest(2, "ACCEPT", "Đồng ý")))
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
        assertEquals(3, accepted.rowVersion)
        assertNotNull(accepted.proposals.first().acceptedAt)

        // 4. Customer changes mind and REJECTs (rowVersion = 4, status = PENDING, acceptedAt cleared!)
        val rejectedByCustomer = json.decodeFromString<ChangeRequestDetailDto>(
            client.post("/change-requests/${cr.changeRequestId}/proposals/$proposalId/respond") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(RespondChangeProposalRequest(3, "REJECT", "Đổi ý không đồng ý nữa")))
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
        assertEquals("PENDING", rejectedByCustomer.status)
        assertEquals(4, rejectedByCustomer.rowVersion)
        assertNull(rejectedByCustomer.proposals.first().acceptedAt)

        // 5. Staff attempts resolve-cancel with old proposal -> MUST return 409 CHANGE_REQUEST_NOT_ACTIONABLE
        val resolveResp = client.post("/staff/change-requests/${cr.changeRequestId}/resolve-cancel") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ResolveCancelRequest(4, proposalId, "Thử chốt hủy sau khi khách từ chối")))
        }
        assertEquals(HttpStatusCode.Conflict, resolveResp.status, resolveResp.bodyAsText())
        assertEquals("CHANGE_REQUEST_NOT_ACTIONABLE", json.parseToJsonElement(resolveResp.bodyAsText()).jsonObject["code"]?.jsonPrimitive?.content)

        // Booking must still be CONFIRMED
        val detailAfterFailedCancel = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${waiting.bookingId}") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
            }.bodyAsText()
        )
        assertEquals("CONFIRMED", detailAfterFailedCancel.status)
        assertNotNull(detailAfterFailedCancel.activeChangeRequest)

        // 6. Staff rejects the change request -> activeChangeRequest on GET /bookings/{id} MUST become null (Fix #5)
        client.post("/staff/change-requests/${cr.changeRequestId}/reject") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RejectChangeRequestBody(4, "Đã quá thời hạn hỗ trợ hủy.")))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        val detailAfterStaffReject = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${waiting.bookingId}") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
            }.bodyAsText()
        )
        assertNull(detailAfterStaffReject.activeChangeRequest)
    }

    @Test
    fun p1RescheduleEnforcesSameN07PrepayConditionWhenPrepayRequiredWithZeroPrepayVnd() = testApplication {
        val source = testSource()
        resetAndSeed(source)
        // Make trip 3 require prepayment (prepay_required = true, allow_cash_on_board = false)
        TransactionRunner(source).run { conn ->
            conn.prepareStatement(
                "UPDATE trip_policies SET prepay_required = true, allow_cash_on_board = false WHERE id = ?"
            ).use { stmt ->
                stmt.setObject(1, UUID.fromString(trip3PolicyId))
                stmt.executeUpdate()
            }
        }
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken

        // Old confirmed booking on trip 1 (cash on board allowed, 0 VND paid)
        val oldBooking = createWaitingConfirmationBooking(client, c1Token, s1Token, trip1Id, trip1PolicyId, trip1PickupId, trip1DropoffId, totalVnd = 200_000L, prepayVnd = 0L)
        confirmBooking(client, s1Token, oldBooking)

        // Replacement booking on trip 3 (prepayRequired = true, quote prepayVnd = 0, 0 VND paid)
        val replacement = createWaitingConfirmationBooking(client, c1Token, s1Token, trip3Id, trip3PolicyId, trip3PickupId, trip3DropoffId, totalVnd = 200_000L, prepayVnd = 0L)

        // Direct confirmation on replacement MUST fail with 409 PREPAY_NOT_MET
        val directConfirmResp = client.post("/staff/bookings/${replacement.bookingId}/confirm") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    ConfirmSeatsRequest(
                        expectedRevisionId = replacement.currentRevision.revisionId,
                        expectedQuoteId = replacement.currentQuote!!.quoteId,
                        expectedRowVersion = replacement.rowVersion,
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.Conflict, directConfirmResp.status, directConfirmResp.bodyAsText())
        assertEquals("PREPAY_NOT_MET", json.parseToJsonElement(directConfirmResp.bodyAsText()).jsonObject["code"]?.jsonPrimitive?.content)

        // Now go through CHANGE proposal + ACCEPT + resolve-reschedule
        val cr = json.decodeFromString<ChangeRequestDetailDto>(
            client.post("/bookings/${oldBooking.bookingId}/change-requests") {
                header(HttpHeaders.Authorization, "Bearer $c1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(CreateChangeRequestBody("CHANGE", "Muốn đổi sang chuyến ngày sau.", trip3Id)))
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val proposed = json.decodeFromString<StaffChangeRequestDetailDto>(
            client.post("/staff/change-requests/${cr.changeRequestId}/proposals") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        CreateChangeProposalRequest(
                            expectedRowVersion = 1,
                            cancellationFeeVnd = 0L,
                            terms = "Đổi sang chuyến thay thế miễn phí.",
                            replacementBookingId = replacement.bookingId,
                            replacementQuoteId = replacement.currentQuote!!.quoteId,
                        )
                    )
                )
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        val proposalId = proposed.proposals.first().proposalId

        client.post("/change-requests/${cr.changeRequestId}/proposals/$proposalId/respond") {
            header(HttpHeaders.Authorization, "Bearer $c1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(RespondChangeProposalRequest(2, "ACCEPT", "Đồng ý đổi chuyến")))
        }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }

        // Resolve reschedule MUST ALSO return 409 PREPAY_NOT_MET (Fix #2)
        val rescheduleResp = client.post("/staff/change-requests/${cr.changeRequestId}/resolve-reschedule") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(ResolveRescheduleRequest(3, proposalId, "Chốt đổi chuyến")))
        }
        assertEquals(HttpStatusCode.Conflict, rescheduleResp.status, rescheduleResp.bodyAsText())
        assertEquals("PREPAY_NOT_MET", json.parseToJsonElement(rescheduleResp.bodyAsText()).jsonObject["code"]?.jsonPrimitive?.content)

        // Verify rollback: old booking still CONFIRMED, replacement still WAITING_CONFIRMATION
        val oldDetail = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${oldBooking.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        val repDetail = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${replacement.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals("CONFIRMED", oldDetail.status)
        assertEquals("WAITING_CONFIRMATION", repDetail.status)
    }

    @Test
    fun p1OperatorCancelBlocksFeeProposalAndP2CancelTripIdempotencyIncludesTripId() = testApplication {
        val source = testSource()
        resetAndSeed(source)
        application { module(source, security, fixedClock) }

        val issuer = JwtIssuer(security, fixedClock)
        val c1Token = issuer.issue(customer1Id, "demo-customer-1").accessToken
        val s1Token = issuer.issue(staff1Id, "demo-staff-1").accessToken

        // Create booking on trip 1, record 200,000 VND payment receipt, confirm seat
        val waiting = createWaitingConfirmationBooking(client, c1Token, s1Token, trip1Id, trip1PolicyId, trip1PickupId, trip1DropoffId, totalVnd = 200_000L, prepayVnd = 0L)
        client.post("/staff/bookings/${waiting.bookingId}/receipts") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(
                json.encodeToString(
                    RecordPaymentReceiptRequest(
                        amountVnd = 200_000L,
                        method = "BANK_TRANSFER",
                        referenceText = "VCB TEST OP CANCEL 001",
                        receivedAt = "2026-12-23T10:00:00Z",
                    )
                )
            )
        }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }
        confirmBooking(client, s1Token, waiting)

        // Cancel trip 1 with Idempotency-Key K
        val sharedKey = UUID.randomUUID().toString()
        val cancelBody = json.encodeToString(CancelTripRequest(1, "Sự cố kỹ thuật đột xuất, nhà xe hủy chuyến."))
        val cancelTrip1Resp = client.post("/staff/trips/$trip1Id/cancel") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", sharedKey)
            contentType(ContentType.Application.Json)
            setBody(cancelBody)
        }
        assertEquals(HttpStatusCode.OK, cancelTrip1Resp.status, cancelTrip1Resp.bodyAsText())
        val cancelledTrip1 = json.decodeFromString<CancelTripResponse>(cancelTrip1Resp.bodyAsText())
        assertEquals(trip1Id, cancelledTrip1.tripId)
        assertEquals(200_000L, cancelledTrip1.totalAuthorizedRefundVnd)

        // Reusing SAME Idempotency-Key + SAME body on trip 4 MUST return 409 KEY_PAYLOAD_CONFLICT (Fix #4)
        val cancelTrip4Resp = client.post("/staff/trips/$trip4Id/cancel") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", sharedKey)
            contentType(ContentType.Application.Json)
            setBody(cancelBody)
        }
        assertEquals(HttpStatusCode.Conflict, cancelTrip4Resp.status, cancelTrip4Resp.bodyAsText())
        assertEquals("KEY_PAYLOAD_CONFLICT", json.parseToJsonElement(cancelTrip4Resp.bodyAsText()).jsonObject["code"]?.jsonPrimitive?.content)

        // Find OPERATOR_CANCEL request created for booking
        val opChanges = json.decodeFromString<StaffChangeRequestsResponse>(
            client.get("/staff/change-requests?tripId=$trip1Id&kind=OPERATOR_CANCEL") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
            }.bodyAsText()
        )
        val opCr = opChanges.items.first { it.bookingId == waiting.bookingId }
        val obligationId = opCr.refundObligation!!.obligationId
        assertEquals(200_000L, opCr.refundObligation!!.authorizedVnd)

        // Attempting to create a proposal with fee > 0 on OPERATOR_CANCEL MUST return 422 VALIDATION_ERROR (Fix #3)
        val feePropResp = client.post("/staff/change-requests/${opCr.changeRequestId}/proposals") {
            header(HttpHeaders.Authorization, "Bearer $s1Token")
            header("Idempotency-Key", UUID.randomUUID().toString())
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(CreateChangeProposalRequest(1, 50_000L, "Thử tính phí hủy 50.000đ.", null, null)))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, feePropResp.status, feePropResp.bodyAsText())

        // Resolve OPERATOR_CANCEL cleanly -> retainedFeeVnd == 0, dueVnd == 0, reuses 100% refund obligation
        val resolvedOpCr = json.decodeFromString<StaffChangeRequestDetailDto>(
            client.post("/staff/change-requests/${opCr.changeRequestId}/resolve-cancel") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ResolveCancelRequest(1, null, "Đóng yêu cầu hủy chuyến hoàn 100%.")))
            }.also { assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText()) }.bodyAsText()
        )
        assertEquals("ACCEPTED", resolvedOpCr.status)
        assertEquals(0L, resolvedOpCr.moneySummary.dueVnd)
        assertEquals(obligationId, resolvedOpCr.refundObligation?.obligationId)

        // Record full 200,000 VND refund -> customer owes 0 VND, refund obligation CLOSED
        val refundAfter = json.decodeFromString<StaffRefundObligationItemDto>(
            client.post("/staff/refund-obligations/$obligationId/payments") {
                header(HttpHeaders.Authorization, "Bearer $s1Token")
                header("Idempotency-Key", UUID.randomUUID().toString())
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        RecordRefundPaymentRequest(
                            amountVnd = 200_000L,
                            method = "BANK_TRANSFER",
                            referenceText = "VCB REFUND OP CANCEL 001",
                            recipientName = "Khách A",
                            recipientAccount = "1234567890",
                            paidAt = "2026-12-23T12:00:00Z",
                        )
                    )
                )
            }.also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.bodyAsText()
        )
        assertEquals("CLOSED", refundAfter.status)
        assertEquals(0L, refundAfter.refundRemainingVnd)

        val finalBooking = json.decodeFromString<BookingDetailDto>(
            client.get("/bookings/${waiting.bookingId}") { header(HttpHeaders.Authorization, "Bearer $c1Token") }.bodyAsText()
        )
        assertEquals(0L, finalBooking.moneySummary.dueVnd)
        assertEquals(0L, finalBooking.moneySummary.netFundsVnd)
        assertEquals(0L, finalBooking.moneySummary.remainingVnd)
        assertEquals(200_000L, finalBooking.refundSummary?.refundedVnd)
    }
}
