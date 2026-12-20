package com.ward.expensetracker.feature.accounts.presentation.model

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType

data class AccountUiModel(
    val id: String,
    val name: String,
    val type: AccountType,
    val currencyCode: String
)

internal fun Account.toUiModel() = AccountUiModel(
    id = id,
    name = name,
    type = type,
    currencyCode = currency.code
)
