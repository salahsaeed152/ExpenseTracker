package com.ward.expensetracker.feature.auth.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.feature.auth.domain.model.AuthError
import com.ward.expensetracker.feature.auth.domain.model.AuthOperationResult
import com.ward.expensetracker.feature.auth.domain.model.AuthSessionState
import com.ward.expensetracker.feature.auth.domain.model.GoogleSignInPrompter
import com.ward.expensetracker.feature.auth.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class CloudAccountViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val operationLock = Any()
    private val _uiState = MutableStateFlow(
        CloudAccountUiState(
            sessionState = authRepository.sessionState.value,
            pendingAccountLink = authRepository.pendingAccountLink.value
        )
    )
    val uiState: StateFlow<CloudAccountUiState> = _uiState.asStateFlow()

    init {
        observeAuthSession()
        observePendingAccountLink()
    }

    fun openAuthDialog(initialTab: AuthDialogTab = AuthDialogTab.SIGN_IN) {
        synchronized(operationLock) {
            if (_uiState.value.isBusy) return
            _uiState.update { state ->
                state.copy(
                    authDialog = AuthDialogState(
                        isVisible = true,
                        tab = initialTab
                    ),
                    statusNotice = null,
                    sectionError = null
                )
            }
        }
    }

    fun dismissAuthDialog() {
        synchronized(operationLock) {
            if (_uiState.value.isBusy) return
            _uiState.update { state ->
                state.copy(authDialog = AuthDialogState())
            }
        }
    }

    fun selectAuthTab(tab: AuthDialogTab) {
        synchronized(operationLock) {
            if (_uiState.value.isBusy) return
            _uiState.update { state ->
                state.copy(
                    authDialog = state.authDialog.copy(
                        tab = tab,
                        password = if (tab == AuthDialogTab.RESET_PASSWORD) "" else state.authDialog.password,
                        confirmPassword = "",
                        emailError = null,
                        passwordError = null,
                        confirmPasswordError = null,
                        authError = null
                    )
                )
            }
        }
    }

    fun onEmailChanged(value: String) {
        _uiState.update { state ->
            state.copy(
                authDialog = state.authDialog.copy(
                    email = value,
                    emailError = null,
                    authError = null
                )
            )
        }
    }

    fun onPasswordChanged(value: String) {
        _uiState.update { state ->
            state.copy(
                authDialog = state.authDialog.copy(
                    password = value,
                    passwordError = null,
                    confirmPasswordError = null,
                    authError = null
                )
            )
        }
    }

    fun onConfirmPasswordChanged(value: String) {
        _uiState.update { state ->
            state.copy(
                authDialog = state.authDialog.copy(
                    confirmPassword = value,
                    confirmPasswordError = null,
                    authError = null
                )
            )
        }
    }

    fun submitEmailAuth() {
        val currentDialog = _uiState.value.authDialog
        when (currentDialog.tab) {
            AuthDialogTab.SIGN_IN -> submitEmailSignIn(currentDialog)
            AuthDialogTab.CREATE_ACCOUNT -> submitEmailRegistration(currentDialog)
            AuthDialogTab.RESET_PASSWORD -> submitPasswordReset(currentDialog)
        }
    }

    fun continueWithGoogle(prompter: GoogleSignInPrompter) {
        launchOperation(CloudAccountOperation.SIGN_IN_GOOGLE) {
            when (val result = authRepository.signInWithGoogle(prompter)) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            authDialog = AuthDialogState(),
                            linkDialog = null,
                            statusNotice = CloudAccountNotice.SIGNED_IN,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> handleGoogleAuthFailure(result.error)
            }
        }
    }

    fun linkGoogleAccount(prompter: GoogleSignInPrompter) {
        launchOperation(CloudAccountOperation.LINK_GOOGLE) {
            when (val result = authRepository.linkGoogleAccount(prompter)) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            statusNotice = CloudAccountNotice.LINKED_GOOGLE,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> {
                    val error = result.error
                    if (error !is AuthError.GoogleSignInCancelled) {
                        _uiState.update { it.copy(sectionError = error) }
                    } else {
                        _uiState.update { it.copy(sectionError = error) }
                    }
                }
            }
        }
    }

    fun onLinkDialogEmailChanged(value: String) {
        _uiState.update { state ->
            val dialog = state.linkDialog ?: return@update state
            if (dialog.isEmailLocked) return@update state
            state.copy(
                linkDialog = dialog.copy(
                    email = value,
                    emailError = null,
                    authError = null
                )
            )
        }
    }

    fun onLinkDialogPasswordChanged(value: String) {
        _uiState.update { state ->
            val dialog = state.linkDialog ?: return@update state
            state.copy(
                linkDialog = dialog.copy(
                    password = value,
                    passwordError = null,
                    authError = null
                )
            )
        }
    }

    fun submitAccountLinkResolution() {
        val dialog = _uiState.value.linkDialog ?: return
        val emailValidation = validateEmail(dialog.email)
        val passwordValidation = if (dialog.password.isEmpty()) {
            AuthValidationError.PASSWORD_EMPTY
        } else {
            null
        }
        if (emailValidation != null || passwordValidation != null) {
            _uiState.update { state ->
                state.copy(
                    linkDialog = state.linkDialog?.copy(
                        emailError = emailValidation,
                        passwordError = passwordValidation
                    )
                )
            }
            return
        }

        launchOperation(CloudAccountOperation.RESOLVE_LINK) {
            when (
                val result = authRepository.resolvePendingLinkWithPassword(
                    email = dialog.email.trim(),
                    password = dialog.password
                )
            ) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            linkDialog = null,
                            authDialog = AuthDialogState(),
                            statusNotice = CloudAccountNotice.LINKED_GOOGLE,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> {
                    if (result.error is AuthError.CredentialAlreadyLinkedToAnotherAccount ||
                        result.error is AuthError.ProviderAlreadyLinked
                    ) {
                        _uiState.update {
                            it.copy(
                                linkDialog = null,
                                sectionError = result.error
                            )
                        }
                    } else {
                        _uiState.update { state ->
                            state.copy(
                                linkDialog = state.linkDialog?.copy(authError = result.error)
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancelAccountLinkDialog() {
        synchronized(operationLock) {
            if (_uiState.value.isBusy) return
            authRepository.clearPendingAccountLink()
            _uiState.update { it.copy(linkDialog = null) }
        }
    }

    fun sendEmailVerification() {
        launchOperation(CloudAccountOperation.SEND_VERIFICATION) {
            when (val result = authRepository.sendEmailVerification()) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            statusNotice = CloudAccountNotice.VERIFICATION_EMAIL_SENT,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> {
                    _uiState.update { it.copy(sectionError = result.error) }
                }
            }
        }
    }

    fun refreshUserStatus() {
        launchOperation(CloudAccountOperation.REFRESH_USER) {
            when (val result = authRepository.reloadCurrentUser()) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            statusNotice = CloudAccountNotice.STATUS_REFRESHED,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> {
                    _uiState.update { it.copy(sectionError = result.error) }
                }
            }
        }
    }

    fun sendPasswordResetForSignedInUser() {
        val currentUser = (_uiState.value.sessionState as? AuthSessionState.Authenticated)?.user
            ?: return
        val email = currentUser.email?.trim()?.takeIf { it.isNotEmpty() } ?: return

        launchOperation(CloudAccountOperation.SEND_PASSWORD_RESET) {
            when (val result = authRepository.sendPasswordResetEmail(email)) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            statusNotice = CloudAccountNotice.PASSWORD_RESET_SENT,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> {
                    _uiState.update { it.copy(sectionError = result.error) }
                }
            }
        }
    }

    fun signOut() {
        launchOperation(CloudAccountOperation.SIGN_OUT) {
            when (val result = authRepository.signOut()) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            authDialog = AuthDialogState(),
                            linkDialog = null,
                            statusNotice = CloudAccountNotice.SIGNED_OUT,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> {
                    _uiState.update { it.copy(sectionError = result.error) }
                }
            }
        }
    }

    fun dismissNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun dismissSectionError() {
        _uiState.update { it.copy(sectionError = null) }
    }

    private fun submitEmailSignIn(dialog: AuthDialogState) {
        val emailValidation = validateEmail(dialog.email)
        val passwordValidation = if (dialog.password.isEmpty()) {
            AuthValidationError.PASSWORD_EMPTY
        } else {
            null
        }
        if (emailValidation != null || passwordValidation != null) {
            _uiState.update { state ->
                state.copy(
                    authDialog = state.authDialog.copy(
                        emailError = emailValidation,
                        passwordError = passwordValidation
                    )
                )
            }
            return
        }

        launchOperation(CloudAccountOperation.SIGN_IN_EMAIL) {
            when (val result = authRepository.signInWithEmail(dialog.email.trim(), dialog.password)) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            authDialog = AuthDialogState(),
                            statusNotice = CloudAccountNotice.SIGNED_IN,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            authDialog = state.authDialog.copy(authError = result.error)
                        )
                    }
                }
            }
        }
    }

    private fun submitEmailRegistration(dialog: AuthDialogState) {
        val emailValidation = validateEmail(dialog.email)
        val passwordValidation = when {
            dialog.password.isEmpty() -> AuthValidationError.PASSWORD_EMPTY
            dialog.password.length < MIN_PASSWORD_LENGTH -> AuthValidationError.PASSWORD_TOO_SHORT
            else -> null
        }
        val confirmValidation = when {
            passwordValidation == null && dialog.confirmPassword != dialog.password ->
                AuthValidationError.PASSWORDS_DO_NOT_MATCH
            else -> null
        }
        if (emailValidation != null || passwordValidation != null || confirmValidation != null) {
            _uiState.update { state ->
                state.copy(
                    authDialog = state.authDialog.copy(
                        emailError = emailValidation,
                        passwordError = passwordValidation,
                        confirmPasswordError = confirmValidation
                    )
                )
            }
            return
        }

        launchOperation(CloudAccountOperation.REGISTER_EMAIL) {
            when (
                val result = authRepository.registerWithEmail(
                    email = dialog.email.trim(),
                    password = dialog.password
                )
            ) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            authDialog = AuthDialogState(),
                            statusNotice = CloudAccountNotice.ACCOUNT_CREATED,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            authDialog = state.authDialog.copy(authError = result.error)
                        )
                    }
                }
            }
        }
    }

    private fun submitPasswordReset(dialog: AuthDialogState) {
        val emailValidation = validateEmail(dialog.email)
        if (emailValidation != null) {
            _uiState.update { state ->
                state.copy(
                    authDialog = state.authDialog.copy(emailError = emailValidation)
                )
            }
            return
        }

        launchOperation(CloudAccountOperation.SEND_PASSWORD_RESET) {
            when (val result = authRepository.sendPasswordResetEmail(dialog.email.trim())) {
                is AuthOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            authDialog = AuthDialogState(),
                            statusNotice = CloudAccountNotice.PASSWORD_RESET_SENT,
                            sectionError = null
                        )
                    }
                }
                is AuthOperationResult.Failure -> {
                    _uiState.update { state ->
                        state.copy(
                            authDialog = state.authDialog.copy(authError = result.error)
                        )
                    }
                }
            }
        }
    }

    private fun handleGoogleAuthFailure(error: AuthError) {
        when (error) {
            is AuthError.AccountLinkingConflict -> {
                val resolvedEmail = error.email?.trim().orEmpty()
                _uiState.update { state ->
                    state.copy(
                        authDialog = AuthDialogState(),
                        linkDialog = AccountLinkDialogState(
                            email = resolvedEmail,
                            isEmailLocked = resolvedEmail.isNotEmpty()
                        ),
                        sectionError = null
                    )
                }
            }
            AuthError.GoogleSignInCancelled -> {
                // Keep dialog or card state intact while showing a clear non-destructive notice/error.
                if (_uiState.value.authDialog.isVisible) {
                    _uiState.update { state ->
                        state.copy(
                            authDialog = state.authDialog.copy(authError = error)
                        )
                    }
                } else {
                    _uiState.update { it.copy(sectionError = error) }
                }
            }
            else -> {
                if (_uiState.value.authDialog.isVisible) {
                    _uiState.update { state ->
                        state.copy(
                            authDialog = state.authDialog.copy(authError = error)
                        )
                    }
                } else {
                    _uiState.update { it.copy(sectionError = error) }
                }
            }
        }
    }

    private fun launchOperation(
        operation: CloudAccountOperation,
        block: suspend () -> Unit
    ) {
        val accepted = synchronized(operationLock) {
            if (_uiState.value.activeOperation != null) {
                false
            } else {
                _uiState.update {
                    it.copy(
                        activeOperation = operation,
                        statusNotice = null,
                        sectionError = null
                    )
                }
                true
            }
        }
        if (!accepted) return

        val job = viewModelScope.launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                if (_uiState.value.linkDialog != null) {
                    _uiState.update { state ->
                        state.copy(
                            linkDialog = state.linkDialog?.copy(authError = AuthError.Unexpected)
                        )
                    }
                } else if (_uiState.value.authDialog.isVisible) {
                    _uiState.update { state ->
                        state.copy(
                            authDialog = state.authDialog.copy(authError = AuthError.Unexpected)
                        )
                    }
                } else {
                    _uiState.update { it.copy(sectionError = AuthError.Unexpected) }
                }
            }
        }
        job.invokeOnCompletion {
            synchronized(operationLock) {
                if (_uiState.value.activeOperation == operation) {
                    _uiState.update { it.copy(activeOperation = null) }
                }
            }
        }
    }

    private fun observeAuthSession() {
        viewModelScope.launch {
            authRepository.sessionState.collect { session ->
                _uiState.update { it.copy(sessionState = session) }
            }
        }
    }

    private fun observePendingAccountLink() {
        viewModelScope.launch {
            authRepository.pendingAccountLink.collect { pending ->
                _uiState.update { it.copy(pendingAccountLink = pending) }
            }
        }
    }

    private fun validateEmail(raw: String): AuthValidationError? {
        val trimmed = raw.trim()
        return when {
            trimmed.isEmpty() -> AuthValidationError.EMAIL_EMPTY
            !EMAIL_REGEX.matches(trimmed) -> AuthValidationError.EMAIL_INVALID
            else -> null
        }
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 6
        val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    }
}
