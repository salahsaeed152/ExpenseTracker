package com.ward.expensetracker.feature.transactions.presentation.viewmodel

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryFilter
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionHistoryItemUiModel

data class TransactionsUiState(
    val transactions: List<TransactionHistoryItemUiModel> = emptyList(),
    val accountFilterOptions: List<TransactionAccountFilterOption> = emptyList(),
    val filter: TransactionHistoryFilter = TransactionHistoryFilter(),
    val isLoading: Boolean = true,
    val hasObservedTransactions: Boolean = false,
    val hasObservedAccounts: Boolean = false,
    val hasObservedCategories: Boolean = false,
    val activeOperation: TransactionOperation? = null,
    val observationError: TransactionsObservationError? = null,
    val accountsObservationError: TransactionsObservationError? = null,
    val categoriesObservationError: TransactionsObservationError? = null,
    val mutationError: TransactionsMutationError? = null
) {
    val selectedAccountId: String?
        get() = filter.accountId
}

data class TransactionAccountFilterOption(
    val id: String,
    val name: String,
    val currency: Currency,
    val isArchived: Boolean
)

enum class TransactionOperation {
    VOID
}

sealed interface TransactionsObservationError {
    data object Unexpected : TransactionsObservationError
    data object InconsistentTransferFee : TransactionsObservationError
}

sealed interface TransactionsMutationError {
    data object TransactionNotFound : TransactionsMutationError
    data object TransactionAlreadyVoided : TransactionsMutationError
    data object InvalidVoidTimestamp : TransactionsMutationError
    data object Unexpected : TransactionsMutationError
}
