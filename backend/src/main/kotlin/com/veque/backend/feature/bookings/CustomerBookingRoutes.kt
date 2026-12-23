package com.veque.backend.feature.bookings

import com.veque.backend.core.auth.requireAuthSubject
import com.veque.backend.core.auth.requireIdempotencyKey
import com.veque.backend.core.operation.ApiException
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun Route.customerBookingRoutes(service: CustomerBookingService) {
    authenticate("jwt") {
        post("/bookings") {
            val authSubject = call.requireAuthSubject()
            val key = call.requireIdempotencyKey()
            val request = call.receive<CreateBookingRequest>()
            val result = withContext(Dispatchers.IO) { service.createBooking(authSubject, key, request) }
            call.respond(HttpStatusCode.Created, result)
        }

        put("/bookings/{bookingId}/revisions") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<UpdateBookingRevisionRequest>()
            val result = withContext(Dispatchers.IO) { service.updateRevision(authSubject, bookingId, key, request) }
            call.respond(HttpStatusCode.OK, result)
        }

        get("/bookings") {
            val authSubject = call.requireAuthSubject()
            val bucket = call.request.queryParameters["bucket"]
            val status = call.request.queryParameters["status"]
            val result = withContext(Dispatchers.IO) { service.listCustomerBookings(authSubject, bucket, status) }
            call.respond(HttpStatusCode.OK, result)
        }

        get("/bookings/{bookingId}") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val result = withContext(Dispatchers.IO) { service.getCustomerBookingDetail(authSubject, bookingId) }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/bookings/{bookingId}/cancel") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<CancelBookingRequest>()
            val result = withContext(Dispatchers.IO) { service.cancelBooking(authSubject, bookingId, key, request) }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/bookings/{bookingId}/quote-response") {
            throw ApiException("FEATURE_DISABLED", "Chức năng báo giá đang tạm vô hiệu hóa.", 410)
        }
    }
}
