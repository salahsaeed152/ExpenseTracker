package com.ward.expensetracker.feature.accounts.data.local

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import java.time.Instant

fun OpeningBalance.toEntity(): OpeningBalanceEntity = OpeningBalanceEntity(
    id = id,
    accountId = accountId,
    amountMinorUnits = amount.minorUnits,
    amountCurrencyCode = amount.currency.code,
    effectiveAtUtc = effectiveAt.toEpochMilli(),
    createdAtUtc = createdAt.toEpochMilli()
)

fun OpeningBalanceEntity.toDomain(): OpeningBalance = OpeningBalance(
    id = id,
    accountId = accountId,
    amount = Money(
        minorUnits = amountMinorUnits,
        currency = amountCurrencyCode.toCurrency()
    ),
    effectiveAt = Instant.ofEpochMilli(effectiveAtUtc),
    createdAt = Instant.ofEpochMilli(createdAtUtc)
)

private fun String.toCurrency(): Currency = when (this) {
    "EGP" -> Currency.EGP
    "SAR" -> Currency.SAR
    "USD" -> Currency.USD
    else -> error("Unknown persisted currency code: '$this'")
}
