package com.veque.backend.feature.auth

import com.veque.backend.core.auth.requireAuthSubject
import com.veque.backend.core.auth.requireIdempotencyKey
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun Route.authRoutes(
    authService: AuthService,
    profileService: ProfileService,
) {
    post("/auth/register") {
        val request = call.receive<RegisterRequest>()
        val created = withContext(Dispatchers.IO) { authService.register(request) }
        call.respond(HttpStatusCode.Created, created)
    }

    rateLimit(RateLimitName("login")) {
        post("/auth/login") {
            val request = call.receive<LoginRequest>()
            val result = withContext(Dispatchers.IO) { authService.login(request) }
            call.respond(HttpStatusCode.OK, result)
        }
    }

    // Stateless JWT in Phase 1; clients always clear RAM token and private cache locally (SD03).
    post("/auth/logout") {
        call.respond(HttpStatusCode.NoContent)
    }

    authenticate("jwt") {
        get("/me") {
            val authSubject = call.requireAuthSubject()
            val profile = withContext(Dispatchers.IO) { profileService.getProfile(authSubject) }
            call.respond(HttpStatusCode.OK, profile)
        }

        patch("/me") {
            val authSubject = call.requireAuthSubject()
            val idempotencyKey = call.requireIdempotencyKey()
            val request = call.receive<UpdateProfileRequest>()
            val updated = withContext(Dispatchers.IO) {
                profileService.updateProfile(authSubject, idempotencyKey, request)
            }
            call.respond(HttpStatusCode.OK, updated)
        }
    }
}
