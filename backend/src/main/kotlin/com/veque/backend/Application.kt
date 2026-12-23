package com.veque.backend

import com.veque.backend.core.db.*
import com.veque.backend.core.operation.ApiException
import com.veque.backend.core.auth.AuthorizationPolicy
import com.veque.backend.core.auth.JwtIssuer
import com.veque.backend.core.auth.SecurityConfig
import com.veque.backend.core.operation.OperationLookupService
import com.veque.backend.core.operation.OperationService
import com.veque.backend.core.operation.operationRoutes
import com.veque.backend.feature.auth.AuthService
import com.veque.backend.feature.auth.ProfileService
import com.veque.backend.feature.auth.authRoutes
import com.veque.backend.feature.bookings.CustomerBookingService
import com.veque.backend.feature.bookings.customerBookingRoutes
import com.veque.backend.feature.changes.CancelResolutionService
import com.veque.backend.feature.changes.ChangeRequestService
import com.veque.backend.feature.changes.RefundService
import com.veque.backend.feature.changes.RescheduleResolutionService
import com.veque.backend.feature.changes.changeRoutes
import com.veque.backend.feature.payments.PaymentService
import com.veque.backend.feature.payments.paymentRoutes
import com.veque.backend.feature.staffreview.SeatConfirmationService
import com.veque.backend.feature.staffreview.StaffReviewService
import com.veque.backend.feature.staffreview.staffReviewRoutes
import com.veque.backend.feature.trips.PublicTripService
import com.veque.backend.feature.trips.StaffTripManagementService
import com.veque.backend.feature.trips.StaffTripService
import com.veque.backend.feature.trips.TripCancelService
import com.veque.backend.feature.trips.publicTripRoutes
import com.veque.backend.feature.trips.staffTripRoutes

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.net.URI
import java.time.Clock
import javax.sql.DataSource
import kotlin.time.Duration.Companion.minutes

@Serializable data class ErrorResponse(val code: String, val message: String, val fieldErrors: Map<String,String> = emptyMap())
@Serializable data class HealthResponse(val status: String = "ok", val database: String = "up")
fun requiredEnv(name: String) = requireNotNull(System.getenv(name)?.takeIf { it.isNotBlank() }) { "$name is required" }
fun main() {
    val security = SecurityConfig(requiredEnv("JWT_SECRET"), System.getenv("JWT_ISSUER") ?: "veque",
        System.getenv("JWT_AUDIENCE") ?: "veque-android", System.getenv("CORS_ORIGINS")?.split(',')?.map(String::trim)?.filter(String::isNotEmpty) ?: emptyList())
    val source = database(requiredEnv("DB_URL"),requiredEnv("DB_USER"),System.getenv("DB_PASSWORD") ?: "")
    try {
        migrate(source)
        embeddedServer(Netty, port = System.getenv("PORT")?.toInt() ?: 8080, host = "0.0.0.0") {
            module(source,security)
            monitor.subscribe(ApplicationStopped) { source.close() }
        }.start(wait = true)
    } finally { source.close() }
}
fun Application.module(source: DataSource, security: SecurityConfig, clock: Clock = Clock.systemUTC()) {
    val transactions = TransactionRunner(source)
    val operations = OperationService(transactions)
    val authorizationPolicy = AuthorizationPolicy()
    val jwtIssuer = JwtIssuer(security = security, clock = clock)
    val authService = AuthService(transactions = transactions, jwtIssuer = jwtIssuer, authorizationPolicy = authorizationPolicy, clock = clock)
    val profileService = ProfileService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy)
    val publicTripService = PublicTripService(transactions = transactions, clock = clock)
    val staffTripService = StaffTripService(transactions = transactions, authorizationPolicy = authorizationPolicy, clock = clock)
    val staffTripManagementService = StaffTripManagementService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)
    val tripCancelService = TripCancelService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)
    val operationLookupService = OperationLookupService(transactions = transactions, authorizationPolicy = authorizationPolicy)
    val customerBookingService = CustomerBookingService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)
    val staffReviewService = StaffReviewService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)
    val seatConfirmationService = SeatConfirmationService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)
    val paymentService = PaymentService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)
    val changeRequestService = ChangeRequestService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)
    val cancelResolutionService = CancelResolutionService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)
    val rescheduleResolutionService = RescheduleResolutionService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)
    val refundService = RefundService(transactions = transactions, operations = operations, authorizationPolicy = authorizationPolicy, clock = clock)

    install(ContentNegotiation) { json(kotlinx.serialization.json.Json { encodeDefaults = true; ignoreUnknownKeys = true }) }
    install(StatusPages) {
        exception<ApiException> { call,error -> call.respond(HttpStatusCode.fromValue(error.status),ErrorResponse(error.code,error.message,error.fieldErrors)) }
        exception<BadRequestException> { call,_ -> call.respond(HttpStatusCode.BadRequest,ErrorResponse("VALIDATION_ERROR","Vui lòng kiểm tra thông tin đã nhập.")) }
        exception<Throwable> { call,error ->
            if (error is CancellationException) throw error
            call.respond(HttpStatusCode.InternalServerError,ErrorResponse("SERVER_FAILURE","Không thể xử lý yêu cầu lúc này."))
        }
        status(HttpStatusCode.NotFound) { call,status -> call.respond(status,ErrorResponse("NOT_FOUND","Không tìm thấy nội dung yêu cầu.")) }
        status(HttpStatusCode.TooManyRequests) { call,status -> call.respond(status,ErrorResponse("RATE_LIMITED","Vui lòng thử lại sau.")) }
    }
    // Deliberately fixed format: no URI, query, headers, bodies or exception details.
    install(CallLogging) { format { call -> "HTTP response status=${call.response.status()?.value ?: 0}" } }
    install(Authentication) {
        jwt("jwt") {
            realm = "veque"
            verifier(JWT.require(Algorithm.HMAC256(security.secret)).withIssuer(security.issuer).withAudience(security.audience).build())
            validate { credential -> credential.payload.subject?.takeIf { it.isNotBlank() && credential.payload.expiresAt != null }?.let { JWTPrincipal(credential.payload) } }
            challenge { _,_ -> call.respond(HttpStatusCode.Unauthorized,ErrorResponse("UNAUTHORIZED","Vui lòng đăng nhập.")) }
        }
    }
    install(CORS) {
        security.origins.forEach { origin ->
            val uri = URI(origin)
            require(uri.scheme in listOf("http","https") && uri.host != null && uri.userInfo == null && uri.rawQuery == null && uri.fragment == null && uri.path.isNullOrEmpty()) { "CORS_ORIGINS must be exact HTTP origins" }
            allowHost(uri.rawAuthority, schemes = listOf(uri.scheme))
        }
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Put)
        allowHeader(HttpHeaders.Authorization); allowHeader(HttpHeaders.ContentType); allowHeader("Idempotency-Key")
    }
    install(RateLimit) {
        register(RateLimitName("login")) {
            requestKey { call -> call.request.origin.remoteHost }
            rateLimiter(limit = 5, refillPeriod = 1.minutes)
        }
        register(RateLimitName("group-invite")) {
            requestKey { call -> call.principal<JWTPrincipal>()?.payload?.subject ?: call.request.origin.remoteHost }
            rateLimiter(limit = 10, refillPeriod = 1.minutes)
        }
    }
    routing {
        get("/health") {
            val healthy = withContext(Dispatchers.IO) {
                try { source.connection.use { it.isValid(2) } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { false }
            }
            if (healthy) call.respond(HealthResponse())
            else call.respond(HttpStatusCode.ServiceUnavailable,ErrorResponse("SERVICE_UNAVAILABLE","Dịch vụ tạm thời không khả dụng."))
        }
        authRoutes(authService, profileService)
        publicTripRoutes(publicTripService)
        staffTripRoutes(staffTripService, staffTripManagementService, tripCancelService)
        operationRoutes(operationLookupService)
        customerBookingRoutes(customerBookingService)
        staffReviewRoutes(staffReviewService, seatConfirmationService)
        // Payment & manual refund flows are temporarily disabled in the direct booking workflow.
        // paymentRoutes(paymentService)
        changeRoutes(changeRequestService, cancelResolutionService, rescheduleResolutionService, refundService)
    }
}
