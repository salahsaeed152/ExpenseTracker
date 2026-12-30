package com.ward.expensetracker.feature.transactions.presentation.model

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionFormMapperTest {
    @Test
    fun mapsIncomeAndExpenseForEverySupportedCurrency() {
        Currency.entries.forEachIndexed { index, currency ->
            val reportingRateText = if (currency == Currency.EGP) null else "50.12345678"
            val incomeResult = map(
                type = TransactionFormType.INCOME,
                amountText = "12.34",
                destinationAccount = account("income-$index", currency),
                reportingRateText = reportingRateText
            )
            val income = success(incomeResult) as IncomeTransaction
            assertEquals(currency, income.amount.currency)
            assertEquals(1_234L, income.amount.minorUnits)
            assertEquals(currency, income.reportingRate.currency)
            assertEquals(timestamp, income.reportingRate.recordedAt)
            assertEquals(
                if (currency == Currency.EGP) BigDecimal.ONE else BigDecimal("50.12345678"),
                income.reportingRate.egpPerUnit
            )

            val expense = success(
                map(
                    type = TransactionFormType.EXPENSE,
                    amountText = "12.34",
                    sourceAccount = account("expense-$index", currency),
                    category = category(),
                    reportingRateText = reportingRateText
                )
            ) as ExpenseTransaction
            assertEquals(currency, expense.amount.currency)
            assertEquals(1_234L, expense.amount.minorUnits)
            assertEquals("category", expense.categoryId)
            assertEquals(currency, expense.reportingRate.currency)
        }
    }

    @Test
    fun incomeCategoryIsOptionalAndExpenseCategoryIsRequired() {
        val income = success(
            map(
                type = TransactionFormType.INCOME,
                amountText = "10",
                destinationAccount = account("cash", Currency.EGP)
            )
        ) as IncomeTransaction
        assertNull(income.categoryId)

        assertError(
            map(
                type = TransactionFormType.EXPENSE,
                amountText = "10",
                sourceAccount = account("cash", Currency.EGP)
            ),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.CATEGORY)
        )
    }

    @Test
    fun suppliedSubmissionIdAndInstantPopulateTransactionAndSnapshotTimestamps() {
        val id = UUID.fromString("1f36fc97-ef92-4bc2-8ceb-fb442ee217cb")
        val submittedAt = Instant.parse("2026-12-16T12:34:56.789Z")
        val income = success(
            map(
                type = TransactionFormType.INCOME,
                amountText = "1",
                destinationAccount = account("usd", Currency.USD),
                reportingRateText = "49.5",
                submissionId = id,
                submittedAt = submittedAt
            )
        ) as IncomeTransaction

        assertEquals(id.toString(), income.id)
        assertEquals(submittedAt, income.createdAt)
        assertEquals(submittedAt, income.occurredAt)
        assertEquals(submittedAt, income.reportingRate.recordedAt)
    }

    @Test
    fun trimsNoteAndConvertsBlankToNull() {
        val trimmed = success(
            map(
                type = TransactionFormType.INCOME,
                amountText = "1",
                destinationAccount = account("cash", Currency.EGP),
                note = "  Paycheck  "
            )
        ) as IncomeTransaction
        val blank = success(
            map(
                type = TransactionFormType.INCOME,
                amountText = "1",
                destinationAccount = account("cash", Currency.EGP),
                note = "  \n"
            )
        ) as IncomeTransaction

        assertEquals("Paycheck", trimmed.note)
        assertNull(blank.note)
    }

    @Test
    fun sameCurrencyTransferUsesOneAmountAndNoRateForEveryCurrency() {
        Currency.entries.forEach { currency ->
            val transfer = success(
                map(
                    type = TransactionFormType.TRANSFER,
                    amountText = "25.50",
                    sourceAccount = account("source-${currency.code}", currency),
                    destinationAccount = account("destination-${currency.code}", currency)
                )
            ) as TransferTransaction
            assertEquals(Money(2_550, currency), transfer.sentAmount)
            assertEquals(transfer.sentAmount, transfer.receivedAmount)
            assertNull(transfer.appliedRate)
        }
    }

    @Test
    fun crossCurrencyTransferKeepsIndependentlyEnteredAmountsAndRateDirection() {
        val cases = listOf(
            Currency.EGP to Currency.USD,
            Currency.SAR to Currency.EGP,
            Currency.USD to Currency.SAR
        )
        cases.forEachIndexed { index, (from, to) ->
            val transfer = success(
                map(
                    type = TransactionFormType.TRANSFER,
                    amountText = "10.01",
                    receivedAmountText = "275.55",
                    transferRateText = "27.5",
                    sourceAccount = account("source-$index", from),
                    destinationAccount = account("destination-$index", to)
                )
            ) as TransferTransaction
            assertEquals(Money(1_001, from), transfer.sentAmount)
            assertEquals(Money(27_555, to), transfer.receivedAmount)
            assertEquals(from, transfer.appliedRate?.fromCurrency)
            assertEquals(to, transfer.appliedRate?.toCurrency)
            assertEquals(BigDecimal("27.5"), transfer.appliedRate?.toPerFrom)
            assertEquals(timestamp, transfer.appliedRate?.appliedAt)
        }
    }

    @Test
    fun halfUpRoundingIsUsedForMinorUnits() {
        val roundedUp = success(
            map(
                type = TransactionFormType.INCOME,
                amountText = "1.005",
                destinationAccount = account("cash", Currency.EGP)
            )
        ) as IncomeTransaction
        val roundedDown = success(
            map(
                type = TransactionFormType.INCOME,
                amountText = "1.004",
                destinationAccount = account("cash", Currency.EGP)
            )
        ) as IncomeTransaction

        assertEquals(101L, roundedUp.amount.minorUnits)
        assertEquals(100L, roundedDown.amount.minorUnits)
    }

    @Test
    fun rejectsMissingTypeAccountsAndTransferSelections() {
        assertError(
            map(type = null, amountText = "1"),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.TYPE)
        )
        assertError(
            map(type = TransactionFormType.INCOME, amountText = "1"),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.DESTINATION_ACCOUNT)
        )
        assertError(
            map(type = TransactionFormType.EXPENSE, amountText = "1"),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.SOURCE_ACCOUNT)
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "1",
                sourceAccount = account("source", Currency.EGP)
            ),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.DESTINATION_ACCOUNT)
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "1",
                sourceAccount = account("same", Currency.EGP),
                destinationAccount = account("same", Currency.USD)
            ),
            TransactionFormValidationError.SameAccountTransfer
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "1",
                sourceAccount = account("source", Currency.EGP),
                destinationAccount = account("destination", Currency.USD)
            ),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.RECEIVED_AMOUNT)
        )
    }

    @Test
    fun rejectsInvalidAccountAndTransactionTypeFieldCombinations() {
        assertError(
            map(
                type = TransactionFormType.INCOME,
                amountText = "1",
                sourceAccount = account("source", Currency.EGP),
                destinationAccount = account("destination", Currency.EGP)
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.SOURCE_ACCOUNT)
        )
        assertError(
            map(
                type = TransactionFormType.EXPENSE,
                amountText = "1",
                sourceAccount = account("source", Currency.EGP),
                destinationAccount = account("destination", Currency.EGP),
                category = category()
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.DESTINATION_ACCOUNT)
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "1",
                sourceAccount = account("source", Currency.EGP),
                destinationAccount = account("destination", Currency.EGP),
                category = category()
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.CATEGORY)
        )
    }

    @Test
    fun rejectsIrrelevantRateAndTransferAmountFields() {
        val egp = account("egp", Currency.EGP)
        assertError(
            map(
                type = TransactionFormType.INCOME,
                amountText = "1",
                destinationAccount = egp,
                reportingRateText = "1"
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.REPORTING_RATE)
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "1",
                reportingRateText = "50",
                sourceAccount = account("source", Currency.EGP),
                destinationAccount = account("destination", Currency.USD),
                receivedAmountText = "2",
                transferRateText = "2"
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.REPORTING_RATE)
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "1",
                receivedAmountText = "1",
                sourceAccount = account("source", Currency.EGP),
                destinationAccount = account("destination", Currency.EGP)
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.RECEIVED_AMOUNT)
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "1",
                transferRateText = "1",
                sourceAccount = account("source", Currency.EGP),
                destinationAccount = account("destination", Currency.EGP)
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.TRANSFER_RATE)
        )
    }

    @Test
    fun rejectsMalformedNonPositiveRoundedToZeroAndOverflowAmounts() {
        val destination = account("cash", Currency.EGP)
        assertError(
            map(type = TransactionFormType.INCOME, amountText = "not-a-number", destinationAccount = destination),
            TransactionFormValidationError.InvalidDecimal(TransactionFormField.AMOUNT)
        )
        assertError(
            map(type = TransactionFormType.INCOME, amountText = "-1", destinationAccount = destination),
            TransactionFormValidationError.NonPositiveAmount(TransactionFormField.AMOUNT)
        )
        assertError(
            map(type = TransactionFormType.INCOME, amountText = "0", destinationAccount = destination),
            TransactionFormValidationError.NonPositiveAmount(TransactionFormField.AMOUNT)
        )
        assertError(
            map(type = TransactionFormType.INCOME, amountText = "0.004", destinationAccount = destination),
            TransactionFormValidationError.AmountRoundsToZero(TransactionFormField.AMOUNT)
        )
        assertError(
            map(
                type = TransactionFormType.INCOME,
                amountText = "92233720368547758.08",
                destinationAccount = destination
            ),
            TransactionFormValidationError.AmountOverflow(TransactionFormField.AMOUNT)
        )
    }

    @Test
    fun rejectsInvalidAndExcessiveRatesUsingDomainPrecisionRules() {
        val usdAccount = account("usd", Currency.USD)
        listOf("bad", "0", "-1", "50.123456789").forEach { rate ->
            assertError(
                map(
                    type = TransactionFormType.EXPENSE,
                    amountText = "1",
                    sourceAccount = usdAccount,
                    category = category(),
                    reportingRateText = rate
                ),
                if (rate == "bad") {
                    TransactionFormValidationError.InvalidDecimal(TransactionFormField.REPORTING_RATE)
                } else {
                    TransactionFormValidationError.InvalidRate(TransactionFormField.REPORTING_RATE)
                }
            )
        }

        val trailingZerosWithinLimit = success(
            map(
                type = TransactionFormType.INCOME,
                amountText = "1",
                destinationAccount = usdAccount,
                reportingRateText = "50.1234567800"
            )
        ) as IncomeTransaction
        assertEquals(BigDecimal("50.1234567800"), trailingZerosWithinLimit.reportingRate.egpPerUnit)

        assertError(
            map(
                type = TransactionFormType.INCOME,
                amountText = "1",
                destinationAccount = usdAccount,
                reportingRateText = "50.1234567890"
            ),
            TransactionFormValidationError.InvalidRate(TransactionFormField.REPORTING_RATE)
        )

        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "1",
                receivedAmountText = "2",
                transferRateText = "0.1234567890",
                sourceAccount = account("source", Currency.EGP),
                destinationAccount = usdAccount
            ),
            TransactionFormValidationError.InvalidRate(TransactionFormField.TRANSFER_RATE)
        )
    }

    @Test
    fun mapperDoesNotDuplicateCategoryTypeValidation() {
        val incomeCategory = category(type = CategoryType.INCOME)
        val mapped = success(
            map(
                type = TransactionFormType.EXPENSE,
                amountText = "5",
                sourceAccount = account("cash", Currency.EGP),
                category = incomeCategory
            )
        ) as ExpenseTransaction

        assertEquals(incomeCategory.id, mapped.categoryId)
    }

    @Test
    fun separateOccurredAtAndCreatedAtKeepRateSnapshotTimestampsAtSubmittedAt() {
        val occurredAt = Instant.parse("2026-12-10T08:30:00Z")
        val submittedAt = Instant.parse("2026-12-16T10:00:00Z")

        val expense = success(
            map(
                type = TransactionFormType.EXPENSE,
                amountText = "10",
                sourceAccount = account("usd", Currency.USD),
                category = category(),
                reportingRateText = "50.25",
                submittedAt = submittedAt,
                occurredAt = occurredAt
            )
        ) as ExpenseTransaction
        assertEquals(occurredAt, expense.occurredAt)
        assertEquals(submittedAt, expense.createdAt)
        assertEquals(submittedAt, expense.reportingRate.recordedAt)

        val transfer = success(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "10",
                receivedAmountText = "500",
                transferRateText = "50",
                sourceAccount = account("usd", Currency.USD),
                destinationAccount = account("egp", Currency.EGP),
                submittedAt = submittedAt,
                occurredAt = occurredAt
            )
        ) as TransferTransaction
        assertEquals(occurredAt, transfer.occurredAt)
        assertEquals(submittedAt, transfer.createdAt)
        assertEquals(submittedAt, transfer.appliedRate?.appliedAt)
    }

    @Test
    fun rejectsFutureOccurredAtAndAcceptsEqualToSubmittedAt() {
        val submittedAt = Instant.parse("2026-12-16T10:00:00Z")
        assertError(
            map(
                type = TransactionFormType.INCOME,
                amountText = "10",
                destinationAccount = account("cash", Currency.EGP),
                submittedAt = submittedAt,
                occurredAt = submittedAt.plusSeconds(1)
            ),
            TransactionFormValidationError.FutureTimestamp
        )

        val exact = success(
            map(
                type = TransactionFormType.INCOME,
                amountText = "10",
                destinationAccount = account("cash", Currency.EGP),
                submittedAt = submittedAt,
                occurredAt = submittedAt
            )
        )
        assertEquals(submittedAt, exact.occurredAt)
    }

    @Test
    fun transferFeeEmptyOrZeroProducesNoFeeWhileOrphanFeeRateIsRejected() {
        val source = account("usd", Currency.USD)
        val destination = account("egp", Currency.EGP)
        listOf(null, "", "   ", "0", "0.00").forEach { feeText ->
            val result = map(
                type = TransactionFormType.TRANSFER,
                amountText = "10",
                receivedAmountText = "500",
                transferRateText = "50",
                sourceAccount = source,
                destinationAccount = destination,
                transferFeeAmountText = feeText
            ) as TransactionFormMappingResult.Success
            assertNull(result.linkedTransferFee)
        }

        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "10",
                receivedAmountText = "500",
                transferRateText = "50",
                sourceAccount = source,
                destinationAccount = destination,
                transferFeeAmountText = "0",
                transferFeeReportingRateText = "50"
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.TRANSFER_FEE_REPORTING_RATE)
        )
    }

    @Test
    fun transferFeeValidatesNegativeMalformedOverflowAndRoundsToZero() {
        val egpSource = account("cash", Currency.EGP)
        val egpDestination = account("bank", Currency.EGP)
        val feesCategory = category(id = "seed-expense-fees", type = CategoryType.EXPENSE)

        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "100",
                sourceAccount = egpSource,
                destinationAccount = egpDestination,
                transferFeeAmountText = "-1",
                transferFeeCategory = feesCategory
            ),
            TransactionFormValidationError.NegativeTransferFee
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "100",
                sourceAccount = egpSource,
                destinationAccount = egpDestination,
                transferFeeAmountText = "abc",
                transferFeeCategory = feesCategory
            ),
            TransactionFormValidationError.InvalidDecimal(TransactionFormField.TRANSFER_FEE)
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "100",
                sourceAccount = egpSource,
                destinationAccount = egpDestination,
                transferFeeAmountText = "99999999999999999999",
                transferFeeCategory = feesCategory
            ),
            TransactionFormValidationError.AmountOverflow(TransactionFormField.TRANSFER_FEE)
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "100",
                sourceAccount = egpSource,
                destinationAccount = egpDestination,
                transferFeeAmountText = "0.001",
                transferFeeCategory = feesCategory
            ),
            TransactionFormValidationError.AmountRoundsToZero(TransactionFormField.TRANSFER_FEE)
        )
    }

    @Test
    fun positiveTransferFeeRequiresExpenseCategoryAndMatchesParentTimestampsAndCurrency() {
        val feeId = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee")
        val occurredAt = Instant.parse("2026-12-12T09:00:00Z")
        val submittedAt = Instant.parse("2026-12-16T10:00:00Z")
        val egpSource = account("cash", Currency.EGP)
        val egpDestination = account("bank", Currency.EGP)
        val usdSource = account("usd", Currency.USD)
        val feesCategory = category(id = "seed-expense-fees", type = CategoryType.EXPENSE)
        val incomeCategory = category(id = "salary", type = CategoryType.INCOME)

        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "100",
                sourceAccount = egpSource,
                destinationAccount = egpDestination,
                transferFeeAmountText = "5",
                transferFeeCategory = null
            ),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.TRANSFER_FEE_CATEGORY)
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "100",
                sourceAccount = egpSource,
                destinationAccount = egpDestination,
                transferFeeAmountText = "5",
                transferFeeCategory = incomeCategory
            ),
            TransactionFormValidationError.InvalidFeeCategoryType
        )
        assertError(
            map(
                type = TransactionFormType.TRANSFER,
                amountText = "100",
                receivedAmountText = "5000",
                transferRateText = "50",
                sourceAccount = usdSource,
                destinationAccount = egpDestination,
                transferFeeAmountText = "2",
                transferFeeCategory = feesCategory,
                transferFeeReportingRateText = null
            ),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.TRANSFER_FEE_REPORTING_RATE)
        )

        val egpResult = map(
            type = TransactionFormType.TRANSFER,
            amountText = "100",
            sourceAccount = egpSource,
            destinationAccount = egpDestination,
            submittedAt = submittedAt,
            occurredAt = occurredAt,
            transferFeeAmountText = "2.50",
            transferFeeCategory = feesCategory,
            transferFeeSubmissionId = feeId
        ) as TransactionFormMappingResult.Success
        val egpFee = egpResult.linkedTransferFee!!
        assertEquals(feeId.toString(), egpFee.id)
        assertEquals(egpResult.transaction.id, egpFee.transferFeeForId)
        assertEquals(egpSource.id, egpFee.sourceAccountId)
        assertEquals(Money(250L, Currency.EGP), egpFee.amount)
        assertEquals(BigDecimal.ONE, egpFee.reportingRate.egpPerUnit)
        assertEquals(occurredAt, egpFee.occurredAt)
        assertEquals(submittedAt, egpFee.createdAt)
        assertEquals(submittedAt, egpFee.reportingRate.recordedAt)
        assertNull(egpFee.note)

        val usdResult = map(
            type = TransactionFormType.TRANSFER,
            amountText = "100",
            receivedAmountText = "5000",
            transferRateText = "50",
            sourceAccount = usdSource,
            destinationAccount = egpDestination,
            submittedAt = submittedAt,
            occurredAt = occurredAt,
            transferFeeAmountText = "2",
            transferFeeCategory = feesCategory,
            transferFeeReportingRateText = "51.5",
            transferFeeSubmissionId = feeId
        ) as TransactionFormMappingResult.Success
        val usdFee = usdResult.linkedTransferFee!!
        assertEquals(Money(200L, Currency.USD), usdFee.amount)
        assertEquals(BigDecimal("51.5"), usdFee.reportingRate.egpPerUnit)
        assertEquals(submittedAt, usdFee.reportingRate.recordedAt)
    }

    @Test
    fun nonTransferTypesRejectTransferFeeFields() {
        val cash = account("cash", Currency.EGP)
        val feesCategory = category(id = "seed-expense-fees", type = CategoryType.EXPENSE)

        assertError(
            map(
                type = TransactionFormType.EXPENSE,
                amountText = "10",
                sourceAccount = cash,
                category = feesCategory,
                transferFeeAmountText = "1"
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.TRANSFER_FEE)
        )
        assertError(
            map(
                type = TransactionFormType.INCOME,
                amountText = "10",
                destinationAccount = cash,
                transferFeeCategory = feesCategory
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.TRANSFER_FEE_CATEGORY)
        )
        assertError(
            map(
                type = TransactionFormType.EXPENSE,
                amountText = "10",
                sourceAccount = cash,
                category = feesCategory,
                transferFeeReportingRateText = "50"
            ),
            TransactionFormValidationError.IrrelevantField(TransactionFormField.TRANSFER_FEE_REPORTING_RATE)
        )
    }

    @Test
    fun incompleteZeroDecimalTransferFeeIsRejectedInsteadOfDiscarded() {
        val source = account("cash", Currency.EGP)
        val destination = account("bank", Currency.EGP)
        val feesCategory = category(id = "seed-expense-fees", type = CategoryType.EXPENSE)

        listOf("0.", "00.", ".0").forEach { incomplete ->
            assertError(
                map(
                    type = TransactionFormType.TRANSFER,
                    amountText = "100",
                    sourceAccount = source,
                    destinationAccount = destination,
                    transferFeeAmountText = incomplete,
                    transferFeeCategory = feesCategory
                ),
                TransactionFormValidationError.InvalidDecimal(TransactionFormField.TRANSFER_FEE)
            )
        }
    }

    @Test
    fun enforcesDeterministicValidationPrecedenceOrder() {
        val cash = account("cash", Currency.EGP)
        val bank = account("bank", Currency.EGP)
        val usd = account("usd", Currency.USD)
        val ny = java.time.ZoneId.of("America/New_York")
        val submittedAt = Instant.parse("2026-07-01T12:00:00Z")

        // 1. Type beats account, amount, occurredAt, and fee errors.
        assertError(
            TransactionFormMapper.map(
                TransactionFormInput(
                    type = null,
                    amountText = "",
                    submissionId = id,
                    submittedAt = submittedAt,
                    occurredAt = submittedAt.plusSeconds(60),
                    transferFeeAmountText = "-1"
                )
            ),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.TYPE)
        )

        // 2. Account selection/constraints beat amount, occurredAt, and fee errors.
        assertError(
            TransactionFormMapper.map(
                TransactionFormInput(
                    type = TransactionFormType.TRANSFER,
                    amountText = "",
                    sourceAccount = cash,
                    destinationAccount = cash,
                    submissionId = id,
                    submittedAt = submittedAt,
                    occurredAt = submittedAt.plusSeconds(60),
                    transferFeeAmountText = "-1"
                )
            ),
            TransactionFormValidationError.SameAccountTransfer
        )

        // 3. Amount beats occurredAt (future or DST gap), transfer fee, and expense category.
        assertError(
            TransactionFormMapper.map(
                TransactionFormInput(
                    type = TransactionFormType.EXPENSE,
                    amountText = "",
                    sourceAccount = cash,
                    category = null,
                    submissionId = id,
                    submittedAt = submittedAt,
                    occurredDate = java.time.LocalDate.of(2026, 3, 8),
                    occurredTime = java.time.LocalTime.of(2, 30),
                    zoneId = ny
                )
            ),
            TransactionFormValidationError.MissingRequiredField(TransactionFormField.AMOUNT)
        )

        // 4. OccurredAt (DST gap and future timestamp) beats transfer fee and remaining business rules.
        assertError(
            TransactionFormMapper.map(
                TransactionFormInput(
                    type = TransactionFormType.TRANSFER,
                    amountText = "100",
                    sourceAccount = cash,
                    destinationAccount = usd,
                    receivedAmountText = "",
                    transferRateText = "",
                    submissionId = id,
                    submittedAt = submittedAt,
                    occurredDate = java.time.LocalDate.of(2026, 3, 8),
                    occurredTime = java.time.LocalTime.of(2, 30),
                    zoneId = ny,
                    transferFeeAmountText = "-1"
                )
            ),
            TransactionFormValidationError.InvalidLocalTimeGap
        )
        assertError(
            TransactionFormMapper.map(
                TransactionFormInput(
                    type = TransactionFormType.TRANSFER,
                    amountText = "100",
                    sourceAccount = cash,
                    destinationAccount = bank,
                    submissionId = id,
                    submittedAt = submittedAt,
                    occurredAt = submittedAt.plusSeconds(60),
                    transferFeeAmountText = "-1"
                )
            ),
            TransactionFormValidationError.FutureTimestamp
        )

        // 5. Transfer fee beats remaining cross-currency business validations (received amount / rate).
        assertError(
            TransactionFormMapper.map(
                TransactionFormInput(
                    type = TransactionFormType.TRANSFER,
                    amountText = "100",
                    sourceAccount = cash,
                    destinationAccount = usd,
                    receivedAmountText = "",
                    transferRateText = "",
                    submissionId = id,
                    submittedAt = submittedAt,
                    transferFeeAmountText = "0."
                )
            ),
            TransactionFormValidationError.InvalidDecimal(TransactionFormField.TRANSFER_FEE)
        )
    }

    private fun map(
        type: TransactionFormType? = TransactionFormType.INCOME,
        amountText: String? = "1",
        receivedAmountText: String? = null,
        reportingRateText: String? = null,
        transferRateText: String? = null,
        note: String? = null,
        sourceAccount: Account? = null,
        destinationAccount: Account? = null,
        category: Category? = null,
        submissionId: UUID = id,
        submittedAt: Instant = timestamp,
        occurredAt: Instant = submittedAt,
        transferFeeAmountText: String? = null,
        transferFeeCategory: Category? = null,
        transferFeeReportingRateText: String? = null,
        transferFeeSubmissionId: UUID? = null
    ) = TransactionFormMapper.map(
        TransactionFormInput(
            type = type,
            amountText = amountText,
            receivedAmountText = receivedAmountText,
            reportingRateText = reportingRateText,
            transferRateText = transferRateText,
            note = note,
            sourceAccount = sourceAccount,
            destinationAccount = destinationAccount,
            category = category,
            submissionId = submissionId,
            submittedAt = submittedAt,
            occurredAt = occurredAt,
            transferFeeAmountText = transferFeeAmountText,
            transferFeeCategory = transferFeeCategory,
            transferFeeReportingRateText = transferFeeReportingRateText,
            transferFeeSubmissionId = transferFeeSubmissionId
        )
    )

    private fun account(id: String, currency: Currency) = Account(
        id = id,
        name = id,
        type = AccountType.CASH,
        currency = currency,
        createdAt = timestamp,
        updatedAt = timestamp
    )

    private fun category(
        id: String = "category",
        type: CategoryType = CategoryType.EXPENSE
    ) = Category(
        id = id,
        name = id,
        type = type,
        createdAt = timestamp,
        updatedAt = timestamp
    )

    private fun success(result: TransactionFormMappingResult): com.ward.expensetracker.domain.model.Transaction {
        assertTrue("Expected mapping success, got $result", result is TransactionFormMappingResult.Success)
        return (result as TransactionFormMappingResult.Success).transaction
    }

    private fun assertError(
        result: TransactionFormMappingResult,
        expected: TransactionFormValidationError
    ) {
        assertTrue("Expected $expected, got $result", result is TransactionFormMappingResult.Failure)
        assertEquals(expected, (result as TransactionFormMappingResult.Failure).error)
    }

    private companion object {
        val id = UUID.fromString("82765412-06a4-42b7-b89f-6c4edceffbc2")
        val timestamp = Instant.parse("2026-12-16T10:00:00Z")
    }
}
