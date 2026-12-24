package com.ward.expensetracker.feature.accounts.presentation.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.core.presentation.MoneyFormatter
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.FinancialCalculationException
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllOpeningBalancesUseCase
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerEntryUiModel
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerFilter
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerMapper
import com.ward.expensetracker.feature.accounts.presentation.model.AccountOpeningBalanceSummaryUiModel
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveAllCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.InvalidVoidTimestampException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionAlreadyVoidedException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionNotFoundException
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.VoidTransactionUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTypeFilter
import com.ward.expensetracker.feature.transactions.presentation.model.toMoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionOperation
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsMutationError
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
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
class AccountLedgerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val observeAllAccountsUseCase: ObserveAllAccountsUseCase,
    private val observeAllTransactionsUseCase: ObserveAllTransactionsUseCase,
    private val observeAllOpeningBalancesUseCase: ObserveAllOpeningBalancesUseCase,
    private val observeAllCategoriesUseCase: ObserveAllCategoriesUseCase,
    private val calculateAccountBalancesUseCase: CalculateAccountBalancesUseCase,
    private val voidTransactionUseCase: VoidTransactionUseCase
) : ViewModel() {
    private val accountId: String = savedStateHandle.get<String>(ACCOUNT_ID_ARG).orEmpty()
    private val mutationLock = Any()
    private val _uiState = MutableStateFlow(AccountLedgerUiState(accountId = accountId))
    val uiState: StateFlow<AccountLedgerUiState> = _uiState.asStateFlow()

    private var currentFilter = AccountLedgerFilter()

    private var accountsState = StreamState<List<Account>>(emptyList())
    private var transactionsState = StreamState<List<Transaction>>(emptyList())
    private var openingBalancesState = StreamState<List<OpeningBalance>>(emptyList())
    private var categoriesState = StreamState<List<Category>>(emptyList())

    private var transactionsObserved = false
    private var hasPendingValidationError = false
    private var lastValidatedSnapshot: ValidatedLedgerSnapshot? = null

    private var mappingError: AccountLedgerObservationError? = null
    private var calculationError: AccountLedgerObservationError? = null

    init {
        if (accountId.isBlank()) {
            accountsState = accountsState.copy(
                lifecycle = CollectorLifecycle.COMPLETED,
                everObserved = true
            )
            transactionsState = transactionsState.copy(lifecycle = CollectorLifecycle.COMPLETED)
            openingBalancesState = openingBalancesState.copy(lifecycle = CollectorLifecycle.COMPLETED)
            categoriesState = categoriesState.copy(lifecycle = CollectorLifecycle.COMPLETED)
            rebuildUiState()
        } else {
            startAccountsObservation()
            startTransactionsObservation()
            startOpeningBalancesObservation()
            startCategoriesObservation()
        }
    }

    fun setTypeFilter(type: TransactionHistoryTypeFilter) {
        if (currentFilter.type == type) return
        currentFilter = currentFilter.copy(type = type)
        rebuildUiState()
    }

    fun setShowVoided(showVoided: Boolean) {
        if (currentFilter.showVoided == showVoided) return
        currentFilter = currentFilter.copy(showVoided = showVoided)
        rebuildUiState()
    }

    fun clearFilters() {
        val defaultFilter = AccountLedgerFilter()
        if (currentFilter == defaultFilter) return
        currentFilter = defaultFilter
        rebuildUiState()
    }

    fun retry() {
        if (accountId.isBlank()) return

        var changed = false
        if (accountsState.needsRestartOnRetry) {
            startAccountsObservation()
            changed = true
        }
        val transactionsRestarted = transactionsState.needsRestartOnRetry
        if (transactionsRestarted) {
            startTransactionsObservation()
            changed = true
        }
        if (openingBalancesState.needsRestartOnRetry) {
            startOpeningBalancesObservation()
            changed = true
        }
        if (categoriesState.needsRestartOnRetry) {
            startCategoriesObservation()
            changed = true
        }

        val hasValidationFailure = mappingError != null ||
            calculationError != null ||
            hasPendingValidationError
        if (!changed && hasValidationFailure && allRequiredStreamsReady()) {
            changed = true
        }

        if (changed) {
            rebuildUiState()
        }
    }

    fun voidTransaction(id: String, onSuccess: () -> Unit = {}) {
        runVoid(onSuccess) {
            voidTransactionUseCase(id, Instant.now())
        }
    }

    fun clearMutationError() {
        _uiState.update { it.copy(mutationError = null) }
    }

    fun clearObservationError() {
        transactionsState = transactionsState.copy(error = null)
        mappingError = null
        calculationError = null
        _uiState.update { it.copy(observationError = null) }
    }

    fun clearAccountsObservationError() {
        accountsState = accountsState.copy(error = null)
        _uiState.update { it.copy(accountsObservationError = null) }
    }

    fun clearOpeningBalancesObservationError() {
        openingBalancesState = openingBalancesState.copy(error = null)
        _uiState.update { it.copy(openingBalancesObservationError = null) }
    }

    fun clearCategoriesObservationError() {
        categoriesState = categoriesState.copy(error = null)
        _uiState.update { it.copy(categoriesObservationError = null) }
    }

    private fun startAccountsObservation() {
        accountsState.job?.cancel()
        val generation = accountsState.generation + 1L
        accountsState = accountsState.copy(
            lifecycle = CollectorLifecycle.PENDING,
            currentGenEmitted = false,
            error = null,
            generation = generation,
            job = null
        )
        val job = viewModelScope.launch {
            var failedOrCancelled = false
            observeAllAccountsUseCase()
                .catch { failure ->
                    if (failure is CancellationException) {
                        failedOrCancelled = true
                        throw failure
                    }
                    failedOrCancelled = true
                    if (accountsState.generation != generation) return@catch
                    accountsState = accountsState.copy(
                        lifecycle = CollectorLifecycle.FAILED,
                        currentGenEmitted = false,
                        error = AccountLedgerObservationError.Unexpected
                    )
                    rebuildUiState()
                }
                .collect { accounts ->
                    if (accountsState.generation != generation) return@collect
                    accountsState = accountsState.copy(
                        rawValue = accounts,
                        lifecycle = CollectorLifecycle.READY,
                        everObserved = true,
                        currentGenEmitted = true,
                        error = null
                    )
                    rebuildUiState()
                }
            if (!failedOrCancelled && accountsState.generation == generation) {
                accountsState = accountsState.copy(lifecycle = CollectorLifecycle.COMPLETED)
                rebuildUiState()
            }
        }
        if (accountsState.generation == generation) {
            accountsState = accountsState.copy(job = job)
        }
    }

    private fun startTransactionsObservation() {
        transactionsState.job?.cancel()
        val generation = transactionsState.generation + 1L
        transactionsState = transactionsState.copy(
            lifecycle = CollectorLifecycle.PENDING,
            currentGenEmitted = false,
            error = null,
            generation = generation,
            job = null
        )
        hasPendingValidationError = false
        mappingError = null
        calculationError = null
        val job = viewModelScope.launch {
            var failedOrCancelled = false
            observeAllTransactionsUseCase()
                .catch { failure ->
                    if (failure is CancellationException) {
                        failedOrCancelled = true
                        throw failure
                    }
                    failedOrCancelled = true
                    if (transactionsState.generation != generation) return@catch
                    transactionsState = transactionsState.copy(
                        lifecycle = CollectorLifecycle.FAILED,
                        currentGenEmitted = false,
                        error = AccountLedgerObservationError.Unexpected
                    )
                    rebuildUiState()
                }
                .collect { transactions ->
                    if (transactionsState.generation != generation) return@collect
                    transactionsState = transactionsState.copy(
                        rawValue = transactions,
                        lifecycle = CollectorLifecycle.READY,
                        currentGenEmitted = true,
                        error = null
                    )
                    rebuildUiState()
                }
            if (!failedOrCancelled && transactionsState.generation == generation) {
                transactionsState = transactionsState.copy(lifecycle = CollectorLifecycle.COMPLETED)
                rebuildUiState()
            }
        }
        if (transactionsState.generation == generation) {
            transactionsState = transactionsState.copy(job = job)
        }
    }

    private fun startOpeningBalancesObservation() {
        openingBalancesState.job?.cancel()
        val generation = openingBalancesState.generation + 1L
        openingBalancesState = openingBalancesState.copy(
            lifecycle = CollectorLifecycle.PENDING,
            currentGenEmitted = false,
            error = null,
            generation = generation,
            job = null
        )
        val job = viewModelScope.launch {
            var failedOrCancelled = false
            observeAllOpeningBalancesUseCase()
                .catch { failure ->
                    if (failure is CancellationException) {
                        failedOrCancelled = true
                        throw failure
                    }
                    failedOrCancelled = true
                    if (openingBalancesState.generation != generation) return@catch
                    openingBalancesState = openingBalancesState.copy(
                        lifecycle = CollectorLifecycle.FAILED,
                        currentGenEmitted = false,
                        error = AccountLedgerObservationError.Unexpected
                    )
                    rebuildUiState()
                }
                .collect { openingBalances ->
                    if (openingBalancesState.generation != generation) return@collect
                    openingBalancesState = openingBalancesState.copy(
                        rawValue = openingBalances,
                        lifecycle = CollectorLifecycle.READY,
                        everObserved = true,
                        currentGenEmitted = true,
                        error = null
                    )
                    rebuildUiState()
                }
            if (!failedOrCancelled && openingBalancesState.generation == generation) {
                openingBalancesState = openingBalancesState.copy(lifecycle = CollectorLifecycle.COMPLETED)
                rebuildUiState()
            }
        }
        if (openingBalancesState.generation == generation) {
            openingBalancesState = openingBalancesState.copy(job = job)
        }
    }

    private fun startCategoriesObservation() {
        categoriesState.job?.cancel()
        val generation = categoriesState.generation + 1L
        categoriesState = categoriesState.copy(
            lifecycle = CollectorLifecycle.PENDING,
            currentGenEmitted = false,
            error = null,
            generation = generation,
            job = null
        )
        val job = viewModelScope.launch {
            var failedOrCancelled = false
            observeAllCategoriesUseCase()
                .catch { failure ->
                    if (failure is CancellationException) {
                        failedOrCancelled = true
                        throw failure
                    }
                    failedOrCancelled = true
                    if (categoriesState.generation != generation) return@catch
                    categoriesState = categoriesState.copy(
                        lifecycle = CollectorLifecycle.FAILED,
                        currentGenEmitted = false,
                        error = AccountLedgerObservationError.Unexpected
                    )
                    rebuildUiState()
                }
                .collect { categories ->
                    if (categoriesState.generation != generation) return@collect
                    categoriesState = categoriesState.copy(
                        rawValue = categories,
                        lifecycle = CollectorLifecycle.READY,
                        everObserved = true,
                        currentGenEmitted = true,
                        error = null
                    )
                    rebuildUiState()
                }
            if (!failedOrCancelled && categoriesState.generation == generation) {
                categoriesState = categoriesState.copy(lifecycle = CollectorLifecycle.COMPLETED)
                rebuildUiState()
            }
        }
        if (categoriesState.generation == generation) {
            categoriesState = categoriesState.copy(job = job)
        }
    }

    private fun allRequiredStreamsReady(): Boolean =
        accountsState.isReady && transactionsState.isReady && openingBalancesState.isReady

    private fun rebuildUiState() {
        val validated = lastValidatedSnapshot
        val displayAccounts = when {
            accountsState.isReady -> accountsState.rawValue
            validated != null -> validated.accounts
            else -> emptyList()
        }
        val account = if (accountId.isBlank()) {
            null
        } else {
            displayAccounts.firstOrNull { it.id == accountId }
        }
        val isAccountMissing = accountId.isBlank() ||
            (accountsState.isReady && accountsState.everObserved && account == null)

        val accountsLoading = !accountsState.everObserved &&
            accountsState.lifecycle == CollectorLifecycle.PENDING
        val transactionsLoading = transactionsState.lifecycle == CollectorLifecycle.PENDING

        if (account == null) {
            mappingError = null
            calculationError = null
            hasPendingValidationError = false
            val isLoading = !isAccountMissing && (
                accountsLoading ||
                    (transactionsLoading && accountsState.lifecycle != CollectorLifecycle.COMPLETED)
                )
            _uiState.update { current ->
                current.copy(
                    accountId = accountId,
                    accountName = null,
                    accountType = null,
                    currency = null,
                    isArchived = false,
                    isAccountMissing = isAccountMissing,
                    currentBalanceDisplay = null,
                    currentBalance = null,
                    openingBalanceSummary = null,
                    entries = if (isAccountMissing) emptyList() else current.entries,
                    filter = currentFilter,
                    isLoading = isLoading,
                    hasObservedAccounts = accountsState.everObserved,
                    hasObservedTransactions = transactionsObserved,
                    hasObservedOpeningBalances = openingBalancesState.everObserved,
                    hasObservedCategories = categoriesState.everObserved,
                    observationError = transactionsState.error,
                    accountsObservationError = accountsState.error,
                    openingBalancesObservationError = openingBalancesState.error,
                    categoriesObservationError = categoriesState.error
                )
            }
            return
        }

        val categoriesById = categoriesState.rawValue.associateBy(Category::id)
        val committedEntries: List<AccountLedgerEntryUiModel>?
        val committedBalanceDisplay: String?
        val committedBalance: MoneyUiModel?
        val committedOpeningBalanceSummary: AccountOpeningBalanceSummaryUiModel?

        if (allRequiredStreamsReady()) {
            val candidateAccounts = accountsState.rawValue
            val candidateTransactions = transactionsState.rawValue
            val candidateOpeningBalances = openingBalancesState.rawValue
            val candidateOpeningBalance = candidateOpeningBalances.firstOrNull { it.accountId == account.id }

            var candidateMappingError: AccountLedgerObservationError? = null
            val candidateEntries = try {
                AccountLedgerMapper.map(
                    account = account,
                    transactions = candidateTransactions,
                    openingBalance = candidateOpeningBalance,
                    accountsById = candidateAccounts.associateBy(Account::id),
                    categoriesById = categoriesById,
                    filter = currentFilter,
                    categoriesObserved = categoriesState.everObserved
                )
            } catch (_: InconsistentTransferFeeException) {
                candidateMappingError = AccountLedgerObservationError.InconsistentTransferFee
                null
            }

            var candidateCalculationError: AccountLedgerObservationError? = null
            val candidateBalanceMoney = if (candidateMappingError == null) {
                try {
                    val snapshot = calculateAccountBalancesUseCase(
                        accounts = candidateAccounts,
                        transactions = candidateTransactions,
                        openingBalances = candidateOpeningBalances
                    )
                    snapshot.balancesByAccountId[account.id]
                        ?.takeIf { it.currency == account.currency }
                } catch (_: InconsistentTransferFeeException) {
                    candidateCalculationError = AccountLedgerObservationError.InconsistentTransferFee
                    null
                } catch (_: FinancialCalculationException) {
                    candidateCalculationError = AccountLedgerObservationError.CalculationFailed
                    null
                }
            } else {
                null
            }
            val candidateBalanceDisplay = candidateBalanceMoney?.let(MoneyFormatter::format)

            val validationFailed = candidateMappingError != null || candidateCalculationError != null
            mappingError = candidateMappingError
            calculationError = candidateCalculationError
            hasPendingValidationError = validationFailed

            if (validationFailed) {
                committedEntries = null
                committedBalanceDisplay = null
                committedBalance = null
                committedOpeningBalanceSummary = null
            } else {
                transactionsObserved = true
                lastValidatedSnapshot = ValidatedLedgerSnapshot(
                    accounts = candidateAccounts,
                    transactions = candidateTransactions,
                    openingBalances = candidateOpeningBalances
                )
                committedEntries = candidateEntries
                committedBalanceDisplay = candidateBalanceDisplay
                committedBalance = candidateBalanceMoney?.toMoneyUiModel()
                committedOpeningBalanceSummary = candidateOpeningBalance?.let(
                    AccountLedgerMapper::mapOpeningBalanceSummary
                )
            }
        } else if (validated != null) {
            // One or more required streams is pending/failed/empty-completed after an earlier valid
            // snapshot: render only the last fully validated snapshot without verifying balance.
            mappingError = null
            calculationError = null
            hasPendingValidationError = false
            committedEntries = AccountLedgerMapper.map(
                account = account,
                transactions = validated.transactions,
                openingBalance = validated.openingBalances.firstOrNull { it.accountId == account.id },
                accountsById = validated.accounts.associateBy(Account::id),
                categoriesById = categoriesById,
                filter = currentFilter,
                categoriesObserved = categoriesState.everObserved
            )
            committedBalanceDisplay = null
            committedBalance = null
            committedOpeningBalanceSummary = null
        } else if (accountsState.isReady && transactionsState.isReady) {
            // Initial partial observation before opening balances supply a complete candidate:
            // validate transaction invariants against empty opening balances and never publish an
            // unvalidated OpeningBalanceEntry, openingBalanceSummary, or lastValidatedSnapshot.
            val candidateAccounts = accountsState.rawValue
            val candidateTransactions = transactionsState.rawValue

            var candidateMappingError: AccountLedgerObservationError? = null
            val candidateEntries = try {
                AccountLedgerMapper.map(
                    account = account,
                    transactions = candidateTransactions,
                    openingBalance = null,
                    accountsById = candidateAccounts.associateBy(Account::id),
                    categoriesById = categoriesById,
                    filter = currentFilter,
                    categoriesObserved = categoriesState.everObserved
                )
            } catch (_: InconsistentTransferFeeException) {
                candidateMappingError = AccountLedgerObservationError.InconsistentTransferFee
                null
            }

            var candidateCalculationError: AccountLedgerObservationError? = null
            if (candidateMappingError == null) {
                try {
                    calculateAccountBalancesUseCase(
                        accounts = candidateAccounts,
                        transactions = candidateTransactions,
                        openingBalances = emptyList()
                    )
                } catch (_: InconsistentTransferFeeException) {
                    candidateCalculationError = AccountLedgerObservationError.InconsistentTransferFee
                } catch (_: FinancialCalculationException) {
                    candidateCalculationError = AccountLedgerObservationError.CalculationFailed
                }
            }

            val validationFailed = candidateMappingError != null || candidateCalculationError != null
            mappingError = candidateMappingError
            calculationError = candidateCalculationError
            hasPendingValidationError = validationFailed

            if (validationFailed) {
                committedEntries = null
            } else {
                transactionsObserved = true
                committedEntries = candidateEntries
            }
            committedBalanceDisplay = null
            committedBalance = null
            committedOpeningBalanceSummary = null
        } else {
            mappingError = null
            calculationError = null
            hasPendingValidationError = false
            committedEntries = null
            committedBalanceDisplay = null
            committedBalance = null
            committedOpeningBalanceSummary = null
        }

        val isLoading = accountsLoading || transactionsLoading

        _uiState.update { current ->
            current.copy(
                accountId = account.id,
                accountName = account.name,
                accountType = account.type,
                currency = account.currency,
                isArchived = account.archivedAt != null,
                isAccountMissing = false,
                currentBalanceDisplay = committedBalanceDisplay,
                currentBalance = committedBalance,
                openingBalanceSummary = committedOpeningBalanceSummary,
                entries = committedEntries ?: current.entries,
                filter = currentFilter,
                isLoading = isLoading,
                hasObservedAccounts = accountsState.everObserved,
                hasObservedTransactions = transactionsObserved,
                hasObservedOpeningBalances = openingBalancesState.everObserved,
                hasObservedCategories = categoriesState.everObserved,
                observationError = transactionsState.error ?: mappingError ?: calculationError,
                accountsObservationError = accountsState.error,
                openingBalancesObservationError = openingBalancesState.error,
                categoriesObservationError = categoriesState.error
            )
        }
    }

    private fun runVoid(
        onSuccess: () -> Unit,
        action: suspend () -> Unit
    ) {
        val accepted = synchronized(mutationLock) {
            if (_uiState.value.activeOperation != null) {
                false
            } else {
                _uiState.update {
                    it.copy(activeOperation = TransactionOperation.VOID, mutationError = null)
                }
                true
            }
        }
        if (!accepted) return

        var lockHandedOff = false
        try {
            val mutationJob = viewModelScope.launch {
                try {
                    action()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (failure: Exception) {
                    _uiState.update { it.copy(mutationError = failure.toMutationError()) }
                    return@launch
                }

                // Keep callbacks outside the repository failure handler. A UI callback failure is
                // not a transaction mutation failure.
                onSuccess()
            }
            mutationJob.invokeOnCompletion {
                releaseVoidLock()
            }
            lockHandedOff = true
        } finally {
            if (!lockHandedOff) {
                releaseVoidLock()
            }
        }
    }

    private fun releaseVoidLock() {
        synchronized(mutationLock) {
            if (_uiState.value.activeOperation == TransactionOperation.VOID) {
                _uiState.update { it.copy(activeOperation = null) }
            }
        }
    }

    private fun Exception.toMutationError(): TransactionsMutationError = when (this) {
        is TransactionNotFoundException -> TransactionsMutationError.TransactionNotFound
        is TransactionAlreadyVoidedException -> TransactionsMutationError.TransactionAlreadyVoided
        is InvalidVoidTimestampException -> TransactionsMutationError.InvalidVoidTimestamp
        else -> TransactionsMutationError.Unexpected
    }

    private enum class CollectorLifecycle {
        PENDING,
        READY,
        COMPLETED,
        FAILED
    }

    private data class StreamState<T>(
        val rawValue: T,
        val lifecycle: CollectorLifecycle = CollectorLifecycle.PENDING,
        val everObserved: Boolean = false,
        val currentGenEmitted: Boolean = false,
        val error: AccountLedgerObservationError? = null,
        val job: Job? = null,
        val generation: Long = 0L
    ) {
        val isReady: Boolean
            get() = (lifecycle == CollectorLifecycle.READY || lifecycle == CollectorLifecycle.COMPLETED) &&
                currentGenEmitted

        val needsRestartOnRetry: Boolean
            get() = lifecycle == CollectorLifecycle.FAILED ||
                error != null ||
                (lifecycle == CollectorLifecycle.COMPLETED && !currentGenEmitted) ||
                (lifecycle == CollectorLifecycle.PENDING && job?.isActive == false) ||
                (lifecycle == CollectorLifecycle.READY && job?.isActive != true)
    }

    private data class ValidatedLedgerSnapshot(
        val accounts: List<Account>,
        val transactions: List<Transaction>,
        val openingBalances: List<OpeningBalance>
    )

    companion object {
        const val ACCOUNT_ID_ARG = "accountId"
    }
}
