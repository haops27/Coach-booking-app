package com.veque.android.core.network

import kotlinx.serialization.Serializable

@Serializable
data class ErrorEnvelope(val code: String, val message: String, val fieldErrors: Map<String, String> = emptyMap())

sealed interface AppError {
    val message: String
    data class Validation(override val message: String, val fields: Map<String, String>) : AppError
    data class Unauthorized(override val message: String) : AppError
    data class Forbidden(override val message: String) : AppError
    data class NotFound(override val message: String) : AppError
    data class VersionConflict(override val message: String, val code: String) : AppError
    data class BusinessRule(override val message: String, val code: String) : AppError
    data class Connectivity(override val message: String) : AppError
    data class ServerFailure(override val message: String) : AppError
}

fun mapError(status: Int, error: ErrorEnvelope?): AppError {
    val message = error?.message ?: "Không thể xử lý yêu cầu. Vui lòng thử lại."
    return when {
        status == 401 -> AppError.Unauthorized(message)
        status == 403 -> AppError.Forbidden(message)
        status == 404 -> AppError.NotFound(message)
        status == 400 || status == 422 -> AppError.Validation(message, error?.fieldErrors.orEmpty())
        status == 409 && error?.code in setOf("VERSION_CONFLICT", "KEY_PAYLOAD_CONFLICT") ->
            AppError.VersionConflict(message, error!!.code)
        status in 400..499 -> AppError.BusinessRule(message, error?.code ?: "BUSINESS_RULE")
        else -> AppError.ServerFailure("Máy chủ chưa sẵn sàng. Vui lòng thử lại.")
    }
}

sealed interface ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>
    data class Failure(val error: AppError) : ApiResult<Nothing>
    data object StaleSession : ApiResult<Nothing>
}
