package com.ward.expensetracker.feature.transactions.presentation.model

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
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
import java.util.UUID

enum class TransactionFormType {
    INCOME,
    EXPENSE,
    TRANSFER
}

enum class TransactionFormField {
    TYPE,
    AMOUNT,
    RECEIVED_AMOUNT,
    REPORTING_RATE,
    TRANSFER_RATE,
    SOURCE_ACCOUNT,
    DESTINATION_ACCOUNT,
    CATEGORY
}

data class TransactionFormInput(
    val type: TransactionFormType?,
    /** Income/expense amount or the sent amount for a transfer. */
    val amountText: String?,
    val receivedAmountText: String? = null,
    val reportingRateText: String? = null,
    val transferRateText: String? = null,
    val note: String? = null,
    val sourceAccount: Account? = null,
    val destinationAccount: Account? = null,
    val category: Category? = null,
    val submissionId: UUID,
    val submittedAt: Instant
)

sealed interface TransactionFormMappingResult {
    data class Success(val transaction: Transaction) : TransactionFormMappingResult
    data class Failure(val error: TransactionFormValidationError) : TransactionFormMappingResult
}

sealed interface TransactionFormValidationError {
    data class MissingRequiredField(val field: TransactionFormField) : TransactionFormValidationError
    data class InvalidDecimal(val field: TransactionFormField) : TransactionFormValidationError
    data class NonPositiveAmount(val field: TransactionFormField) : TransactionFormValidationError
    data class AmountRoundsToZero(val field: TransactionFormField) : TransactionFormValidationError
    data class AmountOverflow(val field: TransactionFormField) : TransactionFormValidationError
    data class InvalidRate(val field: TransactionFormField) : TransactionFormValidationError
    data class IrrelevantField(val field: TransactionFormField) : TransactionFormValidationError
    data object SameAccountTransfer : TransactionFormValidationError
}

/** Converts form values to a Domain transaction without looking up persisted references. */
object TransactionFormMapper {
    fun map(input: TransactionFormInput): TransactionFormMappingResult = mapping {
        val type = input.type
            ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.TYPE))
        val id = input.submissionId.toString()
        val timestamp = input.submittedAt
        val note = input.note?.trim()?.takeIf(String::isNotEmpty)

        when (type) {
            TransactionFormType.INCOME -> mapIncome(input, id, timestamp, note)
            TransactionFormType.EXPENSE -> mapExpense(input, id, timestamp, note)
            TransactionFormType.TRANSFER -> mapTransfer(input, id, timestamp, note)
        }
    }

    private fun mapIncome(
        input: TransactionFormInput,
        id: String,
        timestamp: Instant,
        note: String?
    ): IncomeTransaction {
        rejectIf(input.sourceAccount != null, TransactionFormField.SOURCE_ACCOUNT)
        rejectIf(hasValue(input.receivedAmountText), TransactionFormField.RECEIVED_AMOUNT)
        rejectIf(hasValue(input.transferRateText), TransactionFormField.TRANSFER_RATE)

        val destination = input.destinationAccount
            ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.DESTINATION_ACCOUNT))
        val amount = when (val result = parseAmount(input.amountText, TransactionFormField.AMOUNT, destination.currency)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }
        val reportingRate = when (val result = reportingRate(input.reportingRateText, amount.currency, timestamp)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }

        return IncomeTransaction(
            id = id,
            occurredAt = timestamp,
            createdAt = timestamp,
            note = note,
            destinationAccountId = destination.id,
            amount = amount,
            categoryId = input.category?.id,
            reportingRate = reportingRate
        )
    }

    private fun mapExpense(
        input: TransactionFormInput,
        id: String,
        timestamp: Instant,
        note: String?
    ): ExpenseTransaction {
        rejectIf(input.destinationAccount != null, TransactionFormField.DESTINATION_ACCOUNT)
        rejectIf(hasValue(input.receivedAmountText), TransactionFormField.RECEIVED_AMOUNT)
        rejectIf(hasValue(input.transferRateText), TransactionFormField.TRANSFER_RATE)

        val source = input.sourceAccount
            ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.SOURCE_ACCOUNT))
        val category = input.category
            ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.CATEGORY))
        val amount = when (val result = parseAmount(input.amountText, TransactionFormField.AMOUNT, source.currency)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }
        val reportingRate = when (val result = reportingRate(input.reportingRateText, amount.currency, timestamp)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }

        return ExpenseTransaction(
            id = id,
            occurredAt = timestamp,
            createdAt = timestamp,
            note = note,
            sourceAccountId = source.id,
            amount = amount,
            categoryId = category.id,
            reportingRate = reportingRate
        )
    }

    private fun mapTransfer(
        input: TransactionFormInput,
        id: String,
        timestamp: Instant,
        note: String?
    ): TransferTransaction {
        rejectIf(input.category != null, TransactionFormField.CATEGORY)
        rejectIf(hasValue(input.reportingRateText), TransactionFormField.REPORTING_RATE)

        val source = input.sourceAccount
            ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.SOURCE_ACCOUNT))
        val destination = input.destinationAccount
            ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.DESTINATION_ACCOUNT))
        if (source.id == destination.id) invalid(TransactionFormValidationError.SameAccountTransfer)

        val sentAmount = when (val result = parseAmount(input.amountText, TransactionFormField.AMOUNT, source.currency)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }
        val crossCurrency = source.currency != destination.currency

        val receivedAmount: Money
        val appliedRate: TransferRateSnapshot?
        if (!crossCurrency) {
            rejectIf(hasValue(input.receivedAmountText), TransactionFormField.RECEIVED_AMOUNT)
            rejectIf(hasValue(input.transferRateText), TransactionFormField.TRANSFER_RATE)
            receivedAmount = sentAmount
            appliedRate = null
        } else {
            receivedAmount = when (
                val result = parseAmount(
                    input.receivedAmountText,
                    TransactionFormField.RECEIVED_AMOUNT,
                    destination.currency
                )
            ) {
                is ParseResult.Value -> result.value
                is ParseResult.Error -> invalid(result.error)
            }
            val rateText = when (val result = requiredText(input.transferRateText, TransactionFormField.TRANSFER_RATE)) {
                is ParseResult.Value -> result.value
                is ParseResult.Error -> invalid(result.error)
            }
            val rateValue = when (val result = parseDecimal(rateText, TransactionFormField.TRANSFER_RATE)) {
                is ParseResult.Value -> result.value
                is ParseResult.Error -> invalid(result.error)
            }
            appliedRate = when (
                val result = transferRate(source.currency, destination.currency, rateValue, timestamp)
            ) {
                is ParseResult.Value -> result.value
                is ParseResult.Error -> invalid(result.error)
            }
        }

        return TransferTransaction(
            id = id,
            occurredAt = timestamp,
            createdAt = timestamp,
            note = note,
            sourceAccountId = source.id,
            destinationAccountId = destination.id,
            sentAmount = sentAmount,
            receivedAmount = receivedAmount,
            appliedRate = appliedRate
        )
    }

    private fun parseAmount(
        text: String?,
        field: TransactionFormField,
        currency: Currency
    ): ParseResult<Money> {
        val normalized = when (val result = requiredText(text, field)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> return result
        }
        val value = when (val result = parseDecimal(normalized, field)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> return result
        }
        if (value.signum() <= 0) {
            return ParseResult.Error(TransactionFormValidationError.NonPositiveAmount(field))
        }

        val money = try {
            Money.fromMajorUnits(value, currency)
        } catch (_: ArithmeticException) {
            return ParseResult.Error(TransactionFormValidationError.AmountOverflow(field))
        }
        if (money.minorUnits <= 0L) {
            return ParseResult.Error(TransactionFormValidationError.AmountRoundsToZero(field))
        }
        return ParseResult.Value(money)
    }

    private fun reportingRate(
        text: String?,
        currency: Currency,
        timestamp: Instant
    ): ParseResult<ReportingRateSnapshot> {
        if (currency == Currency.EGP) {
            if (hasValue(text)) {
                return ParseResult.Error(
                    TransactionFormValidationError.IrrelevantField(TransactionFormField.REPORTING_RATE)
                )
            }
            return constructSnapshot(TransactionFormField.REPORTING_RATE) {
                ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, timestamp)
            }
        }

        val normalized = when (val result = requiredText(text, TransactionFormField.REPORTING_RATE)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> return result
        }
        val value = when (val result = parseDecimal(normalized, TransactionFormField.REPORTING_RATE)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> return result
        }
        return constructSnapshot(TransactionFormField.REPORTING_RATE) {
            ReportingRateSnapshot(currency, value, timestamp)
        }
    }

    private fun transferRate(
        fromCurrency: Currency,
        toCurrency: Currency,
        rate: BigDecimal,
        timestamp: Instant
    ): ParseResult<TransferRateSnapshot> = constructSnapshot(TransactionFormField.TRANSFER_RATE) {
        TransferRateSnapshot(fromCurrency, toCurrency, rate, timestamp)
    }

    private inline fun <T> constructSnapshot(
        field: TransactionFormField,
        constructor: () -> T
    ): ParseResult<T> = try {
        ParseResult.Value(constructor())
    } catch (_: IllegalArgumentException) {
        ParseResult.Error(TransactionFormValidationError.InvalidRate(field))
    } catch (_: ArithmeticException) {
        ParseResult.Error(TransactionFormValidationError.InvalidRate(field))
    }

    private fun requiredText(text: String?, field: TransactionFormField): ParseResult<String> {
        val normalized = text?.trim()?.takeIf(String::isNotEmpty)
            ?: return ParseResult.Error(
                TransactionFormValidationError.MissingRequiredField(field)
            )
        return ParseResult.Value(normalized)
    }

    private fun parseDecimal(text: String, field: TransactionFormField): ParseResult<BigDecimal> = try {
        ParseResult.Value(BigDecimal(text))
    } catch (_: NumberFormatException) {
        ParseResult.Error(TransactionFormValidationError.InvalidDecimal(field))
    }

    private fun hasValue(text: String?): Boolean = text?.isNotBlank() == true

    private fun rejectIf(condition: Boolean, field: TransactionFormField) {
        if (condition) invalid(TransactionFormValidationError.IrrelevantField(field))
    }

    private fun invalid(error: TransactionFormValidationError): Nothing =
        throw MappingFailure(error)

    private inline fun mapping(block: () -> Transaction): TransactionFormMappingResult = try {
        TransactionFormMappingResult.Success(block())
    } catch (failure: MappingFailure) {
        TransactionFormMappingResult.Failure(failure.error)
    }

    private sealed interface ParseResult<out T> {
        data class Value<T>(val value: T) : ParseResult<T>
        data class Error(val error: TransactionFormValidationError) : ParseResult<Nothing>
    }

    private class MappingFailure(val error: TransactionFormValidationError) : RuntimeException()
}
