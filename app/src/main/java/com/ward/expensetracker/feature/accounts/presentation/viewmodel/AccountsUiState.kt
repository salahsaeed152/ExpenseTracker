package com.ward.expensetracker.feature.accounts.presentation.viewmodel

import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel

data class AccountsUiState(
    val accounts: List<AccountUiModel> = emptyList(),
    val isLoading: Boolean = true,
    val hasObservedAccounts: Boolean = false,
    val activeOperation: AccountOperation? = null,
    val observationError: AccountsObservationError? = null,
    val mutationError: AccountsMutationError? = null
)

enum class AccountOperation {
    CREATE,
    UPDATE_NAME,
    ARCHIVE
}

sealed interface AccountsObservationError {
    data object Unexpected : AccountsObservationError
}

sealed interface AccountsMutationError {
    data object DuplicateAccount : AccountsMutationError
    data object AccountNotFound : AccountsMutationError
    data object AccountAlreadyArchived : AccountsMutationError
    data object Unexpected : AccountsMutationError
}
