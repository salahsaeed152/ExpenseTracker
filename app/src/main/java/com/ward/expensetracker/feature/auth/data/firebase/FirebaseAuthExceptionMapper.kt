package com.ward.expensetracker.feature.auth.data.firebase

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType

internal sealed interface MappedAuthFailure {
    data class Error(val error: AuthError) : MappedAuthFailure
    data class AccountCollision(
        val email: String?,
        val pendingCredential: AuthCredential?,
        val existingProviders: Set<AuthProviderType>
    ) : MappedAuthFailure
}

internal object FirebaseAuthExceptionMapper {
    private const val CODE_INVALID_EMAIL = "ERROR_INVALID_EMAIL"
    private const val CODE_USER_DISABLED = "ERROR_USER_DISABLED"
    private const val CODE_USER_NOT_FOUND = "ERROR_USER_NOT_FOUND"
    private const val CODE_EMAIL_ALREADY_IN_USE = "ERROR_EMAIL_ALREADY_IN_USE"
    private const val CODE_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL =
        "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL"
    private const val CODE_CREDENTIAL_ALREADY_IN_USE = "ERROR_CREDENTIAL_ALREADY_IN_USE"
    private const val CODE_PROVIDER_ALREADY_LINKED = "ERROR_PROVIDER_ALREADY_LINKED"
    private const val CODE_TOO_MANY_REQUESTS = "ERROR_TOO_MANY_REQUESTS"

    fun map(throwable: Throwable): MappedAuthFailure = when (throwable) {
        is FirebaseNetworkException -> MappedAuthFailure.Error(AuthError.NetworkError)
        is FirebaseTooManyRequestsException -> MappedAuthFailure.Error(AuthError.TooManyRequests)
        is FirebaseAuthWeakPasswordException -> MappedAuthFailure.Error(AuthError.WeakPassword)
        is FirebaseAuthRecentLoginRequiredException ->
            MappedAuthFailure.Error(AuthError.RequiresRecentLogin)
        is FirebaseAuthUserCollisionException -> mapCollision(throwable)
        is FirebaseAuthInvalidCredentialsException -> {
            if (throwable.errorCode == CODE_INVALID_EMAIL) {
                MappedAuthFailure.Error(AuthError.InvalidEmail)
            } else {
                MappedAuthFailure.Error(AuthError.InvalidCredentials)
            }
        }
        is FirebaseAuthInvalidUserException -> when (throwable.errorCode) {
            CODE_USER_DISABLED -> MappedAuthFailure.Error(AuthError.UserDisabled)
            CODE_USER_NOT_FOUND -> MappedAuthFailure.Error(AuthError.InvalidCredentials)
            else -> MappedAuthFailure.Error(AuthError.InvalidCredentials)
        }
        is FirebaseAuthException -> when (throwable.errorCode) {
            CODE_INVALID_EMAIL -> MappedAuthFailure.Error(AuthError.InvalidEmail)
            CODE_USER_DISABLED -> MappedAuthFailure.Error(AuthError.UserDisabled)
            CODE_EMAIL_ALREADY_IN_USE -> MappedAuthFailure.Error(AuthError.EmailAlreadyInUse)
            CODE_CREDENTIAL_ALREADY_IN_USE ->
                MappedAuthFailure.Error(AuthError.CredentialAlreadyLinkedToAnotherAccount)
            CODE_PROVIDER_ALREADY_LINKED ->
                MappedAuthFailure.Error(AuthError.ProviderAlreadyLinked)
            CODE_TOO_MANY_REQUESTS -> MappedAuthFailure.Error(AuthError.TooManyRequests)
            else -> MappedAuthFailure.Error(AuthError.Unexpected)
        }
        is IllegalStateException -> MappedAuthFailure.Error(AuthError.FirebaseNotConfigured)
        else -> MappedAuthFailure.Error(AuthError.Unexpected)
    }

    private fun mapCollision(exception: FirebaseAuthUserCollisionException): MappedAuthFailure =
        when (exception.errorCode) {
            CODE_EMAIL_ALREADY_IN_USE -> MappedAuthFailure.Error(AuthError.EmailAlreadyInUse)
            CODE_CREDENTIAL_ALREADY_IN_USE ->
                MappedAuthFailure.Error(AuthError.CredentialAlreadyLinkedToAnotherAccount)
            CODE_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL -> MappedAuthFailure.AccountCollision(
                email = exception.email?.trim()?.takeIf { it.isNotEmpty() },
                pendingCredential = exception.updatedCredential,
                existingProviders = setOf(AuthProviderType.EMAIL_PASSWORD)
            )
            else -> MappedAuthFailure.Error(AuthError.EmailAlreadyInUse)
        }
}
