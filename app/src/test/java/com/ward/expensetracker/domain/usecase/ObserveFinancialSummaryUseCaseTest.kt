package com.ward.expensetracker.domain.usecase

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.FinancialSummary
import com.ward.expensetracker.domain.model.InconsistentTransferFeeException
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.PeriodCurrencyTotals
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.transactions.domain.repository.TransactionRepository
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveFinancialSummaryUseCaseTest {
    private val calculator = CalculateFinancialSummaryUseCase()

    @Test
    fun calculatesInitialSummaryIncludingActiveTransferFeesAndExcludingTransfers() = runTest {
        val repo = FakeTransactionRepository(
            allFlow = flowOf(
                listOf(
                    income("i1", "egp", 100_000L, Currency.EGP),
                    expense("e1", "egp", 20_000L, Currency.EGP),
                    transfer("tr-1", "egp", "bank", 50_000L, Currency.EGP),
                    expense("fee-1", "egp", 500L, Currency.EGP, transferFeeForId = "tr-1")
                )
            )
        )
        val useCase = ObserveFinancialSummaryUseCase(repo, calculator)

        val summaries = useCase(START, END).toList()

        assertEquals(1, repo.observeAllCalls)
        assertEquals(0, repo.observeForAccountCalls)
        assertEquals(1, summaries.size)
        val summary = summaries.single()
        assertEquals(Money(100_000L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(20_500L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(79_500L, Currency.EGP), summary.netEgp)
        assertEquals(3, summary.transactionCount)
    }

    @Test
    fun recalculatesOnEveryMeaningfulTransactionEmission() = runTest {
        val transactionsFlow = MutableSharedFlow<List<Transaction>>()
        val useCase = ObserveFinancialSummaryUseCase(
            transactionRepository = FakeTransactionRepository(allFlow = transactionsFlow),
            calculateFinancialSummaryUseCase = calculator
        )

        val emitted = mutableListOf<FinancialSummary>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            useCase(START, END).collect { emitted.add(it) }
        }

        val inc = income("i1", "egp", 10_000L, Currency.EGP)
        val parentBefore = transfer("tr-old", "egp", "bank", 5_000L, Currency.EGP, occurredAt = BEFORE_START)
        val feeInPeriod = expense("fee-1", "egp", 500L, Currency.EGP, transferFeeForId = "tr-old")
        val voidedParentBefore = parentBefore.copy(voidedAt = IN_PERIOD)

        transactionsFlow.emit(listOf(inc))
        transactionsFlow.emit(listOf(inc, parentBefore, feeInPeriod))
        // Voiding the parent transfer outside the period excludes its linked fee.
        transactionsFlow.emit(listOf(inc, voidedParentBefore, feeInPeriod))

        assertEquals(3, emitted.size)
        assertEquals(Money(0L, Currency.EGP), emitted[0].totalExpenseEgp)
        assertEquals(Money(500L, Currency.EGP), emitted[1].totalExpenseEgp)
        assertEquals(Money(0L, Currency.EGP), emitted[2].totalExpenseEgp)

        job.cancel()
    }

    @Test
    fun distinctUntilChangedSuppressesIdenticalConsecutiveSummaries() = runTest {
        val transactionsFlow = MutableSharedFlow<List<Transaction>>()
        val useCase = ObserveFinancialSummaryUseCase(
            transactionRepository = FakeTransactionRepository(allFlow = transactionsFlow),
            calculateFinancialSummaryUseCase = calculator
        )

        val emitted = mutableListOf<FinancialSummary>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            useCase(START, END).collect { emitted.add(it) }
        }

        val inc = income("i1", "egp", 10_000L, Currency.EGP)
        val unrelatedTransfer = transfer("tr-1", "egp", "bank", 3_000L, Currency.EGP)
        val outOfPeriodExpense = expense("e-out", "egp", 4_000L, Currency.EGP, occurredAt = BEFORE_START)
        val inPeriodExpense = expense("e-in", "egp", 2_000L, Currency.EGP)

        transactionsFlow.emit(listOf(inc))
        // Transfers and out-of-period expenses do not alter the period summary -> suppressed.
        transactionsFlow.emit(listOf(inc, unrelatedTransfer))
        transactionsFlow.emit(listOf(inc, unrelatedTransfer, outOfPeriodExpense))
        // In-period expense changes totals -> emitted.
        transactionsFlow.emit(listOf(inc, unrelatedTransfer, outOfPeriodExpense, inPeriodExpense))

        assertEquals(2, emitted.size)
        assertEquals(Money(10_000L, Currency.EGP), emitted[0].netEgp)
        assertEquals(Money(8_000L, Currency.EGP), emitted[1].netEgp)

        job.cancel()
    }

    @Test
    fun emptyTransactionsEmitZeroSummary() = runTest {
        val useCase = ObserveFinancialSummaryUseCase(
            transactionRepository = FakeTransactionRepository(allFlow = flowOf(emptyList())),
            calculateFinancialSummaryUseCase = calculator
        )

        val summaries = useCase(START, END).toList()

        assertEquals(
            listOf(
                FinancialSummary(
                    totalIncomeEgp = Money(0L, Currency.EGP),
                    totalExpenseEgp = Money(0L, Currency.EGP),
                    netEgp = Money(0L, Currency.EGP),
                    transactionCount = 0,
                    currencyBreakdown = emptyMap()
                )
            ),
            summaries
        )
    }

    @Test
    fun invalidPeriodsFailImmediatelyBeforeCollection() {
        val repo = FakeTransactionRepository(allFlow = flowOf(emptyList()))
        val useCase = ObserveFinancialSummaryUseCase(repo, calculator)

        assertThrows(IllegalArgumentException::class.java) {
            useCase(START, START)
        }
        assertThrows(IllegalArgumentException::class.java) {
            useCase(END, START)
        }
        assertEquals(0, repo.observeAllCalls)
    }

    @Test
    fun upstreamValidationAndOverflowExceptionsPropagateUnchanged() {
        val upstreamFailure = IllegalStateException("transactions failed")
        val failingUpstream = ObserveFinancialSummaryUseCase(
            transactionRepository = FakeTransactionRepository(allFlow = flow { throw upstreamFailure }),
            calculateFinancialSummaryUseCase = calculator
        )
        assertSame(upstreamFailure, assertThrows(IllegalStateException::class.java) {
            runBlocking { failingUpstream(START, END).toList() }
        })

        val invalidFee = ObserveFinancialSummaryUseCase(
            transactionRepository = FakeTransactionRepository(
                allFlow = flowOf(listOf(expense("fee", "egp", 100L, Currency.EGP, transferFeeForId = "missing")))
            ),
            calculateFinancialSummaryUseCase = calculator
        )
        assertThrows(InconsistentTransferFeeException::class.java) {
            runBlocking { invalidFee(START, END).toList() }
        }

        val overflow = ObserveFinancialSummaryUseCase(
            transactionRepository = FakeTransactionRepository(
                allFlow = flowOf(listOf(income("huge", "usd", Long.MAX_VALUE, Currency.USD, rate = "50")))
            ),
            calculateFinancialSummaryUseCase = calculator
        )
        assertThrows(ArithmeticException::class.java) {
            runBlocking { overflow(START, END).toList() }
        }
    }

    @Test
    fun respectsHistoricalReportingRateSnapshots() = runTest {
        val useCase = ObserveFinancialSummaryUseCase(
            transactionRepository = FakeTransactionRepository(
                allFlow = flowOf(
                    listOf(
                        // 10.00 USD * 48.00 = 480.00 EGP
                        income("i-usd", "usd", 1_000L, Currency.USD, rate = "48"),
                        // 10.00 USD * 50.50 = 505.00 EGP
                        expense("e-usd", "usd", 1_000L, Currency.USD, rate = "50.5")
                    )
                )
            ),
            calculateFinancialSummaryUseCase = calculator
        )

        val summary = useCase(START, END).toList().single()

        assertEquals(Money(48_000L, Currency.EGP), summary.totalIncomeEgp)
        assertEquals(Money(50_500L, Currency.EGP), summary.totalExpenseEgp)
        assertEquals(Money(-2_500L, Currency.EGP), summary.netEgp)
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
    }

    @Test
    fun collectionCancellationCompletesCleanlyAndCancelsUpstream() = runTest {
        val transactionsFlow = MutableSharedFlow<List<Transaction>>()
        var completionCause: Throwable? = null
        val useCase = ObserveFinancialSummaryUseCase(
            transactionRepository = FakeTransactionRepository(
                allFlow = transactionsFlow.onCompletion { completionCause = it }
            ),
            calculateFinancialSummaryUseCase = calculator
        )

        val emitted = mutableListOf<FinancialSummary>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            useCase(START, END).collect { emitted.add(it) }
        }

        transactionsFlow.emit(listOf(income("i1", "egp", 1_000L, Currency.EGP)))
        assertEquals(1, emitted.size)

        job.cancel()
        assertTrue(job.isCancelled)
        assertTrue(completionCause is CancellationException)
    }

    private fun income(
        id: String,
        accountId: String,
        minorUnits: Long,
        currency: Currency,
        rate: String = if (currency == Currency.EGP) "1" else "50",
        occurredAt: Instant = IN_PERIOD
    ) = IncomeTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = CREATED,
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
        transferFeeForId: String? = null
    ) = ExpenseTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = CREATED,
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
        minorUnits: Long,
        currency: Currency,
        occurredAt: Instant = IN_PERIOD,
        voidedAt: Instant? = null
    ) = TransferTransaction(
        id = id,
        occurredAt = occurredAt,
        createdAt = CREATED,
        voidedAt = voidedAt,
        sourceAccountId = sourceId,
        destinationAccountId = destId,
        sentAmount = Money(minorUnits, currency),
        receivedAmount = Money(minorUnits, currency)
    )

    private class FakeTransactionRepository(
        var allFlow: Flow<List<Transaction>> = emptyFlow()
    ) : TransactionRepository {
        var observeAllCalls = 0
        var observeForAccountCalls = 0

        override fun observeAll(): Flow<List<Transaction>> {
            observeAllCalls++
            return allFlow
        }

        override fun observeForAccount(accountId: String): Flow<List<Transaction>> {
            observeForAccountCalls++
            return emptyFlow()
        }

        override suspend fun getById(id: String): Transaction? = null

        override suspend fun create(transaction: Transaction) = Unit

        override suspend fun createTransferWithFee(
            transfer: TransferTransaction,
            fee: ExpenseTransaction?
        ) = Unit

        override suspend fun void(id: String, voidedAt: Instant) = Unit
    }

    private companion object {
        val CREATED: Instant = Instant.parse("2026-11-01T00:00:00Z")
        val BEFORE_START: Instant = Instant.parse("2026-11-30T23:59:59Z")
        val START: Instant = Instant.parse("2026-12-01T00:00:00Z")
        val IN_PERIOD: Instant = Instant.parse("2026-12-15T12:00:00Z")
        val END: Instant = Instant.parse("2027-01-01T00:00:00Z")
    }
}
