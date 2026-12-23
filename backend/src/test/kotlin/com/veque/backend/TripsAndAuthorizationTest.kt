package com.veque.backend

import com.veque.backend.core.auth.JwtIssuer
import com.veque.backend.core.auth.SecurityConfig
import com.veque.backend.core.db.TransactionRunner
import com.veque.backend.core.db.database
import com.veque.backend.core.db.migrate
import com.veque.backend.core.operation.ApiException
import com.veque.backend.feature.trips.LocationsResponse
import com.veque.backend.feature.trips.PublicTripDetailDto
import com.veque.backend.feature.trips.PublicTripsResponse
import com.veque.backend.feature.trips.StaffTripDetailDto
import com.veque.backend.feature.trips.StaffTripsResponse
import com.veque.backend.feature.trips.TripValidation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TripValidationUnitTest {
    private val fixedClock = Clock.fixed(Instant.parse("2026-12-20T05:00:00Z"), ZoneOffset.UTC)
    private val id1 = "30000000-0000-0000-0000-000000000001"
    private val id2 = "30000000-0000-0000-0000-000000000002"

    @Test
    fun rejectsPastDateAndSameOriginDestination() {
        val pastErr = assertFailsWith<ApiException> {
            TripValidation.validateSearchParams(id1, id2, "2026-12-19", fixedClock)
        }
        assertEquals(422, pastErr.status)
        assertTrue(pastErr.fieldErrors.containsKey("date"))

        val sameErr = assertFailsWith<ApiException> {
            TripValidation.validateSearchParams(id1, id1, "2026-12-20", fixedClock)
        }
        assertEquals(422, sameErr.status)
        assertTrue(sameErr.fieldErrors.containsKey("destinationId"))
    }

    @Test
    fun validatesOptionalStaffStatusFilter() {
        assertEquals(null, TripValidation.validateOptionalStatus(null))
        assertEquals("OPEN", TripValidation.validateOptionalStatus("open"))
        assertEquals(422, assertFailsWith<ApiException> { TripValidation.validateOptionalStatus("FULL") }.status)
        assertEquals(422, assertFailsWith<ApiException> { TripValidation.validateOptionalStatus("INVALID") }.status)

        assertEquals(null, TripValidation.validateStaffTripFilter(null))
        assertEquals("OPEN", TripValidation.validateStaffTripFilter("open"))
        assertEquals("FULL", TripValidation.validateStaffTripFilter("full"))
        assertEquals(422, assertFailsWith<ApiException> { TripValidation.validateStaffTripFilter("INVALID") }.status)
    }
}

@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = ".+")
class TripsAndAuthorizationTest {
    private val security = SecurityConfig("trips-integration-secret-at-least-32-bytes", "veque", "veque-android")
    private val json = Json { ignoreUnknownKeys = true }
    private val originId = "30000000-0000-0000-0000-000000000001"
    private val destinationId = "30000000-0000-0000-0000-000000000002"
    private val trip1Id = "50000000-0000-0000-0000-000000000001"
    private val trip2Id = "50000000-0000-0000-0000-000000000002"
    private val trip3Id = "50000000-0000-0000-0000-000000000003"
    private val trip4Id = "50000000-0000-0000-0000-000000000004"

    private fun source() = database(
        requiredEnv("TEST_DB_URL"),
        System.getenv("TEST_DB_USER") ?: "veque",
        System.getenv("TEST_DB_PASSWORD") ?: "",
    )

    private fun seedDemo(db: javax.sql.DataSource) {
        migrate(db)
        TransactionRunner(db).run { c ->
            c.createStatement().use { it.execute(checkNotNull(javaClass.getResource("/seed_demo.sql")).readText()) }
        }
    }

    @Test
    fun publicLocationsSearchAndDetailWorkWithoutAuth() = testApplication {
        val db = source()
        seedDemo(db)
        application { module(db, security) }
        try {
            val locRes = client.get("/locations")
            assertEquals(HttpStatusCode.OK, locRes.status)
            val locations = json.decodeFromString<LocationsResponse>(locRes.bodyAsText())
            assertTrue(locations.items.any { it.id == originId })
            assertTrue(locations.items.any { it.id == destinationId })

            // DEMO-TRIP-1 on 2027-02-02 (40 remaining)
            val trip1Res = client.get("/trips?originId=$originId&destinationId=$destinationId&date=2027-02-02")
            assertEquals(HttpStatusCode.OK, trip1Res.status)
            val trip1List = json.decodeFromString<PublicTripsResponse>(trip1Res.bodyAsText())
            assertEquals(listOf("DEMO-TRIP-1"), trip1List.items.map { it.code })
            assertEquals(40, trip1List.items.first().availableSeats)

            // DEMO-TRIP-3 on 2027-02-04 (Cần Thơ -> Nha Trang, 1 remaining)
            val trip3Res = client.get("/trips?originId=30000000-0000-0000-0000-000000000005&destinationId=30000000-0000-0000-0000-000000000006&date=2027-02-04")
            assertEquals(HttpStatusCode.OK, trip3Res.status)
            val trip3List = json.decodeFromString<PublicTripsResponse>(trip3Res.bodyAsText())
            assertEquals(listOf("DEMO-TRIP-3"), trip3List.items.map { it.code })
            assertEquals(1, trip3List.items.first().availableSeats)

            // DEMO-TRIP-4 on 2027-02-05 (Đà Lạt -> Huế, 0 remaining)
            val trip4Res = client.get("/trips?originId=30000000-0000-0000-0000-000000000007&destinationId=30000000-0000-0000-0000-000000000008&date=2027-02-05")
            assertEquals(HttpStatusCode.OK, trip4Res.status)
            val trip4List = json.decodeFromString<PublicTripsResponse>(trip4Res.bodyAsText())
            assertEquals(listOf("DEMO-TRIP-4"), trip4List.items.map { it.code })
            assertEquals(0, trip4List.items.first().availableSeats)

            // Empty date returns 200 [] without changing date.
            val emptyRes = client.get("/trips?originId=$originId&destinationId=$destinationId&date=2027-03-01")
            assertEquals(HttpStatusCode.OK, emptyRes.status)
            assertTrue(json.decodeFromString<PublicTripsResponse>(emptyRes.bodyAsText()).items.isEmpty())

            // Past date rejected with 422.
            val pastRes = client.get("/trips?originId=$originId&destinationId=$destinationId&date=2020-01-01")
            assertEquals(HttpStatusCode.UnprocessableEntity, pastRes.status)
            assertTrue(pastRes.bodyAsText().contains("VALIDATION_ERROR"))

            // Trip detail has ordered stops and no customer booking data.
            val detailRes = client.get("/trips/$trip3Id")
            assertEquals(HttpStatusCode.OK, detailRes.status)
            val detailBody = detailRes.bodyAsText()
            val detail = json.decodeFromString<PublicTripDetailDto>(detailBody)
            assertEquals(listOf(1, 2), detail.stops.map { it.sequenceNo })
            assertFalse(detailBody.contains("DEMO-BOOKING"))
            assertFalse(detailBody.contains("DEMO-CONFIRM"))

            // DRAFT trip is hidden from public detail.
            val draftId = UUID.randomUUID()
            TransactionRunner(db).run { c ->
                c.prepareStatement(
                    """
                    INSERT INTO trips(id, operator_id, route_id, code, departure_at, sellable_capacity, base_fare_vnd, status)
                    VALUES (?, '20000000-0000-0000-0000-000000000001', '40000000-0000-0000-0000-000000000001', ?, '2027-02-02 10:00:00+07', 20, 120000, 'DRAFT')
                    """.trimIndent()
                ).use {
                    it.setObject(1, draftId)
                    it.setString(2, "DRAFT-${draftId.toString().take(8)}")
                    it.executeUpdate()
                }
            }
            assertEquals(HttpStatusCode.NotFound, client.get("/trips/$draftId").status)
        } finally {
            db.close()
        }
    }

    @Test
    fun staffTripsEnforceScopeAndImmediateRevocation() = testApplication {
        val db = source()
        seedDemo(db)
        application { module(db, security) }
        try {
            val issuer = JwtIssuer(security)
            val customerToken = issuer.issue(UUID.fromString("10000000-0000-0000-0000-000000000001"), "demo-customer-1").accessToken
            val staff1Token = issuer.issue(UUID.fromString("10000000-0000-0000-0000-000000000003"), "demo-staff-1").accessToken
            val staff2Token = issuer.issue(UUID.fromString("10000000-0000-0000-0000-000000000004"), "demo-staff-2").accessToken

            // Unauthenticated -> 401; Customer -> 403.
            assertEquals(HttpStatusCode.Unauthorized, client.get("/staff/trips").status)
            assertEquals(
                HttpStatusCode.Forbidden,
                client.get("/staff/trips") { header(HttpHeaders.Authorization, "Bearer $customerToken") }.status,
            )

            // staff1 (Operator A, ALL_TRIPS) sees DEMO-TRIP-1, 3, 4; NOT trip2 (Operator B).
            val staff1Res = client.get("/staff/trips") { header(HttpHeaders.Authorization, "Bearer $staff1Token") }
            assertEquals(HttpStatusCode.OK, staff1Res.status)
            val staff1Codes = json.decodeFromString<StaffTripsResponse>(staff1Res.bodyAsText()).items.map { it.code }.toSet()
            assertTrue(setOf("DEMO-TRIP-1", "DEMO-TRIP-3", "DEMO-TRIP-4").all { it in staff1Codes })
            assertFalse("DEMO-TRIP-2" in staff1Codes)

            // staff1 cannot read Operator B's trip2 detail.
            assertEquals(
                HttpStatusCode.Forbidden,
                client.get("/staff/trips/$trip2Id") { header(HttpHeaders.Authorization, "Bearer $staff1Token") }.status,
            )

            // staff2 (Operator B, ASSIGNED_TRIPS) sees ONLY DEMO-TRIP-2.
            val staff2Res = client.get("/staff/trips") { header(HttpHeaders.Authorization, "Bearer $staff2Token") }
            assertEquals(HttpStatusCode.OK, staff2Res.status)
            val staff2Items = json.decodeFromString<StaffTripsResponse>(staff2Res.bodyAsText()).items
            assertEquals(listOf("DEMO-TRIP-2"), staff2Items.map { it.code })
            assertEquals("ASSIGNED_TRIPS", staff2Items.first().accessScope)

            // staff2 can read assigned trip2 detail and sees exact 7 flags.
            val detail2Res = client.get("/staff/trips/$trip2Id") { header(HttpHeaders.Authorization, "Bearer $staff2Token") }
            assertEquals(HttpStatusCode.OK, detail2Res.status)
            val detail2 = json.decodeFromString<StaffTripDetailDto>(detail2Res.bodyAsText())
            assertTrue(detail2.myPermissions.canReview)
            assertTrue(detail2.myPermissions.canConfirmSeats)
            assertTrue(detail2.myPermissions.canUpdateTrip)
            assertFalse(detail2.myPermissions.canManageTrips)
            assertFalse(detail2.myPermissions.canReceiveMoney)

            // staff2 cannot read trip1 belonging to Operator A.
            assertEquals(
                HttpStatusCode.Forbidden,
                client.get("/staff/trips/$trip1Id") { header(HttpHeaders.Authorization, "Bearer $staff2Token") }.status,
            )

            // Invalid status query -> 422.
            assertEquals(
                HttpStatusCode.UnprocessableEntity,
                client.get("/staff/trips?status=INVALID") { header(HttpHeaders.Authorization, "Bearer $staff1Token") }.status,
            )

            // Revoked staff loses access immediately even with an unexpired JWT.
            val tempUser = UUID.randomUUID()
            val tempStaff = UUID.randomUUID()
            TransactionRunner(db).run { c ->
                c.prepareStatement("INSERT INTO users(id,auth_subject,email_normalized,display_name,phone) VALUES (?,?,?,'Revoke Test','0908888888')").use {
                    it.setObject(1, tempUser); it.setString(2, tempUser.toString()); it.setString(3, "$tempUser@example.test"); it.executeUpdate()
                }
                c.prepareStatement("INSERT INTO operator_staff(id,operator_id,user_id,scope,can_review) VALUES (?,'20000000-0000-0000-0000-000000000001',?,'ALL_TRIPS',true)").use {
                    it.setObject(1, tempStaff); it.setObject(2, tempUser); it.executeUpdate()
                }
            }
            val tempToken = issuer.issue(tempUser, tempUser.toString()).accessToken
            assertEquals(
                HttpStatusCode.OK,
                client.get("/staff/trips") { header(HttpHeaders.Authorization, "Bearer $tempToken") }.status,
            )
            TransactionRunner(db).run { c ->
                c.prepareStatement("UPDATE operator_staff SET status='REVOKED' WHERE id=?").use {
                    it.setObject(1, tempStaff); it.executeUpdate()
                }
            }
            assertEquals(
                HttpStatusCode.Forbidden,
                client.get("/staff/trips") { header(HttpHeaders.Authorization, "Bearer $tempToken") }.status,
            )
        } finally {
            db.close()
        }
    }
}
