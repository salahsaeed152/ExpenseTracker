package com.ward.expensetracker.feature.transactions.presentation.model

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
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
    CATEGORY,
    OCCURRED_AT,
    TRANSFER_FEE,
    TRANSFER_FEE_CATEGORY,
    TRANSFER_FEE_REPORTING_RATE
}

enum class TransferFeeTextState {
    EMPTY,
    EXACT_ZERO,
    INCOMPLETE_ZERO_DECIMAL,
    POSITIVE,
    INVALID_OR_NEGATIVE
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
    /** Actual submission instant used for createdAt and rate snapshot timestamps. */
    val submittedAt: Instant,
    /** User-selected transaction occurrence instant; defaults to submittedAt when not specified. */
    val occurredAt: Instant = submittedAt,
    /** Optional local date/time + zoneId resolved cleanly at Step 4 of validation. */
    val occurredDate: LocalDate? = null,
    val occurredTime: LocalTime? = null,
    val zoneId: ZoneId? = null,
    val transferFeeAmountText: String? = null,
    val transferFeeCategory: Category? = null,
    val transferFeeReportingRateText: String? = null,
    val transferFeeSubmissionId: UUID? = null
)

sealed interface TransactionFormMappingResult {
    data class Success(
        val transaction: Transaction,
        val linkedTransferFee: ExpenseTransaction? = null
    ) : TransactionFormMappingResult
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
    data object FutureTimestamp : TransactionFormValidationError
    data object InvalidLocalTimeGap : TransactionFormValidationError
    data object NegativeTransferFee : TransactionFormValidationError
    data object InvalidFeeCategoryType : TransactionFormValidationError
}

/** Converts form values to Domain transaction(s) without looking up persisted references. */
object TransactionFormMapper {
    fun classifyTransferFeeText(text: String?): TransferFeeTextState {
        val normalized = text?.trim()?.takeIf(String::isNotEmpty)
            ?: return TransferFeeTextState.EMPTY
        val decimal = try {
            BigDecimal(normalized)
        } catch (_: NumberFormatException) {
            return TransferFeeTextState.INVALID_OR_NEGATIVE
        }
        return when {
            decimal.signum() > 0 -> TransferFeeTextState.POSITIVE
            decimal.signum() < 0 -> TransferFeeTextState.INVALID_OR_NEGATIVE
            normalized.endsWith('.') || normalized.startsWith('.') ->
                TransferFeeTextState.INCOMPLETE_ZERO_DECIMAL
            else -> TransferFeeTextState.EXACT_ZERO
        }
    }

    /**
     * Returns true when [text] parses as a strictly positive decimal value.
     * Used consistently by mapper, ViewModel, and UI to determine active transfer fees.
     */
    fun isPositiveDecimalText(text: String?): Boolean =
        classifyTransferFeeText(text) == TransferFeeTextState.POSITIVE

    fun resolveOccurredAt(
        occurredDate: LocalDate?,
        occurredTime: LocalTime?,
        submittedAt: Instant,
        zoneId: ZoneId
    ): Instant? {
        if (occurredDate == null && occurredTime == null) {
            return submittedAt
        }
        val submittedZdt = submittedAt.atZone(zoneId)
        val date = occurredDate ?: submittedZdt.toLocalDate()
        val time = occurredTime ?: submittedZdt.toLocalTime().withSecond(0).withNano(0)
        val localDateTime = LocalDateTime.of(date, time)
        if (zoneId.rules.getValidOffsets(localDateTime).isEmpty()) {
            return null
        }
        return localDateTime.atZone(zoneId).toInstant()
    }

    fun map(input: TransactionFormInput): TransactionFormMappingResult = mapping {
        // 1. Transaction type
        val type = input.type
            ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.TYPE))
        val id = input.submissionId.toString()
        val createdAt = input.submittedAt
        val note = input.note?.trim()?.takeIf(String::isNotEmpty)

        // 2. Required account selection and account constraints
        val source: Account?
        val destination: Account?
        val primaryCurrency: Currency
        when (type) {
            TransactionFormType.INCOME -> {
                rejectIf(input.sourceAccount != null, TransactionFormField.SOURCE_ACCOUNT)
                destination = input.destinationAccount
                    ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.DESTINATION_ACCOUNT))
                source = null
                primaryCurrency = destination.currency
            }
            TransactionFormType.EXPENSE -> {
                rejectIf(input.destinationAccount != null, TransactionFormField.DESTINATION_ACCOUNT)
                source = input.sourceAccount
                    ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.SOURCE_ACCOUNT))
                destination = null
                primaryCurrency = source.currency
            }
            TransactionFormType.TRANSFER -> {
                source = input.sourceAccount
                    ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.SOURCE_ACCOUNT))
                destination = input.destinationAccount
                    ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.DESTINATION_ACCOUNT))
                if (source.id == destination.id) {
                    invalid(TransactionFormValidationError.SameAccountTransfer)
                }
                primaryCurrency = source.currency
            }
        }

        // 3. Amount validation
        val amount = when (val result = parseAmount(input.amountText, TransactionFormField.AMOUNT, primaryCurrency)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }

        // 4. Occurred date/time validation (DST-invalid local times and future timestamps)
        val occurredAt = resolveOccurredAtOrNull(input)
            ?: invalid(TransactionFormValidationError.InvalidLocalTimeGap)
        if (occurredAt.isAfter(createdAt)) {
            invalid(TransactionFormValidationError.FutureTimestamp)
        }

        // 5. Transfer-fee validation
        val linkedFee = if (type == TransactionFormType.TRANSFER) {
            mapTransferFee(
                input = input,
                transferId = id,
                occurredAt = occurredAt,
                createdAt = createdAt,
                source = source!!
            )
        } else {
            rejectNonTransferFeeFields(input)
            null
        }

        // 6. Existing remaining business validations
        when (type) {
            TransactionFormType.INCOME ->
                TransactionFormMappingResult.Success(
                    mapIncome(input, id, occurredAt, createdAt, note, destination!!, amount)
                )
            TransactionFormType.EXPENSE ->
                TransactionFormMappingResult.Success(
                    mapExpense(input, id, occurredAt, createdAt, note, source!!, amount)
                )
            TransactionFormType.TRANSFER ->
                mapTransfer(input, id, occurredAt, createdAt, note, source!!, destination!!, amount, linkedFee)
        }
    }

    private fun resolveOccurredAtOrNull(input: TransactionFormInput): Instant? {
        val zoneId = input.zoneId ?: return input.occurredAt
        return resolveOccurredAt(
            occurredDate = input.occurredDate,
            occurredTime = input.occurredTime,
            submittedAt = input.submittedAt,
            zoneId = zoneId
        )
    }

    private fun mapIncome(
        input: TransactionFormInput,
        id: String,
        occurredAt: Instant,
        createdAt: Instant,
        note: String?,
        destination: Account,
        amount: Money
    ): IncomeTransaction {
        rejectIf(hasValue(input.receivedAmountText), TransactionFormField.RECEIVED_AMOUNT)
        rejectIf(hasValue(input.transferRateText), TransactionFormField.TRANSFER_RATE)

        val reportingRate = when (
            val result = reportingRate(
                text = input.reportingRateText,
                currency = amount.currency,
                timestamp = createdAt,
                field = TransactionFormField.REPORTING_RATE
            )
        ) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }

        return IncomeTransaction(
            id = id,
            occurredAt = occurredAt,
            createdAt = createdAt,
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
        occurredAt: Instant,
        createdAt: Instant,
        note: String?,
        source: Account,
        amount: Money
    ): ExpenseTransaction {
        rejectIf(hasValue(input.receivedAmountText), TransactionFormField.RECEIVED_AMOUNT)
        rejectIf(hasValue(input.transferRateText), TransactionFormField.TRANSFER_RATE)

        val category = input.category
            ?: invalid(TransactionFormValidationError.MissingRequiredField(TransactionFormField.CATEGORY))
        val reportingRate = when (
            val result = reportingRate(
                text = input.reportingRateText,
                currency = amount.currency,
                timestamp = createdAt,
                field = TransactionFormField.REPORTING_RATE
            )
        ) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }

        return ExpenseTransaction(
            id = id,
            occurredAt = occurredAt,
            createdAt = createdAt,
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
        occurredAt: Instant,
        createdAt: Instant,
        note: String?,
        source: Account,
        destination: Account,
        sentAmount: Money,
        linkedFee: ExpenseTransaction?
    ): TransactionFormMappingResult.Success {
        rejectIf(input.category != null, TransactionFormField.CATEGORY)
        rejectIf(hasValue(input.reportingRateText), TransactionFormField.REPORTING_RATE)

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
                val result = transferRate(source.currency, destination.currency, rateValue, createdAt)
            ) {
                is ParseResult.Value -> result.value
                is ParseResult.Error -> invalid(result.error)
            }
        }

        val transfer = TransferTransaction(
            id = id,
            occurredAt = occurredAt,
            createdAt = createdAt,
            note = note,
            sourceAccountId = source.id,
            destinationAccountId = destination.id,
            sentAmount = sentAmount,
            receivedAmount = receivedAmount,
            appliedRate = appliedRate
        )

        return TransactionFormMappingResult.Success(
            transaction = transfer,
            linkedTransferFee = linkedFee
        )
    }

    private fun mapTransferFee(
        input: TransactionFormInput,
        transferId: String,
        occurredAt: Instant,
        createdAt: Instant,
        source: Account
    ): ExpenseTransaction? {
        when (classifyTransferFeeText(input.transferFeeAmountText)) {
            TransferFeeTextState.EMPTY,
            TransferFeeTextState.EXACT_ZERO -> {
                rejectIf(
                    hasValue(input.transferFeeReportingRateText),
                    TransactionFormField.TRANSFER_FEE_REPORTING_RATE
                )
                return null
            }
            TransferFeeTextState.INCOMPLETE_ZERO_DECIMAL ->
                invalid(TransactionFormValidationError.InvalidDecimal(TransactionFormField.TRANSFER_FEE))
            TransferFeeTextState.POSITIVE,
            TransferFeeTextState.INVALID_OR_NEGATIVE -> Unit
        }

        val rawFeeText = input.transferFeeAmountText!!.trim()
        val feeDecimal = when (val result = parseDecimal(rawFeeText, TransactionFormField.TRANSFER_FEE)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }
        if (feeDecimal.signum() < 0) {
            invalid(TransactionFormValidationError.NegativeTransferFee)
        }

        val feeMoney = try {
            Money.fromMajorUnits(feeDecimal, source.currency)
        } catch (_: ArithmeticException) {
            invalid(TransactionFormValidationError.AmountOverflow(TransactionFormField.TRANSFER_FEE))
        }
        if (feeMoney.minorUnits <= 0L) {
            invalid(TransactionFormValidationError.AmountRoundsToZero(TransactionFormField.TRANSFER_FEE))
        }

        val feeCategory = input.transferFeeCategory
            ?: invalid(
                TransactionFormValidationError.MissingRequiredField(
                    TransactionFormField.TRANSFER_FEE_CATEGORY
                )
            )
        if (feeCategory.type != CategoryType.EXPENSE) {
            invalid(TransactionFormValidationError.InvalidFeeCategoryType)
        }

        val feeReportingRate = when (
            val result = reportingRate(
                text = input.transferFeeReportingRateText,
                currency = source.currency,
                timestamp = createdAt,
                field = TransactionFormField.TRANSFER_FEE_REPORTING_RATE
            )
        ) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> invalid(result.error)
        }

        return ExpenseTransaction(
            id = (input.transferFeeSubmissionId ?: UUID.randomUUID()).toString(),
            occurredAt = occurredAt,
            createdAt = createdAt,
            note = null,
            sourceAccountId = source.id,
            amount = feeMoney,
            categoryId = feeCategory.id,
            reportingRate = feeReportingRate,
            transferFeeForId = transferId
        )
    }

    private fun rejectNonTransferFeeFields(input: TransactionFormInput) {
        rejectIf(hasValue(input.transferFeeAmountText), TransactionFormField.TRANSFER_FEE)
        rejectIf(input.transferFeeCategory != null, TransactionFormField.TRANSFER_FEE_CATEGORY)
        rejectIf(
            hasValue(input.transferFeeReportingRateText),
            TransactionFormField.TRANSFER_FEE_REPORTING_RATE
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
        timestamp: Instant,
        field: TransactionFormField
    ): ParseResult<ReportingRateSnapshot> {
        if (currency == Currency.EGP) {
            if (hasValue(text)) {
                return ParseResult.Error(TransactionFormValidationError.IrrelevantField(field))
            }
            return constructSnapshot(field) {
                ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, timestamp)
            }
        }

        val normalized = when (val result = requiredText(text, field)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> return result
        }
        val value = when (val result = parseDecimal(normalized, field)) {
            is ParseResult.Value -> result.value
            is ParseResult.Error -> return result
        }
        return constructSnapshot(field) {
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

    private inline fun mapping(
        block: () -> TransactionFormMappingResult.Success
    ): TransactionFormMappingResult = try {
        block()
    } catch (failure: MappingFailure) {
        TransactionFormMappingResult.Failure(failure.error)
    }

    private sealed interface ParseResult<out T> {
        data class Value<T>(val value: T) : ParseResult<T>
        data class Error(val error: TransactionFormValidationError) : ParseResult<Nothing>
    }

    private class MappingFailure(val error: TransactionFormValidationError) : RuntimeException()
}
