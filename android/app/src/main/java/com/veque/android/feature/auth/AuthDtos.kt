package com.veque.android.feature.auth

import kotlinx.serialization.Serializable

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val displayName: String,
    val phone: String,
)

@Serializable
data class RegisterResponse(
    val userId: String,
    val authSubject: String,
    val email: String,
    val displayName: String,
    val phone: String,
)

@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
)

@Serializable
data class StaffPermissionsDto(
    val canManageTrips: Boolean = false,
    val canReview: Boolean = false,
    val canConfirmSeats: Boolean = false,
    val canReceiveMoney: Boolean = false,
    val canRefund: Boolean = false,
    val canProcessChanges: Boolean = false,
    val canUpdateTrip: Boolean = false,
)

@Serializable
data class StaffAssignmentDto(
    val staffId: String,
    val operatorId: String,
    val operatorName: String,
    val scope: String,
    val assignedTripIds: List<String> = emptyList(),
    val permissions: StaffPermissionsDto,
)

@Serializable
data class UserProfileDto(
    val userId: String,
    val authSubject: String,
    val email: String,
    val displayName: String,
    val phone: String,
    val rowVersion: Int,
    val staffAssignments: List<StaffAssignmentDto> = emptyList(),
)

@Serializable
data class LoginResponse(
    val accessToken: String,
    val tokenType: String = "Bearer",
    val expiresAt: String,
    val user: UserProfileDto,
)

@Serializable
data class UpdateProfileRequest(
    val displayName: String,
    val phone: String,
    val expectedRowVersion: Int,
)
