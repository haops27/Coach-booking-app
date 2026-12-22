package com.veque.android.core.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface LocalDao {
    @Upsert suspend fun saveDraft(draft: LocalDraftEntity)
    @Query("SELECT * FROM local_drafts WHERE ownerAuthSubject = :owner AND draftId = :id")
    suspend fun draft(owner: String, id: String): LocalDraftEntity?
    @Query("SELECT COUNT(*) FROM local_drafts WHERE ownerAuthSubject = :owner")
    suspend fun draftCount(owner: String): Int
    @Query("DELETE FROM local_drafts WHERE ownerAuthSubject = :owner AND draftId = :id")
    suspend fun deleteDraft(owner: String, id: String)
    @Upsert suspend fun saveCache(cache: LocalCacheEntity)
    @Query("SELECT * FROM local_cache WHERE ownerAuthSubject = :owner AND entityType = :type AND entityId = :id")
    suspend fun cache(owner: String, type: String, id: String): LocalCacheEntity?
    // ABORT is deliberate: never silently replace the payload attached to an existing key.
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun prepare(operation: PendingOperationEntity)
    @Query("SELECT * FROM pending_operations WHERE ownerAuthSubject = :owner AND operationType = :type AND clientKey = :key")
    suspend fun operation(owner: String, type: String, key: String): PendingOperationEntity?
    @Query("SELECT * FROM pending_operations WHERE ownerAuthSubject = :owner ORDER BY lastAttemptAt DESC, clientKey ASC")
    suspend fun listOperations(owner: String): List<PendingOperationEntity>
    @Query("SELECT COUNT(*) FROM pending_operations WHERE ownerAuthSubject = :owner AND sendState IN ('NOT_SENT','SENDING','UNKNOWN')")
    suspend fun pendingOperationCount(owner: String): Int
    @Query("UPDATE pending_operations SET sendState = :state, lastAttemptAt = :at WHERE ownerAuthSubject = :owner AND operationType = :type AND clientKey = :key")
    suspend fun updateOperation(owner: String, type: String, key: String, state: String, at: Long)
    @Query("DELETE FROM pending_operations WHERE ownerAuthSubject = :owner AND operationType = :type AND clientKey = :key")
    suspend fun deleteOperation(owner: String, type: String, key: String)
    @Query("DELETE FROM local_cache WHERE ownerAuthSubject = :owner")
    suspend fun clearPrivateCache(owner: String)
}
