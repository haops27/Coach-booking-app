package com.veque.android.core.operation

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** Network send/sync state kept separate from booking, luggage, and financial states (BR01, BR02). */
enum class SendState {
    NOT_SENT,
    SENDING,
    UNKNOWN,
    SYNCED,
    FAILED,
}

@Serializable
data class OperationLookupResponse(
    val found: Boolean,
    val operationType: String,
    val clientKey: String,
    val status: String, // NOT_FOUND | PROCESSING | SUCCEEDED | FAILED
    val resultPayload: JsonElement? = null,
    val completedAt: String? = null,
)

/** Outcome of preparing & submitting an idempotent write command via OperationCoordinator (SD08). */
sealed interface OperationOutcome<out T> {
    data class Succeeded<T>(val data: T, val clientKey: String) : OperationOutcome<T>
    data class UnknownOutcome(val clientKey: String, val operationType: String, val message: String) : OperationOutcome<Nothing>
    data class Failed(val error: com.veque.android.core.network.AppError, val clientKey: String) : OperationOutcome<Nothing>
    data object StaleSession : OperationOutcome<Nothing>
}
