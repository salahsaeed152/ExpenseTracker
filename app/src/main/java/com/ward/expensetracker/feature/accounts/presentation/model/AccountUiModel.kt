package com.ward.expensetracker.feature.accounts.presentation.model

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.feature.transactions.presentation.model.MoneyUiModel

data class AccountUiModel(
    val id: String,
    val name: String,
    val type: AccountType,
    val currencyCode: String,
    val currentBalanceDisplay: String? = null,
    val hasOpeningBalance: Boolean = false,
    val openingBalanceDisplay: String? = null,
    val currentBalance: MoneyUiModel? = null,
    val openingBalance: MoneyUiModel? = null
)

internal fun Account.toUiModel() = AccountUiModel(
    id = id,
    name = name,
    type = type,
    currencyCode = currency.code
)

internal fun Account.toUiModel(
    currentBalanceDisplay: String?,
    hasOpeningBalance: Boolean,
    openingBalanceDisplay: String?,
    currentBalance: MoneyUiModel? = null,
    openingBalance: MoneyUiModel? = null
) = AccountUiModel(
    id = id,
    name = name,
    type = type,
    currencyCode = currency.code,
    currentBalanceDisplay = currentBalanceDisplay,
    hasOpeningBalance = hasOpeningBalance,
    openingBalanceDisplay = openingBalanceDisplay,
    currentBalance = currentBalance,
    openingBalance = openingBalance
)
