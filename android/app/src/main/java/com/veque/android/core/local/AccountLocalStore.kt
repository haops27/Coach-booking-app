package com.veque.android.core.local

import com.veque.android.core.session.SessionStore
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

data class PendingWorkSummary(
    val draftCount: Int,
    val pendingOperationCount: Int,
) {
    val hasPendingWork: Boolean get() = draftCount > 0 || pendingOperationCount > 0
}

/** Feature repositories use this boundary instead of accepting an owner ID from UI. */
@Singleton
class AccountLocalStore @Inject constructor(
    private val dao: LocalDao,
    private val sessions: SessionStore,
) {
    private suspend fun <T> owned(action: suspend (String) -> T): T {
        val stamp = sessions.capture().stamp
        val owner = requireNotNull(stamp.ownerAuthSubject) { "An authenticated owner is required" }
        val result = action(owner)
        if (!sessions.isCurrent(stamp)) throw CancellationException("Session changed during local operation")
        return result
    }

    suspend fun draft(id: String) = owned { owner -> dao.draft(owner, id) }
    suspend fun saveDraft(id: String, type: String, payloadJson: String, updatedAt: Long) = owned { owner ->
        dao.saveDraft(LocalDraftEntity(owner, id, type, payloadJson, updatedAt))
    }
    suspend fun deleteDraft(id: String) = owned { owner -> dao.deleteDraft(owner, id) }
    suspend fun privateCache(type: String, id: String) = owned { owner -> dao.cache(owner, type, id) }
    suspend fun savePrivateCache(type: String, id: String, payloadJson: String, version: Long?, fetchedAt: Long) = owned { owner ->
        dao.saveCache(LocalCacheEntity(owner, type, id, payloadJson, version, fetchedAt))
    }
    suspend fun operation(type: String, key: String) = owned { owner -> dao.operation(owner, type, key) }
    suspend fun listPendingOperations(): List<PendingOperationEntity> {
        val stamp = sessions.capture().stamp
        val owner = stamp.ownerAuthSubject ?: return emptyList()
        val list = dao.listOperations(owner)
        if (!sessions.isCurrent(stamp)) return emptyList()
        return list
    }
    suspend fun prepare(type: String, key: String, payloadHash: String, payloadJson: String) = owned { owner ->
        dao.prepare(PendingOperationEntity(owner, key, type, payloadHash, payloadJson, "NOT_SENT", null))
    }
    suspend fun prepareSending(type: String, key: String, payloadHash: String, payloadJson: String, attemptAt: Long) = owned { owner ->
        dao.prepare(PendingOperationEntity(owner, key, type, payloadHash, payloadJson, "SENDING", attemptAt))
    }
    suspend fun updateOperationState(type: String, key: String, state: String, attemptAt: Long) = owned { owner ->
        dao.updateOperation(owner, type, key, state, attemptAt)
    }
    suspend fun deleteOperation(type: String, key: String) = owned { owner ->
        dao.deleteOperation(owner, type, key)
    }

    suspend fun publicCache(type: String, id: String): LocalCacheEntity? =
        dao.cache(PUBLIC_OWNER, type, id)

    suspend fun savePublicCache(type: String, id: String, payloadJson: String, version: Long?, fetchedAt: Long) {
        dao.saveCache(LocalCacheEntity(PUBLIC_OWNER, type, id, payloadJson, version, fetchedAt))
    }

    suspend fun pendingWorkSummary(): PendingWorkSummary {
        val owner = sessions.capture().stamp.ownerAuthSubject ?: return PendingWorkSummary(0, 0)
        return PendingWorkSummary(
            draftCount = dao.draftCount(owner),
            pendingOperationCount = dao.pendingOperationCount(owner),
        )
    }

    /** Clears only private read cache; preserves drafts and pending_operations isolated by owner (SD03). */
    suspend fun clearPrivateCacheForOwner(ownerAuthSubject: String) {
        if (ownerAuthSubject.isNotBlank() && ownerAuthSubject != PUBLIC_OWNER) {
            dao.clearPrivateCache(ownerAuthSubject)
        }
    }

    companion object {
        const val PUBLIC_OWNER = "PUBLIC"
    }
}
