package com.veque.backend.feature.trips

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class StaffOperatorOptionDto(
    val operatorId: String,
    val name: String,
    val contactPhone: String,
    val scope: String,
    val canManageTrips: Boolean,
)

@Serializable
data class StaffRouteOptionDto(
    val routeId: String,
    val name: String,
    val originId: String,
    val originName: String,
    val destinationId: String,
    val destinationName: String,
)

@Serializable
data class StaffRoutesMetadataResponse(
    val fetchedAt: String,
    val operators: List<StaffOperatorOptionDto>,
    val routes: List<StaffRouteOptionDto>,
    val locations: List<LocationDto>,
)

@Serializable
data class TripStopInputDto(
    val id: String? = null,
    val sequenceNo: Int,
    val name: String,
    val addressText: String,
    val canPickup: Boolean,
    val canDropoff: Boolean,
    val plannedAt: String? = null,
)

@Serializable
data class TripPolicyInputDto(
    val childRules: String = "Mỗi hành khách tương ứng 1 chỗ ngồi.",
    val luggageRules: String = "Không áp dụng duyệt hành lý riêng.",
    val changeCancelRules: String = "Liên hệ nhà xe khi cần hỗ trợ hủy chuyến.",
    val allowCashOnBoard: Boolean = true,
    val allowBankTransfer: Boolean = false,
    val prepayRequired: Boolean = false,
    val payeeSnapshot: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class CreateStaffTripRequest(
    val operatorId: String,
    val routeId: String,
    val code: String,
    val departureAt: String,
    val arrivalEstimateAt: String? = null,
    val sellableCapacity: Int,
    val baseFareVnd: Long,
    val publishImmediately: Boolean = false,
    val stops: List<TripStopInputDto>,
    val policy: TripPolicyInputDto,
)

@Serializable
data class UpdateStaffTripRequest(
    val expectedRowVersion: Int,
    val departureAt: String? = null,
    val arrivalEstimateAt: String? = null,
    val sellableCapacity: Int? = null,
    val baseFareVnd: Long? = null,
    val stops: List<TripStopInputDto>? = null,
)

@Serializable
data class PublishTripPolicyRequest(
    val expectedRowVersion: Int,
    val policy: TripPolicyInputDto,
)

@Serializable
data class ChangeTripStatusRequest(
    val expectedRowVersion: Int,
    val targetStatus: String,
    val reason: String? = null,
)

@Serializable
data class CancelTripRequest(
    val expectedRowVersion: Int,
    val reason: String,
)

@Serializable
data class CancelTripResponse(
    val tripId: String,
    val tripCode: String,
    val status: String,
    val rowVersion: Int,
    val affectedBookingCount: Int,
    val releasedSeatCount: Int,
    val createdOperatorCancelCount: Int,
    val createdRefundObligationCount: Int,
    val totalAuthorizedRefundVnd: Long,
    val cancelledAt: String,
)
