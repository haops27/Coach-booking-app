package com.veque.backend.core.operation

import com.veque.backend.core.auth.requireAuthSubject
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun Route.operationRoutes(lookupService: OperationLookupService) {
    authenticate("jwt") {
        get("/operations/{type}/{key}") {
            val authSubject = call.requireAuthSubject()
            val type = call.parameters["type"]
            val key = call.parameters["key"]
            val result = withContext(Dispatchers.IO) { lookupService.lookup(authSubject, type, key) }
            call.respond(HttpStatusCode.OK, result)
        }
    }
}
