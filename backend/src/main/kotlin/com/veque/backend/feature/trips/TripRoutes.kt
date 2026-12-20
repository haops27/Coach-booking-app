package com.veque.backend.feature.trips

import com.veque.backend.core.auth.requireAuthSubject
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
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

fun Route.staffTripRoutes(staffTripService: StaffTripService) {
    authenticate("jwt") {
        get("/staff/trips") {
            val authSubject = call.requireAuthSubject()
            val status = call.request.queryParameters["status"]
            val result = withContext(Dispatchers.IO) {
                staffTripService.listTrips(authSubject, status)
            }
            call.respond(HttpStatusCode.OK, result)
        }

        get("/staff/trips/{tripId}") {
            val authSubject = call.requireAuthSubject()
            val tripId = call.parameters["tripId"]
            val result = withContext(Dispatchers.IO) {
                staffTripService.getTripDetail(authSubject, tripId)
            }
            call.respond(HttpStatusCode.OK, result)
        }
    }
}
