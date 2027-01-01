package com.ward.expensetracker.feature.auth.data

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.ward.expensetracker.feature.auth.data.firebase.FirebaseAuthExceptionMapper
import com.ward.expensetracker.feature.auth.data.firebase.MappedAuthFailure
import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirebaseAuthExceptionMapperTest {

    @Test
    fun mapsStandardFirebaseExceptionsAccurately() {
        assertEquals(
            MappedAuthFailure.Error(AuthError.NetworkError),
            FirebaseAuthExceptionMapper.map(FirebaseNetworkException("offline"))
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.TooManyRequests),
            FirebaseAuthExceptionMapper.map(FirebaseTooManyRequestsException("rate limit"))
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.WeakPassword),
            FirebaseAuthExceptionMapper.map(
                FirebaseAuthWeakPasswordException("ERROR_WEAK_PASSWORD", "weak", "6 chars")
            )
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.InvalidEmail),
            FirebaseAuthExceptionMapper.map(
                FirebaseAuthInvalidCredentialsException("ERROR_INVALID_EMAIL", "bad email")
            )
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.InvalidCredentials),
            FirebaseAuthExceptionMapper.map(
                FirebaseAuthInvalidCredentialsException("ERROR_WRONG_PASSWORD", "bad password")
            )
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.UserDisabled),
            FirebaseAuthExceptionMapper.map(
                FirebaseAuthInvalidUserException("ERROR_USER_DISABLED", "disabled")
            )
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.InvalidCredentials),
            FirebaseAuthExceptionMapper.map(
                FirebaseAuthInvalidUserException("ERROR_USER_NOT_FOUND", "not found")
            )
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.RequiresRecentLogin),
            FirebaseAuthExceptionMapper.map(
                FirebaseAuthRecentLoginRequiredException("ERROR_REQUIRES_RECENT_LOGIN", "reauth")
            )
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.ProviderAlreadyLinked),
            FirebaseAuthExceptionMapper.map(
                FirebaseAuthException("ERROR_PROVIDER_ALREADY_LINKED", "linked")
            )
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.FirebaseNotConfigured),
            FirebaseAuthExceptionMapper.map(IllegalStateException("Default FirebaseApp not init"))
        )
    }

    @Test
    fun mapsCollisionExceptionsSeparatelyFromEmailInUse() {
        assertEquals(
            MappedAuthFailure.Error(AuthError.EmailAlreadyInUse),
            FirebaseAuthExceptionMapper.map(
                FirebaseAuthUserCollisionException("ERROR_EMAIL_ALREADY_IN_USE", "exists")
            )
        )
        assertEquals(
            MappedAuthFailure.Error(AuthError.CredentialAlreadyLinkedToAnotherAccount),
            FirebaseAuthExceptionMapper.map(
                FirebaseAuthUserCollisionException("ERROR_CREDENTIAL_ALREADY_IN_USE", "in use")
            )
        )

        val collision = FirebaseAuthExceptionMapper.map(
            FirebaseAuthUserCollisionException(
                "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL",
                "different cred"
            )
        )
        assertTrue(collision is MappedAuthFailure.AccountCollision)
        val accountCollision = collision as MappedAuthFailure.AccountCollision
        assertEquals(setOf(AuthProviderType.EMAIL_PASSWORD), accountCollision.existingProviders)
    }
}
