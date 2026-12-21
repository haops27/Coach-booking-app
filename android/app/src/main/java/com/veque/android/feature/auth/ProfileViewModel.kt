package com.veque.android.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.local.PendingWorkSummary
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

private val ProfilePhonePattern = Regex("^0[0-9]{9,10}$")

data class ProfileUiState(
    val loading: Boolean = false,
    val saving: Boolean = false,
    val profile: UserProfileDto? = null,
    val displayNameInput: String = "",
    val phoneInput: String = "",
    val isOffline: Boolean = false,
    val fetchedAt: Instant? = null,
    val error: String? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
    val versionConflict: Boolean = false,
    val savedNotice: Boolean = false,
    val showLogoutDialog: Boolean = false,
    val pendingWork: PendingWorkSummary = PendingWorkSummary(0, 0),
    val loggedOut: Boolean = false,
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val authRepository: AuthGateway,
    private val logoutUseCase: LogoutUseCase,
) : ViewModel() {
    private val _state = MutableStateFlow(ProfileUiState(profile = authRepository.currentProfile.value))
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    // Keeps the same Idempotency-Key when retrying an unchanged payload after transient network failure.
    private var lastEditFingerprint: String? = null
    private var currentIdempotencyKey: String? = null

    init {
        authRepository.currentProfile.value?.let { existing ->
            _state.update {
                it.copy(
                    profile = existing,
                    displayNameInput = existing.displayName,
                    phoneInput = existing.phone,
                    fetchedAt = Instant.now(),
                )
            }
        }
    }

    fun loadProfile() {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true, error = null, versionConflict = false) }
        viewModelScope.launch {
            when (val result = authRepository.refreshProfile()) {
                is ApiResult.Success -> {
                    val p = result.data
                    currentIdempotencyKey = null
                    lastEditFingerprint = null
                    _state.update {
                        it.copy(
                            loading = false,
                            profile = p,
                            displayNameInput = p.displayName,
                            phoneInput = p.phone,
                            isOffline = false,
                            fetchedAt = Instant.now(),
                            error = null,
                            fieldErrors = emptyMap(),
                            versionConflict = false,
                        )
                    }
                }
                is ApiResult.Failure -> {
                    val cached = authRepository.cachedProfile()
                    _state.update {
                        val fallback = it.profile ?: cached?.profile
                        it.copy(
                            loading = false,
                            profile = fallback,
                            displayNameInput = if (it.displayNameInput.isEmpty() && fallback != null) fallback.displayName else it.displayNameInput,
                            phoneInput = if (it.phoneInput.isEmpty() && fallback != null) fallback.phone else it.phoneInput,
                            isOffline = result.error is AppError.Connectivity,
                            fetchedAt = cached?.fetchedAtMillis?.let(Instant::ofEpochMilli) ?: it.fetchedAt,
                            error = result.error.message,
                        )
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun onDisplayNameChange(value: String) {
        _state.update {
            it.copy(
                displayNameInput = value,
                savedNotice = false,
                error = null,
                fieldErrors = it.fieldErrors - "displayName",
            )
        }
    }

    fun onPhoneChange(value: String) {
        _state.update {
            it.copy(
                phoneInput = value,
                savedNotice = false,
                error = null,
                fieldErrors = it.fieldErrors - "phone",
            )
        }
    }

    fun saveProfile() {
        val current = _state.value
        val profile = current.profile ?: return
        if (current.saving) return

        val name = current.displayNameInput.trim()
        val phone = current.phoneInput.trim().replace(Regex("[\\s\\-]"), "")
        val errors = linkedMapOf<String, String>()
        if (name.length !in 2..100) errors["displayName"] = "Tên hiển thị phải dài từ 2 đến 100 ký tự."
        if (!ProfilePhonePattern.matches(phone)) errors["phone"] = "Số điện thoại phải gồm 10–11 chữ số bắt đầu bằng 0."
        if (errors.isNotEmpty()) {
            _state.update { it.copy(fieldErrors = errors, savedNotice = false) }
            return
        }

        val fingerprint = "$name|$phone|${profile.rowVersion}"
        val key = if (fingerprint == lastEditFingerprint && currentIdempotencyKey != null) {
            currentIdempotencyKey!!
        } else {
            UUID.randomUUID().toString().also {
                lastEditFingerprint = fingerprint
                currentIdempotencyKey = it
            }
        }

        _state.update { it.copy(saving = true, error = null, fieldErrors = emptyMap(), savedNotice = false, versionConflict = false) }
        viewModelScope.launch {
            when (val result = authRepository.updateProfile(name, phone, profile.rowVersion, key)) {
                is ApiResult.Success -> {
                    val updated = result.data
                    currentIdempotencyKey = null
                    lastEditFingerprint = null
                    _state.update {
                        it.copy(
                            saving = false,
                            profile = updated,
                            displayNameInput = updated.displayName,
                            phoneInput = updated.phone,
                            isOffline = false,
                            fetchedAt = Instant.now(),
                            savedNotice = true,
                        )
                    }
                }
                is ApiResult.Failure -> _state.update {
                    when (val err = result.error) {
                        is AppError.Validation -> it.copy(saving = false, error = err.message, fieldErrors = err.fields)
                        is AppError.VersionConflict -> {
                            currentIdempotencyKey = null
                            lastEditFingerprint = null
                            it.copy(saving = false, error = err.message, versionConflict = true)
                        }
                        else -> it.copy(saving = false, error = err.message)
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(saving = false) }
            }
        }
    }

    fun requestLogout() {
        viewModelScope.launch {
            val pending = logoutUseCase.pendingWork()
            _state.update { it.copy(showLogoutDialog = true, pendingWork = pending) }
        }
    }

    fun dismissLogoutDialog() {
        _state.update { it.copy(showLogoutDialog = false) }
    }

    fun confirmLogout() {
        viewModelScope.launch {
            _state.update { it.copy(showLogoutDialog = false) }
            logoutUseCase.invoke()
            currentIdempotencyKey = null
            lastEditFingerprint = null
            _state.update { ProfileUiState(loggedOut = true) }
        }
    }

    fun consumeLoggedOut() {
        _state.update { it.copy(loggedOut = false) }
    }
}
