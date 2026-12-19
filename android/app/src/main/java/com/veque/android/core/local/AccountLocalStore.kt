package com.veque.android.core.local

import com.veque.android.core.session.SessionStore
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** Feature repositories use this boundary instead of accepting an owner ID from UI. */
@Singleton
class AccountLocalStore @Inject constructor(private val dao: LocalDao, private val sessions: SessionStore) {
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
    suspend fun privateCache(type: String, id: String) = owned { owner -> dao.cache(owner, type, id) }
    suspend fun savePrivateCache(type: String, id: String, payloadJson: String, version: Long?, fetchedAt: Long) = owned { owner ->
        dao.saveCache(LocalCacheEntity(owner, type, id, payloadJson, version, fetchedAt))
    }
    suspend fun operation(type: String, key: String) = owned { owner -> dao.operation(owner, type, key) }
    suspend fun prepare(type: String, key: String, payloadHash: String, payloadJson: String) = owned { owner ->
        dao.prepare(PendingOperationEntity(owner, key, type, payloadHash, payloadJson, "NOT_SENT", null))
    }
}
