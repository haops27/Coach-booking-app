package com.veque.android.feature.booking

import com.veque.android.core.local.PendingOperationEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Safely matches persisted pending operations against a specific tripId or bookingId
 * by inspecting PendingOperationEntity.payloadJson without crashing on malformed JSON.
 */
object PendingOperationMatcher {
    private val json = Json { ignoreUnknownKeys = true }

    fun matchesTripId(pending: PendingOperationEntity, tripId: String): Boolean {
        if (tripId.isBlank()) return false
        return readStringField(pending.payloadJson, "tripId") == tripId
    }

    fun matchesBookingId(pending: PendingOperationEntity, bookingId: String): Boolean {
        if (bookingId.isBlank()) return false
        val fromPayload = readStringField(pending.payloadJson, "bookingId")
            ?.takeIf { it.isNotBlank() }
            ?: readStringField(pending.payloadJson, "targetBookingId")
                ?.takeIf { it.isNotBlank() }
        return fromPayload == bookingId
    }

    fun tripPayloadJson(tripId: String): String =
        JsonObject(mapOf("tripId" to JsonPrimitive(tripId))).toString()

    fun bookingPayloadJson(bookingId: String): String =
        JsonObject(mapOf("bookingId" to JsonPrimitive(bookingId))).toString()

    private fun readStringField(payloadJson: String, key: String): String? = runCatching {
        val obj = json.parseToJsonElement(payloadJson) as? JsonObject ?: return null
        (obj[key] as? JsonPrimitive)?.contentOrNull
    }.getOrNull()
}
