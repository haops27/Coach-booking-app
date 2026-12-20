package com.veque.android.feature.trips

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class LocationDto(
    val id: String,
    val code: String,
    val name: String,
    val parentId: String? = null,
)

@Serializable
data class LocationsResponse(
    val fetchedAt: String,
    val items: List<LocationDto>,
)

@Serializable
data class PublicTripSummaryDto(
    val tripId: String,
    val code: String,
    val operatorId: String,
    val operatorName: String,
    val originId: String,
    val originName: String,
    val destinationId: String,
    val destinationName: String,
    val departureAt: String,
    val arrivalEstimateAt: String? = null,
    val baseFareVnd: Long,
    val fareNote: String = "Giá cơ sở, chưa gồm phụ phí và hành lý",
    val sellableCapacity: Int,
    val availableSeats: Int,
    val allowCashOnBoard: Boolean,
    val allowBankTransfer: Boolean,
    val prepayRequired: Boolean,
    val status: String,
    val rowVersion: Int,
)

@Serializable
data class PublicTripsResponse(
    val fetchedAt: String,
    val items: List<PublicTripSummaryDto>,
)

@Serializable
data class TripOperatorDto(
    val id: String,
    val name: String,
    val contactPhone: String,
)

@Serializable
data class TripStopDto(
    val id: String,
    val sequenceNo: Int,
    val name: String,
    val addressText: String,
    val canPickup: Boolean,
    val canDropoff: Boolean,
    val plannedAt: String? = null,
)

@Serializable
data class TripPolicyDto(
    val id: String,
    val versionNo: Int,
    val childRules: String,
    val luggageRules: String,
    val changeCancelRules: String,
    val allowCashOnBoard: Boolean,
    val allowBankTransfer: Boolean,
    val prepayRequired: Boolean,
    val payeeSnapshot: JsonObject = JsonObject(emptyMap()),
    val publishedAt: String? = null,
)

@Serializable
data class PublicTripDetailDto(
    val tripId: String,
    val code: String,
    val operator: TripOperatorDto,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val arrivalEstimateAt: String? = null,
    val baseFareVnd: Long,
    val fareNote: String = "Giá cơ sở, chưa gồm phụ phí và hành lý",
    val sellableCapacity: Int,
    val availableSeats: Int,
    val status: String,
    val rowVersion: Int,
    val stops: List<TripStopDto>,
    val policy: TripPolicyDto,
    val fetchedAt: String,
)

data class CachedTripData<T>(
    val data: T,
    val fetchedAtMillis: Long,
    val isOffline: Boolean,
)
