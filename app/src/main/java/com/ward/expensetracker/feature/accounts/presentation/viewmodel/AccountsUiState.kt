package com.ward.expensetracker.feature.accounts.presentation.viewmodel

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel

data class AccountsUiState(
    val filter: AccountsFilter = AccountsFilter.ACTIVE,
    val accounts: List<AccountUiModel> = emptyList(),
    val defaultCurrency: Currency = Currency.EGP,
    val isLoading: Boolean = true,
    val hasObservedAccounts: Boolean = false,
    val hasObservedBalances: Boolean = false,
    val hasObservedOpeningBalances: Boolean = false,
    val activeOperation: AccountOperation? = null,
    val observationError: AccountsObservationError? = null,
    val balancesObservationError: AccountsObservationError? = null,
    val openingBalancesObservationError: AccountsObservationError? = null,
    val mutationError: AccountsMutationError? = null,
    val openingBalanceMutationError: OpeningBalanceMutationError? = null
)

enum class AccountsFilter {
    ACTIVE,
    ARCHIVED
}

enum class AccountOperation {
    CREATE,
    UPDATE_NAME,
    ARCHIVE,
    RESTORE,
    CREATE_OPENING_BALANCE
}

sealed interface AccountsObservationError {
    data object Unexpected : AccountsObservationError
}

sealed interface AccountsMutationError {
    data object DuplicateAccount : AccountsMutationError
    data object AccountNotFound : AccountsMutationError
    data object AccountAlreadyArchived : AccountsMutationError
    data object AccountNotArchived : AccountsMutationError
    data object Unexpected : AccountsMutationError
}

sealed interface OpeningBalanceMutationError {
    data object BlankAmount : OpeningBalanceMutationError
    data object InvalidDecimal : OpeningBalanceMutationError
    data object AmountRoundsToZero : OpeningBalanceMutationError
    data object AmountOverflow : OpeningBalanceMutationError
    data object DuplicateOpeningBalance : OpeningBalanceMutationError
    data object DuplicateOpeningBalanceForAccount : OpeningBalanceMutationError
    data object AccountNotFound : OpeningBalanceMutationError
    data object AccountArchived : OpeningBalanceMutationError
    data object CurrencyMismatch : OpeningBalanceMutationError
    data object Unexpected : OpeningBalanceMutationError
}
