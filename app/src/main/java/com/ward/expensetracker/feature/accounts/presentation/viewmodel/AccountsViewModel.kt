package com.ward.expensetracker.feature.accounts.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountNotFoundException
import com.ward.expensetracker.feature.accounts.domain.usecase.ArchiveAccountUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.CreateAccountUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.UpdateAccountNameUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.toUiModel
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.update

@HiltViewModel
class AccountsViewModel @Inject constructor(
    observeActiveAccounts: ObserveActiveAccountsUseCase,
    private val createAccountUseCase: CreateAccountUseCase,
    private val updateAccountNameUseCase: UpdateAccountNameUseCase,
    private val archiveAccountUseCase: ArchiveAccountUseCase
) : ViewModel() {
    private val mutationLock = Any()
    private val _uiState = MutableStateFlow(AccountsUiState())
    val uiState: StateFlow<AccountsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            observeActiveAccounts()
                .onEach { accounts ->
                    _uiState.update {
                        it.copy(
                            accounts = accounts.map(Account::toUiModel),
                            isLoading = false,
                            hasObservedAccounts = true,
                            observationError = null
                        )
                    }
                }
                .catch {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            observationError = AccountsObservationError.Unexpected
                        )
                    }
                }
                .collect { }
        }
    }

    fun createAccount(name: String, type: AccountType, currency: Currency) {
        createAccount(name, type, currency) {}
    }

    fun createAccount(
        name: String,
        type: AccountType,
        currency: Currency,
        onSuccess: () -> Unit
    ) {
        val now = Instant.now()
        val account = Account(
            id = UUID.randomUUID().toString(),
            name = name,
            type = type,
            currency = currency,
            createdAt = now,
            updatedAt = now
        )
        runMutation(AccountOperation.CREATE, onSuccess) { createAccountUseCase(account) }
    }

    fun updateAccountName(id: String, name: String) {
        updateAccountName(id, name) {}
    }

    fun updateAccountName(id: String, name: String, onSuccess: () -> Unit) {
        val updatedAt = Instant.now()
        runMutation(AccountOperation.UPDATE_NAME, onSuccess) {
            updateAccountNameUseCase(id, name, updatedAt)
        }
    }

    fun archiveAccount(id: String) {
        archiveAccount(id) {}
    }

    fun archiveAccount(id: String, onSuccess: () -> Unit) {
        val archivedAt = Instant.now()
        runMutation(AccountOperation.ARCHIVE, onSuccess) {
            archiveAccountUseCase(id, archivedAt)
        }
    }

    fun clearError() {
        _uiState.update { it.copy(observationError = null, mutationError = null) }
    }

    fun clearMutationError() {
        _uiState.update { it.copy(mutationError = null) }
    }

    fun clearObservationError() {
        _uiState.update { it.copy(observationError = null) }
    }

    private fun runMutation(
        operation: AccountOperation,
        onSuccess: () -> Unit,
        action: suspend () -> Unit
    ) {
        val accepted = synchronized(mutationLock) {
            if (_uiState.value.activeOperation != null) {
                false
            } else {
                _uiState.update { it.copy(activeOperation = operation, mutationError = null) }
                true
            }
        }
        if (!accepted) return

        val mutationJob = viewModelScope.launch {
            try {
                action()
                onSuccess()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                _uiState.update { it.copy(mutationError = failure.toMutationError()) }
            }
        }
        mutationJob.invokeOnCompletion {
            synchronized(mutationLock) {
                _uiState.update { it.copy(activeOperation = null) }
            }
        }
    }

    private fun Exception.toMutationError(): AccountsMutationError = when (this) {
        is AccountAlreadyExistsException -> AccountsMutationError.DuplicateAccount
        is AccountNotFoundException -> AccountsMutationError.AccountNotFound
        is AccountAlreadyArchivedException -> AccountsMutationError.AccountAlreadyArchived
        else -> AccountsMutationError.Unexpected
    }
}
