package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import com.ward.expensetracker.feature.transactions.presentation.model.TransactionUiModel

data class TransactionsUiState(
    val transactions: List<TransactionUiModel> = emptyList(),
    val selectedAccountId: String? = null,
    val isLoading: Boolean = true,
    val hasObservedTransactions: Boolean = false,
    val activeOperation: TransactionOperation? = null,
    val observationError: TransactionsObservationError? = null,
    val mutationError: TransactionsMutationError? = null
)

enum class TransactionOperation {
    VOID
}

sealed interface TransactionsObservationError {
    data object Unexpected : TransactionsObservationError
}

sealed interface TransactionsMutationError {
    data object TransactionNotFound : TransactionsMutationError
    data object TransactionAlreadyVoided : TransactionsMutationError
    data object InvalidVoidTimestamp : TransactionsMutationError
    data object Unexpected : TransactionsMutationError
}
