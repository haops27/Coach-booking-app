package com.veque.backend.feature.payments

import com.veque.backend.core.auth.requireAuthSubject
import com.veque.backend.core.auth.requireIdempotencyKey
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun Route.paymentRoutes(service: PaymentService) {
    authenticate("jwt") {
        // Customer endpoints (U11, U12)
        get("/bookings/{bookingId}/payments") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val result = withContext(Dispatchers.IO) { service.getCustomerBookingPayments(authSubject, bookingId) }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/bookings/{bookingId}/payment-claims") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<CreatePaymentClaimRequest>()
            val result = withContext(Dispatchers.IO) { service.createPaymentClaim(authSubject, bookingId, key, request) }
            call.respond(HttpStatusCode.Created, result)
        }

        // Staff finance endpoints (N05)
        get("/staff/payment-claims") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.request.queryParameters["tripId"]
            val status = call.request.queryParameters["status"]
            val bookingId = call.request.queryParameters["bookingId"]
            val result = withContext(Dispatchers.IO) { service.listStaffPaymentClaims(authSubject, tripId, status, bookingId) }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/bookings/{bookingId}/receipts") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<RecordPaymentReceiptRequest>()
            val result = withContext(Dispatchers.IO) { service.recordPaymentReceipt(authSubject, bookingId, key, request) }
            call.respond(HttpStatusCode.Created, result)
        }

        patch("/staff/payment-claims/{claimId}") {
            val authSubject = call.requireAuthSubject()
            val claimId = call.parameters["claimId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<ReviewPaymentClaimRequest>()
            val result = withContext(Dispatchers.IO) { service.reviewPaymentClaim(authSubject, claimId, key, request) }
            call.respond(HttpStatusCode.OK, result)
        }
    }
}
