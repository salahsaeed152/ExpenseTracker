package com.ward.expensetracker.feature.accounts.data.local

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import java.time.Instant

fun Account.toEntity(): AccountEntity = AccountEntity(
    id = id,
    name = name,
    accountType = type.toStorageValue(),
    currencyCode = currency.code,
    createdAtUtc = createdAt.toEpochMilli(),
    updatedAtUtc = updatedAt.toEpochMilli(),
    archivedAtUtc = archivedAt?.toEpochMilli()
)

fun AccountEntity.toDomain(): Account = Account(
    id = id,
    name = name,
    type = accountType.toAccountType(),
    currency = currencyCode.toCurrency(),
    createdAt = Instant.ofEpochMilli(createdAtUtc),
    updatedAt = Instant.ofEpochMilli(updatedAtUtc),
    archivedAt = archivedAtUtc?.let(Instant::ofEpochMilli)
)

private fun AccountType.toStorageValue(): String = when (this) {
    AccountType.CASH -> "CASH"
    AccountType.BANK -> "BANK"
    AccountType.WALLET -> "WALLET"
}

private fun String.toAccountType(): AccountType = when (this) {
    "CASH" -> AccountType.CASH
    "BANK" -> AccountType.BANK
    "WALLET" -> AccountType.WALLET
    else -> error("Unknown persisted account type: '$this'")
}

private fun String.toCurrency(): Currency = when (this) {
    "EGP" -> Currency.EGP
    "SAR" -> Currency.SAR
    "USD" -> Currency.USD
    else -> error("Unknown persisted currency code: '$this'")
}
