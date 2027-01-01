package com.ward.expensetracker.feature.auth.domain.model

enum class AuthProviderType {
    EMAIL_PASSWORD,
    GOOGLE
}

data class CloudAccountUser(
    val uid: String,
    val email: String?,
    val displayName: String?,
    val isEmailVerified: Boolean,
    val providers: Set<AuthProviderType>
)

enum class CloudAvailabilityUnavailableReason {
    NOT_CONFIGURED,
    INITIALIZATION_FAILED
}

sealed interface AuthSessionState {
    /**
     * Initial check while inspecting an already-configured Firebase client.
     * Local features must NEVER block on this state.
     */
    data object Checking : AuthSessionState

    /** Default offline-first mode: Room is active and no cloud account is signed in. */
    data object LocalOnly : AuthSessionState

    /** Optional cloud account is authenticated (Phase 1 stores identity/session only). */
    data class Authenticated(val user: CloudAccountUser) : AuthSessionState

    /**
     * Firebase configuration is missing or failed to initialize; app continues running
     * seamlessly in Local Mode.
     */
    data class Unavailable(val reason: CloudAvailabilityUnavailableReason) : AuthSessionState
}

data class PendingAccountLink(
    val email: String?,
    val providerToLink: AuthProviderType,
    val existingProviders: Set<AuthProviderType>
)

sealed interface AuthError {
    data object InvalidEmail : AuthError
    data object WeakPassword : AuthError
    data object InvalidCredentials : AuthError
    data object EmailAlreadyInUse : AuthError
    data object UserDisabled : AuthError
    data object NetworkError : AuthError
    data object TooManyRequests : AuthError
    data object RequiresRecentLogin : AuthError
    data object GoogleSignInCancelled : AuthError
    data object GoogleSignInUnavailable : AuthError
    data class AccountLinkingConflict(
        val email: String?,
        val existingProviders: Set<AuthProviderType> = emptySet(),
        val canResolveWithPassword: Boolean = false
    ) : AuthError
    data object CredentialAlreadyLinkedToAnotherAccount : AuthError
    data object ProviderAlreadyLinked : AuthError
    data object NotSignedIn : AuthError
    data object FirebaseNotConfigured : AuthError
    data object Unexpected : AuthError
}

sealed interface AuthOperationResult<out T> {
    data class Success<T>(val data: T) : AuthOperationResult<T>
    data class Failure(val error: AuthError) : AuthOperationResult<Nothing>
}

sealed interface GoogleIdTokenOutcome {
    data class TokenReceived(val idToken: String) : GoogleIdTokenOutcome
    data object Cancelled : GoogleIdTokenOutcome
    data object Unavailable : GoogleIdTokenOutcome
    data object Failed : GoogleIdTokenOutcome
}

fun interface GoogleSignInPrompter {
    suspend fun requestGoogleIdToken(webClientId: String): GoogleIdTokenOutcome
}
