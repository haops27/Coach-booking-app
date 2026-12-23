package com.veque.android.feature.staff_trips

import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.operation.OperationOutcome
import com.veque.android.core.operation.SendState
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.booking.PendingOperationMatcher
import com.veque.android.feature.trips.LocationDto
import com.veque.android.feature.trips.TripOperatorDto
import com.veque.android.feature.trips.TripPolicyDto
import com.veque.android.feature.trips.TripStopDto
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * In-memory fake StaffTripManagementGateway + StaffTripGateway strictly for unit tests in src/test/.
 */
class FakeStaffTripManagementGateway : StaffTripManagementGateway, StaffTripGateway {
    val pendingOperations: MutableList<PendingOperationEntity> = mutableListOf()
    val reconciledKeys: MutableList<String> = mutableListOf()
    val createdRequests: MutableList<CreateStaffTripRequest> = mutableListOf()
    val updatedRequests: MutableList<Pair<String, UpdateStaffTripRequest>> = mutableListOf()
    val publishedPolicyRequests: MutableList<Pair<String, PublishTripPolicyRequest>> = mutableListOf()
    val statusChangeRequests: MutableList<Pair<String, ChangeTripStatusRequest>> = mutableListOf()
    val cancelTripRequests: MutableList<Pair<String, CancelTripRequest>> = mutableListOf()
    val reconciledCancelKeys: MutableList<String> = mutableListOf()

    var metadataProvider: suspend () -> ApiResult<StaffRoutesMetadataResponse> = {
        ApiResult.Success(defaultMetadata())
    }
    var tripDetailProvider: suspend (String) -> ApiResult<StaffTripDetailDto> = { id ->
        ApiResult.Success(defaultTripDetail(tripId = id))
    }
    var listTripsProvider: suspend (String?) -> ApiResult<StaffTripsResponse> = {
        ApiResult.Success(StaffTripsResponse(fetchedAt = "2026-12-23T08:00:00Z", items = emptyList()))
    }
    var createHandler: suspend (CreateStaffTripRequest) -> OperationOutcome<StaffTripDetailDto> = { req ->
        OperationOutcome.Succeeded(
            defaultTripDetail(
                tripId = "new-trip-1",
                code = req.code,
                status = if (req.publishImmediately) "OPEN" else "DRAFT",
                sellableCapacity = req.sellableCapacity,
                confirmedSeats = 0,
                baseFareVnd = req.baseFareVnd,
            ),
            "create-key-1",
        )
    }
    var updateHandler: suspend (String, UpdateStaffTripRequest) -> OperationOutcome<StaffTripDetailDto> = { id, req ->
        OperationOutcome.Succeeded(
            defaultTripDetail(
                tripId = id,
                rowVersion = req.expectedRowVersion + 1,
                sellableCapacity = req.sellableCapacity ?: 36,
                baseFareVnd = req.baseFareVnd ?: 650_000L,
            ),
            "update-key-1",
        )
    }
    var publishPolicyHandler: suspend (String, PublishTripPolicyRequest) -> OperationOutcome<StaffTripDetailDto> = { id, req ->
        OperationOutcome.Succeeded(
            defaultTripDetail(
                tripId = id,
                rowVersion = req.expectedRowVersion + 1,
                policyVersionNo = 2,
            ),
            "policy-key-1",
        )
    }
    var changeStatusHandler: suspend (String, ChangeTripStatusRequest) -> OperationOutcome<StaffTripDetailDto> = { id, req ->
        OperationOutcome.Succeeded(
            defaultTripDetail(
                tripId = id,
                status = req.targetStatus,
                rowVersion = req.expectedRowVersion + 1,
            ),
            "status-key-1",
        )
    }
    var reconcileHandler: suspend (PendingOperationEntity) -> OperationOutcome<StaffTripDetailDto?> = { pending ->
        pendingOperations.removeAll { it.clientKey == pending.clientKey }
        OperationOutcome.Succeeded(defaultTripDetail(tripId = "reconciled-trip-1"), pending.clientKey)
    }
    var cancelTripHandler: suspend (String, CancelTripRequest) -> OperationOutcome<CancelTripResponse> = { id, req ->
        OperationOutcome.Succeeded(
            CancelTripResponse(
                tripId = id,
                tripCode = "DEMO-TRIP-1",
                status = "CANCELLED",
                rowVersion = req.expectedRowVersion + 1,
                affectedBookingCount = 3,
                releasedSeatCount = 6,
                createdOperatorCancelCount = 3,
                createdRefundObligationCount = 2,
                totalAuthorizedRefundVnd = 800_000L,
                cancelledAt = "2026-12-23T12:05:00Z",
            ),
            "cancel-key-1",
        )
    }
    var reconcileCancelHandler: suspend (PendingOperationEntity) -> OperationOutcome<CancelTripResponse?> = { pending ->
        pendingOperations.removeAll { it.clientKey == pending.clientKey }
        OperationOutcome.Succeeded(
            CancelTripResponse(
                tripId = "trip-1",
                tripCode = "DEMO-TRIP-1",
                status = "CANCELLED",
                rowVersion = 2,
                affectedBookingCount = 2,
                releasedSeatCount = 4,
                createdOperatorCancelCount = 2,
                createdRefundObligationCount = 1,
                totalAuthorizedRefundVnd = 300_000L,
                cancelledAt = "2026-12-23T12:05:00Z",
            ),
            pending.clientKey,
        )
    }

    fun seedUnknownOperation(clientKey: String, operationType: String, tripId: String? = null) {
        pendingOperations.add(
            PendingOperationEntity(
                ownerAuthSubject = "demo-staff-1",
                clientKey = clientKey,
                operationType = operationType,
                payloadHash = "hash-$clientKey",
                payloadJson = if (tripId != null) PendingOperationMatcher.tripPayloadJson(tripId) else "{}",
                sendState = SendState.UNKNOWN.name,
                lastAttemptAt = 1_797_953_400_000L,
            ),
        )
    }

    override suspend fun listPendingOperations(): List<PendingOperationEntity> = pendingOperations.toList()

    override suspend fun reconcilePendingOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<StaffTripDetailDto?> {
        reconciledKeys.add(pending.clientKey)
        return reconcileHandler(pending)
    }

    override suspend fun getTripCreationMetadata(): ApiResult<StaffRoutesMetadataResponse> = metadataProvider()

    override suspend fun createTrip(request: CreateStaffTripRequest): OperationOutcome<StaffTripDetailDto> {
        createdRequests.add(request)
        return createHandler(request)
    }

    override suspend fun updateTrip(
        tripId: String,
        request: UpdateStaffTripRequest,
    ): OperationOutcome<StaffTripDetailDto> {
        updatedRequests.add(tripId to request)
        return updateHandler(tripId, request)
    }

    override suspend fun publishPolicy(
        tripId: String,
        request: PublishTripPolicyRequest,
    ): OperationOutcome<StaffTripDetailDto> {
        publishedPolicyRequests.add(tripId to request)
        return publishPolicyHandler(tripId, request)
    }

    override suspend fun changeTripStatus(
        tripId: String,
        request: ChangeTripStatusRequest,
    ): OperationOutcome<StaffTripDetailDto> {
        statusChangeRequests.add(tripId to request)
        return changeStatusHandler(tripId, request)
    }

    override suspend fun cancelTrip(
        tripId: String,
        request: CancelTripRequest,
    ): OperationOutcome<CancelTripResponse> {
        cancelTripRequests.add(tripId to request)
        return cancelTripHandler(tripId, request)
    }

    override suspend fun reconcileCancelTripOperation(
        pending: PendingOperationEntity,
    ): OperationOutcome<CancelTripResponse?> {
        reconciledCancelKeys.add(pending.clientKey)
        return reconcileCancelHandler(pending)
    }

    override suspend fun listTrips(status: String?): ApiResult<StaffTripsResponse> = listTripsProvider(status)

    override suspend fun getTripDetail(tripId: String): ApiResult<StaffTripDetailDto> = tripDetailProvider(tripId)

    companion object {
        fun defaultMetadata(canManageTrips: Boolean = true): StaffRoutesMetadataResponse =
            StaffRoutesMetadataResponse(
                fetchedAt = "2026-12-23T08:00:00Z",
                operators = listOf(
                    StaffOperatorOptionDto(
                        operatorId = "op-1",
                        name = "Nhà xe A (Demo)",
                        contactPhone = "0000000011",
                        scope = "ALL_TRIPS",
                        canManageTrips = canManageTrips,
                    ),
                ),
                routes = listOf(
                    StaffRouteOptionDto(
                        routeId = "route-1",
                        name = "TP Hồ Chí Minh – Nghệ An",
                        originId = "loc-1",
                        originName = "TP Hồ Chí Minh",
                        destinationId = "loc-2",
                        destinationName = "Nghệ An",
                    ),
                ),
                locations = listOf(
                    LocationDto("loc-1", "HCM", "TP Hồ Chí Minh"),
                    LocationDto("loc-2", "NA", "Nghệ An"),
                ),
            )

        fun defaultTripDetail(
            tripId: String = "trip-1",
            code: String = "DEMO-TRIP-1",
            status: String = "OPEN",
            rowVersion: Int = 1,
            sellableCapacity: Int = 36,
            confirmedSeats: Int = 12,
            baseFareVnd: Long = 650_000L,
            canManageTrips: Boolean = true,
            policyVersionNo: Int = 1,
        ): StaffTripDetailDto = StaffTripDetailDto(
            tripId = tripId,
            code = code,
            operator = TripOperatorDto("op-1", "Nhà xe A (Demo)", "0000000011"),
            originName = "TP Hồ Chí Minh",
            destinationName = "Nghệ An",
            departureAt = "2027-02-06T01:00:00Z",
            arrivalEstimateAt = "2027-02-07T02:00:00Z",
            baseFareVnd = baseFareVnd,
            sellableCapacity = sellableCapacity,
            confirmedSeats = confirmedSeats,
            availableSeats = (sellableCapacity - confirmedSeats).coerceAtLeast(0),
            status = status,
            rowVersion = rowVersion,
            accessScope = "ALL_TRIPS",
            stops = listOf(
                TripStopDto("stop-1", 1, "Bến xe Miền Đông mới", "TP Thủ Đức, TP HCM", true, false, "2027-02-06T01:00:00Z"),
                TripStopDto("stop-2", 2, "Bến xe Bắc Vinh", "TP Vinh, Nghệ An", false, true, "2027-02-07T02:00:00Z"),
            ),
            policy = TripPolicyDto(
                id = "pol-$policyVersionNo",
                versionNo = policyVersionNo,
                childRules = "DEMO: trẻ dưới 6 tuổi theo thỏa thuận.",
                luggageRules = "DEMO: tối đa 2 kiện tiêu chuẩn.",
                changeCancelRules = "DEMO: báo trước 24h.",
                allowCashOnBoard = true,
                allowBankTransfer = true,
                prepayRequired = false,
                payeeSnapshot = JsonObject(
                    mapOf(
                        "payeeName" to JsonPrimitive("Nhà xe A (Demo)"),
                        "payeeAccount" to JsonPrimitive("DEMO-ACC-001"),
                        "bankName" to JsonPrimitive("Ngân hàng Demo"),
                    ),
                ),
                publishedAt = "2026-12-23T08:00:00Z",
            ),
            myPermissions = StaffPermissionsDto(canManageTrips = canManageTrips),
            fetchedAt = "2026-12-23T08:00:00Z",
        )
    }
}
