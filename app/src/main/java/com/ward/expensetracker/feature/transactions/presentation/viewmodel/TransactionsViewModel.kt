package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.feature.transactions.domain.repository.InvalidVoidTimestampException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionAlreadyVoidedException
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionNotFoundException
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveAllTransactionsUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.ObserveTransactionsForAccountUseCase
import com.ward.expensetracker.feature.transactions.domain.usecase.VoidTransactionUseCase
import com.ward.expensetracker.feature.transactions.presentation.model.toUiModel
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TransactionsViewModel @Inject constructor(
    private val observeAllTransactionsUseCase: ObserveAllTransactionsUseCase,
    private val observeTransactionsForAccountUseCase: ObserveTransactionsForAccountUseCase,
    private val voidTransactionUseCase: VoidTransactionUseCase
) : ViewModel() {
    private val mutationLock = Any()
    private val selectedAccountId = MutableStateFlow<String?>(null)
    private val _uiState = MutableStateFlow(TransactionsUiState())
    val uiState: StateFlow<TransactionsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            selectedAccountId
                .flatMapLatest { accountId ->
                    val transactions = if (accountId == null) {
                        observeAllTransactionsUseCase()
                    } else {
                        observeTransactionsForAccountUseCase(accountId)
                    }
                    transactions
                        .onStart {
                            _uiState.update {
                                it.copy(
                                    selectedAccountId = accountId,
                                    isLoading = true,
                                    observationError = null
                                )
                            }
                        }
                        .onEach { items ->
                            _uiState.update {
                                it.copy(
                                    transactions = items.map(Transaction::toUiModel),
                                    selectedAccountId = accountId,
                                    isLoading = false,
                                    hasObservedTransactions = true,
                                    observationError = null
                                )
                            }
                        }
                        .catch { failure ->
                            if (failure is CancellationException) throw failure
                            _uiState.update {
                                it.copy(
                                    selectedAccountId = accountId,
                                    isLoading = false,
                                    observationError = TransactionsObservationError.Unexpected
                                )
                            }
                        }
                }
                .collect { }
        }
    }

    fun setAccountFilter(accountId: String?) {
        if (selectedAccountId.value == accountId) return
        _uiState.update {
            it.copy(
                selectedAccountId = accountId,
                isLoading = true,
                observationError = null
            )
        }
        selectedAccountId.value = accountId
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
        _uiState.update { it.copy(observationError = null) }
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
            synchronized(mutationLock) {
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
