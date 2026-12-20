package com.ward.expensetracker.feature.transactions.data.local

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

private object TransactionTypeCode {
    const val INCOME = "INCOME"
    const val EXPENSE = "EXPENSE"
    const val TRANSFER = "TRANSFER"
}

fun Transaction.toEntity(): TransactionEntity = when (this) {
    is IncomeTransaction -> TransactionEntity(
        id = id,
        transactionType = TransactionTypeCode.INCOME,
        occurredAtUtc = occurredAt.toEpochMilli(),
        createdAtUtc = createdAt.toEpochMilli(),
        note = note,
        voidedAtUtc = voidedAt?.toEpochMilli(),
        sourceAccountId = null,
        destinationAccountId = destinationAccountId,
        amountMinorUnits = amount.minorUnits,
        amountCurrencyCode = amount.currency.code,
        categoryId = categoryId,
        reportingCurrencyCode = reportingRate.currency.code,
        reportingEgpPerUnit = reportingRate.egpPerUnit.toCanonicalString(),
        reportingRecordedAtUtc = reportingRate.recordedAt.toEpochMilli(),
        sentAmountMinorUnits = null,
        sentCurrencyCode = null,
        receivedAmountMinorUnits = null,
        receivedCurrencyCode = null,
        transferRateFromCurrencyCode = null,
        transferRateToCurrencyCode = null,
        transferRateToPerFrom = null,
        transferRateAppliedAtUtc = null,
        transferFeeForId = null
    )

    is ExpenseTransaction -> TransactionEntity(
        id = id,
        transactionType = TransactionTypeCode.EXPENSE,
        occurredAtUtc = occurredAt.toEpochMilli(),
        createdAtUtc = createdAt.toEpochMilli(),
        note = note,
        voidedAtUtc = voidedAt?.toEpochMilli(),
        sourceAccountId = sourceAccountId,
        destinationAccountId = null,
        amountMinorUnits = amount.minorUnits,
        amountCurrencyCode = amount.currency.code,
        categoryId = categoryId,
        reportingCurrencyCode = reportingRate.currency.code,
        reportingEgpPerUnit = reportingRate.egpPerUnit.toCanonicalString(),
        reportingRecordedAtUtc = reportingRate.recordedAt.toEpochMilli(),
        sentAmountMinorUnits = null,
        sentCurrencyCode = null,
        receivedAmountMinorUnits = null,
        receivedCurrencyCode = null,
        transferRateFromCurrencyCode = null,
        transferRateToCurrencyCode = null,
        transferRateToPerFrom = null,
        transferRateAppliedAtUtc = null,
        transferFeeForId = transferFeeForId
    )

    is TransferTransaction -> TransactionEntity(
        id = id,
        transactionType = TransactionTypeCode.TRANSFER,
        occurredAtUtc = occurredAt.toEpochMilli(),
        createdAtUtc = createdAt.toEpochMilli(),
        note = note,
        voidedAtUtc = voidedAt?.toEpochMilli(),
        sourceAccountId = sourceAccountId,
        destinationAccountId = destinationAccountId,
        amountMinorUnits = null,
        amountCurrencyCode = null,
        categoryId = null,
        reportingCurrencyCode = null,
        reportingEgpPerUnit = null,
        reportingRecordedAtUtc = null,
        sentAmountMinorUnits = sentAmount.minorUnits,
        sentCurrencyCode = sentAmount.currency.code,
        receivedAmountMinorUnits = receivedAmount.minorUnits,
        receivedCurrencyCode = receivedAmount.currency.code,
        transferRateFromCurrencyCode = appliedRate?.fromCurrency?.code,
        transferRateToCurrencyCode = appliedRate?.toCurrency?.code,
        transferRateToPerFrom = appliedRate?.toPerFrom?.toCanonicalString(),
        transferRateAppliedAtUtc = appliedRate?.appliedAt?.toEpochMilli(),
        transferFeeForId = null
    )
}

fun TransactionEntity.toDomain(): Transaction = when (transactionType) {
    TransactionTypeCode.INCOME -> {
        expectNull(
            "sourceAccountId" to sourceAccountId,
            "sentAmountMinorUnits" to sentAmountMinorUnits,
            "sentCurrencyCode" to sentCurrencyCode,
            "receivedAmountMinorUnits" to receivedAmountMinorUnits,
            "receivedCurrencyCode" to receivedCurrencyCode,
            "transferRateFromCurrencyCode" to transferRateFromCurrencyCode,
            "transferRateToCurrencyCode" to transferRateToCurrencyCode,
            "transferRateToPerFrom" to transferRateToPerFrom,
            "transferRateAppliedAtUtc" to transferRateAppliedAtUtc,
            "transferFeeForId" to transferFeeForId
        )
        IncomeTransaction(
            id = id,
            occurredAt = Instant.ofEpochMilli(occurredAtUtc),
            createdAt = Instant.ofEpochMilli(createdAtUtc),
            note = note,
            voidedAt = voidedAtUtc?.let(Instant::ofEpochMilli),
            destinationAccountId = required("destinationAccountId", destinationAccountId),
            amount = Money(
                required("amountMinorUnits", amountMinorUnits),
                currency(required("amountCurrencyCode", amountCurrencyCode))
            ),
            categoryId = categoryId,
            reportingRate = reportingRate()
        )
    }

    TransactionTypeCode.EXPENSE -> {
        expectNull(
            "destinationAccountId" to destinationAccountId,
            "sentAmountMinorUnits" to sentAmountMinorUnits,
            "sentCurrencyCode" to sentCurrencyCode,
            "receivedAmountMinorUnits" to receivedAmountMinorUnits,
            "receivedCurrencyCode" to receivedCurrencyCode,
            "transferRateFromCurrencyCode" to transferRateFromCurrencyCode,
            "transferRateToCurrencyCode" to transferRateToCurrencyCode,
            "transferRateToPerFrom" to transferRateToPerFrom,
            "transferRateAppliedAtUtc" to transferRateAppliedAtUtc
        )
        ExpenseTransaction(
            id = id,
            occurredAt = Instant.ofEpochMilli(occurredAtUtc),
            createdAt = Instant.ofEpochMilli(createdAtUtc),
            note = note,
            voidedAt = voidedAtUtc?.let(Instant::ofEpochMilli),
            sourceAccountId = required("sourceAccountId", sourceAccountId),
            amount = Money(
                required("amountMinorUnits", amountMinorUnits),
                currency(required("amountCurrencyCode", amountCurrencyCode))
            ),
            categoryId = required("categoryId", categoryId),
            reportingRate = reportingRate(),
            transferFeeForId = transferFeeForId
        )
    }

    TransactionTypeCode.TRANSFER -> {
        expectNull(
            "amountMinorUnits" to amountMinorUnits,
            "amountCurrencyCode" to amountCurrencyCode,
            "categoryId" to categoryId,
            "reportingCurrencyCode" to reportingCurrencyCode,
            "reportingEgpPerUnit" to reportingEgpPerUnit,
            "reportingRecordedAtUtc" to reportingRecordedAtUtc,
            "transferFeeForId" to transferFeeForId
        )
        val appliedRate = transferRate()
        TransferTransaction(
            id = id,
            occurredAt = Instant.ofEpochMilli(occurredAtUtc),
            createdAt = Instant.ofEpochMilli(createdAtUtc),
            note = note,
            voidedAt = voidedAtUtc?.let(Instant::ofEpochMilli),
            sourceAccountId = required("sourceAccountId", sourceAccountId),
            destinationAccountId = required("destinationAccountId", destinationAccountId),
            sentAmount = Money(
                required("sentAmountMinorUnits", sentAmountMinorUnits),
                currency(required("sentCurrencyCode", sentCurrencyCode))
            ),
            receivedAmount = Money(
                required("receivedAmountMinorUnits", receivedAmountMinorUnits),
                currency(required("receivedCurrencyCode", receivedCurrencyCode))
            ),
            appliedRate = appliedRate
        )
    }

    else -> throw IllegalStateException("Unknown persisted transaction type: '$transactionType'")
}

private fun TransactionEntity.reportingRate(): ReportingRateSnapshot = ReportingRateSnapshot(
    currency = currency(required("reportingCurrencyCode", reportingCurrencyCode)),
    egpPerUnit = decimal(required("reportingEgpPerUnit", reportingEgpPerUnit)),
    recordedAt = Instant.ofEpochMilli(required("reportingRecordedAtUtc", reportingRecordedAtUtc))
)

private fun TransactionEntity.transferRate(): TransferRateSnapshot? {
    val fields = listOf(
        transferRateFromCurrencyCode,
        transferRateToCurrencyCode,
        transferRateToPerFrom,
        transferRateAppliedAtUtc
    )
    if (fields.all { it == null }) return null
    if (fields.any { it == null }) malformed("transfer-rate snapshot fields must be all present or all absent")

    return TransferRateSnapshot(
        fromCurrency = currency(required("transferRateFromCurrencyCode", transferRateFromCurrencyCode)),
        toCurrency = currency(required("transferRateToCurrencyCode", transferRateToCurrencyCode)),
        toPerFrom = decimal(required("transferRateToPerFrom", transferRateToPerFrom)),
        appliedAt = Instant.ofEpochMilli(required("transferRateAppliedAtUtc", transferRateAppliedAtUtc))
    )
}

private fun TransactionEntity.expectNull(vararg fields: Pair<String, Any?>) {
    fields.firstOrNull { it.second != null }?.let { (field, _) ->
        malformed("$field must be null for transaction type '$transactionType'")
    }
}

private fun <T : Any> required(field: String, value: T?): T =
    value ?: malformed("required field '$field' is null")

private fun currency(code: String): Currency =
    Currency.entries.firstOrNull { it.code == code }
        ?: throw IllegalStateException("Unknown persisted currency code: '$code'")

private fun decimal(value: String): BigDecimal {
    val parsed = try {
        BigDecimal(value)
    } catch (failure: NumberFormatException) {
        throw IllegalStateException("Malformed persisted exchange rate: '$value'", failure)
    }
    if (parsed.stripTrailingZeros().toPlainString() != value) {
        malformed("exchange rate '$value' is not a canonical decimal string")
    }
    return parsed
}

private fun BigDecimal.toCanonicalString(): String = stripTrailingZeros().toPlainString()

private fun malformed(detail: String): Nothing =
    throw IllegalStateException("Malformed persisted transaction row: $detail")
