package com.ward.expensetracker.feature.auth.data.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.MutableContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.ward.expensetracker.feature.auth.domain.model.GoogleIdTokenOutcome
import com.ward.expensetracker.feature.auth.domain.model.GoogleSignInPrompter
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

interface GoogleCredentialCleaner {
    suspend fun clearCredentialState()
}

@Singleton
class CredentialManagerGoogleCleaner @Inject constructor(
    @ApplicationContext private val context: Context
) : GoogleCredentialCleaner {

    override suspend fun clearCredentialState() {
        withContext(NonCancellable) {
            try {
                CredentialManager.create(context).clearCredentialState(
                    ClearCredentialStateRequest()
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: ClearCredentialException) {
                // Best-effort clear; Firebase sign-out has already completed locally.
            } catch (_: Exception) {
                // Avoid failing local sign-out if Play Services credential provider is unavailable.
            }
        }
    }
}

object CredentialManagerGoogleSignInHelper {
    fun createPrompter(context: Context): GoogleSignInPrompter = GoogleSignInPrompter { webClientId ->
        requestGoogleIdToken(context = context, webClientId = webClientId)
    }

    suspend fun requestGoogleIdToken(
        context: Context,
        webClientId: String
    ): GoogleIdTokenOutcome {
        val activity = context.findActivity() ?: return GoogleIdTokenOutcome.Unavailable
        val trimmedClientId = webClientId.trim()
        if (trimmedClientId.isEmpty()) return GoogleIdTokenOutcome.Unavailable

        return try {
            val activityWrapper = MutableContextWrapper(activity)
            val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(trimmedClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInWithGoogleOption)
                .build()

            val result = CredentialManager.create(activityWrapper).getCredential(
                context = activityWrapper,
                request = request
            )

            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                val idToken = googleIdTokenCredential.idToken.trim()
                if (idToken.isNotEmpty()) {
                    GoogleIdTokenOutcome.TokenReceived(idToken)
                } else {
                    GoogleIdTokenOutcome.Failed
                }
            } else {
                GoogleIdTokenOutcome.Failed
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: GetCredentialCancellationException) {
            GoogleIdTokenOutcome.Cancelled
        } catch (_: NoCredentialException) {
            GoogleIdTokenOutcome.Unavailable
        } catch (_: GetCredentialProviderConfigurationException) {
            GoogleIdTokenOutcome.Unavailable
        } catch (_: GetCredentialUnsupportedException) {
            GoogleIdTokenOutcome.Unavailable
        } catch (_: GoogleIdTokenParsingException) {
            GoogleIdTokenOutcome.Failed
        } catch (_: GetCredentialException) {
            GoogleIdTokenOutcome.Failed
        } catch (_: Exception) {
            GoogleIdTokenOutcome.Failed
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
