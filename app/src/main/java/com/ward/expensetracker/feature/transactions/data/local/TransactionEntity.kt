package com.ward.expensetracker.feature.transactions.data.local

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity

/** Room row for the three posted transaction variants. Unused subtype columns must be null. */
@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceAccountId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["destinationAccountId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transferFeeForId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["occurredAtUtc"]),
        Index(value = ["sourceAccountId", "occurredAtUtc"]),
        Index(value = ["destinationAccountId", "occurredAtUtc"]),
        Index(value = ["categoryId", "occurredAtUtc"]),
        Index(value = ["transferFeeForId"], unique = true)
    ]
)
data class TransactionEntity(
    @PrimaryKey
    val id: String,
    val transactionType: String,
    val occurredAtUtc: Long,
    val createdAtUtc: Long,
    val note: String?,
    val voidedAtUtc: Long?,
    val sourceAccountId: String?,
    val destinationAccountId: String?,
    val amountMinorUnits: Long?,
    val amountCurrencyCode: String?,
    val categoryId: String?,
    val reportingCurrencyCode: String?,
    val reportingEgpPerUnit: String?,
    val reportingRecordedAtUtc: Long?,
    val sentAmountMinorUnits: Long?,
    val sentCurrencyCode: String?,
    val receivedAmountMinorUnits: Long?,
    val receivedCurrencyCode: String?,
    val transferRateFromCurrencyCode: String?,
    val transferRateToCurrencyCode: String?,
    val transferRateToPerFrom: String?,
    val transferRateAppliedAtUtc: Long?,
    val transferFeeForId: String?
)
