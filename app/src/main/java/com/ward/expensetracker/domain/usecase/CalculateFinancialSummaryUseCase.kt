package com.ward.expensetracker.domain.usecase

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.FinancialSummary
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.PeriodCurrencyTotals
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import java.math.BigDecimal
import java.time.Instant
import java.util.EnumMap
import javax.inject.Inject

/**
 * Computes Income and Expense summaries for a half-open [periodStartInclusive, periodEndExclusive)
 * interval over `occurredAt` using the full transaction ledger so voided parent transfers outside
 * the requested period still exclude their linked fees.
 *
 * Intermediate EGP conversions use exact BigDecimal arithmetic; final EGP income and expense
 * totals are rounded once using HALF_UP (via [Money.fromMajorUnits]), and netEgp equals
 * totalIncomeEgp - totalExpenseEgp.
 */
class CalculateFinancialSummaryUseCase @Inject constructor() {
    operator fun invoke(
        transactions: List<Transaction>,
        periodStartInclusive: Instant,
        periodEndExclusive: Instant
    ): FinancialSummary {
        require(periodStartInclusive.isBefore(periodEndExclusive)) {
            "periodStartInclusive ($periodStartInclusive) must precede periodEndExclusive ($periodEndExclusive)"
        }

        val voidedTransferIds = LedgerCalculationSupport.validateLedgerAndFindVoidedTransferIds(transactions)

        var totalIncomeEgpExact = BigDecimal.ZERO
        var totalExpenseEgpExact = BigDecimal.ZERO
        var transactionCount = 0
        val currencyAccumulators = EnumMap<Currency, MutableCurrencyAccumulator>(Currency::class.java)

        for (transaction in transactions) {
            if (LedgerCalculationSupport.isExcludedFromCalculations(transaction, voidedTransferIds)) {
                continue
            }
            if (transaction.occurredAt.isBefore(periodStartInclusive) ||
                !transaction.occurredAt.isBefore(periodEndExclusive)
            ) {
                continue
            }

            when (transaction) {
                is IncomeTransaction -> {
                    totalIncomeEgpExact = totalIncomeEgpExact.add(
                        toExactEgpMajorUnits(transaction.amount, transaction.reportingRate)
                    )
                    val accumulator = currencyAccumulators.getOrPut(transaction.amount.currency) {
                        MutableCurrencyAccumulator()
                    }
                    accumulator.incomeMinor = Math.addExact(accumulator.incomeMinor, transaction.amount.minorUnits)
                    accumulator.count = Math.addExact(accumulator.count, 1)
                    transactionCount = Math.addExact(transactionCount, 1)
                }

                is ExpenseTransaction -> {
                    totalExpenseEgpExact = totalExpenseEgpExact.add(
                        toExactEgpMajorUnits(transaction.amount, transaction.reportingRate)
                    )
                    val accumulator = currencyAccumulators.getOrPut(transaction.amount.currency) {
                        MutableCurrencyAccumulator()
                    }
                    accumulator.expenseMinor = Math.addExact(accumulator.expenseMinor, transaction.amount.minorUnits)
                    accumulator.count = Math.addExact(accumulator.count, 1)
                    transactionCount = Math.addExact(transactionCount, 1)
                }

                is TransferTransaction -> Unit // Transfers are excluded from Income/Expense summaries.
            }
        }

        val totalIncomeEgp = Money.fromMajorUnits(totalIncomeEgpExact, Currency.EGP)
        val totalExpenseEgp = Money.fromMajorUnits(totalExpenseEgpExact, Currency.EGP)
        val netEgp = Money(
            minorUnits = Math.subtractExact(totalIncomeEgp.minorUnits, totalExpenseEgp.minorUnits),
            currency = Currency.EGP
        )

        val currencyBreakdown = currencyAccumulators.mapValues { (currency, accumulator) ->
            PeriodCurrencyTotals(
                currency = currency,
                totalIncome = Money(accumulator.incomeMinor, currency),
                totalExpense = Money(accumulator.expenseMinor, currency),
                net = Money(Math.subtractExact(accumulator.incomeMinor, accumulator.expenseMinor), currency),
                transactionCount = accumulator.count
            )
        }

        return FinancialSummary(
            totalIncomeEgp = totalIncomeEgp,
            totalExpenseEgp = totalExpenseEgp,
            netEgp = netEgp,
            transactionCount = transactionCount,
            currencyBreakdown = currencyBreakdown
        )
    }

    private fun toExactEgpMajorUnits(
        amount: Money,
        reportingRate: ReportingRateSnapshot
    ): BigDecimal {
        val majorUnits = BigDecimal.valueOf(amount.minorUnits, amount.currency.minorUnitDigits)
        return majorUnits.multiply(reportingRate.egpPerUnit)
    }

    private class MutableCurrencyAccumulator(
        var incomeMinor: Long = 0L,
        var expenseMinor: Long = 0L,
        var count: Int = 0
    )
}
