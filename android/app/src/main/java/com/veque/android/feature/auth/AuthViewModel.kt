package com.veque.android.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private val EmailPattern = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")
private val PhonePattern = Regex("^0[0-9]{9,10}$")

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
    val succeeded: Boolean = false,
    val isStaffAccount: Boolean = false,
)

data class RegisterUiState(
    val email: String = "",
    val displayName: String = "",
    val phone: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val loading: Boolean = false,
    val error: String? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
    val registeredEmail: String? = null,
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    fun onEmailChange(value: String) {
        _state.update { it.copy(email = value, error = null, fieldErrors = it.fieldErrors - "email") }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value, error = null, fieldErrors = it.fieldErrors - "password") }
    }

    fun submit() {
        val current = _state.value
        if (current.loading) return
        val errors = linkedMapOf<String, String>()
        if (current.email.isBlank()) errors["email"] = "Vui lòng nhập email."
        if (current.password.isEmpty()) errors["password"] = "Vui lòng nhập mật khẩu."
        if (errors.isNotEmpty()) {
            _state.update { it.copy(fieldErrors = errors, error = null) }
            return
        }
        _state.update { it.copy(loading = true, error = null, fieldErrors = emptyMap()) }
        viewModelScope.launch {
            when (val result = authRepository.login(current.email, current.password)) {
                is ApiResult.Success -> _state.update {
                    // Wipe password from UI state immediately after login succeeds.
                    it.copy(
                        password = "",
                        loading = false,
                        succeeded = true,
                        isStaffAccount = result.data.user.staffAssignments.isNotEmpty(),
                        error = null,
                    )
                }
                is ApiResult.Failure -> _state.update {
                    when (val err = result.error) {
                        is AppError.Validation -> it.copy(loading = false, error = err.message, fieldErrors = err.fields)
                        else -> it.copy(loading = false, error = err.message)
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun consumeSuccess() {
        _state.update { it.copy(succeeded = false, isStaffAccount = false) }
    }
}

@HiltViewModel
class RegisterViewModel @Inject constructor(
    private val authRepository: AuthGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(RegisterUiState())
    val state: StateFlow<RegisterUiState> = _state.asStateFlow()

    fun onEmailChange(value: String) {
        _state.update { it.copy(email = value, error = null, fieldErrors = it.fieldErrors - "email") }
    }

    fun onDisplayNameChange(value: String) {
        _state.update { it.copy(displayName = value, error = null, fieldErrors = it.fieldErrors - "displayName") }
    }

    fun onPhoneChange(value: String) {
        _state.update { it.copy(phone = value, error = null, fieldErrors = it.fieldErrors - "phone") }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value, error = null, fieldErrors = it.fieldErrors - "password") }
    }

    fun onConfirmPasswordChange(value: String) {
        _state.update { it.copy(confirmPassword = value, error = null, fieldErrors = it.fieldErrors - "confirmPassword") }
    }

    fun submit() {
        val current = _state.value
        if (current.loading) return
        val errors = linkedMapOf<String, String>()
        val normalizedEmail = current.email.trim().lowercase()
        val normalizedPhone = current.phone.trim().replace(Regex("[\\s\\-]"), "")
        if (!EmailPattern.matches(normalizedEmail)) errors["email"] = "Email không đúng định dạng."
        if (current.displayName.trim().length !in 2..100) errors["displayName"] = "Tên hiển thị phải dài từ 2 đến 100 ký tự."
        if (!PhonePattern.matches(normalizedPhone)) errors["phone"] = "Số điện thoại phải gồm 10–11 chữ số bắt đầu bằng 0."
        val pwdBytes = current.password.toByteArray(Charsets.UTF_8).size
        if (pwdBytes !in 8..72) errors["password"] = "Mật khẩu phải dài từ 8 đến 72 byte UTF-8."
        if (current.confirmPassword != current.password) errors["confirmPassword"] = "Mật khẩu xác nhận không khớp."

        if (errors.isNotEmpty()) {
            _state.update { it.copy(fieldErrors = errors, error = null) }
            return
        }

        _state.update { it.copy(loading = true, error = null, fieldErrors = emptyMap()) }
        viewModelScope.launch {
            when (val result = authRepository.register(normalizedEmail, current.password, current.displayName, normalizedPhone)) {
                is ApiResult.Success -> _state.update {
                    // Never retain passwords after registration completes (SD01).
                    it.copy(
                        password = "",
                        confirmPassword = "",
                        loading = false,
                        registeredEmail = result.data.email,
                    )
                }
                is ApiResult.Failure -> _state.update {
                    when (val err = result.error) {
                        is AppError.Validation -> it.copy(loading = false, error = err.message, fieldErrors = err.fields)
                        else -> it.copy(loading = false, error = err.message)
                    }
                }
                ApiResult.StaleSession -> _state.update { it.copy(loading = false) }
            }
        }
    }

    fun consumeRegistered() {
        _state.update { it.copy(registeredEmail = null) }
    }
}
