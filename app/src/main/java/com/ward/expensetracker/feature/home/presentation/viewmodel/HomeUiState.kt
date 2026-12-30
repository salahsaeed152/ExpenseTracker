package com.ward.expensetracker.feature.home.presentation.viewmodel

import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import java.time.Instant

data class HomeUiState(
    val activeAccounts: List<AccountUiModel> = emptyList(),
    val currencyTotals: List<HomeCurrencyTotalUiModel> = emptyList(),
    val recentTransactions: List<HomeTransactionItemUiModel> = emptyList(),
    val isLoading: Boolean = true,
    val hasObservedAccounts: Boolean = false,
    val hasObservedTransactions: Boolean = false,
    val hasObservedBalances: Boolean = false,
    val observationError: HomeObservationError? = null,
    val categoryLookupUnavailable: Boolean = false,
    val balancesUnavailable: Boolean = false
) {
    val hasAnyContent: Boolean
        get() = hasObservedAccounts || hasObservedTransactions
}

data class HomeCurrencyTotalUiModel(
    val currencyCode: String,
    val totalDisplay: String,
    val total: MoneyUiModel? = null
)

enum class HomeTransactionType {
    INCOME,
    EXPENSE,
    TRANSFER
}

sealed interface HomeTransactionTitle {
    data class Resolved(val text: String) : HomeTransactionTitle
    data object IncomeDefault : HomeTransactionTitle
    data object ExpenseDefault : HomeTransactionTitle
    data object TransferDefault : HomeTransactionTitle
    data object TransferFee : HomeTransactionTitle
    data object UnavailableCategory : HomeTransactionTitle
}

sealed interface HomeTransactionAccountLabel {
    data class Single(val accountName: String) : HomeTransactionAccountLabel
    data class Transfer(
        val sourceAccountName: String,
        val destinationAccountName: String
    ) : HomeTransactionAccountLabel
}

data class HomeTransactionItemUiModel(
    val id: String,
    val type: HomeTransactionType,
    val title: HomeTransactionTitle,
    val accountLabel: HomeTransactionAccountLabel,
    val amountDisplay: String,
    val secondaryAmountDisplay: String? = null,
    val note: String?,
    val occurredAt: Instant,
    val categoryId: String? = null,
    val primaryMoney: MoneyUiModel? = null,
    val primaryPrefix: String = "",
    val secondaryMoney: MoneyUiModel? = null,
    val isCategoryArchived: Boolean = false
)

enum class HomeObservationError {
    ACCOUNTS,
    TRANSACTIONS,
    ALL
}
