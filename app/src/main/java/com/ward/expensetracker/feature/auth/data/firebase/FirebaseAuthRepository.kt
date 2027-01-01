package com.ward.expensetracker.feature.auth.data.firebase

import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthOperationResult
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.feature.auth.domain.model.GoogleIdTokenOutcome
import com.ward.expensetracker.feature.auth.domain.model.GoogleSignInPrompter
import com.ward.expensetracker.feature.auth.domain.model.PendingAccountLink
import com.ward.expensetracker.feature.auth.domain.repository.AuthRepository
import com.ward.expensetracker.feature.auth.domain.repository.AuthSessionGuard
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Singleton
class FirebaseAuthRepository internal constructor(
    private val runtimeAvailability: FirebaseRuntimeAvailability,
    private val authGateway: FirebaseAuthGateway,
    private val googleCredentialCleaner: GoogleCredentialCleaner,
    private val observerScope: CoroutineScope
) : AuthRepository, AuthSessionGuard {

    @Inject
    constructor(
        runtimeAvailability: FirebaseRuntimeAvailability,
        authGateway: FirebaseAuthGateway,
        googleCredentialCleaner: GoogleCredentialCleaner
    ) : this(
        runtimeAvailability = runtimeAvailability,
        authGateway = authGateway,
        googleCredentialCleaner = googleCredentialCleaner,
        observerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    private val linkStateLock = Any()
    private var pendingCredential: PendingLinkCredential? = null
    private var observationJob: Job? = null

    private val _sessionState = MutableStateFlow<AuthSessionState>(initialSessionState())
    override val sessionState: StateFlow<AuthSessionState> = _sessionState.asStateFlow()

    private val _pendingAccountLink = MutableStateFlow<PendingAccountLink?>(null)
    override val pendingAccountLink: StateFlow<PendingAccountLink?> =
        _pendingAccountLink.asStateFlow()

    init {
        startSessionObservationIfConfigured()
    }

    override fun isCloudAuthAvailable(): Boolean =
        runtimeAvailability.checkStatus() is FirebaseConfigurationStatus.Configured

    override fun isUidActiveNow(expectedUid: String): Boolean {
        if (expectedUid.isBlank()) return false
        if (runtimeAvailability.checkStatus() !is FirebaseConfigurationStatus.Configured) {
            return false
        }
        return authGateway.currentUser()?.uid == expectedUid
    }

    override suspend fun registerWithEmail(
        email: String,
        password: String
    ): AuthOperationResult<CloudAccountUser> {
        if (!isCloudAuthAvailable()) {
            return AuthOperationResult.Failure(AuthError.FirebaseNotConfigured)
        }
        val normalizedEmail = email.trim()
        if (normalizedEmail.isEmpty()) {
            return AuthOperationResult.Failure(AuthError.InvalidEmail)
        }
        return when (val outcome = authGateway.registerWithEmail(normalizedEmail, password)) {
            is GatewayAuthOutcome.Success -> {
                clearPendingAccountLink()
                _sessionState.value = AuthSessionState.Authenticated(outcome.value)
                AuthOperationResult.Success(outcome.value)
            }
            is GatewayAuthOutcome.Failure -> AuthOperationResult.Failure(outcome.error)
            is GatewayAuthOutcome.AccountCollision -> AuthOperationResult.Failure(
                AuthError.EmailAlreadyInUse
            )
        }
    }

    override suspend fun signInWithEmail(
        email: String,
        password: String
    ): AuthOperationResult<CloudAccountUser> {
        if (!isCloudAuthAvailable()) {
            return AuthOperationResult.Failure(AuthError.FirebaseNotConfigured)
        }
        val normalizedEmail = email.trim()
        if (normalizedEmail.isEmpty()) {
            return AuthOperationResult.Failure(AuthError.InvalidEmail)
        }
        return when (val outcome = authGateway.signInWithEmail(normalizedEmail, password)) {
            is GatewayAuthOutcome.Success -> {
                clearPendingAccountLink()
                _sessionState.value = AuthSessionState.Authenticated(outcome.value)
                AuthOperationResult.Success(outcome.value)
            }
            is GatewayAuthOutcome.Failure -> AuthOperationResult.Failure(outcome.error)
            is GatewayAuthOutcome.AccountCollision -> AuthOperationResult.Failure(
                AuthError.AccountLinkingConflict(
                    email = outcome.email,
                    existingProviders = outcome.existingProviders,
                    canResolveWithPassword = false
                )
            )
        }
    }

    override suspend fun signInWithGoogle(
        prompter: GoogleSignInPrompter
    ): AuthOperationResult<CloudAccountUser> {
        val status = runtimeAvailability.checkStatus()
        if (status !is FirebaseConfigurationStatus.Configured) {
            return AuthOperationResult.Failure(AuthError.FirebaseNotConfigured)
        }
        val webClientId = status.webClientId
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return AuthOperationResult.Failure(AuthError.GoogleSignInUnavailable)

        val idToken = when (val tokenOutcome = prompter.requestGoogleIdToken(webClientId)) {
            is GoogleIdTokenOutcome.TokenReceived -> tokenOutcome.idToken
            GoogleIdTokenOutcome.Cancelled ->
                return AuthOperationResult.Failure(AuthError.GoogleSignInCancelled)
            GoogleIdTokenOutcome.Unavailable ->
                return AuthOperationResult.Failure(AuthError.GoogleSignInUnavailable)
            GoogleIdTokenOutcome.Failed ->
                return AuthOperationResult.Failure(AuthError.Unexpected)
        }

        return when (val authOutcome = authGateway.signInWithGoogleIdToken(idToken)) {
            is GatewayAuthOutcome.Success -> {
                clearPendingAccountLink()
                _sessionState.value = AuthSessionState.Authenticated(authOutcome.value)
                AuthOperationResult.Success(authOutcome.value)
            }
            is GatewayAuthOutcome.AccountCollision -> {
                synchronized(linkStateLock) {
                    pendingCredential = authOutcome.pendingCredential
                    _pendingAccountLink.value = PendingAccountLink(
                        email = authOutcome.email,
                        providerToLink = AuthProviderType.GOOGLE,
                        existingProviders = authOutcome.existingProviders
                    )
                }
                AuthOperationResult.Failure(
                    AuthError.AccountLinkingConflict(
                        email = authOutcome.email,
                        existingProviders = authOutcome.existingProviders,
                        canResolveWithPassword = true
                    )
                )
            }
            is GatewayAuthOutcome.Failure -> AuthOperationResult.Failure(authOutcome.error)
        }
    }

    override suspend fun linkGoogleAccount(
        prompter: GoogleSignInPrompter
    ): AuthOperationResult<CloudAccountUser> {
        val status = runtimeAvailability.checkStatus()
        if (status !is FirebaseConfigurationStatus.Configured) {
            return AuthOperationResult.Failure(AuthError.FirebaseNotConfigured)
        }
        val currentUser = authGateway.currentUser()
            ?: return AuthOperationResult.Failure(AuthError.NotSignedIn)
        if (AuthProviderType.GOOGLE in currentUser.providers) {
            return AuthOperationResult.Failure(AuthError.ProviderAlreadyLinked)
        }
        val webClientId = status.webClientId
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return AuthOperationResult.Failure(AuthError.GoogleSignInUnavailable)

        val idToken = when (val tokenOutcome = prompter.requestGoogleIdToken(webClientId)) {
            is GoogleIdTokenOutcome.TokenReceived -> tokenOutcome.idToken
            GoogleIdTokenOutcome.Cancelled ->
                return AuthOperationResult.Failure(AuthError.GoogleSignInCancelled)
            GoogleIdTokenOutcome.Unavailable ->
                return AuthOperationResult.Failure(AuthError.GoogleSignInUnavailable)
            GoogleIdTokenOutcome.Failed ->
                return AuthOperationResult.Failure(AuthError.Unexpected)
        }

        return when (val linkOutcome = authGateway.linkGoogleIdToken(idToken)) {
            is GatewayAuthOutcome.Success -> {
                _sessionState.value = AuthSessionState.Authenticated(linkOutcome.value)
                AuthOperationResult.Success(linkOutcome.value)
            }
            is GatewayAuthOutcome.Failure -> AuthOperationResult.Failure(linkOutcome.error)
            is GatewayAuthOutcome.AccountCollision -> AuthOperationResult.Failure(
                AuthError.CredentialAlreadyLinkedToAnotherAccount
            )
        }
    }

    override suspend fun resolvePendingLinkWithPassword(
        email: String,
        password: String
    ): AuthOperationResult<CloudAccountUser> {
        if (!isCloudAuthAvailable()) {
            return AuthOperationResult.Failure(AuthError.FirebaseNotConfigured)
        }
        val pending = synchronized(linkStateLock) { pendingCredential }
            ?: return AuthOperationResult.Failure(AuthError.Unexpected)
        val normalizedEmail = email.trim()
        if (normalizedEmail.isEmpty()) {
            return AuthOperationResult.Failure(AuthError.InvalidEmail)
        }

        return when (
            val outcome = authGateway.signInWithEmailAndLinkPending(
                email = normalizedEmail,
                password = password,
                pending = pending
            )
        ) {
            is GatewayAuthOutcome.Success -> {
                clearPendingAccountLink()
                _sessionState.value = AuthSessionState.Authenticated(outcome.value)
                AuthOperationResult.Success(outcome.value)
            }
            is GatewayAuthOutcome.Failure -> {
                // Keep pending credential on invalid password so the user can retry,
                // but clear it when the credential itself belongs to a different account.
                if (outcome.error is AuthError.CredentialAlreadyLinkedToAnotherAccount ||
                    outcome.error is AuthError.ProviderAlreadyLinked
                ) {
                    clearPendingAccountLink()
                }
                AuthOperationResult.Failure(outcome.error)
            }
            is GatewayAuthOutcome.AccountCollision -> {
                clearPendingAccountLink()
                AuthOperationResult.Failure(AuthError.CredentialAlreadyLinkedToAnotherAccount)
            }
        }
    }

    override fun clearPendingAccountLink() {
        synchronized(linkStateLock) {
            pendingCredential = null
            _pendingAccountLink.value = null
        }
    }

    override suspend fun sendEmailVerification(): AuthOperationResult<Unit> {
        if (!isCloudAuthAvailable()) {
            return AuthOperationResult.Failure(AuthError.FirebaseNotConfigured)
        }
        return when (val outcome = authGateway.sendEmailVerification()) {
            is GatewayAuthOutcome.Success -> AuthOperationResult.Success(Unit)
            is GatewayAuthOutcome.Failure -> AuthOperationResult.Failure(outcome.error)
            is GatewayAuthOutcome.AccountCollision -> AuthOperationResult.Failure(AuthError.Unexpected)
        }
    }

    override suspend fun reloadCurrentUser(): AuthOperationResult<CloudAccountUser> {
        if (!isCloudAuthAvailable()) {
            return AuthOperationResult.Failure(AuthError.FirebaseNotConfigured)
        }
        return when (val outcome = authGateway.reloadCurrentUser()) {
            is GatewayAuthOutcome.Success -> {
                _sessionState.value = AuthSessionState.Authenticated(outcome.value)
                AuthOperationResult.Success(outcome.value)
            }
            is GatewayAuthOutcome.Failure -> {
                if (outcome.error is AuthError.NotSignedIn) {
                    _sessionState.value = AuthSessionState.LocalOnly
                }
                AuthOperationResult.Failure(outcome.error)
            }
            is GatewayAuthOutcome.AccountCollision -> AuthOperationResult.Failure(AuthError.Unexpected)
        }
    }

    override suspend fun sendPasswordResetEmail(email: String): AuthOperationResult<Unit> {
        if (!isCloudAuthAvailable()) {
            return AuthOperationResult.Failure(AuthError.FirebaseNotConfigured)
        }
        val normalizedEmail = email.trim()
        if (normalizedEmail.isEmpty()) {
            return AuthOperationResult.Failure(AuthError.InvalidEmail)
        }
        return when (val outcome = authGateway.sendPasswordResetEmail(normalizedEmail)) {
            is GatewayAuthOutcome.Success -> AuthOperationResult.Success(Unit)
            is GatewayAuthOutcome.Failure -> AuthOperationResult.Failure(outcome.error)
            is GatewayAuthOutcome.AccountCollision -> AuthOperationResult.Failure(AuthError.Unexpected)
        }
    }

    override suspend fun signOut(): AuthOperationResult<Unit> {
        clearPendingAccountLink()
        return try {
            authGateway.signOut()
            googleCredentialCleaner.clearCredentialState()
            _sessionState.value = when (val status = runtimeAvailability.checkStatus()) {
                is FirebaseConfigurationStatus.Configured -> AuthSessionState.LocalOnly
                is FirebaseConfigurationStatus.Unconfigured ->
                    AuthSessionState.Unavailable(status.reason)
            }
            AuthOperationResult.Success(Unit)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            AuthOperationResult.Failure(AuthError.Unexpected)
        }
    }

    private fun initialSessionState(): AuthSessionState =
        when (val status = runtimeAvailability.checkStatus()) {
            is FirebaseConfigurationStatus.Unconfigured -> AuthSessionState.Unavailable(status.reason)
            is FirebaseConfigurationStatus.Configured -> {
                val user = authGateway.currentUser()
                if (user != null) {
                    AuthSessionState.Authenticated(user)
                } else {
                    AuthSessionState.LocalOnly
                }
            }
        }

    private fun startSessionObservationIfConfigured() {
        if (runtimeAvailability.checkStatus() !is FirebaseConfigurationStatus.Configured) {
            return
        }
        observationJob?.cancel()
        observationJob = observerScope.launch {
            authGateway.observeCurrentUser()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    val status = runtimeAvailability.checkStatus()
                    if (status is FirebaseConfigurationStatus.Unconfigured) {
                        _sessionState.value = AuthSessionState.Unavailable(status.reason)
                    }
                }
                .collect { user ->
                    val status = runtimeAvailability.checkStatus()
                    _sessionState.value = when {
                        status is FirebaseConfigurationStatus.Unconfigured ->
                            AuthSessionState.Unavailable(status.reason)
                        user != null -> AuthSessionState.Authenticated(user)
                        else -> AuthSessionState.LocalOnly
                    }
                }
        }
    }
}
