package com.ward.expensetracker.domain.model

import java.time.Instant

/** Append-only correction. Positive amounts increase the balance; negative amounts decrease it. */
data class BalanceAdjustment(
    val id: String,
    val accountId: String,
    val amount: Money,
    val effectiveAt: Instant,
    val createdAt: Instant,
    val reason: String
) {
    init {
        require(id.isNotBlank()) { "Adjustment ID must not be blank" }
        require(accountId.isNotBlank()) { "Account ID must not be blank" }
        require(amount.minorUnits != 0L) { "Balance adjustment amount must not be zero" }
        require(reason.isNotBlank()) { "Adjustment reason must not be blank" }
    }
}
