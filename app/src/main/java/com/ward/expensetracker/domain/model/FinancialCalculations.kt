package com.ward.expensetracker.domain.model

/**
 * Snapshot of derived native-currency account balances and per-currency totals.
 * Currencies are strictly separated; no combined cross-currency balance is computed.
 */
data class AccountBalancesSnapshot(
    val balancesByAccountId: Map<String, Money>,
    val totalsByCurrency: Map<Currency, Money>
)

/**
 * Native-currency totals for Income and Expense transactions within a reporting period.
 * Transfers are excluded from both totals and `transactionCount`; active linked transfer fees
 * are included in expenses and counted as separate ledger entries in `transactionCount`.
 */
data class PeriodCurrencyTotals(
    val currency: Currency,
    val totalIncome: Money,
    val totalExpense: Money,
    val net: Money,
    val transactionCount: Int
)

/**
 * Period financial summary with exact intermediate BigDecimal conversion to EGP
 * rounded once at the final total using HALF_UP.
 * `transactionCount` includes active linked transfer fees as separate ledger entries;
 * transfers themselves are excluded from the income/expense summary count.
 */
data class FinancialSummary(
    val totalIncomeEgp: Money,
    val totalExpenseEgp: Money,
    val netEgp: Money,
    val transactionCount: Int,
    val currencyBreakdown: Map<Currency, PeriodCurrencyTotals>
)

/** Typed errors raised when ledger inputs violate financial calculation invariants. */
sealed class FinancialCalculationException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause)

class DuplicateLedgerEntryException(message: String) : FinancialCalculationException(message)

class UnknownAccountReferenceException(message: String) : FinancialCalculationException(message)

class CurrencyMismatchException(message: String) : FinancialCalculationException(message)

class InconsistentTransferFeeException(message: String) : FinancialCalculationException(message)

class MultipleOpeningBalancesException(message: String) : FinancialCalculationException(message)
