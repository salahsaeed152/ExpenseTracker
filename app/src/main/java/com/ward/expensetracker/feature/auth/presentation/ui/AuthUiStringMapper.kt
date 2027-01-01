package com.ward.expensetracker.feature.auth.presentation.ui

import androidx.annotation.StringRes
import com.ward.expensetracker.R
import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthProviderType
import com.ward.expensetracker.feature.auth.presentation.viewmodel.AuthValidationError
import com.ward.expensetracker.feature.auth.presentation.viewmodel.CloudAccountNotice

@StringRes
internal fun AuthError.messageRes(): Int = when (this) {
    AuthError.InvalidEmail -> R.string.auth_error_invalid_email
    AuthError.WeakPassword -> R.string.auth_error_weak_password
    AuthError.InvalidCredentials -> R.string.auth_error_invalid_credentials
    AuthError.EmailAlreadyInUse -> R.string.auth_error_email_in_use
    AuthError.UserDisabled -> R.string.auth_error_user_disabled
    AuthError.NetworkError -> R.string.auth_error_network
    AuthError.TooManyRequests -> R.string.auth_error_too_many_requests
    AuthError.RequiresRecentLogin -> R.string.auth_error_requires_recent_login
    AuthError.GoogleSignInCancelled -> R.string.auth_error_google_cancelled
    AuthError.GoogleSignInUnavailable -> R.string.auth_error_google_unavailable
    is AuthError.AccountLinkingConflict -> R.string.auth_error_linking_conflict
    AuthError.CredentialAlreadyLinkedToAnotherAccount -> R.string.auth_error_credential_already_in_use
    AuthError.ProviderAlreadyLinked -> R.string.auth_error_provider_already_linked
    AuthError.NotSignedIn -> R.string.auth_error_not_signed_in
    AuthError.FirebaseNotConfigured -> R.string.auth_error_firebase_not_configured
    AuthError.Unexpected -> R.string.auth_error_unexpected
}

@StringRes
internal fun AuthValidationError.messageRes(): Int = when (this) {
    AuthValidationError.EMAIL_EMPTY -> R.string.auth_validation_email_empty
    AuthValidationError.EMAIL_INVALID -> R.string.auth_validation_email_invalid
    AuthValidationError.PASSWORD_EMPTY -> R.string.auth_validation_password_empty
    AuthValidationError.PASSWORD_TOO_SHORT -> R.string.auth_validation_password_too_short
    AuthValidationError.PASSWORDS_DO_NOT_MATCH -> R.string.auth_validation_passwords_mismatch
}

@StringRes
internal fun CloudAccountNotice.messageRes(): Int = when (this) {
    CloudAccountNotice.SIGNED_IN -> R.string.auth_notice_signed_in
    CloudAccountNotice.ACCOUNT_CREATED -> R.string.auth_notice_account_created
    CloudAccountNotice.LINKED_GOOGLE -> R.string.auth_notice_google_linked
    CloudAccountNotice.VERIFICATION_EMAIL_SENT -> R.string.auth_notice_verification_sent
    CloudAccountNotice.STATUS_REFRESHED -> R.string.auth_notice_status_refreshed
    CloudAccountNotice.PASSWORD_RESET_SENT -> R.string.auth_notice_password_reset_sent
    CloudAccountNotice.SIGNED_OUT -> R.string.auth_notice_signed_out
}

@StringRes
internal fun AuthProviderType.labelRes(): Int = when (this) {
    AuthProviderType.EMAIL_PASSWORD -> R.string.auth_provider_email_password
    AuthProviderType.GOOGLE -> R.string.auth_provider_google
}
