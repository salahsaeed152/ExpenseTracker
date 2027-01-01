package com.ward.expensetracker.feature.auth.presentation.viewmodel

import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.PendingAccountLink

enum class AuthDialogTab {
    SIGN_IN,
    CREATE_ACCOUNT,
    RESET_PASSWORD
}

enum class CloudAccountOperation {
    SIGN_IN_EMAIL,
    REGISTER_EMAIL,
    SIGN_IN_GOOGLE,
    LINK_GOOGLE,
    RESOLVE_LINK,
    SEND_VERIFICATION,
    REFRESH_USER,
    SEND_PASSWORD_RESET,
    SIGN_OUT
}

enum class CloudAccountNotice {
    SIGNED_IN,
    ACCOUNT_CREATED,
    LINKED_GOOGLE,
    VERIFICATION_EMAIL_SENT,
    STATUS_REFRESHED,
    PASSWORD_RESET_SENT,
    SIGNED_OUT
}

enum class AuthValidationError {
    EMAIL_EMPTY,
    EMAIL_INVALID,
    PASSWORD_EMPTY,
    PASSWORD_TOO_SHORT,
    PASSWORDS_DO_NOT_MATCH
}

data class AuthDialogState(
    val isVisible: Boolean = false,
    val tab: AuthDialogTab = AuthDialogTab.SIGN_IN,
    val email: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val emailError: AuthValidationError? = null,
    val passwordError: AuthValidationError? = null,
    val confirmPasswordError: AuthValidationError? = null,
    val authError: AuthError? = null
)

data class AccountLinkDialogState(
    val email: String = "",
    val isEmailLocked: Boolean = false,
    val password: String = "",
    val emailError: AuthValidationError? = null,
    val passwordError: AuthValidationError? = null,
    val authError: AuthError? = null
)

data class CloudAccountUiState(
    val sessionState: AuthSessionState = AuthSessionState.LocalOnly,
    val activeOperation: CloudAccountOperation? = null,
    val pendingAccountLink: PendingAccountLink? = null,
    val authDialog: AuthDialogState = AuthDialogState(),
    val linkDialog: AccountLinkDialogState? = null,
    val statusNotice: CloudAccountNotice? = null,
    val sectionError: AuthError? = null
) {
    val isBusy: Boolean
        get() = activeOperation != null
}
