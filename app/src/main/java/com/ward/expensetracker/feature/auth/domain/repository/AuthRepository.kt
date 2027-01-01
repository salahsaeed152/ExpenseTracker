package com.ward.expensetracker.feature.auth.domain.repository

import com.ward.expensetracker.feature.auth.domain.model.AuthOperationResult
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.CloudAccountUser
import com.ward.expensetracker.feature.auth.domain.model.GoogleSignInPrompter
import com.ward.expensetracker.feature.auth.domain.model.PendingAccountLink
import kotlinx.coroutines.flow.StateFlow

/**
 * Optional cloud identity repository for Phase 1.
 *
 * Authentication never gates local Room access and never alters local financial records.
 */
interface AuthRepository {
    val sessionState: StateFlow<AuthSessionState>
    val pendingAccountLink: StateFlow<PendingAccountLink?>

    fun isCloudAuthAvailable(): Boolean

    suspend fun registerWithEmail(
        email: String,
        password: String
    ): AuthOperationResult<CloudAccountUser>

    suspend fun signInWithEmail(
        email: String,
        password: String
    ): AuthOperationResult<CloudAccountUser>

    suspend fun signInWithGoogle(
        prompter: GoogleSignInPrompter
    ): AuthOperationResult<CloudAccountUser>

    suspend fun linkGoogleAccount(
        prompter: GoogleSignInPrompter
    ): AuthOperationResult<CloudAccountUser>

    /**
     * Completes an explicit account-linking flow after a Google sign-in collision with an existing
     * Email & Password account by verifying the password first and linking the pending credential.
     */
    suspend fun resolvePendingLinkWithPassword(
        email: String,
        password: String
    ): AuthOperationResult<CloudAccountUser>

    fun clearPendingAccountLink()

    suspend fun sendEmailVerification(): AuthOperationResult<Unit>

    suspend fun reloadCurrentUser(): AuthOperationResult<CloudAccountUser>

    suspend fun sendPasswordResetEmail(email: String): AuthOperationResult<Unit>

    suspend fun signOut(): AuthOperationResult<Unit>
}
