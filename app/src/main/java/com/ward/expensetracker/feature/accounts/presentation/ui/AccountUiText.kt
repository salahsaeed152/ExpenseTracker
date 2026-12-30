package com.ward.expensetracker.feature.accounts.presentation.ui

import androidx.annotation.StringRes
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.ltrIsolate as coreLtrIsolate
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsMutationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsObservationError

@StringRes
fun AccountType.labelRes(): Int = when (this) {
    AccountType.CASH -> R.string.account_type_cash
    AccountType.BANK -> R.string.account_type_bank
    AccountType.WALLET -> R.string.account_type_wallet
}

@StringRes
internal fun AccountsObservationError.messageRes(): Int = when (this) {
    AccountsObservationError.Unexpected -> R.string.accounts_error_load
}

@StringRes
internal fun AccountsMutationError.messageRes(
    @StringRes unexpectedRes: Int = R.string.accounts_error_mutation_unexpected
): Int = when (this) {
    AccountsMutationError.DuplicateAccount -> R.string.accounts_error_duplicate
    AccountsMutationError.AccountNotFound -> R.string.accounts_error_not_found
    AccountsMutationError.AccountAlreadyArchived -> R.string.accounts_error_already_archived
    AccountsMutationError.AccountNotArchived -> R.string.accounts_error_not_archived
    AccountsMutationError.Unexpected -> unexpectedRes
}

internal fun ltrIsolate(text: String): String = coreLtrIsolate(text)
