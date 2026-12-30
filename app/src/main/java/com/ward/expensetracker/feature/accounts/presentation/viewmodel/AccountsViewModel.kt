package com.ward.expensetracker.feature.accounts.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.usecase.ObserveAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.AccountNotFoundException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAccountArchivedException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAccountNotFoundException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAlreadyExistsException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceAlreadyExistsForAccountException
import com.ward.expensetracker.feature.accounts.domain.repository.OpeningBalanceCurrencyMismatchException
import com.ward.expensetracker.feature.accounts.domain.usecase.ArchiveAccountUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.CreateAccountUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.CreateOpeningBalanceUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveActiveAccountsUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllOpeningBalancesUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.UpdateAccountNameUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.OpeningBalanceAmountError
import com.ward.expensetracker.feature.accounts.presentation.model.OpeningBalanceAmountResult
import com.ward.expensetracker.feature.accounts.presentation.model.OpeningBalanceFormMapper
import com.ward.expensetracker.feature.accounts.presentation.model.toUiModel
import com.ward.expensetracker.feature.settings.domain.repository.PreferencesRepository
import com.ward.expensetracker.feature.transactions.presentation.model.toMoneyUiModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class AccountsViewModel @Inject constructor(
    private val observeAllAccounts: com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase,
    private val observeAccountBalances: ObserveAccountBalancesUseCase,
    private val observeAllOpeningBalances: ObserveAllOpeningBalancesUseCase,
    private val createAccountUseCase: CreateAccountUseCase,
    private val updateAccountNameUseCase: UpdateAccountNameUseCase,
    private val archiveAccountUseCase: ArchiveAccountUseCase,
    private val unarchiveAccountUseCase: com.ward.expensetracker.feature.accounts.domain.usecase.UnarchiveAccountUseCase,
    private val createOpeningBalanceUseCase: CreateOpeningBalanceUseCase,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {
    private val mutationLock = Any()
    private val _uiState = MutableStateFlow(AccountsUiState())
    val uiState: StateFlow<AccountsUiState> = _uiState.asStateFlow()

    private var activeAccounts: List<Account> = emptyList()
    private var balancesByAccountId: Map<String, Money> = emptyMap()
    private var openingBalancesByAccountId: Map<String, OpeningBalance> = emptyMap()

    private var accountsObserved = false
    private var balancesObserved = false
    private var openingBalancesObserved = false

    private var accountsObservationError: AccountsObservationError? = null
    private var balancesObservationError: AccountsObservationError? = null
    private var openingBalancesObservationError: AccountsObservationError? = null

    private var accountsJob: Job? = null
    private var balancesJob: Job? = null
    private var openingBalancesJob: Job? = null
    private var preferencesJob: Job? = null

    init {
        startAccountsObservation()
        startBalancesObservation()
        startOpeningBalancesObservation()
        startPreferencesObservation()
    }

    fun retry() {
        if (accountsObservationError != null || accountsJob?.isActive != true) {
            startAccountsObservation()
        }
        if (balancesObservationError != null || balancesJob?.isActive != true) {
            startBalancesObservation()
        }
        if (openingBalancesObservationError != null || openingBalancesJob?.isActive != true) {
            startOpeningBalancesObservation()
        }
        rebuildUiState()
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

    fun unarchiveAccount(id: String) {
        unarchiveAccount(id) {}
    }

    fun unarchiveAccount(id: String, onSuccess: () -> Unit) {
        val unarchivedAt = Instant.now()
        runMutation(AccountOperation.RESTORE, onSuccess) {
            unarchiveAccountUseCase(id, unarchivedAt)
        }
    }

    fun createOpeningBalance(accountId: String, amountText: String) {
        createOpeningBalance(accountId, amountText) {}
    }

    fun createOpeningBalance(
        accountId: String,
        amountText: String,
        onSuccess: () -> Unit
    ) {
        val accepted = synchronized(mutationLock) {
            if (_uiState.value.activeOperation != null) {
                false
            } else {
                _uiState.update {
                    it.copy(
                        activeOperation = AccountOperation.CREATE_OPENING_BALANCE,
                        openingBalanceMutationError = null
                    )
                }
                true
            }
        }
        if (!accepted) return

        var lockReleasedOrHandedOff = false
        try {
            val account = activeAccounts.firstOrNull { it.id == accountId }
            if (account == null) {
                finishOpeningBalanceValidationFailure(OpeningBalanceMutationError.AccountNotFound)
                lockReleasedOrHandedOff = true
                return
            }

            if (account.archivedAt != null) {
                finishOpeningBalanceValidationFailure(OpeningBalanceMutationError.AccountArchived)
                lockReleasedOrHandedOff = true
                return
            }

            if (openingBalancesByAccountId.containsKey(account.id)) {
                finishOpeningBalanceValidationFailure(
                    OpeningBalanceMutationError.DuplicateOpeningBalanceForAccount
                )
                lockReleasedOrHandedOff = true
                return
            }

            val amount = when (
                val parseResult = OpeningBalanceFormMapper.parseAmount(amountText, account.currency)
            ) {
                is OpeningBalanceAmountResult.Failure -> {
                    finishOpeningBalanceValidationFailure(parseResult.error.toMutationError())
                    lockReleasedOrHandedOff = true
                    return
                }

                is OpeningBalanceAmountResult.Success -> parseResult.amount
            }

            val openingBalance = OpeningBalance(
                id = UUID.randomUUID().toString(),
                accountId = account.id,
                amount = amount,
                effectiveAt = account.createdAt,
                createdAt = Instant.now()
            )

            val mutationJob = viewModelScope.launch {
                try {
                    createOpeningBalanceUseCase(openingBalance)
                    onSuccess()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    _uiState.update {
                        it.copy(openingBalanceMutationError = failure.toOpeningBalanceMutationError())
                    }
                }
            }
            mutationJob.invokeOnCompletion {
                synchronized(mutationLock) {
                    if (_uiState.value.activeOperation == AccountOperation.CREATE_OPENING_BALANCE) {
                        _uiState.update { it.copy(activeOperation = null) }
                    }
                }
            }
            lockReleasedOrHandedOff = true
        } finally {
            if (!lockReleasedOrHandedOff) {
                synchronized(mutationLock) {
                    if (_uiState.value.activeOperation == AccountOperation.CREATE_OPENING_BALANCE) {
                        _uiState.update { it.copy(activeOperation = null) }
                    }
                }
            }
        }
    }

    fun setFilter(filter: AccountsFilter) {
        _uiState.update { it.copy(filter = filter) }
        rebuildUiState()
    }

    fun clearError() {
        accountsObservationError = null
        balancesObservationError = null
        openingBalancesObservationError = null
        _uiState.update {
            it.copy(
                observationError = null,
                balancesObservationError = null,
                openingBalancesObservationError = null,
                mutationError = null,
                openingBalanceMutationError = null
            )
        }
    }

    fun clearMutationError() {
        _uiState.update { it.copy(mutationError = null) }
    }

    fun clearOpeningBalanceMutationError() {
        _uiState.update { it.copy(openingBalanceMutationError = null) }
    }

    fun clearObservationError() {
        accountsObservationError = null
        _uiState.update { it.copy(observationError = null) }
    }

    fun clearBalancesObservationError() {
        balancesObservationError = null
        _uiState.update { it.copy(balancesObservationError = null) }
    }

    fun clearOpeningBalancesObservationError() {
        openingBalancesObservationError = null
        _uiState.update { it.copy(openingBalancesObservationError = null) }
    }

    private fun startAccountsObservation() {
        accountsJob?.cancel()
        accountsObservationError = null
        accountsJob = viewModelScope.launch {
            observeAllAccounts()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    accountsObservationError = AccountsObservationError.Unexpected
                    rebuildUiState()
                }
                .collect { accounts ->
                    activeAccounts = accounts
                    accountsObserved = true
                    accountsObservationError = null
                    rebuildUiState()
                }
        }
    }

    private fun startBalancesObservation() {
        balancesJob?.cancel()
        balancesObservationError = null
        balancesJob = viewModelScope.launch {
            observeAccountBalances()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    balancesObservationError = AccountsObservationError.Unexpected
                    rebuildUiState()
                }
                .collect { snapshot ->
                    balancesByAccountId = snapshot.balancesByAccountId
                    balancesObserved = true
                    balancesObservationError = null
                    rebuildUiState()
                }
        }
    }

    private fun startOpeningBalancesObservation() {
        openingBalancesJob?.cancel()
        openingBalancesObservationError = null
        openingBalancesJob = viewModelScope.launch {
            observeAllOpeningBalances()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    openingBalancesObservationError = AccountsObservationError.Unexpected
                    rebuildUiState()
                }
                .collect { openingBalances ->
                    openingBalancesByAccountId = openingBalances.associateBy(OpeningBalance::accountId)
                    openingBalancesObserved = true
                    openingBalancesObservationError = null
                    rebuildUiState()
                }
        }
    }

    private fun startPreferencesObservation() {
        preferencesJob?.cancel()
        preferencesJob = viewModelScope.launch {
            preferencesRepository.preferences
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    // Retain the safe defaultCurrency fallback without disrupting account streams.
                }
                .collect { preferences ->
                    _uiState.update { current ->
                        current.copy(defaultCurrency = preferences.defaultCurrency)
                    }
                }
        }
    }

    private fun rebuildUiState() {
        val currentState = _uiState.value
        val displayedAccounts = when (currentState.filter) {
            AccountsFilter.ACTIVE -> activeAccounts.filter { it.archivedAt == null }
            AccountsFilter.ARCHIVED -> activeAccounts.filter { it.archivedAt != null }
        }

        val accountItems = displayedAccounts.map { account ->
            val currentBalanceMoney = if (balancesObserved) {
                balancesByAccountId[account.id]
                    ?.takeIf { it.currency == account.currency }
            } else {
                null
            }
            val currentBalanceDisplay = currentBalanceMoney?.let(MoneyFormatter::format)
            val openingBalance = if (openingBalancesObserved) {
                openingBalancesByAccountId[account.id]
            } else {
                null
            }
            val openingBalanceMoney = openingBalance
                ?.amount
                ?.takeIf { it.currency == account.currency }
            val openingBalanceDisplay = openingBalanceMoney?.let(MoneyFormatter::format)

            account.toUiModel(
                currentBalanceDisplay = currentBalanceDisplay,
                hasOpeningBalance = openingBalance != null,
                openingBalanceDisplay = openingBalanceDisplay,
                currentBalance = currentBalanceMoney?.toMoneyUiModel(),
                openingBalance = openingBalanceMoney?.toMoneyUiModel()
            )
        }

        val allStreamsResolved = (accountsObserved || accountsObservationError != null) &&
            (balancesObserved || balancesObservationError != null) &&
            (openingBalancesObserved || openingBalancesObservationError != null)

        _uiState.update { current ->
            current.copy(
                accounts = accountItems,
                isLoading = !allStreamsResolved,
                hasObservedAccounts = accountsObserved,
                hasObservedBalances = balancesObserved,
                hasObservedOpeningBalances = openingBalancesObserved,
                observationError = accountsObservationError,
                balancesObservationError = balancesObservationError,
                openingBalancesObservationError = openingBalancesObservationError
            )
        }
    }

    private fun finishOpeningBalanceValidationFailure(error: OpeningBalanceMutationError) {
        synchronized(mutationLock) {
            _uiState.update {
                it.copy(
                    activeOperation = null,
                    openingBalanceMutationError = error
                )
            }
        }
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
        is com.ward.expensetracker.feature.accounts.domain.repository.AccountNotArchivedException -> AccountsMutationError.AccountNotArchived
        else -> AccountsMutationError.Unexpected
    }

    private fun OpeningBalanceAmountError.toMutationError(): OpeningBalanceMutationError =
        when (this) {
            OpeningBalanceAmountError.BlankAmount -> OpeningBalanceMutationError.BlankAmount
            OpeningBalanceAmountError.InvalidDecimal -> OpeningBalanceMutationError.InvalidDecimal
            OpeningBalanceAmountError.AmountRoundsToZero ->
                OpeningBalanceMutationError.AmountRoundsToZero
            OpeningBalanceAmountError.AmountOverflow -> OpeningBalanceMutationError.AmountOverflow
        }

    private fun Exception.toOpeningBalanceMutationError(): OpeningBalanceMutationError =
        when (this) {
            is OpeningBalanceAlreadyExistsException ->
                OpeningBalanceMutationError.DuplicateOpeningBalance
            is OpeningBalanceAlreadyExistsForAccountException ->
                OpeningBalanceMutationError.DuplicateOpeningBalanceForAccount
            is OpeningBalanceAccountNotFoundException ->
                OpeningBalanceMutationError.AccountNotFound
            is OpeningBalanceAccountArchivedException ->
                OpeningBalanceMutationError.AccountArchived
            is OpeningBalanceCurrencyMismatchException ->
                OpeningBalanceMutationError.CurrencyMismatch
            else -> OpeningBalanceMutationError.Unexpected
        }
}
