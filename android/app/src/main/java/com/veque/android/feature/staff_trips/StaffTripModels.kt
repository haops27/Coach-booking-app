package com.veque.android.feature.staff_trips

import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.trips.TripOperatorDto
import com.veque.android.feature.trips.TripPolicyDto
import com.veque.android.feature.trips.TripStopDto
import kotlinx.serialization.Serializable

@Serializable
data class StaffTripSummaryDto(
    val tripId: String,
    val code: String,
    val operatorId: String,
    val operatorName: String,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val arrivalEstimateAt: String? = null,
    val baseFareVnd: Long,
    val sellableCapacity: Int,
    val confirmedSeats: Int,
    val availableSeats: Int,
    val status: String,
    val rowVersion: Int,
    val accessScope: String,
)

@Serializable
data class StaffTripsResponse(
    val fetchedAt: String,
    val items: List<StaffTripSummaryDto>,
)

@Serializable
data class StaffTripDetailDto(
    val tripId: String,
    val code: String,
    val operator: TripOperatorDto,
    val originName: String,
    val destinationName: String,
    val departureAt: String,
    val arrivalEstimateAt: String? = null,
    val baseFareVnd: Long,
    val sellableCapacity: Int,
    val confirmedSeats: Int,
    val availableSeats: Int,
    val status: String,
    val rowVersion: Int,
    val accessScope: String,
    val stops: List<TripStopDto> = emptyList(),
    val policy: TripPolicyDto? = null,
    val myPermissions: StaffPermissionsDto,
    val fetchedAt: String,
)
