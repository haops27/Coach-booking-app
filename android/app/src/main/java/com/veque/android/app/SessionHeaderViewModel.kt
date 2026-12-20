package com.veque.android.app

import androidx.lifecycle.ViewModel
import com.veque.android.core.session.SessionStore
import com.veque.android.feature.auth.AuthGateway
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SessionHeaderViewModel @Inject constructor(
    session: SessionStore,
    authRepository: AuthGateway,
) : ViewModel() {
    val principal = session.currentPrincipal
    val profile = authRepository.currentProfile
}
