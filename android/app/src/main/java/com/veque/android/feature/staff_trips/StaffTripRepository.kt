package com.veque.android.feature.staff_trips

import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import javax.inject.Inject
import javax.inject.Singleton

interface StaffTripGateway {
    suspend fun listTrips(status: String? = null): ApiResult<StaffTripsResponse>
    suspend fun getTripDetail(tripId: String): ApiResult<StaffTripDetailDto>
}

@Singleton
class StaffTripRepository @Inject constructor(
    private val api: ApiClient,
) : StaffTripGateway {
    override suspend fun listTrips(status: String?): ApiResult<StaffTripsResponse> {
        val params = if (status.isNullOrBlank()) emptyMap() else mapOf("status" to status)
        return api.get("/staff/trips", queryParams = params, authenticated = true)
    }

    override suspend fun getTripDetail(tripId: String): ApiResult<StaffTripDetailDto> =
        api.get("/staff/trips/$tripId", authenticated = true)
}
