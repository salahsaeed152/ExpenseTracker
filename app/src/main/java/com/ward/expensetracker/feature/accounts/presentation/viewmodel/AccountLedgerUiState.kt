package com.ward.expensetracker.feature.accounts.presentation.viewmodel

import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerEntryUiModel
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerFilter
import com.ward.expensetracker.feature.accounts.presentation.model.AccountOpeningBalanceSummaryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionOperation
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsMutationError

data class AccountLedgerUiState(
    val accountId: String = "",
    val accountName: String? = null,
    val accountType: AccountType? = null,
    val currency: Currency? = null,
    val isArchived: Boolean = false,
    val isAccountMissing: Boolean = false,
    val currentBalanceDisplay: String? = null,
    val openingBalanceSummary: AccountOpeningBalanceSummaryUiModel? = null,
    val entries: List<AccountLedgerEntryUiModel> = emptyList(),
    val filter: AccountLedgerFilter = AccountLedgerFilter(),
    val isLoading: Boolean = true,
    val hasObservedAccounts: Boolean = false,
    val hasObservedTransactions: Boolean = false,
    val hasObservedOpeningBalances: Boolean = false,
    val hasObservedCategories: Boolean = false,
    val activeOperation: TransactionOperation? = null,
    val observationError: AccountLedgerObservationError? = null,
    val accountsObservationError: AccountLedgerObservationError? = null,
    val openingBalancesObservationError: AccountLedgerObservationError? = null,
    val categoriesObservationError: AccountLedgerObservationError? = null,
    val mutationError: TransactionsMutationError? = null,
    val currentBalance: MoneyUiModel? = null
)

sealed interface AccountLedgerObservationError {
    data object Unexpected : AccountLedgerObservationError
    data object InconsistentTransferFee : AccountLedgerObservationError
    data object CalculationFailed : AccountLedgerObservationError
}
