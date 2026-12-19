package com.veque.android.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.veque.android.core.network.ApiClient
import com.veque.android.core.network.ApiResult
import com.veque.android.core.session.SessionStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HealthUiState(val loading: Boolean = false, val connected: Boolean = false, val error: String? = null)

@HiltViewModel
class HealthViewModel @Inject constructor(private val api: ApiClient, private val session: SessionStore) : ViewModel() {
    private val mutableState = MutableStateFlow(HealthUiState())
    val state = mutableState.asStateFlow()
    fun check() {
        if (mutableState.value.loading) return
        mutableState.value = HealthUiState(loading = true)
        val stamp = session.capture().stamp
        viewModelScope.launch {
            val result = api.health()
            session.publishIfCurrent(stamp) {
                mutableState.value = when (result) {
                    is ApiResult.Success -> if (result.data.status == "ok" && result.data.database == "up")
                        HealthUiState(connected = true) else HealthUiState(error = "Dịch vụ chưa sẵn sàng.")
                    is ApiResult.Failure -> HealthUiState(error = result.error.message)
                    ApiResult.StaleSession -> HealthUiState()
                }
            }
        }
    }
}
