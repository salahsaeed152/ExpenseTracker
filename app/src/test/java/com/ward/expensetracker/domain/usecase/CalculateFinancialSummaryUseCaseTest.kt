package com.ward.expensetracker.domain.usecase

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.DuplicateLedgerEntryException
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.PeriodCurrencyTotals
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import java.math.BigDecimal
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculateFinancialSummaryUseCaseTest {
    private val useCase = CalculateFinancialSummaryUseCase()

    @Test
    fun calculatesIncomeExpenseAndActiveTransferFeesWhileExcludingTransfers() {
        val transactions = listOf(
            income("inc-1", "egp", 100_000L, Currency.EGP),
            expense("exp-1", "egp", 25_000L, Currency.EGP),
            transfer("tr-1", "egp", "bank", Money(50_000L, Currency.EGP), Money(50_000L, Currency.EGP)),
            expense("fee-1", "egp", 500L, Currency.EGP, transferFeeForId = "tr-1")
        )

        val summary = useCase(transactions, START, END)

        assertEquals(Money(100_000L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(25_500L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(74_500L, Currency.EGP), summary.netEgp)
        assertEquals(3, summary.transactionCount)
        assertEquals(
            mapOf(
                Currency.EGP to PeriodCurrencyTotals(
                    currency = Currency.EGP,
                    totalIncome = Money(100_000L, Currency.EGP),
                    totalExpense = Money(25_500L, Currency.EGP),
                    net = Money(74_500L, Currency.EGP),
                    transactionCount = 3
                )
            ),
            summary.currencyBreakdown
        )
    }

    @Test
    fun usesEachTransactionsHistoricalReportingRateAndKeepsNativeBreakdownsSeparate() {
        val transactions = listOf(
            // 10.00 USD * 48.00 = 480.00 EGP
            income("usd-inc", "usd", 1_000L, Currency.USD, rate = "48"),
            // 10.00 USD * 50.50 = 505.00 EGP
            expense("usd-exp", "usd", 1_000L, Currency.USD, rate = "50.5"),
            // 20.00 SAR * 13.00 = 260.00 EGP
            expense("sar-exp", "sar", 2_000L, Currency.SAR, rate = "13"),
            // Cross-currency transfer must never affect summary totals.
            transfer(
                id = "tr-fx",
                sourceId = "usd",
                destId = "sar",
                sent = Money(500L, Currency.USD),
                received = Money(1_875L, Currency.SAR),
                rate = TransferRateSnapshot(Currency.USD, Currency.SAR, BigDecimal("3.75"), IN_PERIOD)
            )
        )

        val summary = useCase(transactions, START, END)

        assertEquals(Money(48_000L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(76_500L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(-28_500L, Currency.EGP), summary.netEgp)
        assertEquals(3, summary.transactionCount)
        assertEquals(
            PeriodCurrencyTotals(
                currency = Currency.USD,
                totalIncome = Money(1_000L, Currency.USD),
                totalExpense = Money(1_000L, Currency.USD),
                net = Money(0L, Currency.USD),
                transactionCount = 2
            ),
            summary.currencyBreakdown[Currency.USD]
        )
        assertEquals(
            PeriodCurrencyTotals(
                currency = Currency.SAR,
                totalIncome = Money(0L, Currency.SAR),
                totalExpense = Money(2_000L, Currency.SAR),
                net = Money(-2_000L, Currency.SAR),
                transactionCount = 1
            ),
            summary.currencyBreakdown[Currency.SAR]
        )
    }

    @Test
    fun excludesVoidedTransactionsAndFeesWhoseVoidedParentIsOutsidePeriod() {
        val parentBeforePeriod = transfer(
            id = "tr-old-void",
            sourceId = "egp",
            destId = "bank",
            sent = Money(10_000L, Currency.EGP),
            received = Money(10_000L, Currency.EGP),
            occurredAt = BEFORE_START,
            voidedAt = IN_PERIOD
        )
        val feeInsidePeriodForOldParent = expense(
            id = "fee-old-parent",
            accountId = "egp",
            minorUnits = 750L,
            currency = Currency.EGP,
            occurredAt = IN_PERIOD,
            transferFeeForId = "tr-old-void"
        )
        val parentAfterPeriod = transfer(
            id = "tr-future-void",
            sourceId = "egp",
            destId = "bank",
            sent = Money(5_000L, Currency.EGP),
            received = Money(5_000L, Currency.EGP),
            occurredAt = END,
            voidedAt = AFTER_END
        )
        val feeInsidePeriodForFutureParent = expense(
            id = "fee-future-parent",
            accountId = "egp",
            minorUnits = 300L,
            currency = Currency.EGP,
            occurredAt = IN_PERIOD,
            transferFeeForId = "tr-future-void"
        )
        val voidedIncome = income("inc-void", "egp", 90_000L, Currency.EGP, voidedAt = AFTER_END)
        val validExpense = expense("exp-ok", "egp", 1_200L, Currency.EGP)

        val summary = useCase(
            transactions = listOf(
                parentBeforePeriod,
                feeInsidePeriodForOldParent,
                parentAfterPeriod,
                feeInsidePeriodForFutureParent,
                voidedIncome,
                validExpense
            ),
            periodStartInclusive = START,
            periodEndExclusive = END
        )

        assertEquals(Money(0L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(1_200L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(-1_200L, Currency.EGP), summary.netEgp)
        assertEquals(1, summary.transactionCount)
    }

    @Test
    fun enforcesHalfOpenPeriodBoundariesOnOccurredAt() {
        val transactions = listOf(
            income("before", "egp", 100L, Currency.EGP, occurredAt = START.minusMillis(1)),
            income("at-start", "egp", 200L, Currency.EGP, occurredAt = START),
            expense("before-end", "egp", 50L, Currency.EGP, occurredAt = END.minusMillis(1)),
            expense("at-end", "egp", 400L, Currency.EGP, occurredAt = END)
        )

        val summary = useCase(transactions, START, END)

        assertEquals(Money(200L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(50L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(150L, Currency.EGP), summary.netEgp)
        assertEquals(2, summary.transactionCount)
    }

    @Test
    fun aggregatesExactBigDecimalBeforeRoundingFinalTotalsHalfUp() {
        // Each 0.01 USD at rate 0.4 = 0.004 EGP (would round to 0.00 individually).
        // Combined exact total = 0.008 EGP -> rounds HALF_UP once to 0.01 EGP (1 minor unit).
        val twoSubPiastreExpenses = listOf(
            expense("e1", "usd", 1L, Currency.USD, rate = "0.4"),
            expense("e2", "usd", 1L, Currency.USD, rate = "0.4")
        )
        // 0.01 USD at rate 0.5 = 0.005 EGP exact tie -> rounds HALF_UP to 0.01 EGP (1 minor unit).
        val tieIncome = income("i1", "usd", 1L, Currency.USD, rate = "0.5")

        val summary = useCase(twoSubPiastreExpenses + tieIncome, START, END)

        assertEquals(Money(1L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(1L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(0L, Currency.EGP), summary.netEgp)
        assertEquals(3, summary.transactionCount)
    }

    @Test
    fun emptyPeriodReturnsZeroTotalsAndEmptyBreakdown() {
        val summary = useCase(emptyList(), START, END)

        assertEquals(Money(0L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(0L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(0L, Currency.EGP), summary.netEgp)
        assertEquals(0, summary.transactionCount)
        assertTrue(summary.currencyBreakdown.isEmpty())
    }

    @Test
    fun rejectsInvalidPeriodsAndInconsistentLedgerDataAndOverflows() {
        assertThrows(IllegalArgumentException::class.java) {
            useCase(emptyList(), START, START)
        }
        assertThrows(IllegalArgumentException::class.java) {
            useCase(emptyList(), END, START)
        }
        assertThrows(DuplicateLedgerEntryException::class.java) {
            useCase(
                listOf(income("dup", "egp", 100L, Currency.EGP), income("dup", "egp", 200L, Currency.EGP)),
                START,
                END
            )
        }
        assertThrows(InconsistentTransferFeeException::class.java) {
            useCase(
                listOf(expense("fee", "egp", 100L, Currency.EGP, transferFeeForId = "missing")),
                START,
                END
            )
        }
        assertThrows(ArithmeticException::class.java) {
            useCase(
                listOf(
                    income("huge-1", "usd", Long.MAX_VALUE, Currency.USD, rate = "50"),
                    income("huge-2", "usd", 1L, Currency.USD, rate = "50")
                ),
                START,
                END
            )
        }
    }

    @Test
    fun rejectsDuplicateTransferFeesForSameTransferAcrossFullLedger() {
        val parentBeforePeriod = transfer(
            id = "tr-1",
            sourceId = "egp",
            destId = "bank",
            sent = Money(5_000L, Currency.EGP),
            received = Money(5_000L, Currency.EGP),
            occurredAt = BEFORE_START
        )
        val feeInPeriod = expense("fee-1", "egp", 200L, Currency.EGP, occurredAt = IN_PERIOD, transferFeeForId = "tr-1")
        val feeAfterPeriod = expense("fee-2", "egp", 300L, Currency.EGP, occurredAt = END, transferFeeForId = "tr-1")

        assertThrows(InconsistentTransferFeeException::class.java) {
            useCase(listOf(parentBeforePeriod, feeInPeriod, feeAfterPeriod), START, END)
        }
    }

    @Test
    fun throwsArithmeticExceptionFromMoneyFromMajorUnitsOnSingleTransactionEgpOverflow() {
        val singleHugeUsdIncome = income("huge-single", "usd", Long.MAX_VALUE, Currency.USD, rate = "50")

        val exception = assertThrows(ArithmeticException::class.java) {
            useCase(listOf(singleHugeUsdIncome), START, END)
        }

        // Single transaction passes native Math.addExact(0L, Long.MAX_VALUE); failure must come from Money.fromMajorUnits / longValueExact.
        assertTrue(
            "Expected overflow in BigDecimal.longValueExact, got: ${exception.stackTrace.take(5).joinToString()}",
            exception.stackTrace.any { it.className == "java.math.BigDecimal" && it.methodName == "longValueExact" }
        )
        assertTrue(
            "Expected overflow via Money.fromMajorUnits, got: ${exception.stackTrace.take(5).joinToString()}",
            exception.stackTrace.any { it.methodName == "fromMajorUnits" }
        )
    }

    @Test
    fun includesValidTransferFeeOnCrossCurrencyTransferWhileExcludingTransfer() {
        val fxTransfer = transfer(
            id = "tr-fx",
            sourceId = "usd",
            destId = "egp",
            sent = Money(10_000L, Currency.USD),
            received = Money(500_000L, Currency.EGP),
            rate = TransferRateSnapshot(Currency.USD, Currency.EGP, BigDecimal("50"), IN_PERIOD)
        )
        val fee = expense("fee-fx", "usd", 500L, Currency.USD, rate = "50", transferFeeForId = "tr-fx")

        val summary = useCase(listOf(fxTransfer, fee), START, END)

        assertEquals(Money(0L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(25_000L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(-25_000L, Currency.EGP), summary.netEgp)
        assertEquals(1, summary.transactionCount)
        assertEquals(
            PeriodCurrencyTotals(
                currency = Currency.USD,
                totalIncome = Money(0L, Currency.USD),
                totalExpense = Money(500L, Currency.USD),
                net = Money(-500L, Currency.USD),
                transactionCount = 1
            ),
            summary.currencyBreakdown[Currency.USD]
        )
    }

    @Test
    fun excludesVoidedTransferFeeWhenParentTransferIsActive() {
        val activeTransfer = transfer(
            id = "tr-active",
            sourceId = "egp",
            destId = "bank",
            sent = Money(10_000L, Currency.EGP),
            received = Money(10_000L, Currency.EGP),
            occurredAt = IN_PERIOD
        )
        val voidedFee = expense(
            id = "fee-void",
            accountId = "egp",
            minorUnits = 400L,
            currency = Currency.EGP,
            occurredAt = IN_PERIOD,
            voidedAt = AFTER_END,
            transferFeeForId = "tr-active"
        )

        val summary = useCase(listOf(activeTransfer, voidedFee), START, END)

        assertEquals(Money(0L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(0L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(0L, Currency.EGP), summary.netEgp)
        assertEquals(0, summary.transactionCount)
        assertTrue(summary.currencyBreakdown.isEmpty())
    }

    private fun income(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        rate: String = if (currency == Currency.EGP) "1" else "50",
        occurredAt: Instant = IN_PERIOD,
        voidedAt: Instant? = null
    ) = IncomeTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = CREATED,
        voidedAt = voidedAt,
        destinationAccountId = accountId,
        amount = Money(minorUnits, currency),
        reportingRate = ReportingRateSnapshot(currency, BigDecimal(rate), occurredAt)
    )

    private fun expense(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        rate: String = if (currency == Currency.EGP) "1" else "50",
        occurredAt: Instant = IN_PERIOD,
        voidedAt: Instant? = null,
        transferFeeForId: String? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = CREATED,
        voidedAt = voidedAt,
        sourceAccountId = accountId,
        amount = Money(minorUnits, currency),
        categoryId = "cat",
        transferFeeForId = transferFeeForId,
        reportingRate = ReportingRateSnapshot(currency, BigDecimal(rate), occurredAt)
    )

    private fun transfer(
        id: String,
        sourceId: String,
        destId: String,
        sent: Money,
        received: Money,
        rate: TransferRateSnapshot? = null,
        occurredAt: Instant = IN_PERIOD,
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = CREATED,
        voidedAt = voidedAt,
        sourceAccountId = sourceId,
        destinationAccountId = destId,
        sentAmount = sent,
        receivedAmount = received,
        appliedRate = rate
    )

    private companion object {
        val CREATED: Instant = Instant.parse("2026-11-01T00:00:00Z")
        val BEFORE_START: Instant = Instant.parse("2026-11-30T23:59:59Z")
        val START: Instant = Instant.parse("2026-12-01T00:00:00Z")
        val IN_PERIOD: Instant = Instant.parse("2026-12-15T12:00:00Z")
        val END: Instant = Instant.parse("2027-01-01T00:00:00Z")
        val AFTER_END: Instant = Instant.parse("2027-01-02T00:00:00Z")
    }
}
