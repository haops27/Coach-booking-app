package com.veque.android

import com.veque.android.core.local.AccountLocalStore
import com.veque.android.core.local.LocalCacheEntity
import com.veque.android.core.local.LocalDao
import com.veque.android.core.local.LocalDraftEntity
import com.veque.android.core.local.PendingOperationEntity
import com.veque.android.core.network.ApiResult
import com.veque.android.core.network.AppError
import com.veque.android.core.session.Principal
import com.veque.android.core.session.SessionStore
import com.veque.android.feature.auth.AuthGateway
import com.veque.android.feature.auth.CachedProfile
import com.veque.android.feature.auth.LoginResponse
import com.veque.android.feature.auth.LoginViewModel
import com.veque.android.feature.auth.LogoutUseCase
import com.veque.android.feature.auth.ProfileViewModel
import com.veque.android.feature.auth.RegisterResponse
import com.veque.android.feature.auth.RegisterViewModel
import com.veque.android.feature.auth.StaffAssignmentDto
import com.veque.android.feature.auth.StaffPermissionsDto
import com.veque.android.feature.auth.UserProfileDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeAuthGateway(private val session: SessionStore) : AuthGateway {
    private val _profile = MutableStateFlow<UserProfileDto?>(null)
    override val currentProfile: StateFlow<UserProfileDto?> = _profile.asStateFlow()

    var nextRegisterResult: ApiResult<RegisterResponse>? = null
    var nextLoginResult: ApiResult<LoginResponse>? = null
    var nextRefreshResult: ApiResult<UserProfileDto>? = null
    var nextUpdateResult: ApiResult<UserProfileDto>? = null
    var recordedIdempotencyKeys = mutableListOf<String>()
    var remoteLogoutCalls = 0
    var remoteLogoutThrows = false

    fun seedProfile(profile: UserProfileDto) {
        _profile.value = profile
    }

    override suspend fun register(email: String, password: String, displayName: String, phone: String): ApiResult<RegisterResponse> =
        nextRegisterResult ?: ApiResult.Failure(AppError.ServerFailure("unset"))

    override suspend fun login(email: String, password: String): ApiResult<LoginResponse> {
        val result = nextLoginResult ?: return ApiResult.Failure(AppError.ServerFailure("unset"))
        if (result is ApiResult.Success) {
            val u = result.data.user
            session.login(Principal(u.userId, u.authSubject, u.displayName), result.data.accessToken)
            _profile.value = u
        }
        return result
    }

    override suspend fun refreshProfile(): ApiResult<UserProfileDto> {
        val result = nextRefreshResult ?: return ApiResult.Failure(AppError.ServerFailure("unset"))
        if (result is ApiResult.Success) _profile.value = result.data
        return result
    }

    override suspend fun updateProfile(
        displayName: String,
        phone: String,
        expectedRowVersion: Int,
        idempotencyKey: String,
    ): ApiResult<UserProfileDto> {
        recordedIdempotencyKeys += idempotencyKey
        val result = nextUpdateResult ?: return ApiResult.Failure(AppError.ServerFailure("unset"))
        if (result is ApiResult.Success) _profile.value = result.data
        return result
    }

    override suspend fun cachedProfile(): CachedProfile? = null

    override suspend fun remoteLogout() {
        remoteLogoutCalls++
        if (remoteLogoutThrows) error("offline")
    }

    override fun clearInMemoryProfile() {
        _profile.value = null
    }
}

private class FakeLocalDao : LocalDao {
    val drafts = mutableListOf<LocalDraftEntity>()
    val caches = mutableListOf<LocalCacheEntity>()
    val operations = mutableListOf<PendingOperationEntity>()
    val clearedOwners = mutableListOf<String>()

    override suspend fun saveDraft(draft: LocalDraftEntity) {
        drafts.removeAll { it.ownerAuthSubject == draft.ownerAuthSubject && it.draftId == draft.draftId }
        drafts += draft
    }

    override suspend fun draft(owner: String, id: String): LocalDraftEntity? =
        drafts.firstOrNull { it.ownerAuthSubject == owner && it.draftId == id }

    override suspend fun draftCount(owner: String): Int =
        drafts.count { it.ownerAuthSubject == owner }

    override suspend fun deleteDraft(owner: String, id: String) {
        drafts.removeAll { it.ownerAuthSubject == owner && it.draftId == id }
    }

    override suspend fun saveCache(cache: LocalCacheEntity) {
        caches.removeAll { it.ownerAuthSubject == cache.ownerAuthSubject && it.entityType == cache.entityType && it.entityId == cache.entityId }
        caches += cache
    }

    override suspend fun cache(owner: String, type: String, id: String): LocalCacheEntity? =
        caches.firstOrNull { it.ownerAuthSubject == owner && it.entityType == type && it.entityId == id }

    override suspend fun prepare(operation: PendingOperationEntity) {
        operations += operation
    }

    override suspend fun operation(owner: String, type: String, key: String): PendingOperationEntity? =
        operations.firstOrNull { it.ownerAuthSubject == owner && it.operationType == type && it.clientKey == key }

    override suspend fun listOperations(owner: String): List<PendingOperationEntity> =
        operations.filter { it.ownerAuthSubject == owner }

    override suspend fun pendingOperationCount(owner: String): Int =
        operations.count { it.ownerAuthSubject == owner && it.sendState in setOf("NOT_SENT", "SENDING", "UNKNOWN") }

    override suspend fun updateOperation(owner: String, type: String, key: String, state: String, at: Long) {
        val idx = operations.indexOfFirst { it.ownerAuthSubject == owner && it.operationType == type && it.clientKey == key }
        if (idx >= 0) {
            operations[idx] = operations[idx].copy(sendState = state, lastAttemptAt = at)
        }
    }

    override suspend fun deleteOperation(owner: String, type: String, key: String) {
        operations.removeAll { it.ownerAuthSubject == owner && it.operationType == type && it.clientKey == key }
    }

    override suspend fun clearPrivateCache(owner: String) {
        clearedOwners += owner
        caches.removeAll { it.ownerAuthSubject == owner }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun sampleProfile(
        version: Int = 1,
        staffAssignments: List<StaffAssignmentDto> = emptyList(),
    ) = UserProfileDto(
        userId = "u1",
        authSubject = "subject-1",
        email = "customer1@example.test",
        displayName = "Khách A",
        phone = "0912345678",
        rowVersion = version,
        staffAssignments = staffAssignments,
    )

    @Test
    fun loginSuccessWipesPasswordAndStoresSession() = runTest {
        val session = SessionStore()
        val gateway = FakeAuthGateway(session)
        gateway.nextLoginResult = ApiResult.Success(
            LoginResponse(accessToken = "tok-123", expiresAt = "2027-01-01T00:00:00Z", user = sampleProfile())
        )
        val vm = LoginViewModel(gateway)
        vm.onEmailChange("customer1@example.test")
        vm.onPasswordChange("SecretPass123!")
        vm.submit()
        advanceUntilIdle()

        assertTrue(vm.state.value.succeeded)
        assertFalse(vm.state.value.isStaffAccount)
        assertEquals("", vm.state.value.password)
        assertEquals("subject-1", session.currentPrincipal.value?.authSubject)
        assertEquals("customer1@example.test", gateway.currentProfile.value?.email)
    }

    @Test
    fun loginSuccessMarksStaffAccountWhenAssignmentsPresent() = runTest {
        val session = SessionStore()
        val gateway = FakeAuthGateway(session)
        val staffAssignment = StaffAssignmentDto(
            staffId = "s1",
            operatorId = "op-a",
            operatorName = "Nhà xe A",
            scope = "ALL_TRIPS",
            permissions = StaffPermissionsDto(canManageTrips = true),
        )
        gateway.nextLoginResult = ApiResult.Success(
            LoginResponse(
                accessToken = "tok-staff",
                expiresAt = "2027-01-01T00:00:00Z",
                user = sampleProfile(staffAssignments = listOf(staffAssignment)),
            )
        )
        val vm = LoginViewModel(gateway)
        vm.onEmailChange("staff@example.test")
        vm.onPasswordChange("SecretPass123!")
        vm.submit()
        advanceUntilIdle()

        assertTrue(vm.state.value.succeeded)
        assertTrue(vm.state.value.isStaffAccount)
        assertEquals("", vm.state.value.password)

        vm.consumeSuccess()
        assertFalse(vm.state.value.succeeded)
        assertFalse(vm.state.value.isStaffAccount)
    }

    @Test
    fun loginFailureShowsGenericErrorWithoutClearingEmail() = runTest {
        val session = SessionStore()
        val gateway = FakeAuthGateway(session)
        gateway.nextLoginResult = ApiResult.Failure(AppError.Unauthorized("Email hoặc mật khẩu không đúng."))
        val vm = LoginViewModel(gateway)
        vm.onEmailChange("customer1@example.test")
        vm.onPasswordChange("wrong-password")
        vm.submit()
        advanceUntilIdle()

        assertFalse(vm.state.value.succeeded)
        assertEquals("customer1@example.test", vm.state.value.email)
        assertEquals("Email hoặc mật khẩu không đúng.", vm.state.value.error)
        assertNull(session.currentPrincipal.value)
    }

    @Test
    fun registerValidationKeepsFieldsAndClearsPasswordsOnSuccess() = runTest {
        val session = SessionStore()
        val gateway = FakeAuthGateway(session)
        val vm = RegisterViewModel(gateway)
        vm.onEmailChange("huong@example.test")
        vm.onDisplayNameChange("Nguyễn Thị Hương")
        vm.onPhoneChange("0912")
        vm.onPasswordChange("Password123!")
        vm.onConfirmPasswordChange("Mismatch!")
        vm.submit()

        assertEquals("huong@example.test", vm.state.value.email)
        assertTrue(vm.state.value.fieldErrors.containsKey("phone"))
        assertTrue(vm.state.value.fieldErrors.containsKey("confirmPassword"))

        gateway.nextRegisterResult = ApiResult.Success(
            RegisterResponse("u2", "subject-2", "huong@example.test", "Nguyễn Thị Hương", "0912345678")
        )
        vm.onPhoneChange("0912345678")
        vm.onConfirmPasswordChange("Password123!")
        vm.submit()
        advanceUntilIdle()

        assertEquals("huong@example.test", vm.state.value.registeredEmail)
        assertEquals("", vm.state.value.password)
        assertEquals("", vm.state.value.confirmPassword)
    }

    @Test
    fun profileReusesIdempotencyKeyOnConnectivityRetryAndHandlesVersionConflict() = runTest {
        val session = SessionStore()
        val gateway = FakeAuthGateway(session)
        val dao = FakeLocalDao()
        val store = AccountLocalStore(dao, session)
        val logout = LogoutUseCase(gateway, session, store)

        val initial = sampleProfile(version = 1)
        session.login(Principal(initial.userId, initial.authSubject, initial.displayName), "tok-1")
        gateway.seedProfile(initial)

        val vm = ProfileViewModel(gateway, logout)
        vm.onDisplayNameChange("Khách Mới")
        vm.onPhoneChange("0987654321")

        // First attempt hits connectivity timeout -> retrying same edit must reuse same Idempotency-Key.
        gateway.nextUpdateResult = ApiResult.Failure(AppError.Connectivity("Mất mạng"))
        vm.saveProfile()
        advanceUntilIdle()

        vm.saveProfile()
        advanceUntilIdle()
        assertEquals(2, gateway.recordedIdempotencyKeys.size)
        assertEquals(gateway.recordedIdempotencyKeys[0], gateway.recordedIdempotencyKeys[1])

        // Version conflict triggers reload prompt and clears the key.
        gateway.nextUpdateResult = ApiResult.Failure(AppError.VersionConflict("Dữ liệu cũ", "VERSION_CONFLICT"))
        vm.saveProfile()
        advanceUntilIdle()
        assertTrue(vm.state.value.versionConflict)
        assertEquals("Khách Mới", vm.state.value.displayNameInput)
    }

    @Test
    fun logoutOfflineBumpsGenerationClearsPrivateCacheAndPreservesPendingOps() = runTest {
        val session = SessionStore()
        val gateway = FakeAuthGateway(session)
        val dao = FakeLocalDao()
        val store = AccountLocalStore(dao, session)
        val logout = LogoutUseCase(gateway, session, store)

        val user = sampleProfile()
        session.login(Principal(user.userId, user.authSubject, user.displayName), "tok-a")
        gateway.seedProfile(user)
        val oldStamp = session.capture().stamp
        store.saveDraft("d1", "BOOKING", "{}", 1L)
        store.savePrivateCache("USER_PROFILE", "me", "{}", 1L, 1L)
        store.prepare("SUBMIT", "k1", "h1", "{}")
        gateway.remoteLogoutThrows = true

        val pending = logout.pendingWork()
        assertTrue(pending.hasPendingWork)
        assertEquals(1, pending.draftCount)
        assertEquals(1, pending.pendingOperationCount)

        logout.invoke()

        assertNull(session.currentPrincipal.value)
        assertNull(gateway.currentProfile.value)
        assertFalse(session.isCurrent(oldStamp))
        assertEquals(listOf("subject-1"), dao.clearedOwners)
        assertEquals(1, dao.draftCount("subject-1"))
        assertEquals(1, dao.pendingOperationCount("subject-1"))
    }
}
