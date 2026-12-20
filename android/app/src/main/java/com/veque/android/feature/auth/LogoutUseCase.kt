package com.veque.android.feature.auth

import com.veque.android.core.local.AccountLocalStore
import com.veque.android.core.local.PendingWorkSummary
import com.veque.android.core.session.SessionStore
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** Handles C02 / SD03 safe logout: bumps session generation before wiping private cache. */
@Singleton
class LogoutUseCase @Inject constructor(
    private val authRepository: AuthGateway,
    private val session: SessionStore,
    private val localStore: AccountLocalStore,
) {
    suspend fun pendingWork(): PendingWorkSummary = try {
        localStore.pendingWorkSummary()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        PendingWorkSummary(0, 0)
    }

    suspend fun invoke() {
        val owner = session.capture().stamp.ownerAuthSubject
        // Attempt server logout first while token is still valid; ignore offline errors (SD03 E1).
        try {
            authRepository.remoteLogout()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Best-effort remote logout; local logout must still finish offline.
        }
        // Invalidate generation immediately so any in-flight response for the old session is dropped.
        session.logout()
        authRepository.clearInMemoryProfile()
        if (!owner.isNullOrBlank()) {
            try {
                localStore.clearPrivateCacheForOwner(owner)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep logout non-blocking; session generation already isolates stale responses.
            }
        }
    }
}
