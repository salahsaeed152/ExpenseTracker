package com.ward.expensetracker.feature.reports.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountBalancesSnapshot
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.CurrencyMismatchException
import com.ward.expensetracker.domain.model.DuplicateLedgerEntryException
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.FinancialCalculationException
import com.ward.expensetracker.domain.model.FinancialSummary
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.MultipleOpeningBalancesException
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.PeriodCurrencyTotals
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.model.UnknownAccountReferenceException
import com.ward.expensetracker.domain.usecase.LedgerCalculationSupport
import com.ward.expensetracker.feature.reports.domain.model.AccountPeriodSummary
import com.ward.expensetracker.feature.reports.domain.model.CategoryBreakdownItem
import com.ward.expensetracker.feature.reports.domain.model.FinancialReport
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.model.TrendBucket
import com.ward.expensetracker.feature.reports.domain.model.TrendGranularity
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.util.EnumMap
import javax.inject.Inject

/**
 * Single-pass validated calculator producing [FinancialReport] (summary, category breakdowns,
 * time-series trends, native-currency account flows, and optional end-of-period account balances).
 *
 * Calls [LedgerCalculationSupport.validateLedgerAndFindVoidedTransferIds] exactly **once** per
 * invocation, avoiding duplicate full-ledger validation while preserving bit-for-bit parity with
 * `CalculateFinancialSummaryUseCase` and `CalculateAccountBalancesUseCase`.
 */
class CalculateFinancialReportUseCase @Inject constructor() {
    operator fun invoke(
        transactions: List<Transaction>,
        period: ReportPeriod,
        accounts: List<Account> = emptyList(),
        categories: List<Category> = emptyList(),
        openingBalances: List<OpeningBalance> = emptyList(),
        categoriesObserved: Boolean = categories.isNotEmpty(),
        includeBalances: Boolean = true
    ): FinancialReport {
        val periodStartInclusive = period.startInclusive
        val periodEndExclusive = period.endExclusive
        require(periodStartInclusive.isBefore(periodEndExclusive)) {
            "periodStartInclusive ($periodStartInclusive) must precede periodEndExclusive ($periodEndExclusive)"
        }

        // Single shared full-ledger validation pass for both summary/analytics and account balances.
        val voidedTransferIds = LedgerCalculationSupport.validateLedgerAndFindVoidedTransferIds(transactions)

        val accountsById = LinkedHashMap<String, Account>(accounts.size)
        val categoriesById = categories.associateBy(Category::id)

        // Prepare end-of-period balance accumulator matching CalculateAccountBalancesUseCase rules.
        var balanceFailure: FinancialCalculationException? = null
        val balanceMinorByAccountId = if (includeBalances) {
            try {
                prepareBalanceAccumulators(
                    accounts = accounts,
                    openingBalances = openingBalances,
                    asOfExclusive = periodEndExclusive,
                    accountsByIdOut = accountsById
                )
            } catch (failure: FinancialCalculationException) {
                balanceFailure = failure
                // Still index valid accounts for display names when possible.
                for (account in accounts) {
                    accountsById.putIfAbsent(account.id, account)
                }
                null
            }
        } else {
            for (account in accounts) {
                accountsById.putIfAbsent(account.id, account)
            }
            null
        }

        var totalIncomeEgpExact = BigDecimal.ZERO
        var totalExpenseEgpExact = BigDecimal.ZERO
        var transactionCount = 0
        var transferCountInPeriod = 0
        var usesForeignCurrency = false

        val currencyAccumulators = EnumMap<Currency, MutableCurrencyAccumulator>(Currency::class.java)
        val expenseCategoryAccumulators = LinkedHashMap<String, MutableCategoryAccumulator>()
        val incomeCategoryAccumulators = LinkedHashMap<String?, MutableCategoryAccumulator>()
        val accountFlowAccumulators = LinkedHashMap<String, MutableAccountFlowAccumulator>(accountsById.size)
        val trendAccumulators = initializeTrendBuckets(period)

        for (transaction in transactions) {
            // Balance reference/currency validation must run on ALL ledger rows (even voided/out-of-period),
            // matching CalculateAccountBalancesUseCase semantics exactly.
            if (balanceMinorByAccountId != null && balanceFailure == null) {
                try {
                    validateTransactionForBalances(accountsById, transaction)
                } catch (failure: FinancialCalculationException) {
                    balanceFailure = failure
                }
            }

            if (LedgerCalculationSupport.isExcludedFromCalculations(transaction, voidedTransferIds)) {
                continue
            }

            // Update end-of-period account balances (all active entries strictly before endExclusive).
            if (balanceMinorByAccountId != null &&
                balanceFailure == null &&
                transaction.occurredAt.isBefore(periodEndExclusive)
            ) {
                applyTransactionToBalances(balanceMinorByAccountId, transaction)
            }

            // Update period report metrics (only active entries inside [startInclusive, endExclusive)).
            if (transaction.occurredAt.isBefore(periodStartInclusive) ||
                !transaction.occurredAt.isBefore(periodEndExclusive)
            ) {
                continue
            }

            val bucketDate = resolveBucketDate(transaction, period)

            when (transaction) {
                is IncomeTransaction -> {
                    val egpExact = toExactEgpMajorUnits(transaction.amount, transaction.reportingRate)
                    totalIncomeEgpExact = totalIncomeEgpExact.add(egpExact)
                    if (transaction.amount.currency != Currency.EGP) {
                        usesForeignCurrency = true
                    }

                    val currencyAcc = currencyAccumulators.getOrPut(transaction.amount.currency) {
                        MutableCurrencyAccumulator()
                    }
                    currencyAcc.incomeMinor = Math.addExact(currencyAcc.incomeMinor, transaction.amount.minorUnits)
                    currencyAcc.count = Math.addExact(currencyAcc.count, 1)
                    transactionCount = Math.addExact(transactionCount, 1)

                    val catAcc = incomeCategoryAccumulators.getOrPut(transaction.categoryId) {
                        MutableCategoryAccumulator()
                    }
                    catAcc.add(egpExact, transaction.amount)

                    trendAccumulators[bucketDate]?.let { bucket ->
                        bucket.incomeEgpExact = bucket.incomeEgpExact.add(egpExact)
                        bucket.count = Math.addExact(bucket.count, 1)
                    }

                    accountFlowAccumulators.getOrPut(transaction.destinationAccountId) {
                        MutableAccountFlowAccumulator()
                    }.addIncome(transaction.amount.minorUnits)
                }

                is ExpenseTransaction -> {
                    val egpExact = toExactEgpMajorUnits(transaction.amount, transaction.reportingRate)
                    totalExpenseEgpExact = totalExpenseEgpExact.add(egpExact)
                    if (transaction.amount.currency != Currency.EGP) {
                        usesForeignCurrency = true
                    }

                    val currencyAcc = currencyAccumulators.getOrPut(transaction.amount.currency) {
                        MutableCurrencyAccumulator()
                    }
                    currencyAcc.expenseMinor = Math.addExact(currencyAcc.expenseMinor, transaction.amount.minorUnits)
                    currencyAcc.count = Math.addExact(currencyAcc.count, 1)
                    transactionCount = Math.addExact(transactionCount, 1)

                    val catAcc = expenseCategoryAccumulators.getOrPut(transaction.categoryId) {
                        MutableCategoryAccumulator()
                    }
                    catAcc.add(egpExact, transaction.amount)

                    trendAccumulators[bucketDate]?.let { bucket ->
                        bucket.expenseEgpExact = bucket.expenseEgpExact.add(egpExact)
                        bucket.count = Math.addExact(bucket.count, 1)
                    }

                    accountFlowAccumulators.getOrPut(transaction.sourceAccountId) {
                        MutableAccountFlowAccumulator()
                    }.addExpense(transaction.amount.minorUnits)
                }

                is TransferTransaction -> {
                    // Transfers are excluded from Income/Expense/Category/Trend summaries and transactionCount,
                    // but tracked in native-currency account transfer flows.
                    transferCountInPeriod = Math.addExact(transferCountInPeriod, 1)
                    accountFlowAccumulators.getOrPut(transaction.sourceAccountId) {
                        MutableAccountFlowAccumulator()
                    }.addTransferOut(transaction.sentAmount.minorUnits)
                    accountFlowAccumulators.getOrPut(transaction.destinationAccountId) {
                        MutableAccountFlowAccumulator()
                    }.addTransferIn(transaction.receivedAmount.minorUnits)
                }
            }
        }

        val totalIncomeEgp = Money.fromMajorUnits(totalIncomeEgpExact, Currency.EGP)
        val totalExpenseEgp = Money.fromMajorUnits(totalExpenseEgpExact, Currency.EGP)
        val netEgp = Money(
            minorUnits = Math.subtractExact(totalIncomeEgp.minorUnits, totalExpenseEgp.minorUnits),
            currency = Currency.EGP
        )

        val currencyBreakdown = currencyAccumulators.mapValues { (currency, acc) ->
            PeriodCurrencyTotals(
                currency = currency,
                totalIncome = Money(acc.incomeMinor, currency),
                totalExpense = Money(acc.expenseMinor, currency),
                net = Money(Math.subtractExact(acc.incomeMinor, acc.expenseMinor), currency),
                transactionCount = acc.count
            )
        }

        val summary = FinancialSummary(
            totalIncomeEgp = totalIncomeEgp,
            totalExpenseEgp = totalExpenseEgp,
            netEgp = netEgp,
            transactionCount = transactionCount,
            currencyBreakdown = currencyBreakdown
        )

        val expenseByCategory = buildCategoryItems(
            accumulators = expenseCategoryAccumulators,
            totalEgpExact = totalExpenseEgpExact,
            categoriesById = categoriesById,
            categoriesObserved = categoriesObserved
        )
        val incomeByCategory = buildCategoryItems(
            accumulators = incomeCategoryAccumulators,
            totalEgpExact = totalIncomeEgpExact,
            categoriesById = categoriesById,
            categoriesObserved = categoriesObserved
        )

        val trends = trendAccumulators.entries.map { (date, acc) ->
            val income = Money.fromMajorUnits(acc.incomeEgpExact, Currency.EGP)
            val expense = Money.fromMajorUnits(acc.expenseEgpExact, Currency.EGP)
            TrendBucket(
                bucketDate = date,
                incomeEgp = income,
                expenseEgp = expense,
                netEgp = Money(Math.subtractExact(income.minorUnits, expense.minorUnits), Currency.EGP),
                transactionCount = acc.count
            )
        }

        val balancesSnapshot = if (balanceMinorByAccountId != null && balanceFailure == null) {
            buildBalancesSnapshot(accountsById, balanceMinorByAccountId)
        } else {
            null
        }

        val accountSummaries = buildAccountSummaries(
            accountsById = accountsById,
            accountFlows = accountFlowAccumulators,
            balancesSnapshot = balancesSnapshot
        )

        val expenseCategoryRoundedSum = expenseByCategory.fold(0L) { sum, item ->
            Math.addExact(sum, item.totalEgp.minorUnits)
        }
        val incomeCategoryRoundedSum = incomeByCategory.fold(0L) { sum, item ->
            Math.addExact(sum, item.totalEgp.minorUnits)
        }
        val trendIncomeRoundedSum = trends.fold(0L) { sum, bucket ->
            Math.addExact(sum, bucket.incomeEgp.minorUnits)
        }
        val trendExpenseRoundedSum = trends.fold(0L) { sum, bucket ->
            Math.addExact(sum, bucket.expenseEgp.minorUnits)
        }

        val expensePercentageSum = expenseByCategory.fold(BigDecimal.ZERO) { sum, item ->
            sum.add(item.percentage)
        }
        val incomePercentageSum = incomeByCategory.fold(BigDecimal.ZERO) { sum, item ->
            sum.add(item.percentage)
        }

        return FinancialReport(
            period = period,
            summary = summary,
            usesForeignCurrency = usesForeignCurrency,
            expenseByCategory = expenseByCategory,
            incomeByCategory = incomeByCategory,
            trends = trends,
            accountSummaries = accountSummaries,
            balancesSnapshot = balancesSnapshot,
            balancesError = balanceFailure,
            hasExpenseCategoryRoundingDiff = expenseByCategory.isNotEmpty() &&
                expenseCategoryRoundedSum != totalExpenseEgp.minorUnits,
            hasIncomeCategoryRoundingDiff = incomeByCategory.isNotEmpty() &&
                incomeCategoryRoundedSum != totalIncomeEgp.minorUnits,
            hasTrendRoundingDiff = (trendIncomeRoundedSum != totalIncomeEgp.minorUnits) ||
                (trendExpenseRoundedSum != totalExpenseEgp.minorUnits),
            transferCountInPeriod = transferCountInPeriod,
            hasExpensePercentageRoundingDiff = expenseByCategory.isNotEmpty() &&
                totalExpenseEgpExact.signum() > 0 &&
                expensePercentageSum.compareTo(ONE_HUNDRED) != 0,
            hasIncomePercentageRoundingDiff = incomeByCategory.isNotEmpty() &&
                totalIncomeEgpExact.signum() > 0 &&
                incomePercentageSum.compareTo(ONE_HUNDRED) != 0
        )
    }

    private fun prepareBalanceAccumulators(
        accounts: List<Account>,
        openingBalances: List<OpeningBalance>,
        asOfExclusive: java.time.Instant,
        accountsByIdOut: LinkedHashMap<String, Account>
    ): LinkedHashMap<String, Long> {
        val minorUnitsByAccountId = LinkedHashMap<String, Long>(accounts.size)
        for (account in accounts) {
            if (accountsByIdOut.put(account.id, account) != null) {
                throw DuplicateLedgerEntryException("Duplicate account ID: '${account.id}'")
            }
            minorUnitsByAccountId[account.id] = 0L
        }

        val openingBalanceIds = HashSet<String>(openingBalances.size)
        val accountsWithOpeningBalance = HashSet<String>(openingBalances.size)
        for (openingBalance in openingBalances) {
            if (!openingBalanceIds.add(openingBalance.id)) {
                throw DuplicateLedgerEntryException(
                    "Duplicate opening balance ID: '${openingBalance.id}'"
                )
            }
            if (!accountsWithOpeningBalance.add(openingBalance.accountId)) {
                throw MultipleOpeningBalancesException(
                    "Multiple opening balances found for account '${openingBalance.accountId}'"
                )
            }
            val account = accountsByIdOut[openingBalance.accountId]
                ?: throw UnknownAccountReferenceException(
                    "Opening balance '${openingBalance.id}' references unknown account '${openingBalance.accountId}'"
                )
            ensureCurrencyMatches(
                account = account,
                currency = openingBalance.amount.currency,
                context = "Opening balance '${openingBalance.id}'"
            )
            if (openingBalance.effectiveAt.isBefore(asOfExclusive)) {
                minorUnitsByAccountId[account.id] = Math.addExact(
                    minorUnitsByAccountId.getValue(account.id),
                    openingBalance.amount.minorUnits
                )
            }
        }
        return minorUnitsByAccountId
    }

    private fun validateTransactionForBalances(
        accountsById: Map<String, Account>,
        transaction: Transaction
    ) {
        when (transaction) {
            is IncomeTransaction -> {
                val destination = requireAccount(accountsById, transaction.destinationAccountId, transaction.id)
                ensureCurrencyMatches(destination, transaction.amount.currency, "Transaction '${transaction.id}'")
            }

            is ExpenseTransaction -> {
                val source = requireAccount(accountsById, transaction.sourceAccountId, transaction.id)
                ensureCurrencyMatches(source, transaction.amount.currency, "Transaction '${transaction.id}'")
            }

            is TransferTransaction -> {
                val source = requireAccount(accountsById, transaction.sourceAccountId, transaction.id)
                val destination = requireAccount(accountsById, transaction.destinationAccountId, transaction.id)
                ensureCurrencyMatches(source, transaction.sentAmount.currency, "Transfer '${transaction.id}' sent amount")
                ensureCurrencyMatches(destination, transaction.receivedAmount.currency, "Transfer '${transaction.id}' received amount")
            }
        }
    }

    private fun applyTransactionToBalances(
        balances: MutableMap<String, Long>,
        transaction: Transaction
    ) {
        when (transaction) {
            is IncomeTransaction -> {
                balances[transaction.destinationAccountId] = Math.addExact(
                    balances.getValue(transaction.destinationAccountId),
                    transaction.amount.minorUnits
                )
            }

            is ExpenseTransaction -> {
                balances[transaction.sourceAccountId] = Math.subtractExact(
                    balances.getValue(transaction.sourceAccountId),
                    transaction.amount.minorUnits
                )
            }

            is TransferTransaction -> {
                balances[transaction.sourceAccountId] = Math.subtractExact(
                    balances.getValue(transaction.sourceAccountId),
                    transaction.sentAmount.minorUnits
                )
                balances[transaction.destinationAccountId] = Math.addExact(
                    balances.getValue(transaction.destinationAccountId),
                    transaction.receivedAmount.minorUnits
                )
            }
        }
    }

    private fun buildBalancesSnapshot(
        accountsById: Map<String, Account>,
        minorUnitsByAccountId: Map<String, Long>
    ): AccountBalancesSnapshot {
        val balancesByAccountId = LinkedHashMap<String, Money>(accountsById.size)
        val totalsMinorByCurrency = EnumMap<Currency, Long>(Currency::class.java)

        for ((accountId, account) in accountsById) {
            val minorUnits = minorUnitsByAccountId.getValue(accountId)
            balancesByAccountId[accountId] = Money(minorUnits, account.currency)
            totalsMinorByCurrency[account.currency] = Math.addExact(
                totalsMinorByCurrency[account.currency] ?: 0L,
                minorUnits
            )
        }

        return AccountBalancesSnapshot(
            balancesByAccountId = balancesByAccountId,
            totalsByCurrency = totalsMinorByCurrency.mapValues { (currency, total) ->
                Money(total, currency)
            }
        )
    }

    private fun buildCategoryItems(
        accumulators: Map<out String?, MutableCategoryAccumulator>,
        totalEgpExact: BigDecimal,
        categoriesById: Map<String, Category>,
        categoriesObserved: Boolean
    ): List<CategoryBreakdownItem> {
        val hasPositiveTotal = totalEgpExact.signum() > 0
        return accumulators.entries.map { (categoryId, acc) ->
            val resolved = categoryId?.let(categoriesById::get)
            val isUnavailable = categoryId != null && resolved == null && categoriesObserved
            val totalEgp = Money.fromMajorUnits(acc.egpExact, Currency.EGP)
            val rawRatio = if (hasPositiveTotal) {
                acc.egpExact.divide(totalEgpExact, RATIO_SCALE, RoundingMode.HALF_UP)
            } else {
                BigDecimal.ZERO
            }
            val percentage = rawRatio.multiply(ONE_HUNDRED).setScale(PERCENTAGE_SCALE, RoundingMode.HALF_UP)
            CategoryBreakdownItem(
                categoryId = categoryId,
                categoryName = resolved?.name,
                isArchived = resolved?.archivedAt != null,
                isUnavailable = isUnavailable,
                totalEgp = totalEgp,
                percentage = percentage,
                fraction = rawRatio.toFloat().coerceIn(0f, 1f),
                transactionCount = acc.count,
                nativeCurrencyTotals = acc.nativeMinorByCurrency.mapValues { (currency, minor) ->
                    Money(minor, currency)
                }
            )
        }.sortedWith(
            compareByDescending<CategoryBreakdownItem> { it.totalEgp.minorUnits }
                .thenBy { it.categoryName.orEmpty().lowercase() }
                .thenBy { it.categoryId.orEmpty() }
        )
    }

    private fun buildAccountSummaries(
        accountsById: Map<String, Account>,
        accountFlows: Map<String, MutableAccountFlowAccumulator>,
        balancesSnapshot: AccountBalancesSnapshot?
    ): List<AccountPeriodSummary> = accountsById.values.map { account ->
        val flow = accountFlows[account.id]
        val currency = account.currency
        val incomeMinor = flow?.incomeMinor ?: 0L
        val expenseMinor = flow?.expenseMinor ?: 0L
        val transferInMinor = flow?.transferInMinor ?: 0L
        val transferOutMinor = flow?.transferOutMinor ?: 0L
        AccountPeriodSummary(
            accountId = account.id,
            accountName = account.name,
            accountType = account.type,
            currency = currency,
            isArchived = account.archivedAt != null,
            periodIncome = Money(incomeMinor, currency),
            periodExpense = Money(expenseMinor, currency),
            periodTransferIn = Money(transferInMinor, currency),
            periodTransferOut = Money(transferOutMinor, currency),
            periodInflow = Money(Math.addExact(incomeMinor, transferInMinor), currency),
            periodOutflow = Money(Math.addExact(expenseMinor, transferOutMinor), currency),
            periodTransactionCount = flow?.count ?: 0,
            endOfPeriodBalance = balancesSnapshot?.balancesByAccountId?.get(account.id)
        )
    }.sortedWith(
        compareBy<AccountPeriodSummary> { it.isArchived }
            .thenByDescending { it.periodTransactionCount > 0 }
            .thenBy { it.accountName.lowercase() }
            .thenBy { it.accountId }
    )

    private fun initializeTrendBuckets(period: ReportPeriod): LinkedHashMap<LocalDate, MutableTrendAccumulator> {
        val buckets = LinkedHashMap<LocalDate, MutableTrendAccumulator>()
        when (period.trendGranularity) {
            TrendGranularity.DAILY -> {
                var cursor = period.startDate
                while (!cursor.isAfter(period.endDate)) {
                    buckets[cursor] = MutableTrendAccumulator()
                    cursor = cursor.plusDays(1)
                }
            }

            TrendGranularity.MONTHLY -> {
                var cursor = YearMonth.from(period.startDate)
                val endMonth = YearMonth.from(period.endDate)
                while (!cursor.isAfter(endMonth)) {
                    buckets[cursor.atDay(1)] = MutableTrendAccumulator()
                    cursor = cursor.plusMonths(1)
                }
            }
        }
        return buckets
    }

    private fun resolveBucketDate(transaction: Transaction, period: ReportPeriod): LocalDate {
        val localDate = transaction.occurredAt.atZone(period.zoneId).toLocalDate()
        return when (period.trendGranularity) {
            TrendGranularity.DAILY -> localDate
            TrendGranularity.MONTHLY -> YearMonth.from(localDate).atDay(1)
        }
    }

    private fun toExactEgpMajorUnits(
        amount: Money,
        reportingRate: ReportingRateSnapshot
    ): BigDecimal {
        val majorUnits = BigDecimal.valueOf(amount.minorUnits, amount.currency.minorUnitDigits)
        return majorUnits.multiply(reportingRate.egpPerUnit)
    }

    private fun requireAccount(
        accountsById: Map<String, Account>,
        accountId: String,
        transactionId: String
    ): Account = accountsById[accountId]
        ?: throw UnknownAccountReferenceException(
            "Transaction '$transactionId' references unknown account '$accountId'"
        )

    private fun ensureCurrencyMatches(account: Account, currency: Currency, context: String) {
        if (account.currency != currency) {
            throw CurrencyMismatchException(
                "$context currency '${currency.code}' does not match account '${account.id}' currency '${account.currency.code}'"
            )
        }
    }

    private class MutableCurrencyAccumulator(
        var incomeMinor: Long = 0L,
        var expenseMinor: Long = 0L,
        var count: Int = 0
    )

    private class MutableCategoryAccumulator(
        var egpExact: BigDecimal = BigDecimal.ZERO,
        var count: Int = 0,
        val nativeMinorByCurrency: EnumMap<Currency, Long> = EnumMap(Currency::class.java)
    ) {
        fun add(egpValue: BigDecimal, amount: Money) {
            egpExact = egpExact.add(egpValue)
            count = Math.addExact(count, 1)
            nativeMinorByCurrency[amount.currency] = Math.addExact(
                nativeMinorByCurrency[amount.currency] ?: 0L,
                amount.minorUnits
            )
        }
    }

    private class MutableTrendAccumulator(
        var incomeEgpExact: BigDecimal = BigDecimal.ZERO,
        var expenseEgpExact: BigDecimal = BigDecimal.ZERO,
        var count: Int = 0
    )

    private class MutableAccountFlowAccumulator(
        var incomeMinor: Long = 0L,
        var expenseMinor: Long = 0L,
        var transferInMinor: Long = 0L,
        var transferOutMinor: Long = 0L,
        var count: Int = 0
    ) {
        fun addIncome(minor: Long) {
            incomeMinor = Math.addExact(incomeMinor, minor)
            count = Math.addExact(count, 1)
        }

        fun addExpense(minor: Long) {
            expenseMinor = Math.addExact(expenseMinor, minor)
            count = Math.addExact(count, 1)
        }

        fun addTransferIn(minor: Long) {
            transferInMinor = Math.addExact(transferInMinor, minor)
            count = Math.addExact(count, 1)
        }

        fun addTransferOut(minor: Long) {
            transferOutMinor = Math.addExact(transferOutMinor, minor)
            count = Math.addExact(count, 1)
        }
    }

    private companion object {
        val ONE_HUNDRED: BigDecimal = BigDecimal.valueOf(100)
        const val RATIO_SCALE = 8
        const val PERCENTAGE_SCALE = 1
    }
}
