package com.ward.expensetracker.feature.accounts.data.local

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * Room representation of an immutable opening balance entry. Instant values are stored as epoch
 * milliseconds; mapping to/from this entity truncates sub-millisecond precision.
 */
@Entity(
    tableName = "opening_balances",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["accountId"], unique = true)
    ]
)
data class OpeningBalanceEntity(
    @PrimaryKey
    val id: String,
    val accountId: String,
    val amountMinorUnits: Long,
    val amountCurrencyCode: String,
    val effectiveAtUtc: Long,
    val createdAtUtc: Long
)
