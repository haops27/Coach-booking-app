package com.veque.backend.feature.trips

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

fun Route.publicTripRoutes(publicTripService: PublicTripService) {
    get("/locations") {
        val result = withContext(Dispatchers.IO) { publicTripService.getLocations() }
        call.respond(HttpStatusCode.OK, result)
    }

    get("/trips") {
        val originId = call.request.queryParameters["originId"]
        val destinationId = call.request.queryParameters["destinationId"]
        val date = call.request.queryParameters["date"]
        val result = withContext(Dispatchers.IO) {
            publicTripService.searchTrips(originId, destinationId, date)
        }
        call.respond(HttpStatusCode.OK, result)
    }

    get("/trips/{tripId}") {
        val tripId = call.parameters["tripId"]
        val result = withContext(Dispatchers.IO) { publicTripService.getTripDetail(tripId) }
        call.respond(HttpStatusCode.OK, result)
    }
}

fun Route.staffTripRoutes(
    staffTripService: StaffTripService,
    managementService: StaffTripManagementService,
    tripCancelService: TripCancelService,
) {
    authenticate("jwt") {
        get("/staff/routes") {
            val authSubject = call.requireAuthSubject()
            val result = withContext(Dispatchers.IO) { managementService.getCreationMetadata(authSubject) }
            call.respond(HttpStatusCode.OK, result)
        }

        get("/staff/trips") {
            val authSubject = call.requireAuthSubject()
            val status = call.request.queryParameters["status"]
            val result = withContext(Dispatchers.IO) {
                staffTripService.listTrips(authSubject, status)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/trips") {
            val authSubject = call.requireAuthSubject()
            val key = call.requireIdempotencyKey()
            val request = call.receive<CreateStaffTripRequest>()
            val result = withContext(Dispatchers.IO) { managementService.createTrip(authSubject, key, request) }
            call.respond(HttpStatusCode.Created, result)
        }

        get("/staff/trips/{tripId}") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.parameters["tripId"]
            val result = withContext(Dispatchers.IO) {
                staffTripService.getTripDetail(authSubject, tripId)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        patch("/staff/trips/{tripId}") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.parameters["tripId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<UpdateStaffTripRequest>()
            val result = withContext(Dispatchers.IO) { managementService.updateTrip(authSubject, tripId, key, request) }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/trips/{tripId}/policies") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.parameters["tripId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<PublishTripPolicyRequest>()
            val result = withContext(Dispatchers.IO) { managementService.publishPolicy(authSubject, tripId, key, request) }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/trips/{tripId}/status") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.parameters["tripId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<ChangeTripStatusRequest>()
            val result = withContext(Dispatchers.IO) { managementService.changeTripStatus(authSubject, tripId, key, request) }
            call.respond(HttpStatusCode.OK, result)
        }

        post("/staff/trips/{tripId}/cancel") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.parameters["tripId"]
            val key = call.requireIdempotencyKey()
            val request = call.receive<CancelTripRequest>()
            val result = withContext(Dispatchers.IO) { tripCancelService.cancelTrip(authSubject, tripId, key, request) }
            call.respond(HttpStatusCode.OK, result)
        }
    }
}
