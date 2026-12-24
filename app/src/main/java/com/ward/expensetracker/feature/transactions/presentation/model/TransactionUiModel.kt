package com.ward.expensetracker.feature.transactions.presentation.model

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import java.math.BigDecimal
import java.time.Instant

sealed interface TransactionUiModel {
    val id: String
    val occurredAt: Instant
    val note: String?
    val isVoided: Boolean

    data class Income(
        override val id: String,
        override val occurredAt: Instant,
        override val note: String?,
        override val isVoided: Boolean,
        val destinationAccountId: String,
        val amount: MoneyUiModel,
        val categoryId: String?,
        val reportingRate: ReportingRateUiModel
    ) : TransactionUiModel

    data class Expense(
        override val id: String,
        override val occurredAt: Instant,
        override val note: String?,
        override val isVoided: Boolean,
        val sourceAccountId: String,
        val amount: MoneyUiModel,
        val categoryId: String,
        val transferFeeForId: String?,
        val reportingRate: ReportingRateUiModel
    ) : TransactionUiModel

    data class Transfer(
        override val id: String,
        override val occurredAt: Instant,
        override val note: String?,
        override val isVoided: Boolean,
        val sourceAccountId: String,
        val destinationAccountId: String,
        val sentAmount: MoneyUiModel,
        val receivedAmount: MoneyUiModel,
        val appliedRate: TransferRateUiModel?
    ) : TransactionUiModel
}

data class MoneyUiModel(
    val minorUnits: Long,
    val currency: Currency
)

data class ReportingRateUiModel(
    val currency: Currency,
    val egpPerUnit: BigDecimal,
    val recordedAt: Instant
)

data class TransferRateUiModel(
    val fromCurrency: Currency,
    val toCurrency: Currency,
    val toPerFrom: BigDecimal,
    val appliedAt: Instant
)

internal fun Transaction.toUiModel(): TransactionUiModel = when (this) {
    is IncomeTransaction -> TransactionUiModel.Income(
        id = id,
        occurredAt = occurredAt,
        note = note,
        isVoided = voidedAt != null,
        destinationAccountId = destinationAccountId,
        amount = amount.toUiModel(),
        categoryId = categoryId,
        reportingRate = reportingRate.toUiModel()
    )

    is ExpenseTransaction -> TransactionUiModel.Expense(
        id = id,
        occurredAt = occurredAt,
        note = note,
        isVoided = voidedAt != null,
        sourceAccountId = sourceAccountId,
        amount = amount.toUiModel(),
        categoryId = categoryId,
        transferFeeForId = transferFeeForId,
        reportingRate = reportingRate.toUiModel()
    )

    is TransferTransaction -> TransactionUiModel.Transfer(
        id = id,
        occurredAt = occurredAt,
        note = note,
        isVoided = voidedAt != null,
        sourceAccountId = sourceAccountId,
        destinationAccountId = destinationAccountId,
        sentAmount = sentAmount.toUiModel(),
        receivedAmount = receivedAmount.toUiModel(),
        appliedRate = appliedRate?.toUiModel()
    )
}

internal fun Money.toMoneyUiModel() = MoneyUiModel(minorUnits = minorUnits, currency = currency)

private fun Money.toUiModel() = toMoneyUiModel()

private fun ReportingRateSnapshot.toUiModel() = ReportingRateUiModel(
    currency = currency,
    egpPerUnit = egpPerUnit,
    recordedAt = recordedAt
)

private fun TransferRateSnapshot.toUiModel() = TransferRateUiModel(
    fromCurrency = fromCurrency,
    toCurrency = toCurrency,
    toPerFrom = toPerFrom,
    appliedAt = appliedAt
)
