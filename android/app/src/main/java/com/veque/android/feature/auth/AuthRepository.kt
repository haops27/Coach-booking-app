package com.veque.android.feature.auth

import com.veque.android.core.local.AccountLocalStore
import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import com.veque.android.core.session.Principal
import com.veque.android.core.session.SessionStore
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.encodeToJsonElement
import javax.inject.Inject
import javax.inject.Singleton

data class CachedProfile(
    val profile: UserProfileDto,
    val fetchedAtMillis: Long,
)

interface AuthGateway {
    val currentProfile: StateFlow<UserProfileDto?>
    suspend fun register(email: String, password: String, displayName: String, phone: String): ApiResult<RegisterResponse>
    suspend fun login(email: String, password: String): ApiResult<LoginResponse>
    suspend fun refreshProfile(): ApiResult<UserProfileDto>
    suspend fun updateProfile(
        displayName: String,
        phone: String,
        expectedRowVersion: Int,
        idempotencyKey: String,
    ): ApiResult<UserProfileDto>
    suspend fun cachedProfile(): CachedProfile?
    suspend fun remoteLogout()
    fun clearInMemoryProfile()
}

@Singleton
class AuthRepository @Inject constructor(
    private val api: ApiClient,
    private val session: SessionStore,
    private val localStore: AccountLocalStore,
) : AuthGateway {
    private val profileFlow = MutableStateFlow<UserProfileDto?>(null)
    override val currentProfile: StateFlow<UserProfileDto?> = profileFlow.asStateFlow()

    override suspend fun register(
        email: String,
        password: String,
        displayName: String,
        phone: String,
    ): ApiResult<RegisterResponse> {
        val body = api.json.encodeToJsonElement(
            RegisterRequest(
                email = email.trim(),
                password = password,
                displayName = displayName.trim(),
                phone = phone.trim(),
            )
        )
        return api.post(path = "/auth/register", payload = body, authenticated = false)
    }

    override suspend fun login(email: String, password: String): ApiResult<LoginResponse> {
        val startStamp = session.capture().stamp
        val body = api.json.encodeToJsonElement(LoginRequest(email = email.trim(), password = password))
        val result: ApiResult<LoginResponse> = api.post(path = "/auth/login", payload = body, authenticated = false)
        if (result is ApiResult.Success) {
            if (!session.isCurrent(startStamp)) return ApiResult.StaleSession
            val user = result.data.user
            session.login(
                user = Principal(userId = user.userId, authSubject = user.authSubject, displayName = user.displayName),
                accessToken = result.data.accessToken,
            )
            profileFlow.value = user
            saveProfileCacheSafely(user)
        }
        return result
    }

    override suspend fun refreshProfile(): ApiResult<UserProfileDto> {
        val stamp = session.capture().stamp
        val result: ApiResult<UserProfileDto> = api.get(path = "/me", authenticated = true)
        if (result is ApiResult.Success) {
            val published = session.publishIfCurrent(stamp) { profileFlow.value = result.data }
            if (!published) return ApiResult.StaleSession
            saveProfileCacheSafely(result.data)
        }
        return result
    }

    override suspend fun updateProfile(
        displayName: String,
        phone: String,
        expectedRowVersion: Int,
        idempotencyKey: String,
    ): ApiResult<UserProfileDto> {
        val stamp = session.capture().stamp
        val body = api.json.encodeToJsonElement(
            UpdateProfileRequest(
                displayName = displayName.trim(),
                phone = phone.trim(),
                expectedRowVersion = expectedRowVersion,
            )
        )
        val result: ApiResult<UserProfileDto> = api.patch(
            path = "/me",
            payload = body,
            authenticated = true,
            operationKey = idempotencyKey,
        )
        if (result is ApiResult.Success) {
            val published = session.publishIfCurrent(stamp) {
                profileFlow.value = result.data
                session.loginPrincipalMetaOnlyIfNeeded(result.data)
            }
            if (!published) return ApiResult.StaleSession
            saveProfileCacheSafely(result.data)
        }
        return result
    }

    override suspend fun cachedProfile(): CachedProfile? = try {
        localStore.privateCache(CACHE_TYPE, CACHE_ID)?.let { entry ->
            CachedProfile(
                profile = api.json.decodeFromString<UserProfileDto>(entry.payloadJson),
                fetchedAtMillis = entry.fetchedAt,
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    override suspend fun remoteLogout() {
        try {
            api.request(method = HttpMethod.Post, path = "/auth/logout", authenticated = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Best-effort per SD03; local logout always succeeds offline.
        }
    }

    override fun clearInMemoryProfile() {
        profileFlow.value = null
    }

    private suspend fun saveProfileCacheSafely(profile: UserProfileDto) {
        try {
            localStore.savePrivateCache(
                type = CACHE_TYPE,
                id = CACHE_ID,
                payloadJson = api.json.encodeToString(profile),
                version = profile.rowVersion.toLong(),
                fetchedAt = System.currentTimeMillis(),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Never block login/profile flow if local cache write fails.
        }
    }

    private fun SessionStore.loginPrincipalMetaOnlyIfNeeded(updated: UserProfileDto) {
        // Keep generation unchanged; Principal display name refreshes cleanly on next login/refresh.
        // We intentionally expose currentProfile from AuthRepository for immediate reactive UI updates.
    }

    companion object {
        const val CACHE_TYPE = "USER_PROFILE"
        const val CACHE_ID = "me"
    }
}
