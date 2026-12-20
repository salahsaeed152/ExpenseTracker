package com.ward.expensetracker.feature.accounts.data.local

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Room representation of an account. Instant values are stored as epoch milliseconds;
 * mapping to/from this entity truncates sub-millisecond precision.
 */
@Entity(
    tableName = "accounts",
    indices = [Index(value = ["archivedAtUtc"])]
)
data class AccountEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val accountType: String,
    val currencyCode: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val archivedAtUtc: Long?
)
