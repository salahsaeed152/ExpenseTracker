package com.ward.expensetracker.domain.model

import java.time.Instant

/** Account currency is fixed after creation. Balances are derived from ledger entries. */
data class Account(
    val id: String,
    val name: String,
    val type: AccountType,
    val currency: Currency,
    val createdAt: Instant,
    val updatedAt: Instant,
    val archivedAt: Instant? = null
) {
    init {
        require(id.isNotBlank()) { "Account ID must not be blank" }
        require(name.isNotBlank()) { "Account name must not be blank" }
        require(!updatedAt.isBefore(createdAt)) { "Account updatedAt must not precede createdAt" }
        require(archivedAt == null || !archivedAt.isBefore(createdAt)) {
            "Account archivedAt must not precede createdAt"
        }
        require(archivedAt == null || !archivedAt.isBefore(updatedAt)) {
            "Account archivedAt must not precede updatedAt"
        }
    }
}
