package com.veque.backend.feature.changes

import com.veque.backend.core.auth.requireAuthSubject
import com.veque.backend.core.auth.requireIdempotencyKey
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun Route.changeRoutes(
    changeRequestService: ChangeRequestService,
    cancelResolutionService: CancelResolutionService,
    rescheduleResolutionService: RescheduleResolutionService,
    refundService: RefundService,
) {
    authenticate("jwt") {
        // Customer endpoints (U13)
        post("/bookings/{bookingId}/change-requests") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<CreateChangeRequestBody>()
            val result = withContext(Dispatchers.IO) {
                changeRequestService.createChangeRequest(authSubject, bookingId, key, request)
            }
            call.respond(HttpStatusCode.Created, result)
        }

        get("/bookings/{bookingId}/change-requests") {
            val authSubject = call.requireAuthSubject()
            val bookingId = call.parameters["bookingId"]
            val result = withContext(Dispatchers.IO) {
                changeRequestService.getBookingChangeRequests(authSubject, bookingId)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/change-requests/{changeRequestId}/proposals/{proposalId}/respond") {
            val authSubject = call.requireAuthSubject()
            val changeRequestId = call.parameters["changeRequestId"]
            val proposalId = call.parameters["proposalId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<RespondChangeProposalRequest>()
            val result = withContext(Dispatchers.IO) {
                changeRequestService.respondToProposal(authSubject, changeRequestId, proposalId, key, request)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        // Staff Change/Cancel Queue & Resolution endpoints (N09, SD13, SD14)
        get("/staff/change-requests") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.request.queryParameters["tripId"]
            val status = call.request.queryParameters["status"]
            val kind = call.request.queryParameters["kind"]
            val result = withContext(Dispatchers.IO) {
                changeRequestService.listStaffChangeRequests(authSubject, tripId, status, kind)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        get("/staff/change-requests/{changeRequestId}") {
            val authSubject = call.requireAuthSubject()
            val changeRequestId = call.parameters["changeRequestId"]
            val result = withContext(Dispatchers.IO) {
                changeRequestService.getStaffChangeRequestDetail(authSubject, changeRequestId)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/change-requests/{changeRequestId}/proposals") {
            val authSubject = call.requireAuthSubject()
            val changeRequestId = call.parameters["changeRequestId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<CreateChangeProposalRequest>()
            val result = withContext(Dispatchers.IO) {
                changeRequestService.createProposal(authSubject, changeRequestId, key, request)
            }
            call.respond(HttpStatusCode.Created, result)
        }

        post("/staff/change-requests/{changeRequestId}/reject") {
            val authSubject = call.requireAuthSubject()
            val changeRequestId = call.parameters["changeRequestId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<RejectChangeRequestBody>()
            val result = withContext(Dispatchers.IO) {
                changeRequestService.rejectChangeRequest(authSubject, changeRequestId, key, request)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/change-requests/{changeRequestId}/resolve-cancel") {
            val authSubject = call.requireAuthSubject()
            val changeRequestId = call.parameters["changeRequestId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<ResolveCancelRequest>()
            val result = withContext(Dispatchers.IO) {
                cancelResolutionService.resolveCancel(authSubject, changeRequestId, key, request)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/change-requests/{changeRequestId}/resolve-reschedule") {
            val authSubject = call.requireAuthSubject()
            val changeRequestId = call.parameters["changeRequestId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<ResolveRescheduleRequest>()
            val result = withContext(Dispatchers.IO) {
                rescheduleResolutionService.resolveReschedule(authSubject, changeRequestId, key, request)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        // Staff Manual Refund endpoints (N10, SD15)
        get("/staff/refund-obligations") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.request.queryParameters["tripId"]
            val status = call.request.queryParameters["status"]
            val result = withContext(Dispatchers.IO) {
                refundService.listRefundObligations(authSubject, tripId, status)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/refund-obligations/{obligationId}/payments") {
            val authSubject = call.requireAuthSubject()
            val obligationId = call.parameters["obligationId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<RecordRefundPaymentRequest>()
            val result = withContext(Dispatchers.IO) {
                refundService.recordRefundPayment(authSubject, obligationId, key, request)
            }
            call.respond(HttpStatusCode.Created, result)
        }
    }
}
