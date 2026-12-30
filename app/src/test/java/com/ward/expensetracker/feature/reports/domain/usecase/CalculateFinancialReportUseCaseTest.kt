package com.ward.expensetracker.feature.reports.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.CurrencyMismatchException
import com.ward.expensetracker.domain.model.DuplicateLedgerEntryException
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.MultipleOpeningBalancesException
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferRateSnapshot
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.domain.model.UnknownAccountReferenceException
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.domain.usecase.CalculateFinancialSummaryUseCase
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.model.TrendGranularity
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculateFinancialReportUseCaseTest {

    private val reportUseCase = CalculateFinancialReportUseCase()
    private val summaryUseCase = CalculateFinancialSummaryUseCase()
    private val balancesUseCase = CalculateAccountBalancesUseCase()

    private val marchUtc = ReportPeriod.custom(
        startDate = LocalDate.of(2026, 3, 1),
        endDate = LocalDate.of(2026, 3, 31),
        zoneId = ZoneOffset.UTC
    )

    @Test
    fun matchesSummaryAndBalancesUseCasesExactlyAcrossMultiCurrencyVoidedAndArchivedLedger() {
        val egpCash = account("egp-cash", "Cash", Currency.EGP)
        val egpBank = account("egp-bank", "EGP Bank", Currency.EGP)
        val usdBank = account("usd-bank", "USD Bank", Currency.USD, archivedAt = Instant.parse("2026-03-20T00:00:00Z"))
        val sarWallet = account("sar-wallet", "SAR Wallet", Currency.SAR)
        val accounts = listOf(egpCash, egpBank, usdBank, sarWallet)

        val categories = listOf(
            category("food", "Food", CategoryType.EXPENSE),
            category("fees", "Fees & Charges", CategoryType.EXPENSE, archivedAt = Instant.parse("2026-03-25T00:00:00Z")),
            category("salary", "Salary", CategoryType.INCOME)
        )

        val openingBalances = listOf(
            openingBalance("ob-1", "egp-cash", 100_000L, Currency.EGP, Instant.parse("2026-01-01T00:00:00Z")),
            // Negative opening balance (e.g., credit/overdraft) before period end
            openingBalance("ob-2", "sar-wallet", -25_000L, Currency.SAR, Instant.parse("2026-03-10T00:00:00Z")),
            // Effective AFTER period end -> must be excluded from March end-of-period balance
            openingBalance("ob-3", "usd-bank", 50_000L, Currency.USD, Instant.parse("2026-04-01T00:00:00Z"))
        )

        val transactions = listOf(
            // Prior-period income (included in balance, excluded from March summary)
            income("inc-feb", "egp-cash", 50_000L, Currency.EGP, "salary", "1", Instant.parse("2026-02-20T10:00:00Z")),
            // March income with historical USD rate 49.50
            income("inc-usd", "usd-bank", 10_000L, Currency.USD, null, "49.50", Instant.parse("2026-03-05T10:00:00Z")),
            // March expense in Food (EGP)
            expense("exp-food", "egp-cash", "food", 15_050L, Currency.EGP, "1", Instant.parse("2026-03-07T12:00:00Z")),
            // March expense in USD with DIFFERENT historical rate 50.25
            expense("exp-usd", "usd-bank", "food", 2_000L, Currency.USD, "50.25", Instant.parse("2026-03-12T12:00:00Z")),
            // Active transfer USD -> EGP + linked fee under archived Fees & Charges category
            transfer(
                id = "tr-1",
                src = "usd-bank",
                dst = "egp-cash",
                sent = Money(3_000L, Currency.USD),
                received = Money(150_000L, Currency.EGP),
                occurredAt = Instant.parse("2026-03-15T14:00:00Z")
            ),
            expense(
                id = "tr-1-fee",
                src = "usd-bank",
                cat = "fees",
                minorUnits = 150L,
                currency = Currency.USD,
                rate = "50.10",
                occurredAt = Instant.parse("2026-03-15T14:00:00Z"),
                transferFeeForId = "tr-1"
            ),
            // Voided parent transfer OUTSIDE March (in Feb) whose linked fee occurred IN March -> fee MUST be excluded
            transfer(
                id = "tr-void-feb",
                src = "egp-cash",
                dst = "egp-bank",
                sent = Money(10_000L, Currency.EGP),
                received = Money(10_000L, Currency.EGP),
                occurredAt = Instant.parse("2026-02-28T23:55:00Z"),
                voidedAt = Instant.parse("2026-03-01T00:05:00Z")
            ),
            expense(
                id = "tr-void-feb-fee",
                src = "egp-cash",
                cat = "fees",
                minorUnits = 500L,
                currency = Currency.EGP,
                rate = "1",
                occurredAt = Instant.parse("2026-03-01T00:00:00Z"),
                transferFeeForId = "tr-void-feb"
            ),
            // Active transfer with voided fee -> parent counts in transfer flows, fee excluded
            transfer(
                id = "tr-2",
                src = "egp-cash",
                dst = "egp-bank",
                sent = Money(5_000L, Currency.EGP),
                received = Money(5_000L, Currency.EGP),
                occurredAt = Instant.parse("2026-03-16T10:00:00Z")
            ),
            expense(
                id = "tr-2-fee-void",
                src = "egp-cash",
                cat = "fees",
                minorUnits = 300L,
                currency = Currency.EGP,
                rate = "1",
                occurredAt = Instant.parse("2026-03-16T10:00:00Z"),
                transferFeeForId = "tr-2",
                voidedAt = Instant.parse("2026-03-16T11:00:00Z")
            ),
            // Transaction exactly at endExclusive (April 1 00:00:00Z) -> excluded from both summary & March balance
            expense("exp-apr", "egp-cash", "food", 9_999L, Currency.EGP, "1", Instant.parse("2026-04-01T00:00:00Z")),
            // Missing category reference -> flagged unavailable
            expense("exp-missing-cat", "sar-wallet", "deleted-cat", 1_000L, Currency.SAR, "13.00", Instant.parse("2026-03-18T10:00:00Z"))
        )

        val report = reportUseCase(
            transactions = transactions,
            period = marchUtc,
            accounts = accounts,
            categories = categories,
            openingBalances = openingBalances,
            categoriesObserved = true,
            includeBalances = true
        )

        val expectedSummary = summaryUseCase(
            transactions = transactions,
            periodStartInclusive = marchUtc.startInclusive,
            periodEndExclusive = marchUtc.endExclusive
        )
        val expectedBalances = balancesUseCase(
            accounts = accounts,
            transactions = transactions,
            openingBalances = openingBalances,
            asOfExclusive = marchUtc.endExclusive
        )

        assertEquals(expectedSummary, report.summary)
        assertEquals(expectedBalances, report.balancesSnapshot)
        assertNull(report.balancesError)
        assertTrue(report.usesForeignCurrency)
        assertEquals(2, report.transferCountInPeriod)

        // Nullable income category -> uncategorized
        assertEquals(1, report.incomeByCategory.size)
        assertNull(report.incomeByCategory.single().categoryId)

        // Transfer fee remains under Fees & Charges (archived), missing category is flagged unavailable
        val feesItem = report.expenseByCategory.first { it.categoryId == "fees" }
        assertTrue(feesItem.isArchived)
        assertFalse(feesItem.isUnavailable)
        assertEquals(Money(7_515L, Currency.EGP), feesItem.totalEgp)

        val unavailableItem = report.expenseByCategory.first { it.categoryId == "deleted-cat" }
        assertTrue(unavailableItem.isUnavailable)

        // Daily trend buckets zero-filled for all 31 days of March
        assertEquals(TrendGranularity.DAILY, marchUtc.trendGranularity)
        assertEquals(31, report.trends.size)

        // Archived USD bank preserves end-of-period balance (100 - 20 - 30 - 1.50 = 48.50 USD)
        val usdSummary = report.accountSummaries.first { it.accountId == "usd-bank" }
        assertTrue(usdSummary.isArchived)
        assertEquals(Money(4_850L, Currency.USD), usdSummary.endOfPeriodBalance)
        assertEquals(Money(3_000L, Currency.USD), usdSummary.periodTransferOut)
        assertEquals(Money(5_150L, Currency.USD), usdSummary.periodOutflow)
    }

    @Test
    fun detectsSingleHalfUpRoundingDiffAcrossCategoriesAndTrends() {
        val acc = account("a1", "USD Wallet", Currency.USD)
        val cat1 = category("c1", "Cat A", CategoryType.EXPENSE)
        val cat2 = category("c2", "Cat B", CategoryType.EXPENSE)

        // Each 0.01 USD * 1.4 = 0.014 EGP -> individually rounds to 0.01 EGP (sum = 0.02 EGP)
        // Combined exact total: 0.028 EGP -> rounds once HALF_UP to 0.03 EGP
        val txs = listOf(
            expense("e1", "a1", "c1", 1L, Currency.USD, "1.4", Instant.parse("2026-03-01T10:00:00Z")),
            expense("e2", "a1", "c2", 1L, Currency.USD, "1.4", Instant.parse("2026-03-02T10:00:00Z"))
        )

        val report = reportUseCase(
            transactions = txs,
            period = marchUtc,
            accounts = listOf(acc),
            categories = listOf(cat1, cat2),
            categoriesObserved = true
        )

        assertEquals(Money(3L, Currency.EGP), report.summary.totalExpenseEgp)
        assertTrue(report.hasExpenseCategoryRoundingDiff)
        assertTrue(report.hasTrendRoundingDiff)
        assertFalse(report.hasIncomeCategoryRoundingDiff)
    }

    @Test
    fun bucketsTransactionsByProvidedTimeZone() {
        val cairo = ZoneId.of("Africa/Cairo") // UTC+2 in March 2026 (no DST yet)
        val period = ReportPeriod.custom(
            startDate = LocalDate.of(2026, 3, 1),
            endDate = LocalDate.of(2026, 3, 3),
            zoneId = cairo
        )
        // 2026-03-01T22:30:00Z is 2026-03-02 00:30 in Africa/Cairo
        val tx = expense("e1", "a1", "c1", 5_000L, Currency.EGP, "1", Instant.parse("2026-03-01T22:30:00Z"))
        val report = reportUseCase(
            transactions = listOf(tx),
            period = period,
            accounts = listOf(account("a1", "Cash", Currency.EGP)),
            categories = listOf(category("c1", "Food", CategoryType.EXPENSE))
        )

        val mar1 = report.trends.first { it.bucketDate == LocalDate.of(2026, 3, 1) }
        val mar2 = report.trends.first { it.bucketDate == LocalDate.of(2026, 3, 2) }
        assertEquals(0L, mar1.expenseEgp.minorUnits)
        assertEquals(5_000L, mar2.expenseEgp.minorUnits)
    }

    @Test
    fun emptyPeriodReturnsZeroSummaryAndZeroFilledBuckets() {
        val report = reportUseCase(
            transactions = emptyList(),
            period = marchUtc,
            accounts = emptyList(),
            categories = emptyList(),
            openingBalances = emptyList()
        )
        assertTrue(report.isEmptyPeriod)
        assertEquals(0, report.summary.transactionCount)
        assertEquals(31, report.trends.size)
        assertTrue(report.trends.all { it.transactionCount == 0 && it.netEgp.minorUnits == 0L })
        assertFalse(report.usesForeignCurrency)
    }

    @Test
    fun monthlyBucketsZeroFillSpanForLongerPeriods() {
        val quarter = ReportPeriod.custom(
            startDate = LocalDate.of(2026, 1, 1),
            endDate = LocalDate.of(2026, 3, 31),
            zoneId = ZoneOffset.UTC
        )
        val report = reportUseCase(
            transactions = listOf(
                income("inc", "a1", 10_000L, Currency.EGP, null, "1", Instant.parse("2026-02-14T12:00:00Z"))
            ),
            period = quarter,
            accounts = listOf(account("a1", "Cash", Currency.EGP))
        )
        assertEquals(3, report.trends.size)
        assertEquals(LocalDate.of(2026, 1, 1), report.trends[0].bucketDate)
        assertEquals(0L, report.trends[0].incomeEgp.minorUnits)
        assertEquals(LocalDate.of(2026, 2, 1), report.trends[1].bucketDate)
        assertEquals(10_000L, report.trends[1].incomeEgp.minorUnits)
        assertEquals(LocalDate.of(2026, 3, 1), report.trends[2].bucketDate)
        assertEquals(0L, report.trends[2].incomeEgp.minorUnits)
    }

    @Test
    fun isolatesBalanceErrorsWithoutHidingSummaryIncludingVoidedRowValidation() {
        val acc = account("a1", "Cash", Currency.EGP)

        // 1. Unknown account on VOIDED out-of-period transaction -> balance fails, summary succeeds
        val reportUnknown = reportUseCase(
            transactions = listOf(
                income("inc", "a1", 20_000L, Currency.EGP, null, "1", Instant.parse("2026-03-05T10:00:00Z")),
                expense(
                    id = "void-bad",
                    src = "ghost",
                    cat = "c1",
                    minorUnits = 100L,
                    currency = Currency.EGP,
                    rate = "1",
                    occurredAt = Instant.parse("2025-01-01T00:00:00Z"),
                    voidedAt = Instant.parse("2025-01-02T00:00:00Z")
                )
            ),
            period = marchUtc,
            accounts = listOf(acc)
        )
        assertEquals(20_000L, reportUnknown.summary.totalIncomeEgp.minorUnits)
        assertNull(reportUnknown.balancesSnapshot)
        assertTrue(reportUnknown.balancesError is UnknownAccountReferenceException)

        // 2. Currency mismatch
        val reportMismatch = reportUseCase(
            transactions = listOf(
                income("inc-usd", "a1", 20_000L, Currency.USD, null, "50", Instant.parse("2026-03-05T10:00:00Z"))
            ),
            period = marchUtc,
            accounts = listOf(acc)
        )
        assertEquals(1_000_000L, reportMismatch.summary.totalIncomeEgp.minorUnits)
        assertTrue(reportMismatch.balancesError is CurrencyMismatchException)

        // 3. Multiple opening balances for same account
        val reportMultiOb = reportUseCase(
            transactions = emptyList(),
            period = marchUtc,
            accounts = listOf(acc),
            openingBalances = listOf(
                openingBalance("ob1", "a1", 100L, Currency.EGP, Instant.parse("2026-01-01T00:00:00Z")),
                openingBalance("ob2", "a1", 200L, Currency.EGP, Instant.parse("2026-01-02T00:00:00Z"))
            )
        )
        assertTrue(reportMultiOb.balancesError is MultipleOpeningBalancesException)
    }

    @Test(expected = DuplicateLedgerEntryException::class)
    fun throwsOnDuplicateTransactionId() {
        val tx = expense("dup", "a1", "c1", 100L, Currency.EGP, "1", Instant.parse("2026-03-05T10:00:00Z"))
        reportUseCase(transactions = listOf(tx, tx), period = marchUtc)
    }

    @Test(expected = InconsistentTransferFeeException::class)
    fun throwsOnInconsistentTransferFee() {
        val orphanFee = expense(
            id = "fee",
            src = "a1",
            cat = "fees",
            minorUnits = 100L,
            currency = Currency.EGP,
            rate = "1",
            occurredAt = Instant.parse("2026-03-05T10:00:00Z"),
            transferFeeForId = "missing-parent"
        )
        reportUseCase(transactions = listOf(orphanFee), period = marchUtc)
    }

    @Test
    fun handlesLarge5000TransactionLedgerCleanly() {
        val acc = account("a1", "Cash", Currency.EGP)
        val cats = (1..10).map { category("c$it", "Cat $it", CategoryType.EXPENSE) }
        val base = Instant.parse("2026-03-01T00:00:00Z")
        val txs = (0 until 5_000).map { i ->
            expense(
                id = "tx-$i",
                src = "a1",
                cat = "c${(i % 10) + 1}",
                minorUnits = 100L,
                currency = Currency.EGP,
                rate = "1",
                occurredAt = base.plusSeconds(i.toLong() * 300L)
            )
        }

        val report = reportUseCase(
            transactions = txs,
            period = marchUtc,
            accounts = listOf(acc),
            categories = cats,
            categoriesObserved = true
        )

        assertEquals(5_000, report.summary.transactionCount)
        assertEquals(500_000L, report.summary.totalExpenseEgp.minorUnits)
        assertEquals(10, report.expenseByCategory.size)
        assertNotNull(report.balancesSnapshot)
        assertEquals(-500_000L, report.balancesSnapshot!!.balancesByAccountId["a1"]?.minorUnits)
    }

    @Test
    fun flagsPercentageRoundingDiffAndPreservesTinyNonZeroShare() {
        val acc = account("a1", "Cash", Currency.EGP)
        val c1 = category("c1", "A", CategoryType.EXPENSE)
        val c2 = category("c2", "B", CategoryType.EXPENSE)
        val c3 = category("c3", "C", CategoryType.EXPENSE)
        val txs = listOf(
            expense("e1", "a1", "c1", 10_000L, Currency.EGP, "1", Instant.parse("2026-03-01T10:00:00Z")),
            expense("e2", "a1", "c2", 10_000L, Currency.EGP, "1", Instant.parse("2026-03-02T10:00:00Z")),
            expense("e3", "a1", "c3", 10_000L, Currency.EGP, "1", Instant.parse("2026-03-03T10:00:00Z"))
        )
        val equalThirdsReport = reportUseCase(
            transactions = txs,
            period = marchUtc,
            accounts = listOf(acc),
            categories = listOf(c1, c2, c3),
            categoriesObserved = true
        )
        assertTrue(equalThirdsReport.hasExpensePercentageRoundingDiff)
        assertFalse(equalThirdsReport.hasExpenseCategoryRoundingDiff)

        // Tiny 0.01 EGP vs 1000.00 EGP -> rounds to 0.0% while minorUnits > 0
        val tinyReport = reportUseCase(
            transactions = listOf(
                expense("big", "a1", "c1", 100_000L, Currency.EGP, "1", Instant.parse("2026-03-01T10:00:00Z")),
                expense("tiny", "a1", "c2", 1L, Currency.EGP, "1", Instant.parse("2026-03-02T10:00:00Z"))
            ),
            period = marchUtc,
            accounts = listOf(acc),
            categories = listOf(c1, c2),
            categoriesObserved = true
        )
        val tinyItem = tinyReport.expenseByCategory.first { it.categoryId == "c2" }
        assertEquals(1L, tinyItem.totalEgp.minorUnits)
        assertEquals(0, tinyItem.percentage.compareTo(BigDecimal.ZERO))
    }

    @Test
    fun transferOnlyPeriodIsNotEmptyAndCountsTransfer() {
        val src = account("a1", "Cash", Currency.EGP)
        val dst = account("a2", "Bank", Currency.EGP)
        val tr = transfer(
            id = "tr-only",
            src = "a1",
            dst = "a2",
            sent = Money(5_000L, Currency.EGP),
            received = Money(5_000L, Currency.EGP),
            occurredAt = Instant.parse("2026-03-10T10:00:00Z")
        )
        val report = reportUseCase(
            transactions = listOf(tr),
            period = marchUtc,
            accounts = listOf(src, dst)
        )
        assertFalse(report.isEmptyPeriod)
        assertEquals(0, report.summary.transactionCount)
        assertEquals(1, report.transferCountInPeriod)
    }

    @Test
    fun bucketsCairoDstTransitionTransactionsIntoCorrectLocalDates() {
        val cairo = ZoneId.of("Africa/Cairo")
        val dstPeriod = ReportPeriod.custom(
            startDate = LocalDate.of(2026, 4, 23),
            endDate = LocalDate.of(2026, 4, 25),
            zoneId = cairo
        )
        // Spring-forward: 2026-04-23T22:30:00Z -> 2026-04-24 01:30 EEST (already April 24 in Cairo)
        val tx = expense("dst-tx", "a1", "c1", 2_500L, Currency.EGP, "1", Instant.parse("2026-04-23T22:30:00Z"))
        val report = reportUseCase(
            transactions = listOf(tx),
            period = dstPeriod,
            accounts = listOf(account("a1", "Cash", Currency.EGP)),
            categories = listOf(category("c1", "Food", CategoryType.EXPENSE))
        )
        val apr23 = report.trends.first { it.bucketDate == LocalDate.of(2026, 4, 23) }
        val apr24 = report.trends.first { it.bucketDate == LocalDate.of(2026, 4, 24) }
        assertEquals(0L, apr23.expenseEgp.minorUnits)
        assertEquals(2_500L, apr24.expenseEgp.minorUnits)
    }

    private fun account(
        id: String,
        name: String,
        currency: Currency,
        archivedAt: Instant? = null
    ) = Account(
        id = id,
        name = name,
        type = AccountType.BANK,
        currency = currency,
        createdAt = BASE_TIME,
        updatedAt = BASE_TIME,
        archivedAt = archivedAt
    )

    private fun category(
        id: String,
        name: String,
        type: CategoryType,
        archivedAt: Instant? = null
    ) = Category(
        id = id,
        name = name,
        type = type,
        createdAt = BASE_TIME,
        updatedAt = BASE_TIME,
        archivedAt = archivedAt
    )

    private fun openingBalance(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        effectiveAt: Instant
    ) = OpeningBalance(
        id = id,
        accountId = accountId,
        amount = Money(minorUnits, currency),
        effectiveAt = effectiveAt,
        createdAt = BASE_TIME
    )

    private fun income(
        id: String,
        dest: String,
        minorUnits: Long,
        currency: Currency,
        cat: String?,
        rate: String,
        occurredAt: Instant
    ) = IncomeTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = BASE_TIME,
        destinationAccountId = dest,
        amount = Money(minorUnits, currency),
        categoryId = cat,
        reportingRate = ReportingRateSnapshot(currency, BigDecimal(rate), occurredAt)
    )

    private fun expense(
        id: String,
        src: String,
        cat: String,
        minorUnits: Long,
        currency: Currency,
        rate: String,
        occurredAt: Instant,
        transferFeeForId: String? = null,
        voidedAt: Instant? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = if (occurredAt.isBefore(BASE_TIME)) occurredAt else BASE_TIME,
        voidedAt = voidedAt,
        sourceAccountId = src,
        amount = Money(minorUnits, currency),
        categoryId = cat,
        transferFeeForId = transferFeeForId,
        reportingRate = ReportingRateSnapshot(currency, BigDecimal(rate), occurredAt)
    )

    private fun transfer(
        id: String,
        src: String,
        dst: String,
        sent: Money,
        received: Money,
        occurredAt: Instant,
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = BASE_TIME,
        voidedAt = voidedAt,
        sourceAccountId = src,
        destinationAccountId = dst,
        sentAmount = sent,
        receivedAmount = received,
        appliedRate = if (sent.currency != received.currency) {
            TransferRateSnapshot(
                fromCurrency = sent.currency,
                toCurrency = received.currency,
                toPerFrom = BigDecimal("50"),
                appliedAt = occurredAt
            )
        } else {
            null
        }
    )

    private companion object {
        val BASE_TIME: Instant = Instant.parse("2026-01-01T00:00:00Z")
    }
}
