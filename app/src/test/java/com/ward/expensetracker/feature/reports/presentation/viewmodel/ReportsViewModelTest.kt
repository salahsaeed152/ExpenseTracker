package com.ward.expensetracker.feature.reports.presentation.viewmodel

import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.feature.reports.domain.model.ReportLedgerSnapshot
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriodPreset
import com.ward.expensetracker.feature.reports.domain.repository.ReportSnapshotRepository
import com.ward.expensetracker.feature.reports.domain.usecase.CalculateFinancialReportUseCase
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReportsViewModelTest {

    private lateinit var mainDispatcher: TestDispatcher
    private lateinit var computationDispatcher: TestDispatcher
    private lateinit var snapshotRepository: FakeReportSnapshotRepository

    private var currentToday: LocalDate = LocalDate.of(2026, 3, 18)
    private var currentZone: ZoneId = ZoneOffset.UTC

    @Before
    fun setUp() {
        mainDispatcher = StandardTestDispatcher()
        computationDispatcher = StandardTestDispatcher(mainDispatcher.scheduler)
        Dispatchers.setMain(mainDispatcher)
        snapshotRepository = FakeReportSnapshotRepository()
        currentToday = LocalDate.of(2026, 3, 18)
        currentZone = ZoneOffset.UTC
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun defaultsToThisMonthAndLoadsReportReactively() = runTest(mainDispatcher) {
        val viewModel = createViewModel()
        assertTrue(viewModel.uiState.value.isLoading)
        assertEquals(ReportPeriodPreset.THIS_MONTH, viewModel.uiState.value.period.preset)
        assertEquals(LocalDate.of(2026, 3, 1), viewModel.uiState.value.period.startDate)
        assertEquals(LocalDate.of(2026, 3, 31), viewModel.uiState.value.period.endDate)

        runCurrent()
        val acc = account("a1", "Cash", Currency.EGP)
        val cat = category("c1", "Food", CategoryType.EXPENSE)
        val tx = expense("tx1", "a1", "c1", 20_000L, Instant.parse("2026-03-10T10:00:00Z"))
        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(
                transactions = listOf(tx),
                accounts = listOf(acc),
                categories = listOf(cat),
                openingBalances = listOf(
                    openingBalance("ob1", "a1", 100_000L, Instant.parse("2026-01-01T00:00:00Z"))
                )
            )
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.isRecalculating)
        assertTrue(state.hasObservedSnapshot)
        assertFalse(state.isReportStale)
        val report = state.report
        assertNotNull(report)
        assertEquals(-20_000L, report!!.summary.netEgp.minorUnits)
        assertEquals(80_000L, report.balancesSnapshot?.balancesByAccountId?.get("a1")?.minorUnits)
        assertNull(state.observationError)
        assertNull(state.balancesWarning)
    }

    @Test
    fun switchingPresetsAndSteppingUpdatesPeriodAndCancelsSupersededCalculation() = runTest(mainDispatcher) {
        val viewModel = createViewModel()
        runCurrent()

        val acc = account("a1", "Cash", Currency.EGP)
        val febTx = income("feb", "a1", 50_000L, Instant.parse("2026-02-15T10:00:00Z"))
        val marTx = expense("mar", "a1", "c1", 10_000L, Instant.parse("2026-03-15T10:00:00Z"))

        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(
                transactions = listOf(febTx, marTx),
                accounts = listOf(acc),
                categories = listOf(category("c1", "Food", CategoryType.EXPENSE)),
                openingBalances = emptyList()
            )
        )
        advanceUntilIdle()

        assertEquals(-10_000L, viewModel.uiState.value.report?.summary?.netEgp?.minorUnits)

        // Rapidly switch preset twice without draining computationDispatcher -> first calculation superseded
        viewModel.selectPreset(ReportPeriodPreset.LAST_3_MONTHS)
        viewModel.selectPreset(ReportPeriodPreset.LAST_MONTH)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ReportPeriodPreset.LAST_MONTH, state.period.preset)
        assertEquals(LocalDate.of(2026, 2, 1), state.period.startDate)
        assertEquals(50_000L, state.report?.summary?.netEgp?.minorUnits)
        assertEquals(50_000L, state.report?.balancesSnapshot?.balancesByAccountId?.get("a1")?.minorUnits)

        // Step next moves to March
        viewModel.stepNextPeriod()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 3, 1), viewModel.uiState.value.period.startDate)
        assertEquals(-10_000L, viewModel.uiState.value.report?.summary?.netEgp?.minorUnits)
        assertEquals(40_000L, viewModel.uiState.value.report?.balancesSnapshot?.balancesByAccountId?.get("a1")?.minorUnits)

        // Custom range disables stepping
        val startMillis = LocalDate.of(2026, 2, 10).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val endMillis = LocalDate.of(2026, 3, 20).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        viewModel.selectPreset(ReportPeriodPreset.CUSTOM)
        assertTrue(viewModel.uiState.value.showCustomDatePicker)
        viewModel.selectCustomDateRange(startMillis, endMillis)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showCustomDatePicker)
        assertEquals(ReportPeriodPreset.CUSTOM, viewModel.uiState.value.period.preset)
        assertFalse(viewModel.uiState.value.period.canStep)
        assertEquals(40_000L, viewModel.uiState.value.report?.summary?.netEgp?.minorUnits)

        viewModel.stepPreviousPeriod()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 2, 10), viewModel.uiState.value.period.startDate)
    }

    @Test
    fun balanceCalculationIntegrityFailureLeavesSummaryVisibleAndSetsDataIntegrityWarning() = runTest(mainDispatcher) {
        val viewModel = createViewModel()
        runCurrent()

        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(
                transactions = listOf(
                    expense("tx1", "missing-account", "c1", 12_000L, Instant.parse("2026-03-05T10:00:00Z"))
                ),
                accounts = listOf(account("a1", "Cash", Currency.EGP)),
                categories = emptyList(),
                openingBalances = emptyList()
            )
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.observationError)
        val report = state.report
        assertNotNull(report)
        assertEquals(12_000L, report!!.summary.totalExpenseEgp.minorUnits)
        assertNull(report.balancesSnapshot)
        assertEquals(BalancesWarningKind.DATA_INTEGRITY, state.balancesWarning)

        viewModel.dismissBalancesWarning()
        assertNull(viewModel.uiState.value.balancesWarning)
    }

    @Test
    fun fatalLedgerErrorsSurfaceVerbatimAndMarkExistingReportStale() = runTest(mainDispatcher) {
        val viewModel = createViewModel()
        runCurrent()

        val valid = expense("tx-ok", "a1", "c1", 10_000L, Instant.parse("2026-03-05T10:00:00Z"))
        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(
                transactions = listOf(valid),
                accounts = listOf(account("a1", "Cash", Currency.EGP)),
                categories = emptyList(),
                openingBalances = emptyList()
            )
        )
        advanceUntilIdle()
        assertEquals(10_000L, viewModel.uiState.value.report?.summary?.totalExpenseEgp?.minorUnits)
        assertFalse(viewModel.uiState.value.isReportStale)

        // Duplicate entry after valid report -> keeps previous report, marks stale
        val dup2 = expense("tx-ok", "a1", "c1", 10_000L, Instant.parse("2026-03-06T10:00:00Z"))
        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(
                transactions = listOf(valid, dup2),
                accounts = listOf(account("a1", "Cash", Currency.EGP)),
                categories = emptyList(),
                openingBalances = emptyList()
            )
        )
        advanceUntilIdle()
        assertEquals(ReportsObservationError.DUPLICATE_ENTRY, viewModel.uiState.value.observationError)
        assertTrue(viewModel.uiState.value.isReportStale)
        assertNotNull(viewModel.uiState.value.report)

        // Orphan transfer fee -> INCONSISTENT_TRANSFER_FEE
        val orphanFee = ExpenseTransaction(
            id = "fee-orphan",
            occurredAt = Instant.parse("2026-03-06T10:00:00Z"),
            createdAt = BASE_TIME,
            sourceAccountId = "a1",
            amount = Money(500L, Currency.EGP),
            categoryId = "fees",
            transferFeeForId = "missing-transfer",
            reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, Instant.parse("2026-03-06T10:00:00Z"))
        )
        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(
                transactions = listOf(orphanFee),
                accounts = listOf(account("a1", "Cash", Currency.EGP)),
                categories = emptyList(),
                openingBalances = emptyList()
            )
        )
        advanceUntilIdle()
        assertEquals(ReportsObservationError.INCONSISTENT_TRANSFER_FEE, viewModel.uiState.value.observationError)
        assertTrue(viewModel.uiState.value.isReportStale)

        // Arithmetic overflow -> OVERFLOW
        val huge1 = expense("h1", "a1", "c1", Long.MAX_VALUE / 2 + 100L, Instant.parse("2026-03-05T10:00:00Z"))
        val huge2 = expense("h2", "a1", "c1", Long.MAX_VALUE / 2 + 100L, Instant.parse("2026-03-06T10:00:00Z"))
        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(
                transactions = listOf(huge1, huge2),
                accounts = listOf(account("a1", "Cash", Currency.EGP)),
                categories = emptyList(),
                openingBalances = emptyList()
            )
        )
        advanceUntilIdle()
        assertEquals(ReportsObservationError.OVERFLOW, viewModel.uiState.value.observationError)
        assertTrue(viewModel.uiState.value.isReportStale)

        // Recover with valid snapshot + retry
        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(
                transactions = listOf(valid),
                accounts = listOf(account("a1", "Cash", Currency.EGP)),
                categories = emptyList(),
                openingBalances = emptyList()
            )
        )
        viewModel.retry()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.observationError)
        assertFalse(viewModel.uiState.value.isReportStale)
        assertEquals(10_000L, viewModel.uiState.value.report?.summary?.totalExpenseEgp?.minorUnits)
    }

    @Test
    fun refreshClockIfNeeded_updatesPresetAcrossMidnightAndUpdatesCustomZoneOnly() = runTest(mainDispatcher) {
        val viewModel = createViewModel()
        runCurrent()
        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(emptyList(), emptyList(), emptyList(), emptyList())
        )
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 3, 1), viewModel.uiState.value.period.startDate)

        // Advance across month boundary
        currentToday = LocalDate.of(2026, 4, 1)
        viewModel.refreshClockIfNeeded()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 4, 1), viewModel.uiState.value.period.startDate)
        assertEquals(LocalDate.of(2026, 4, 30), viewModel.uiState.value.period.endDate)

        // Custom range ignores midnight date shift, updates zone on timezone change
        val startMillis = LocalDate.of(2026, 2, 10).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val endMillis = LocalDate.of(2026, 2, 20).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        viewModel.selectCustomDateRange(startMillis, endMillis)
        advanceUntilIdle()

        currentToday = LocalDate.of(2026, 4, 2)
        viewModel.refreshClockIfNeeded()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 2, 10), viewModel.uiState.value.period.startDate)
        assertEquals(ZoneOffset.UTC, viewModel.uiState.value.period.zoneId)

        val cairo = ZoneId.of("Africa/Cairo")
        currentZone = cairo
        viewModel.refreshClockIfNeeded()
        advanceUntilIdle()
        assertEquals(LocalDate.of(2026, 2, 10), viewModel.uiState.value.period.startDate)
        assertEquals(cairo, viewModel.uiState.value.period.zoneId)
    }

    @Test
    fun snapshotStreamFailurePreservesErrorAndRecoversOnRetry() = runTest(mainDispatcher) {
        snapshotRepository.shouldFail = true
        val viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals(ReportsObservationError.UNEXPECTED, viewModel.uiState.value.observationError)
        assertNull(viewModel.uiState.value.report)

        snapshotRepository.shouldFail = false
        snapshotRepository.snapshots.emit(
            ReportLedgerSnapshot(emptyList(), emptyList(), emptyList(), emptyList())
        )
        viewModel.retry()
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.observationError)
        assertNotNull(viewModel.uiState.value.report)
    }

    @Test
    fun categoryTabToggleUpdatesSelectedTab() = runTest(mainDispatcher) {
        val viewModel = createViewModel()
        assertEquals(ReportCategoryTab.EXPENSE, viewModel.uiState.value.selectedCategoryTab)
        viewModel.selectCategoryTab(ReportCategoryTab.INCOME)
        assertEquals(ReportCategoryTab.INCOME, viewModel.uiState.value.selectedCategoryTab)
    }

    private fun createViewModel() = ReportsViewModel(
        reportSnapshotRepository = snapshotRepository,
        calculateFinancialReportUseCase = CalculateFinancialReportUseCase(),
        computationDispatcher = computationDispatcher,
        todayProvider = { currentToday },
        zoneIdProvider = { currentZone }
    )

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
        val snapshots = MutableSharedFlow<ReportLedgerSnapshot>(replay = 1, extraBufferCapacity = 4)
        var shouldFail = false
        override fun observeSnapshot(): Flow<ReportLedgerSnapshot> =
            if (shouldFail) flow { throw IllegalStateException("snapshot fail") } else snapshots
    }

    private companion object {
        val BASE_TIME: Instant = Instant.parse("2026-01-01T00:00:00Z")
    }
}
