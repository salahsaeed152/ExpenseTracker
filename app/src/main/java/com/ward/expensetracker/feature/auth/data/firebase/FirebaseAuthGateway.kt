package com.ward.expensetracker.feature.auth.data.firebase

import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf

/**
 * In-memory-only representation of a pending credential awaiting user-confirmed account linking.
 */
data class PendingLinkCredential(
    val googleIdToken: String,
    val firebaseCredential: AuthCredential? = null
)

sealed interface GatewayAuthOutcome<out T> {
    data class Success<T>(val value: T) : GatewayAuthOutcome<T>
    data class Failure(val error: AuthError) : GatewayAuthOutcome<Nothing>
    data class AccountCollision(
        val email: String?,
        val pendingCredential: PendingLinkCredential,
        val existingProviders: Set<AuthProviderType>
    ) : GatewayAuthOutcome<Nothing>
}

interface FirebaseAuthGateway {
    fun observeCurrentUser(): Flow<CloudAccountUser?>
    fun currentUser(): CloudAccountUser?
    suspend fun registerWithEmail(email: String, password: String): GatewayAuthOutcome<CloudAccountUser>
    suspend fun signInWithEmail(email: String, password: String): GatewayAuthOutcome<CloudAccountUser>
    suspend fun signInWithGoogleIdToken(idToken: String): GatewayAuthOutcome<CloudAccountUser>
    suspend fun linkGoogleIdToken(idToken: String): GatewayAuthOutcome<CloudAccountUser>
    suspend fun signInWithEmailAndLinkPending(
        email: String,
        password: String,
        pending: PendingLinkCredential
    ): GatewayAuthOutcome<CloudAccountUser>
    suspend fun sendEmailVerification(): GatewayAuthOutcome<Unit>
    suspend fun reloadCurrentUser(): GatewayAuthOutcome<CloudAccountUser>
    suspend fun sendPasswordResetEmail(email: String): GatewayAuthOutcome<Unit>
    fun signOut()
}

@Singleton
class AndroidFirebaseAuthGateway @Inject constructor(
    private val runtimeAvailability: FirebaseRuntimeAvailability
) : FirebaseAuthGateway {

    override fun observeCurrentUser(): Flow<CloudAccountUser?> {
        val auth = getFirebaseAuthOrNull() ?: return flowOf(null)
        return callbackFlow {
            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                trySend(firebaseAuth.currentUser?.toDomainUser())
            }
            trySend(auth.currentUser?.toDomainUser())
            auth.addAuthStateListener(listener)
            awaitClose { auth.removeAuthStateListener(listener) }
        }
    }

    override fun currentUser(): CloudAccountUser? =
        getFirebaseAuthOrNull()?.currentUser?.toDomainUser()

    override suspend fun registerWithEmail(
        email: String,
        password: String
    ): GatewayAuthOutcome<CloudAccountUser> = executeAuthCall { auth ->
        val result = auth.createUserWithEmailAndPassword(email, password).awaitResult()
        val user = result.user?.toDomainUser()
            ?: return@executeAuthCall GatewayAuthOutcome.Failure(AuthError.Unexpected)
        GatewayAuthOutcome.Success(user)
    }

    override suspend fun signInWithEmail(
        email: String,
        password: String
    ): GatewayAuthOutcome<CloudAccountUser> = executeAuthCall { auth ->
        val result = auth.signInWithEmailAndPassword(email, password).awaitResult()
        val user = result.user?.toDomainUser()
            ?: return@executeAuthCall GatewayAuthOutcome.Failure(AuthError.Unexpected)
        GatewayAuthOutcome.Success(user)
    }

    override suspend fun signInWithGoogleIdToken(
        idToken: String
    ): GatewayAuthOutcome<CloudAccountUser> {
        val auth = getFirebaseAuthOrNull()
            ?: return GatewayAuthOutcome.Failure(AuthError.FirebaseNotConfigured)
        return try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val result = auth.signInWithCredential(credential).awaitResult()
            val user = result.user?.toDomainUser()
                ?: return GatewayAuthOutcome.Failure(AuthError.Unexpected)
            GatewayAuthOutcome.Success(user)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            when (val mapped = FirebaseAuthExceptionMapper.map(throwable)) {
                is MappedAuthFailure.AccountCollision -> GatewayAuthOutcome.AccountCollision(
                    email = mapped.email,
                    pendingCredential = PendingLinkCredential(
                        googleIdToken = idToken,
                        firebaseCredential = mapped.pendingCredential
                    ),
                    existingProviders = mapped.existingProviders
                )
                is MappedAuthFailure.Error -> GatewayAuthOutcome.Failure(mapped.error)
            }
        }
    }

    override suspend fun linkGoogleIdToken(
        idToken: String
    ): GatewayAuthOutcome<CloudAccountUser> = executeAuthCall { auth ->
        val currentUser = auth.currentUser
            ?: return@executeAuthCall GatewayAuthOutcome.Failure(AuthError.NotSignedIn)
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val result = currentUser.linkWithCredential(credential).awaitResult()
        val linkedUser = (result.user ?: auth.currentUser)?.toDomainUser()
            ?: return@executeAuthCall GatewayAuthOutcome.Failure(AuthError.Unexpected)
        GatewayAuthOutcome.Success(linkedUser)
    }

    override suspend fun signInWithEmailAndLinkPending(
        email: String,
        password: String,
        pending: PendingLinkCredential
    ): GatewayAuthOutcome<CloudAccountUser> = executeAuthCall { auth ->
        val signInResult = auth.signInWithEmailAndPassword(email, password).awaitResult()
        val signedInUser = signInResult.user
            ?: return@executeAuthCall GatewayAuthOutcome.Failure(AuthError.Unexpected)
        val credentialToLink = pending.firebaseCredential
            ?: GoogleAuthProvider.getCredential(pending.googleIdToken, null)
        val linkResult = signedInUser.linkWithCredential(credentialToLink).awaitResult()
        val linkedUser = (linkResult.user ?: auth.currentUser)?.toDomainUser()
            ?: return@executeAuthCall GatewayAuthOutcome.Failure(AuthError.Unexpected)
        GatewayAuthOutcome.Success(linkedUser)
    }

    override suspend fun sendEmailVerification(): GatewayAuthOutcome<Unit> =
        executeAuthCall { auth ->
            val currentUser = auth.currentUser
                ?: return@executeAuthCall GatewayAuthOutcome.Failure(AuthError.NotSignedIn)
            currentUser.sendEmailVerification().awaitResult()
            GatewayAuthOutcome.Success(Unit)
        }

    override suspend fun reloadCurrentUser(): GatewayAuthOutcome<CloudAccountUser> =
        executeAuthCall { auth ->
            val currentUser = auth.currentUser
                ?: return@executeAuthCall GatewayAuthOutcome.Failure(AuthError.NotSignedIn)
            currentUser.reload().awaitResult()
            val refreshed = auth.currentUser?.toDomainUser()
                ?: return@executeAuthCall GatewayAuthOutcome.Failure(AuthError.NotSignedIn)
            GatewayAuthOutcome.Success(refreshed)
        }

    override suspend fun sendPasswordResetEmail(email: String): GatewayAuthOutcome<Unit> =
        executeAuthCall { auth ->
            auth.sendPasswordResetEmail(email).awaitResult()
            GatewayAuthOutcome.Success(Unit)
        }

    override fun signOut() {
        getFirebaseAuthOrNull()?.signOut()
    }

    private inline fun <T> executeAuthCall(
        block: (FirebaseAuth) -> GatewayAuthOutcome<T>
    ): GatewayAuthOutcome<T> {
        val auth = getFirebaseAuthOrNull()
            ?: return GatewayAuthOutcome.Failure(AuthError.FirebaseNotConfigured)
        return try {
            block(auth)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            when (val mapped = FirebaseAuthExceptionMapper.map(throwable)) {
                is MappedAuthFailure.AccountCollision -> GatewayAuthOutcome.Failure(
                    AuthError.AccountLinkingConflict(
                        email = mapped.email,
                        existingProviders = mapped.existingProviders,
                        canResolveWithPassword = true
                    )
                )
                is MappedAuthFailure.Error -> GatewayAuthOutcome.Failure(mapped.error)
            }
        }
    }

    private fun getFirebaseAuthOrNull(): FirebaseAuth? {
        if (runtimeAvailability.checkStatus() !is FirebaseConfigurationStatus.Configured) {
            return null
        }
        return runCatching { FirebaseAuth.getInstance() }.getOrNull()
    }

    private fun FirebaseUser.toDomainUser(): CloudAccountUser {
        val providers = buildSet {
            providerData.forEach { info ->
                when (info.providerId) {
                    EmailAuthProvider.PROVIDER_ID -> add(AuthProviderType.EMAIL_PASSWORD)
                    GoogleAuthProvider.PROVIDER_ID -> add(AuthProviderType.GOOGLE)
                }
            }
        }
        val normalizedEmail = email?.trim()?.takeIf { it.isNotEmpty() }
            ?: providerData.firstNotNullOfOrNull { it.email?.trim()?.takeIf(String::isNotEmpty) }
        val normalizedName = displayName?.trim()?.takeIf { it.isNotEmpty() }
        return CloudAccountUser(
            uid = uid,
            email = normalizedEmail,
            displayName = normalizedName,
            isEmailVerified = isEmailVerified,
            providers = providers
        )
    }
}
