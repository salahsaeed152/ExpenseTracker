package com.ward.expensetracker.feature.reports.domain.model

import com.ward.expensetracker.domain.model.AccountBalancesSnapshot
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.FinancialCalculationException
import com.ward.expensetracker.domain.model.FinancialSummary
import com.ward.expensetracker.domain.model.Money
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Aggregated category breakdown item converted to EGP using each transaction's historical
 * reporting rate, keeping native-currency sums strictly separated per currency.
 */
data class CategoryBreakdownItem(
    val categoryId: String?,
    val categoryName: String?,
    val isArchived: Boolean,
    val isUnavailable: Boolean,
    val totalEgp: Money,
    val percentage: BigDecimal,
    val fraction: Float,
    val transactionCount: Int,
    val nativeCurrencyTotals: Map<Currency, Money>
)

/**
 * Single daily or monthly trend bucket in the reporting period.
 * Amounts are accumulated as exact BigDecimal EGP values and rounded once HALF_UP.
 */
data class TrendBucket(
    val bucketDate: LocalDate,
    val incomeEgp: Money,
    val expenseEgp: Money,
    val netEgp: Money,
    val transactionCount: Int
)

/**
 * Strictly native-currency period flow and optional end-of-period balance for an account.
 */
data class AccountPeriodSummary(
    val accountId: String,
    val accountName: String,
    val accountType: AccountType,
    val currency: Currency,
    val isArchived: Boolean,
    val periodIncome: Money,
    val periodExpense: Money,
    val periodTransferIn: Money,
    val periodTransferOut: Money,
    val periodInflow: Money,
    val periodOutflow: Money,
    val periodTransactionCount: Int,
    val endOfPeriodBalance: Money?
)

/**
 * Complete period financial report computed in a single validated pass over the full ledger.
 *
 * [summary] always matches `CalculateFinancialSummaryUseCase` semantics identically.
 * [balancesSnapshot] matches `CalculateAccountBalancesUseCase(..., asOfExclusive = period.endExclusive)`
 * identically when accounts and opening balances are provided and valid.
 */
data class FinancialReport(
    val period: ReportPeriod,
    val summary: FinancialSummary,
    val usesForeignCurrency: Boolean,
    val expenseByCategory: List<CategoryBreakdownItem>,
    val incomeByCategory: List<CategoryBreakdownItem>,
    val trends: List<TrendBucket>,
    val accountSummaries: List<AccountPeriodSummary>,
    val balancesSnapshot: AccountBalancesSnapshot?,
    val balancesError: FinancialCalculationException?,
    val hasExpenseCategoryRoundingDiff: Boolean,
    val hasIncomeCategoryRoundingDiff: Boolean,
    val hasTrendRoundingDiff: Boolean,
    val transferCountInPeriod: Int,
    val hasExpensePercentageRoundingDiff: Boolean = false,
    val hasIncomePercentageRoundingDiff: Boolean = false
) {
    val isEmptyPeriod: Boolean
        get() = summary.transactionCount == 0 && transferCountInPeriod == 0
}
