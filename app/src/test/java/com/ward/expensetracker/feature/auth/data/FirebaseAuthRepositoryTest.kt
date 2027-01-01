package com.ward.expensetracker.feature.auth.data

import com.ward.expensetracker.feature.auth.data.firebase.FirebaseAuthGateway
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseAuthRepository
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseConfigurationStatus
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseRuntimeAvailability
import com.ward.expensetracker.feature.auth.data.firebase.GatewayAuthOutcome
import com.ward.expensetracker.feature.auth.data.firebase.GoogleCredentialCleaner
import com.ward.expensetracker.feature.auth.data.firebase.PendingLinkCredential
import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthOperationResult
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.feature.auth.domain.model.CloudAvailabilityUnavailableReason
import com.ward.expensetracker.feature.auth.domain.model.GoogleIdTokenOutcome
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirebaseAuthRepositoryTest {

    @Test
    fun startsInUnavailableStateWhenFirebaseNotConfigured() = runTest {
        val repository = FirebaseAuthRepository(
            runtimeAvailability = FakeRuntimeAvailability(
                FirebaseConfigurationStatus.Unconfigured(CloudAvailabilityUnavailableReason.NOT_CONFIGURED)
            ),
            authGateway = FakeFirebaseAuthGateway(),
            googleCredentialCleaner = FakeGoogleCredentialCleaner(),
            observerScope = backgroundScope
        )

        assertFalse(repository.isCloudAuthAvailable())
        assertEquals(
            AuthSessionState.Unavailable(CloudAvailabilityUnavailableReason.NOT_CONFIGURED),
            repository.sessionState.value
        )

        val result = repository.signInWithEmail("user@example.com", "secret123")
        assertEquals(AuthOperationResult.Failure(AuthError.FirebaseNotConfigured), result)
    }

    @Test
    fun startsInLocalOnlyModeWhenConfiguredWithNoSignedInUser() = runTest {
        val repository = FirebaseAuthRepository(
            runtimeAvailability = FakeRuntimeAvailability(
                FirebaseConfigurationStatus.Configured(webClientId = "web-client-id")
            ),
            authGateway = FakeFirebaseAuthGateway(),
            googleCredentialCleaner = FakeGoogleCredentialCleaner(),
            observerScope = backgroundScope
        )

        assertTrue(repository.isCloudAuthAvailable())
        assertEquals(AuthSessionState.LocalOnly, repository.sessionState.value)
    }

    @Test
    fun registerAndSignInWithEmailTransitionSessionStateAndMapErrors() = runTest {
        val gateway = FakeFirebaseAuthGateway()
        val repository = FirebaseAuthRepository(
            runtimeAvailability = FakeRuntimeAvailability(
                FirebaseConfigurationStatus.Configured(webClientId = "web-client-id")
            ),
            authGateway = gateway,
            googleCredentialCleaner = FakeGoogleCredentialCleaner(),
            observerScope = backgroundScope
        )

        gateway.registerOutcome = GatewayAuthOutcome.Failure(AuthError.WeakPassword)
        assertEquals(
            AuthOperationResult.Failure(AuthError.WeakPassword),
            repository.registerWithEmail("alice@example.com", "123")
        )
        assertEquals(AuthSessionState.LocalOnly, repository.sessionState.value)

        val alice = CloudAccountUser(
            uid = "uid-alice",
            email = "alice@example.com",
            displayName = null,
            isEmailVerified = false,
            providers = setOf(AuthProviderType.EMAIL_PASSWORD)
        )
        gateway.registerOutcome = GatewayAuthOutcome.Success(alice)
        val regResult = repository.registerWithEmail(" alice@example.com ", "StrongPass1")
        assertEquals(AuthOperationResult.Success(alice), regResult)
        assertEquals(AuthSessionState.Authenticated(alice), repository.sessionState.value)

        gateway.signOut()
        runCurrent()
        advanceUntilIdle()
        assertEquals(AuthSessionState.LocalOnly, repository.sessionState.value)

        gateway.signInOutcome = GatewayAuthOutcome.Failure(AuthError.InvalidCredentials)
        assertEquals(
            AuthOperationResult.Failure(AuthError.InvalidCredentials),
            repository.signInWithEmail("alice@example.com", "wrong")
        )

        gateway.signInOutcome = GatewayAuthOutcome.Failure(AuthError.NetworkError)
        assertEquals(
            AuthOperationResult.Failure(AuthError.NetworkError),
            repository.signInWithEmail("alice@example.com", "StrongPass1")
        )

        val verifiedAlice = alice.copy(isEmailVerified = true)
        gateway.signInOutcome = GatewayAuthOutcome.Success(verifiedAlice)
        assertEquals(
            AuthOperationResult.Success(verifiedAlice),
            repository.signInWithEmail("alice@example.com", "StrongPass1")
        )
        assertEquals(AuthSessionState.Authenticated(verifiedAlice), repository.sessionState.value)
    }

    @Test
    fun googleSignInHandlesSuccessCancellationUnavailableAndMissingClientId() = runTest {
        val gateway = FakeFirebaseAuthGateway()
        val availability = FakeRuntimeAvailability(
            FirebaseConfigurationStatus.Configured(webClientId = null)
        )
        val repository = FirebaseAuthRepository(
            runtimeAvailability = availability,
            authGateway = gateway,
            googleCredentialCleaner = FakeGoogleCredentialCleaner(),
            observerScope = backgroundScope
        )

        // Missing default_web_client_id reports GoogleSignInUnavailable cleanly.
        assertEquals(
            AuthOperationResult.Failure(AuthError.GoogleSignInUnavailable),
            repository.signInWithGoogle { GoogleIdTokenOutcome.TokenReceived("token") }
        )

        availability.status = FirebaseConfigurationStatus.Configured(webClientId = "web-client-123")

        // User cancellation keeps LocalOnly mode.
        assertEquals(
            AuthOperationResult.Failure(AuthError.GoogleSignInCancelled),
            repository.signInWithGoogle { GoogleIdTokenOutcome.Cancelled }
        )
        assertEquals(AuthSessionState.LocalOnly, repository.sessionState.value)

        val googleUser = CloudAccountUser(
            uid = "uid-bob",
            email = "bob@gmail.com",
            displayName = "Bob",
            isEmailVerified = true,
            providers = setOf(AuthProviderType.GOOGLE)
        )
        gateway.googleSignInOutcome = GatewayAuthOutcome.Success(googleUser)

        val success = repository.signInWithGoogle { GoogleIdTokenOutcome.TokenReceived("id-token-bob") }
        assertEquals(AuthOperationResult.Success(googleUser), success)
        assertEquals(AuthSessionState.Authenticated(googleUser), repository.sessionState.value)
    }

    @Test
    fun googleCollisionRequiresExplicitPasswordVerificationAndLinksWithoutDuplicates() = runTest {
        val gateway = FakeFirebaseAuthGateway()
        val repository = FirebaseAuthRepository(
            runtimeAvailability = FakeRuntimeAvailability(
                FirebaseConfigurationStatus.Configured(webClientId = "web-client-123")
            ),
            authGateway = gateway,
            googleCredentialCleaner = FakeGoogleCredentialCleaner(),
            observerScope = backgroundScope
        )

        gateway.googleSignInOutcome = GatewayAuthOutcome.AccountCollision(
            email = "alice@example.com",
            pendingCredential = PendingLinkCredential(googleIdToken = "pending-google-token"),
            existingProviders = setOf(AuthProviderType.EMAIL_PASSWORD)
        )

        val collisionResult = repository.signInWithGoogle {
            GoogleIdTokenOutcome.TokenReceived("pending-google-token")
        }
        assertTrue(collisionResult is AuthOperationResult.Failure)
        val error = (collisionResult as AuthOperationResult.Failure).error
        assertEquals(
            AuthError.AccountLinkingConflict(
                email = "alice@example.com",
                existingProviders = setOf(AuthProviderType.EMAIL_PASSWORD),
                canResolveWithPassword = true
            ),
            error
        )
        // Crucial: did NOT auto-authenticate or merge silently!
        assertEquals(AuthSessionState.LocalOnly, repository.sessionState.value)
        assertEquals("alice@example.com", repository.pendingAccountLink.value?.email)

        // Wrong password keeps pending credential intact for retry.
        gateway.linkPendingOutcome = GatewayAuthOutcome.Failure(AuthError.InvalidCredentials)
        assertEquals(
            AuthOperationResult.Failure(AuthError.InvalidCredentials),
            repository.resolvePendingLinkWithPassword("alice@example.com", "wrong-pass")
        )
        assertEquals("alice@example.com", repository.pendingAccountLink.value?.email)

        // Correct password signs in and links Google cleanly.
        val linkedUser = CloudAccountUser(
            uid = "uid-alice",
            email = "alice@example.com",
            displayName = "Alice",
            isEmailVerified = true,
            providers = setOf(AuthProviderType.EMAIL_PASSWORD, AuthProviderType.GOOGLE)
        )
        gateway.linkPendingOutcome = GatewayAuthOutcome.Success(linkedUser)
        val resolved = repository.resolvePendingLinkWithPassword("alice@example.com", "correct-pass")
        assertEquals(AuthOperationResult.Success(linkedUser), resolved)
        assertEquals(AuthSessionState.Authenticated(linkedUser), repository.sessionState.value)
        assertNull(repository.pendingAccountLink.value)
    }

    @Test
    fun signedInAccountLinkingVerificationRefreshResetAndSignOutWorkCleanly() = runTest {
        val gateway = FakeFirebaseAuthGateway()
        val cleaner = FakeGoogleCredentialCleaner()
        val emailOnlyUser = CloudAccountUser(
            uid = "uid-1",
            email = "user@example.com",
            displayName = null,
            isEmailVerified = false,
            providers = setOf(AuthProviderType.EMAIL_PASSWORD)
        )
        gateway.setCurrentUser(emailOnlyUser)

        val repository = FirebaseAuthRepository(
            runtimeAvailability = FakeRuntimeAvailability(
                FirebaseConfigurationStatus.Configured(webClientId = "web-client-123")
            ),
            authGateway = gateway,
            googleCredentialCleaner = cleaner,
            observerScope = backgroundScope
        )

        assertEquals(AuthSessionState.Authenticated(emailOnlyUser), repository.sessionState.value)

        // Send verification & reload reflects updated verification status.
        assertEquals(AuthOperationResult.Success(Unit), repository.sendEmailVerification())
        val verifiedUser = emailOnlyUser.copy(isEmailVerified = true)
        gateway.reloadOutcome = GatewayAuthOutcome.Success(verifiedUser)
        assertEquals(AuthOperationResult.Success(verifiedUser), repository.reloadCurrentUser())
        assertEquals(AuthSessionState.Authenticated(verifiedUser), repository.sessionState.value)

        // Collision while linking Google to existing signed-in user does NOT merge accounts.
        gateway.linkGoogleOutcome =
            GatewayAuthOutcome.Failure(AuthError.CredentialAlreadyLinkedToAnotherAccount)
        assertEquals(
            AuthOperationResult.Failure(AuthError.CredentialAlreadyLinkedToAnotherAccount),
            repository.linkGoogleAccount { GoogleIdTokenOutcome.TokenReceived("other-token") }
        )

        // Successful Google link adds GOOGLE provider.
        val linkedUser = verifiedUser.copy(
            providers = setOf(AuthProviderType.EMAIL_PASSWORD, AuthProviderType.GOOGLE)
        )
        gateway.linkGoogleOutcome = GatewayAuthOutcome.Success(linkedUser)
        assertEquals(
            AuthOperationResult.Success(linkedUser),
            repository.linkGoogleAccount { GoogleIdTokenOutcome.TokenReceived("my-token") }
        )
        assertEquals(AuthSessionState.Authenticated(linkedUser), repository.sessionState.value)

        // Password reset.
        assertEquals(
            AuthOperationResult.Success(Unit),
            repository.sendPasswordResetEmail(" user@example.com ")
        )
        assertEquals("user@example.com", gateway.lastPasswordResetEmail)

        // Sign out clears Firebase session and Credential Manager state, returning to LocalOnly.
        assertEquals(AuthOperationResult.Success(Unit), repository.signOut())
        assertEquals(1, cleaner.clearCalls)
        assertEquals(1, gateway.signOutCalls)
        assertEquals(AuthSessionState.LocalOnly, repository.sessionState.value)
    }

    private class FakeRuntimeAvailability(
        var status: FirebaseConfigurationStatus
    ) : FirebaseRuntimeAvailability {
        override fun checkStatus(): FirebaseConfigurationStatus = status
    }

    private class FakeGoogleCredentialCleaner : GoogleCredentialCleaner {
        var clearCalls = 0
        override suspend fun clearCredentialState() {
            clearCalls++
        }
    }

    private class FakeFirebaseAuthGateway : FirebaseAuthGateway {
        private val userFlow = MutableStateFlow<CloudAccountUser?>(null)

        var registerOutcome: GatewayAuthOutcome<CloudAccountUser> =
            GatewayAuthOutcome.Failure(AuthError.Unexpected)
        var signInOutcome: GatewayAuthOutcome<CloudAccountUser> =
            GatewayAuthOutcome.Failure(AuthError.Unexpected)
        var googleSignInOutcome: GatewayAuthOutcome<CloudAccountUser> =
            GatewayAuthOutcome.Failure(AuthError.Unexpected)
        var linkGoogleOutcome: GatewayAuthOutcome<CloudAccountUser> =
            GatewayAuthOutcome.Failure(AuthError.Unexpected)
        var linkPendingOutcome: GatewayAuthOutcome<CloudAccountUser> =
            GatewayAuthOutcome.Failure(AuthError.Unexpected)
        var reloadOutcome: GatewayAuthOutcome<CloudAccountUser> =
            GatewayAuthOutcome.Failure(AuthError.NotSignedIn)
        var verificationOutcome: GatewayAuthOutcome<Unit> = GatewayAuthOutcome.Success(Unit)
        var resetOutcome: GatewayAuthOutcome<Unit> = GatewayAuthOutcome.Success(Unit)
        var lastPasswordResetEmail: String? = null
        var signOutCalls = 0

        fun setCurrentUser(user: CloudAccountUser?) {
            userFlow.value = user
        }

        override fun observeCurrentUser(): Flow<CloudAccountUser?> = userFlow

        override fun currentUser(): CloudAccountUser? = userFlow.value

        override suspend fun registerWithEmail(
            email: String,
            password: String
        ): GatewayAuthOutcome<CloudAccountUser> = registerOutcome.also {
            if (it is GatewayAuthOutcome.Success) userFlow.value = it.value
        }

        override suspend fun signInWithEmail(
            email: String,
            password: String
        ): GatewayAuthOutcome<CloudAccountUser> = signInOutcome.also {
            if (it is GatewayAuthOutcome.Success) userFlow.value = it.value
        }

        override suspend fun signInWithGoogleIdToken(
            idToken: String
        ): GatewayAuthOutcome<CloudAccountUser> = googleSignInOutcome.also {
            if (it is GatewayAuthOutcome.Success) userFlow.value = it.value
        }

        override suspend fun linkGoogleIdToken(
            idToken: String
        ): GatewayAuthOutcome<CloudAccountUser> = linkGoogleOutcome.also {
            if (it is GatewayAuthOutcome.Success) userFlow.value = it.value
        }

        override suspend fun signInWithEmailAndLinkPending(
            email: String,
            password: String,
            pending: PendingLinkCredential
        ): GatewayAuthOutcome<CloudAccountUser> = linkPendingOutcome.also {
            if (it is GatewayAuthOutcome.Success) userFlow.value = it.value
        }

        override suspend fun sendEmailVerification(): GatewayAuthOutcome<Unit> = verificationOutcome

        override suspend fun reloadCurrentUser(): GatewayAuthOutcome<CloudAccountUser> =
            reloadOutcome.also {
                if (it is GatewayAuthOutcome.Success) userFlow.value = it.value
            }

        override suspend fun sendPasswordResetEmail(email: String): GatewayAuthOutcome<Unit> {
            lastPasswordResetEmail = email
            return resetOutcome
        }

        override fun signOut() {
            signOutCalls++
            userFlow.value = null
        }
    }
}
