package com.veque.backend.core.operation

import com.veque.backend.core.db.*

import kotlinx.serialization.json.*
import java.math.BigDecimal
import java.security.MessageDigest
import java.sql.Connection
import java.util.UUID

/** Canonical JSON v1: sorted object keys, ordered arrays, normalized decimal numbers.
 * DTO defaults must be materialized by the caller before hashing. */
object PayloadHash {
    fun canonical(value: JsonElement): String = when(value) {
        is JsonObject -> value.keys.sorted().joinToString(",", "{", "}") { JsonPrimitive(it).toString() + ":" + canonical(value.getValue(it)) }
        is JsonArray -> value.joinToString(",", "[", "]", transform = ::canonical)
        is JsonPrimitive -> if (value.isString || value == JsonNull || value.booleanOrNull != null) value.toString()
            else BigDecimal(value.content).stripTrailingZeros().toPlainString()
    }
    fun sha256(value: JsonElement): String = MessageDigest.getInstance("SHA-256")
        .digest(canonical(value).toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

class ApiException(val code: String, override val message: String, val status: Int = 400,
                   val fieldErrors: Map<String,String> = emptyMap()): RuntimeException(message)
data class OperationContext(val connection: Connection, val id: UUID, val locks: OrderedLocks)

class OperationService(private val transactions: TransactionRunner) {
    /** Authorization is rechecked on every invocation, including cached results. */
    fun execute(actor: UUID, type: String, key: UUID, payload: JsonElement,
                authorize: (Connection) -> Unit, business: (OperationContext) -> JsonElement): JsonElement {
        require(type.matches(Regex("[A-Z][A-Z0-9_]{0,79}")))
        val hash = PayloadHash.sha256(payload)
        return transactions.run { connection ->
            authorize(connection)
            val id = UUID.randomUUID()
            connection.prepareStatement("INSERT INTO operation_requests(id,actor_id,operation_type,client_key,payload_hash) VALUES (?,?,?,?,?) ON CONFLICT (actor_id,operation_type,client_key) DO NOTHING").use {
                it.setObject(1,id); it.setObject(2,actor); it.setString(3,type); it.setString(4,key.toString()); it.setString(5,hash); it.executeUpdate()
            }
            connection.prepareStatement("SELECT id,payload_hash,status,result_payload FROM operation_requests WHERE actor_id=? AND operation_type=? AND client_key=? FOR UPDATE").use {
                it.setObject(1,actor); it.setString(2,type); it.setString(3,key.toString())
                it.executeQuery().use { row ->
                    check(row.next())
                    if (row.getString("payload_hash") != hash) throw ApiException("KEY_PAYLOAD_CONFLICT", "Mã thao tác đã được dùng với nội dung khác.",409)
                    if (row.getString("status") == "SUCCEEDED") return@run Json.parseToJsonElement(row.getString("result_payload"))
                    check(row.getObject("id",UUID::class.java) == id) { "Operation requires recovery" }
                }
            }
            val result = business(OperationContext(connection,id,OrderedLocks(connection)))
            connection.prepareStatement("UPDATE operation_requests SET status='SUCCEEDED',result_payload=?::jsonb,completed_at=CURRENT_TIMESTAMP WHERE id=?").use {
                it.setString(1,result.toString()); it.setObject(2,id); it.executeUpdate()
            }
            result
        }
    }
}

