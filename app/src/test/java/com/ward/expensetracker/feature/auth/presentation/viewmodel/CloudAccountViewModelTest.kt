package com.ward.expensetracker.feature.auth.presentation.viewmodel

import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthOperationResult
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.feature.auth.domain.model.GoogleSignInPrompter
import com.ward.expensetracker.feature.auth.domain.model.PendingAccountLink
import com.ward.expensetracker.feature.auth.domain.repository.AuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CloudAccountViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun registrationValidationRejectsInvalidInputsBeforeCallingRepository() = runTest {
        val repo = FakeAuthRepository()
        val vm = CloudAccountViewModel(repo)

        vm.openAuthDialog(AuthDialogTab.CREATE_ACCOUNT)
        vm.submitEmailAuth()
        assertEquals(AuthValidationError.EMAIL_EMPTY, vm.uiState.value.authDialog.emailError)
        assertEquals(AuthValidationError.PASSWORD_EMPTY, vm.uiState.value.authDialog.passwordError)
        assertEquals(0, repo.registerCalls)

        vm.onEmailChanged("not-an-email")
        vm.onPasswordChanged("123")
        vm.submitEmailAuth()
        assertEquals(AuthValidationError.EMAIL_INVALID, vm.uiState.value.authDialog.emailError)
        assertEquals(AuthValidationError.PASSWORD_TOO_SHORT, vm.uiState.value.authDialog.passwordError)
        assertEquals(0, repo.registerCalls)

        vm.onEmailChanged("user@example.com")
        vm.onPasswordChanged("password123")
        vm.onConfirmPasswordChanged("different123")
        vm.submitEmailAuth()
        assertEquals(
            AuthValidationError.PASSWORDS_DO_NOT_MATCH,
            vm.uiState.value.authDialog.confirmPasswordError
        )
        assertEquals(0, repo.registerCalls)
    }

    @Test
    fun emailSignInAndSignOutUpdateNoticesErrorsAndSession() = runTest {
        val repo = FakeAuthRepository()
        val vm = CloudAccountViewModel(repo)

        vm.openAuthDialog(AuthDialogTab.SIGN_IN)
        vm.onEmailChanged("alice@example.com")
        vm.onPasswordChanged("wrong")
        repo.nextSignInResult = AuthOperationResult.Failure(AuthError.InvalidCredentials)

        vm.submitEmailAuth()
        advanceUntilIdle()

        assertTrue(vm.uiState.value.authDialog.isVisible)
        assertEquals(AuthError.InvalidCredentials, vm.uiState.value.authDialog.authError)

        val alice = CloudAccountUser(
            uid = "uid-1",
            email = "alice@example.com",
            displayName = null,
            isEmailVerified = false,
            providers = setOf(AuthProviderType.EMAIL_PASSWORD)
        )
        repo.nextSignInResult = AuthOperationResult.Success(alice)
        vm.onPasswordChanged("correct-password")
        vm.submitEmailAuth()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.authDialog.isVisible)
        assertEquals(CloudAccountNotice.SIGNED_IN, vm.uiState.value.statusNotice)
        assertEquals(AuthSessionState.Authenticated(alice), vm.uiState.value.sessionState)

        vm.signOut()
        advanceUntilIdle()

        assertEquals(AuthSessionState.LocalOnly, vm.uiState.value.sessionState)
        assertEquals(CloudAccountNotice.SIGNED_OUT, vm.uiState.value.statusNotice)
    }

    @Test
    fun googleCollisionOpensLinkDialogAndResolvesOrCancelsCleanly() = runTest {
        val repo = FakeAuthRepository()
        val vm = CloudAccountViewModel(repo)

        repo.nextGoogleResult = AuthOperationResult.Failure(
            AuthError.AccountLinkingConflict(
                email = "alice@example.com",
                existingProviders = setOf(AuthProviderType.EMAIL_PASSWORD),
                canResolveWithPassword = true
            )
        )
        vm.continueWithGoogle(GoogleSignInPrompter { error("not called in fake") })
        advanceUntilIdle()

        val linkDialog = vm.uiState.value.linkDialog
        assertNotNull(linkDialog)
        assertEquals("alice@example.com", linkDialog?.email)
        assertTrue(linkDialog?.isEmailLocked == true)

        // Empty password validates locally.
        vm.submitAccountLinkResolution()
        assertEquals(AuthValidationError.PASSWORD_EMPTY, vm.uiState.value.linkDialog?.passwordError)

        val linkedUser = CloudAccountUser(
            uid = "uid-1",
            email = "alice@example.com",
            displayName = "Alice",
            isEmailVerified = true,
            providers = setOf(AuthProviderType.EMAIL_PASSWORD, AuthProviderType.GOOGLE)
        )
        repo.nextResolveLinkResult = AuthOperationResult.Success(linkedUser)
        vm.onLinkDialogPasswordChanged("secret123")
        vm.submitAccountLinkResolution()
        advanceUntilIdle()

        assertNull(vm.uiState.value.linkDialog)
        assertEquals(CloudAccountNotice.LINKED_GOOGLE, vm.uiState.value.statusNotice)
        assertEquals(AuthSessionState.Authenticated(linkedUser), vm.uiState.value.sessionState)

        // Verify cancel path clears pending link.
        repo.nextGoogleResult = AuthOperationResult.Failure(
            AuthError.AccountLinkingConflict(email = "bob@example.com")
        )
        vm.continueWithGoogle(GoogleSignInPrompter { error("not called in fake") })
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.linkDialog)

        vm.cancelAccountLinkDialog()
        assertNull(vm.uiState.value.linkDialog)
        assertEquals(1, repo.clearPendingCalls)
    }

    private class FakeAuthRepository : AuthRepository {
        private val _session = MutableStateFlow<AuthSessionState>(AuthSessionState.LocalOnly)
        override val sessionState: StateFlow<AuthSessionState> = _session

        private val _pending = MutableStateFlow<PendingAccountLink?>(null)
        override val pendingAccountLink: StateFlow<PendingAccountLink?> = _pending

        var registerCalls = 0
        var clearPendingCalls = 0
        var nextSignInResult: AuthOperationResult<CloudAccountUser> =
            AuthOperationResult.Failure(AuthError.Unexpected)
        var nextGoogleResult: AuthOperationResult<CloudAccountUser> =
            AuthOperationResult.Failure(AuthError.Unexpected)
        var nextResolveLinkResult: AuthOperationResult<CloudAccountUser> =
            AuthOperationResult.Failure(AuthError.Unexpected)

        override fun isCloudAuthAvailable(): Boolean = true

        override suspend fun registerWithEmail(
            email: String,
            password: String
        ): AuthOperationResult<CloudAccountUser> {
            registerCalls++
            return nextSignInResult.also {
                if (it is AuthOperationResult.Success) _session.value = AuthSessionState.Authenticated(it.data)
            }
        }

        override suspend fun signInWithEmail(
            email: String,
            password: String
        ): AuthOperationResult<CloudAccountUser> = nextSignInResult.also {
            if (it is AuthOperationResult.Success) _session.value = AuthSessionState.Authenticated(it.data)
        }

        override suspend fun signInWithGoogle(
            prompter: GoogleSignInPrompter
        ): AuthOperationResult<CloudAccountUser> = nextGoogleResult.also {
            if (it is AuthOperationResult.Success) _session.value = AuthSessionState.Authenticated(it.data)
        }

        override suspend fun linkGoogleAccount(
            prompter: GoogleSignInPrompter
        ): AuthOperationResult<CloudAccountUser> = AuthOperationResult.Failure(AuthError.Unexpected)

        override suspend fun resolvePendingLinkWithPassword(
            email: String,
            password: String
        ): AuthOperationResult<CloudAccountUser> = nextResolveLinkResult.also {
            if (it is AuthOperationResult.Success) _session.value = AuthSessionState.Authenticated(it.data)
        }

        override fun clearPendingAccountLink() {
            clearPendingCalls++
            _pending.value = null
        }

        override suspend fun sendEmailVerification(): AuthOperationResult<Unit> =
            AuthOperationResult.Success(Unit)

        override suspend fun reloadCurrentUser(): AuthOperationResult<CloudAccountUser> =
            AuthOperationResult.Failure(AuthError.NotSignedIn)

        override suspend fun sendPasswordResetEmail(email: String): AuthOperationResult<Unit> =
            AuthOperationResult.Success(Unit)

        override suspend fun signOut(): AuthOperationResult<Unit> {
            _session.value = AuthSessionState.LocalOnly
            return AuthOperationResult.Success(Unit)
        }
    }
}
