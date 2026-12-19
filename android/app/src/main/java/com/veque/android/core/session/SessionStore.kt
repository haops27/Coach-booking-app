package com.veque.android.core.session

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class Principal(val userId: String, val authSubject: String, val displayName: String)
data class SessionStamp(val ownerAuthSubject: String?, val generation: Long)

/** Token is intentionally excluded from StateFlow, persistence and toString(). */
class RequestSession(val stamp: SessionStamp, internal val accessToken: String?) {
    override fun toString() = "RequestSession(stamp=$stamp, token=REDACTED)"
}

@Singleton
class SessionStore @Inject constructor() {
    private val principal = MutableStateFlow<Principal?>(null)
    val currentPrincipal: StateFlow<Principal?> = principal.asStateFlow()
    private var token: String? = null
    private var generation = 0L

    @Synchronized fun login(user: Principal, accessToken: String) {
        require(user.authSubject.isNotBlank() && user.authSubject != "PUBLIC")
        require(accessToken.isNotBlank())
        generation++
        token = accessToken
        principal.value = user
    }

    @Synchronized fun logout() {
        // Invalidate first. Every async consumer checks its stamp before publishing.
        generation++
        token = null
        principal.value = null
    }

    @Synchronized fun capture() = RequestSession(
        SessionStamp(principal.value?.authSubject, generation), token
    )

    @Synchronized fun isCurrent(stamp: SessionStamp) = stamp == capture().stamp

    /** Caller must not suspend inside this atomic session check + publication. */
    @Synchronized fun publishIfCurrent(stamp: SessionStamp, publish: () -> Unit): Boolean {
        if (!isCurrent(stamp)) return false
        publish()
        return true
    }
}
