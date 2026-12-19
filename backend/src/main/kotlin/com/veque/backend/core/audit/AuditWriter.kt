package com.veque.backend.core.audit

import kotlinx.serialization.json.JsonObject
import java.sql.Connection
import java.util.UUID

object AuditWriter {
    /** Supply allowlisted business snapshots only: never credentials, tokens or request bodies. */
    fun write(connection: Connection, actor: UUID, operation: UUID, action: String, entityType: String, entity: UUID,
              before: JsonObject? = null, after: JsonObject? = null) {
        check(!connection.autoCommit) { "Audit requires the business transaction" }
        connection.prepareStatement("INSERT INTO audit_events(id,actor_id,operation_id,action,entity_type,entity_id,before_data,after_data) VALUES (?,?,?,?,?,?,?::jsonb,?::jsonb)").use {
            it.setObject(1,UUID.randomUUID()); it.setObject(2,actor); it.setObject(3,operation); it.setString(4,action)
            it.setString(5,entityType); it.setObject(6,entity); it.setString(7,before?.toString()); it.setString(8,after?.toString()); it.executeUpdate()
        }
    }
}
