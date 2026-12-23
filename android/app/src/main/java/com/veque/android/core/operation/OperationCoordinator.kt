package com.veque.android.core.operation

import com.veque.android.core.local.AccountLocalStore
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Canonical JSON SHA-256 matching backend PayloadHash v1:
 * sorted object keys, ordered arrays, normalized decimal numbers.
 */
object ClientPayloadHash {
    fun canonical(value: JsonElement): String = when (value) {
        is JsonObject -> value.keys.sorted().joinToString(",", "{", "}") { key ->
            JsonPrimitive(key).toString() + ":" + canonical(value.getValue(key))
        }
        is JsonArray -> value.joinToString(",", "[", "]", transform = ::canonical)
        is JsonPrimitive -> if (value.isString || value == JsonNull || value.booleanOrNull != null) {
            value.toString()
        } else {
            BigDecimal(value.content).stripTrailingZeros().toPlainString()
        }
    }

    fun sha256(value: JsonElement): String = MessageDigest.getInstance("SHA-256")
        .digest(canonical(value).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

/**
 * Persists an idempotency record in Room BEFORE every write HTTP request (SD08, BR06),
 * tracks UNKNOWN outcomes without generating duplicate keys, and reconciles via GET /operations/{type}/{key}.
 */
@Singleton
class OperationCoordinator @Inject constructor(
    private val localStore: AccountLocalStore,
    private val api: ApiClient,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    suspend fun <T> execute(
        operationType: String,
        payload: JsonElement,
        targetBookingId: String? = null,
        targetTripId: String? = null,
        extraCorrelationFields: Map<String, String> = emptyMap(),
        clientKey: String = UUID.randomUUID().toString(),
        nowMillis: Long = System.currentTimeMillis(),
        send: suspend (key: String) -> ApiResult<T>,
    ): OperationOutcome<T> {
        val payloadHash = ClientPayloadHash.sha256(payload)
        val storedJson = attachCorrelationIds(payload, targetBookingId, targetTripId, extraCorrelationFields).toString()

        try {
            localStore.prepareSending(
                type = operationType,
                key = clientKey,
                payloadHash = payloadHash,
                payloadJson = storedJson,
                attemptAt = nowMillis,
            )
        } catch (_: CancellationException) {
            return OperationOutcome.StaleSession
        } catch (_: Exception) {
            return OperationOutcome.Failed(
                AppError.ServerFailure("Không thể lưu mã thao tác trước khi gửi. Vui lòng thử lại."),
                clientKey,
            )
        }

        val result = send(clientKey)
        return when (result) {
            is ApiResult.Success -> {
                runCatching { localStore.deleteOperation(operationType, clientKey) }
                OperationOutcome.Succeeded(result.data, clientKey)
            }
            is ApiResult.Failure -> {
                if (result.error is AppError.Connectivity) {
                    runCatching {
                        localStore.updateOperationState(operationType, clientKey, SendState.UNKNOWN.name, nowMillis)
                    }
                    OperationOutcome.UnknownOutcome(
                        clientKey = clientKey,
                        operationType = operationType,
                        message = result.error.message,
                    )
                } else {
                    // Deterministic server rejection (4xx/5xx HTTP response received): clear active lock so user can revise & submit a new key.
                    runCatching { localStore.deleteOperation(operationType, clientKey) }
                    OperationOutcome.Failed(result.error, clientKey)
                }
            }
            ApiResult.StaleSession -> OperationOutcome.StaleSession
        }
    }

    /**
     * Reconciles an UNKNOWN pending operation by calling GET /operations/{type}/{key} (SD08).
     * Returns Succeeded(null, key) when backend confirms NOT_FOUND so caller can allow re-submission.
     */
    suspend fun <T> reconcile(
        pending: PendingOperationEntity,
        nowMillis: Long = System.currentTimeMillis(),
        decodePayload: (JsonElement) -> T,
    ): OperationOutcome<T?> {
        val lookupResult: ApiResult<OperationLookupResponse> = api.get(
            path = "/operations/${pending.operationType}/${pending.clientKey}",
            authenticated = true,
        )
        return when (lookupResult) {
            is ApiResult.Success -> {
                val resp = lookupResult.data
                when (resp.status) {
                    "SUCCEEDED" -> {
                        val payload = resp.resultPayload
                        val decoded = if (payload != null) {
                            try {
                                decodePayload(payload)
                            } catch (_: Exception) {
                                return OperationOutcome.Failed(
                                    AppError.ServerFailure("Không đọc được kết quả đối soát từ máy chủ."),
                                    pending.clientKey,
                                )
                            }
                        } else {
                            null
                        }
                        runCatching { localStore.deleteOperation(pending.operationType, pending.clientKey) }
                        OperationOutcome.Succeeded(decoded, pending.clientKey)
                    }
                    "NOT_FOUND" -> {
                        runCatching { localStore.deleteOperation(pending.operationType, pending.clientKey) }
                        OperationOutcome.Succeeded(null, pending.clientKey)
                    }
                    "PROCESSING" -> {
                        runCatching {
                            localStore.updateOperationState(
                                pending.operationType,
                                pending.clientKey,
                                SendState.UNKNOWN.name,
                                nowMillis,
                            )
                        }
                        OperationOutcome.UnknownOutcome(
                            clientKey = pending.clientKey,
                            operationType = pending.operationType,
                            message = "Máy chủ vẫn đang xử lý thao tác. Vui lòng kiểm tra lại sau.",
                        )
                    }
                    "FAILED" -> {
                        runCatching { localStore.deleteOperation(pending.operationType, pending.clientKey) }
                        OperationOutcome.Failed(
                            AppError.ServerFailure("Thao tác trước đó không thành công trên máy chủ. Vui lòng kiểm tra và thử lại."),
                            pending.clientKey,
                        )
                    }
                    else -> OperationOutcome.UnknownOutcome(
                        clientKey = pending.clientKey,
                        operationType = pending.operationType,
                        message = "Trạng thái đối soát chưa rõ (${resp.status}). Vui lòng thử lại.",
                    )
                }
            }
            is ApiResult.Failure -> {
                if (lookupResult.error is AppError.Connectivity) {
                    OperationOutcome.UnknownOutcome(
                        clientKey = pending.clientKey,
                        operationType = pending.operationType,
                        message = lookupResult.error.message,
                    )
                } else {
                    OperationOutcome.Failed(lookupResult.error, pending.clientKey)
                }
            }
            ApiResult.StaleSession -> OperationOutcome.StaleSession
        }
    }

    suspend fun listPendingOperations(): List<PendingOperationEntity> =
        localStore.listPendingOperations()

    /**
     * Ensures stored payloadJson in Room always carries top-level "bookingId" / "tripId"
     * so PendingOperationMatcher matches the exact object without altering the HTTP body or payloadHash.
     */
    private fun attachCorrelationIds(
        payload: JsonElement,
        targetBookingId: String?,
        targetTripId: String?,
        extraCorrelationFields: Map<String, String> = emptyMap(),
    ): JsonObject {
        val base = (payload as? JsonObject)?.toMutableMap() ?: mutableMapOf("raw" to payload)
        if (!targetBookingId.isNullOrBlank()) {
            base.putIfAbsent("bookingId", JsonPrimitive(targetBookingId))
        }
        if (!targetTripId.isNullOrBlank()) {
            base.putIfAbsent("tripId", JsonPrimitive(targetTripId))
        }
        extraCorrelationFields.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                base.putIfAbsent(k, JsonPrimitive(v))
            }
        }
        return JsonObject(base)
    }

    fun encodeToJsonElement(raw: String): JsonElement = json.parseToJsonElement(raw)
}
