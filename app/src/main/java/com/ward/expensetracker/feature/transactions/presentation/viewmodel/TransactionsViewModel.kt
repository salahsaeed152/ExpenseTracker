package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.feature.accounts.domain.usecase.ObserveAllAccountsUseCase
import com.ward.expensetracker.feature.categories.domain.usecase.ObserveAllCategoriesUseCase
import com.ward.expensetracker.feature.transactions.domain.repository.InvalidVoidTimestampException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionAlreadyVoidedException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionNotFoundException
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveTransactionsForAccountUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.VoidTransactionUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryFilter
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryMapper
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryTypeFilter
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
class TransactionsViewModel @Inject constructor(
    private val observeAllTransactionsUseCase: ObserveAllTransactionsUseCase,
    @Suppress("unused")
    private val observeTransactionsForAccountUseCase: ObserveTransactionsForAccountUseCase,
    private val observeAllAccountsUseCase: ObserveAllAccountsUseCase,
    private val observeAllCategoriesUseCase: ObserveAllCategoriesUseCase,
    private val voidTransactionUseCase: VoidTransactionUseCase
) : ViewModel() {
    private val mutationLock = Any()
    private val _uiState = MutableStateFlow(TransactionsUiState())
    val uiState: StateFlow<TransactionsUiState> = _uiState.asStateFlow()

    private var observedTransactions: List<Transaction> = emptyList()
    private var allAccounts: List<Account> = emptyList()
    private var allCategories: List<Category> = emptyList()
    private var currentFilter = TransactionHistoryFilter()

    private var transactionsLoading = true
    private var transactionsObserved = false
    private var transactionsPendingObservationSuccess = false
    private var accountsObserved = false
    private var categoriesObserved = false

    private var transactionsError: TransactionsObservationError? = null
    private var mappingError: TransactionsObservationError? = null
    private var accountsError: TransactionsObservationError? = null
    private var categoriesError: TransactionsObservationError? = null

    private var transactionsJob: Job? = null
    private var accountsJob: Job? = null
    private var categoriesJob: Job? = null

    init {
        startTransactionsObservation()
        startAccountsObservation()
        startCategoriesObservation()
    }

    fun setTypeFilter(type: TransactionHistoryTypeFilter) {
        if (currentFilter.type == type) return
        currentFilter = currentFilter.copy(type = type)
        rebuildUiState()
    }

    fun setAccountFilter(accountId: String?) {
        if (currentFilter.accountId == accountId) return
        currentFilter = currentFilter.copy(accountId = accountId)
        rebuildUiState()
    }

    fun setShowVoided(showVoided: Boolean) {
        if (currentFilter.showVoided == showVoided) return
        currentFilter = currentFilter.copy(showVoided = showVoided)
        rebuildUiState()
    }

    fun clearFilters() {
        val defaultFilter = TransactionHistoryFilter()
        if (currentFilter == defaultFilter) return
        currentFilter = defaultFilter
        rebuildUiState()
    }

    fun retry() {
        var changed = false
        if (transactionsError != null || transactionsJob?.isActive != true) {
            startTransactionsObservation()
            changed = true
        } else if (mappingError != null) {
            changed = true
        }
        if (accountsError != null || accountsJob?.isActive != true) {
            startAccountsObservation()
            changed = true
        }
        if (categoriesError != null || categoriesJob?.isActive != true) {
            startCategoriesObservation()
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
        transactionsError = null
        mappingError = null
        _uiState.update { it.copy(observationError = null) }
    }

    fun clearAccountsObservationError() {
        accountsError = null
        _uiState.update { it.copy(accountsObservationError = null) }
    }

    fun clearCategoriesObservationError() {
        categoriesError = null
        _uiState.update { it.copy(categoriesObservationError = null) }
    }

    private fun startTransactionsObservation() {
        transactionsJob?.cancel()
        transactionsLoading = true
        transactionsError = null
        mappingError = null
        transactionsJob = viewModelScope.launch {
            observeAllTransactionsUseCase()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    transactionsLoading = false
                    transactionsError = TransactionsObservationError.Unexpected
                    rebuildUiState()
                }
                .collect { items ->
                    observedTransactions = items
                    transactionsLoading = false
                    transactionsPendingObservationSuccess = true
                    transactionsError = null
                    rebuildUiState()
                }
        }
    }

    private fun startAccountsObservation() {
        accountsJob?.cancel()
        accountsError = null
        accountsJob = viewModelScope.launch {
            observeAllAccountsUseCase()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    accountsError = TransactionsObservationError.Unexpected
                    rebuildUiState()
                }
                .collect { accounts ->
                    allAccounts = accounts
                    accountsObserved = true
                    accountsError = null
                    rebuildUiState()
                }
        }
    }

    private fun startCategoriesObservation() {
        categoriesJob?.cancel()
        categoriesError = null
        categoriesJob = viewModelScope.launch {
            observeAllCategoriesUseCase()
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    categoriesError = TransactionsObservationError.Unexpected
                    rebuildUiState()
                }
                .collect { categories ->
                    allCategories = categories
                    categoriesObserved = true
                    categoriesError = null
                    rebuildUiState()
                }
        }
    }

    private fun rebuildUiState() {
        val accountsById = allAccounts.associateBy(Account::id)
        val categoriesById = allCategories.associateBy(Category::id)
        val accountOptions = allAccounts.map { account ->
            TransactionAccountFilterOption(
                id = account.id,
                name = account.name,
                currency = account.currency,
                isArchived = account.archivedAt != null
            )
        }

        val mappedTransactions = try {
            TransactionHistoryMapper.map(
                transactions = observedTransactions,
                accountsById = accountsById,
                categoriesById = categoriesById,
                filter = currentFilter,
                perspectiveAccountId = null,
                categoriesObserved = categoriesObserved
            ).also {
                mappingError = null
                if (transactionsPendingObservationSuccess) {
                    transactionsObserved = true
                    transactionsPendingObservationSuccess = false
                }
            }
        } catch (_: InconsistentTransferFeeException) {
            mappingError = TransactionsObservationError.InconsistentTransferFee
            transactionsPendingObservationSuccess = false
            null
        }

        _uiState.update { current ->
            current.copy(
                transactions = mappedTransactions ?: current.transactions,
                accountFilterOptions = accountOptions,
                filter = currentFilter,
                isLoading = transactionsLoading,
                hasObservedTransactions = transactionsObserved,
                hasObservedAccounts = accountsObserved,
                hasObservedCategories = categoriesObserved,
                observationError = transactionsError ?: mappingError,
                accountsObservationError = accountsError,
                categoriesObservationError = categoriesError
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
}
