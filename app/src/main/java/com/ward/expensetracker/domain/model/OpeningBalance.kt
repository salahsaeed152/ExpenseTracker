package com.ward.expensetracker.domain.model

import java.time.Instant

/**
 * Immutable ledger entry; negative opening balances are supported.
 * Only one opening balance is allowed per account; enforce uniqueness in persistence.
 */
data class OpeningBalance(
    val id: String,
    val accountId: String,
    val amount: Money,
    val effectiveAt: Instant,
    val createdAt: Instant
) {
    init {
        require(id.isNotBlank()) { "Opening balance ID must not be blank" }
        require(accountId.isNotBlank()) { "Account ID must not be blank" }
    }
}
