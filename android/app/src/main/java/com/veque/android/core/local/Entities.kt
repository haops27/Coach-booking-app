package com.veque.android.core.local

import androidx.room.Entity

@Entity(tableName = "local_drafts", primaryKeys = ["ownerAuthSubject", "draftId"])
data class LocalDraftEntity(
    val ownerAuthSubject: String,
    val draftId: String,
    val draftType: String,
    val payloadJson: String,
    val updatedAt: Long,
)

@Entity(tableName = "local_cache", primaryKeys = ["ownerAuthSubject", "entityType", "entityId"])
data class LocalCacheEntity(
    val ownerAuthSubject: String,
    val entityType: String,
    val entityId: String,
    val payloadJson: String,
    val serverVersion: Long?,
    val fetchedAt: Long,
)

@Entity(tableName = "pending_operations", primaryKeys = ["ownerAuthSubject", "operationType", "clientKey"])
data class PendingOperationEntity(
    val ownerAuthSubject: String,
    val clientKey: String,
    val operationType: String,
    val payloadHash: String,
    val payloadJson: String,
    val sendState: String,
    val lastAttemptAt: Long?,
)
