package com.veque.backend.feature.staffreview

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun Route.staffReviewRoutes(
    service: StaffReviewService,
    seatConfirmationService: SeatConfirmationService,
) {
    authenticate("jwt") {
        get("/staff/bookings") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.request.queryParameters["tripId"]
            val status = call.request.queryParameters["status"]
            val q = call.request.queryParameters["q"]
            val result = withContext(Dispatchers.IO) { service.listBookings(authSubject, tripId, status, q) }
            call.respond(HttpStatusCode.OK, result)
        }

        get("/staff/bookings/{bookingId}") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val result = withContext(Dispatchers.IO) { service.getBookingDetail(authSubject, bookingId) }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/bookings/{bookingId}/decision") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<BookingDecisionRequest>()
            val result = withContext(Dispatchers.IO) { seatConfirmationService.decideBooking(authSubject, bookingId, key, request) }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/bookings/{bookingId}/quotes") {
            throw ApiException("FEATURE_DISABLED", "Chức năng báo giá phụ thu đang tạm vô hiệu hóa.", 410)
        }

        post("/staff/bookings/{bookingId}/reviews") {
            throw ApiException("FEATURE_DISABLED", "Vui lòng sử dụng thao tác Chấp nhận / Từ chối trực tiếp.", 410)
        }

        post("/staff/bookings/{bookingId}/confirm") {
            throw ApiException("FEATURE_DISABLED", "Vui lòng sử dụng thao tác Chấp nhận trực tiếp.", 410)
        }
    }
}
