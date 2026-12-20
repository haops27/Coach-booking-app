package com.veque.backend.feature.auth

import com.veque.backend.core.auth.AuthenticatedUser
import com.veque.backend.core.auth.StaffAssignment
import com.veque.backend.core.auth.StaffPermissions
import kotlinx.serialization.Serializable

@Serializable
data class RegisterRequest(
    val email: String = "",
    val password: String = "",
    val displayName: String = "",
    val phone: String = "",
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
    val email: String = "",
    val password: String = "",
)

@Serializable
data class LoginResponse(
    val accessToken: String,
    val tokenType: String = "Bearer",
    val expiresAt: String,
    val user: UserProfileDto,
)

@Serializable
data class StaffPermissionsDto(
    val canManageTrips: Boolean,
    val canReview: Boolean,
    val canConfirmSeats: Boolean,
    val canReceiveMoney: Boolean,
    val canRefund: Boolean,
    val canProcessChanges: Boolean,
    val canUpdateTrip: Boolean,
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
data class UpdateProfileRequest(
    val displayName: String = "",
    val phone: String = "",
    val expectedRowVersion: Int = 0,
)

fun StaffPermissions.toDto() = StaffPermissionsDto(
    canManageTrips = canManageTrips,
    canReview = canReview,
    canConfirmSeats = canConfirmSeats,
    canReceiveMoney = canReceiveMoney,
    canRefund = canRefund,
    canProcessChanges = canProcessChanges,
    canUpdateTrip = canUpdateTrip,
)

fun StaffAssignment.toDto() = StaffAssignmentDto(
    staffId = staffId.toString(),
    operatorId = operatorId.toString(),
    operatorName = operatorName,
    scope = scope,
    assignedTripIds = assignedTripIds.map { it.toString() },
    permissions = permissions.toDto(),
)

fun AuthenticatedUser.toProfileDto(staffAssignments: List<StaffAssignment>) = UserProfileDto(
    userId = userId.toString(),
    authSubject = authSubject,
    email = email,
    displayName = displayName,
    phone = phone,
    rowVersion = rowVersion,
    staffAssignments = staffAssignments.map { it.toDto() },
)
