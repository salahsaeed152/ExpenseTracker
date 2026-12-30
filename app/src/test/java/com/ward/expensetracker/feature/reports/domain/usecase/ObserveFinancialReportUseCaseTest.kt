package com.ward.expensetracker.feature.reports.domain.usecase

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.DuplicateLedgerEntryException
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.model.Transaction
import com.ward.expensetracker.domain.model.TransferTransaction
import com.ward.expensetracker.feature.reports.domain.model.ReportLedgerSnapshot
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.repository.ReportSnapshotRepository
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ObserveFinancialReportUseCaseTest {

    private val period = ReportPeriod.custom(
        startDate = LocalDate.of(2026, 3, 1),
        endDate = LocalDate.of(2026, 3, 31),
        zoneId = ZoneOffset.UTC
    )

    @Test
    fun emitsReactiveUpdatesWhenSnapshotChangesAndFiltersDuplicates() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val snapshotRepo = FakeReportSnapshotRepository()
        val useCase = ObserveFinancialReportUseCase(
            reportSnapshotRepository = snapshotRepo,
            calculateFinancialReportUseCase = CalculateFinancialReportUseCase()
        )

        val emissions = mutableListOf<Long>()
        val collectJob = launch {
            useCase(period = period, computationDispatcher = testDispatcher)
                .collect { emissions.add(it.summary.netEgp.minorUnits) }
        }
        runCurrent()

        val acc1 = account("a1", "Cash", Currency.EGP)
        val cat1 = category("c1", "Food", CategoryType.EXPENSE)
        val tx1 = expense("tx1", "a1", "c1", 10_000L, Instant.parse("2026-03-10T10:00:00Z"))

        val s1 = ReportLedgerSnapshot(
            transactions = listOf(tx1),
            accounts = listOf(acc1),
            categories = listOf(cat1),
            openingBalances = emptyList()
        )
        snapshotRepo.flow.emit(s1)
        advanceUntilIdle()
        assertEquals(listOf(-10_000L), emissions)

        // Identical snapshot is filtered by distinctUntilChanged
        snapshotRepo.flow.emit(s1.copy())
        advanceUntilIdle()
        assertEquals(1, emissions.size)

        // Update transactions
        val tx2 = income("tx2", "a1", 25_000L, Instant.parse("2026-03-12T10:00:00Z"))
        snapshotRepo.flow.emit(s1.copy(transactions = listOf(tx1, tx2)))
        advanceUntilIdle()
        assertEquals(listOf(-10_000L, 15_000L), emissions)

        // Update category name
        var latestCategoryName: String? = null
        val catJob = launch {
            useCase(period = period, computationDispatcher = testDispatcher)
                .take(1)
                .collect { latestCategoryName = it.expenseByCategory.first().categoryName }
        }
        snapshotRepo.flow.emit(
            s1.copy(
                transactions = listOf(tx1, tx2),
                categories = listOf(cat1.copy(name = "Groceries"))
            )
        )
        advanceUntilIdle()
        assertEquals("Groceries", latestCategoryName)
        catJob.cancel()

        // Update opening balance -> updates end-of-period balance
        var latestBalance: Long? = null
        val balJob = launch {
            useCase(period = period, computationDispatcher = testDispatcher)
                .take(1)
                .collect {
                    latestBalance = it.balancesSnapshot?.balancesByAccountId?.get("a1")?.minorUnits
                }
        }
        snapshotRepo.flow.emit(
            s1.copy(
                transactions = listOf(tx1, tx2),
                accounts = listOf(acc1.copy(name = "Main Cash")),
                openingBalances = listOf(
                    openingBalance("ob1", "a1", 50_000L, Instant.parse("2026-02-01T00:00:00Z"))
                )
            )
        )
        advanceUntilIdle()
        assertEquals(65_000L, latestBalance)
        balJob.cancel()

        collectJob.cancel()
    }

    @Test
    fun propagatesCalculationErrorsFromUpstreamLedger() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val snapshotRepo = FakeReportSnapshotRepository()
        val useCase = ObserveFinancialReportUseCase(
            reportSnapshotRepository = snapshotRepo,
            calculateFinancialReportUseCase = CalculateFinancialReportUseCase()
        )

        val tx1 = expense("dup", "a1", "c1", 5_000L, Instant.parse("2026-03-10T10:00:00Z"))
        val tx2 = expense("dup", "a1", "c1", 7_000L, Instant.parse("2026-03-11T10:00:00Z"))

        var caught: Throwable? = null
        val job = launch {
            try {
                useCase(period = period, computationDispatcher = testDispatcher).toList()
            } catch (e: Throwable) {
                caught = e
            }
        }
        runCurrent()
        snapshotRepo.flow.emit(
            ReportLedgerSnapshot(
                transactions = listOf(tx1, tx2),
                accounts = listOf(account("a1", "Cash", Currency.EGP)),
                categories = emptyList(),
                openingBalances = emptyList()
            )
        )
        advanceUntilIdle()
        job.cancel()

        assertTrue(caught is DuplicateLedgerEntryException)
    }

    @Test
    fun cancelsCleanlyMidCollection() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val snapshotRepo = FakeReportSnapshotRepository()
        val useCase = ObserveFinancialReportUseCase(
            reportSnapshotRepository = snapshotRepo,
            calculateFinancialReportUseCase = CalculateFinancialReportUseCase()
        )

        val results = mutableListOf<Int>()
        val job = launch {
            useCase(period = period, computationDispatcher = testDispatcher)
                .collect { results.add(it.summary.transactionCount) }
        }
        runCurrent()
        job.cancel()
        advanceUntilIdle()

        assertTrue(results.isEmpty())
    }

    private fun account(id: String, name: String, currency: Currency) = Account(
        id = id,
        name = name,
        type = AccountType.CASH,
        currency = currency,
        createdAt = BASE_TIME,
        updatedAt = BASE_TIME
    )

    private fun category(id: String, name: String, type: CategoryType) = Category(
        id = id,
        name = name,
        type = type,
        createdAt = BASE_TIME,
        updatedAt = BASE_TIME
    )

    private fun openingBalance(id: String, accountId: String, minorUnits: Long, effectiveAt: Instant) =
        OpeningBalance(
            id = id,
            accountId = accountId,
            amount = Money(minorUnits, Currency.EGP),
            effectiveAt = effectiveAt,
            createdAt = BASE_TIME
        )

    private fun income(id: String, destId: String, minorUnits: Long, occurredAt: Instant) =
        IncomeTransaction(
            id = id,
            occurredAt = occurredAt,
            createdAt = BASE_TIME,
            destinationAccountId = destId,
            amount = Money(minorUnits, Currency.EGP),
            categoryId = null,
            reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, occurredAt)
        )

    private fun expense(id: String, srcId: String, catId: String, minorUnits: Long, occurredAt: Instant) =
        ExpenseTransaction(
            id = id,
            occurredAt = occurredAt,
            createdAt = BASE_TIME,
            sourceAccountId = srcId,
            amount = Money(minorUnits, Currency.EGP),
            categoryId = catId,
            reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, occurredAt)
        )

    private class FakeReportSnapshotRepository : ReportSnapshotRepository {
        val flow = MutableSharedFlow<ReportLedgerSnapshot>(replay = 1, extraBufferCapacity = 4)
        override fun observeSnapshot(): Flow<ReportLedgerSnapshot> = flow
    }

    private companion object {
        val BASE_TIME: Instant = Instant.parse("2026-01-01T00:00:00Z")
    }
}
