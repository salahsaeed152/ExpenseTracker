package com.ward.expensetracker.feature.reports.data.repository

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceEntity
import com.ward.expensetracker.feature.backup.data.local.RoomBackupRestoreRepository
import com.ward.expensetracker.feature.backup.domain.model.AccountBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult
import com.ward.expensetracker.feature.backup.domain.model.CategoryBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.OpeningBalanceBackupRecord
import com.ward.expensetracker.feature.backup.domain.model.ParsedBackup
import com.ward.expensetracker.feature.backup.domain.model.TransactionBackupRecord
import com.ward.expensetracker.feature.backup.domain.validation.BackupSnapshotValidator
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.reports.domain.model.FinancialReport
import com.ward.expensetracker.feature.reports.domain.model.ReportPeriod
import com.ward.expensetracker.feature.reports.domain.usecase.CalculateFinancialReportUseCase
import com.ward.expensetracker.feature.transactions.data.local.TransactionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomReportSnapshotRepositoryRestoreIntegrationTest {

    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var snapshotRepository: RoomReportSnapshotRepository
    private lateinit var restoreRepository: RoomBackupRestoreRepository
    private val calculateReport = CalculateFinancialReportUseCase()
    private val validator = BackupSnapshotValidator(CalculateAccountBalancesUseCase())

    private val marchPeriod = ReportPeriod.custom(
        startDate = LocalDate.of(2026, 3, 1),
        endDate = LocalDate.of(2026, 3, 31),
        zoneId = ZoneOffset.UTC
    )

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        val dataSpaceManager = TestDataSpaceFactory.forDatabase(database)
        snapshotRepository = RoomReportSnapshotRepository(dataSpaceManager)
        restoreRepository = RoomBackupRestoreRepository(dataSpaceManager)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun disjointIdBackupRestore_neverEmitsMixedSnapshotOrTransientIntegrityWarning() = runBlocking {
        seedInitialOldLedger()

        val initialSeen = CompletableDeferred<Unit>()
        val restoredSeen = CompletableDeferred<Unit>()
        val emittedReports = mutableListOf<FinancialReport>()
        val emittedErrors = mutableListOf<Throwable>()

        val collectJob = launch(Dispatchers.Default) {
            snapshotRepository.observeSnapshot().collect { snapshot ->
                try {
                    val report = calculateReport(
                        transactions = snapshot.transactions,
                        period = marchPeriod,
                        accounts = snapshot.accounts,
                        categories = snapshot.categories,
                        openingBalances = snapshot.openingBalances,
                        categoriesObserved = true,
                        includeBalances = true
                    )
                    synchronized(emittedReports) {
                        emittedReports.add(report)
                    }
                    if (report.accountSummaries.any { it.accountId == "acc-old-1" } && !initialSeen.isCompleted) {
                        initialSeen.complete(Unit)
                    }
                    if (report.accountSummaries.any { it.accountId == "acc-new-1" } && !restoredSeen.isCompleted) {
                        restoredSeen.complete(Unit)
                    }
                } catch (failure: Throwable) {
                    synchronized(emittedErrors) {
                        emittedErrors.add(failure)
                    }
                }
            }
        }

        withTimeout(5_000L) { initialSeen.await() }

        val ready = validatedDisjointRestore()
        val restoreResult = restoreRepository.restore(ready.preview)
        assertTrue("Expected successful restore, got $restoreResult", restoreResult is BackupRestoreResult.Success)

        withTimeout(5_000L) { restoredSeen.await() }
        collectJob.cancel()

        assertTrue("Expected zero calculation errors during restore, got $emittedErrors", emittedErrors.isEmpty())
        assertTrue("Expected at least initial and restored report emissions", emittedReports.size >= 2)

        emittedReports.forEachIndexed { index, report ->
            assertNull(
                "Emission $index unexpectedly surfaced a balances integrity error: ${report.balancesError}",
                report.balancesError
            )
            assertNotNull("Emission $index must have a computed balances snapshot", report.balancesSnapshot)
            val accountIds = report.accountSummaries.map { it.accountId }.toSet()
            val hasOld = accountIds.any { it.startsWith("acc-old-") }
            val hasNew = accountIds.any { it.startsWith("acc-new-") }
            assertTrue(
                "Emission $index mixed old and new IDs across atomic restore: $accountIds",
                !(hasOld && hasNew)
            )
            val categoryIds = (report.expenseByCategory + report.incomeByCategory)
                .mapNotNull { it.categoryId }
                .toSet()
            val hasOldCat = categoryIds.any { it.startsWith("cat-old-") }
            val hasNewCat = categoryIds.any { it.startsWith("cat-new-") }
            assertTrue(
                "Emission $index mixed old and new category IDs across atomic restore: $categoryIds",
                !(hasOldCat && hasNewCat)
            )
        }

        val first = emittedReports.first()
        assertEquals(setOf("acc-old-1"), first.accountSummaries.map { it.accountId }.toSet())
        assertEquals(15_000L, first.summary.totalExpenseEgp.minorUnits)
        assertEquals(85_000L, first.balancesSnapshot?.balancesByAccountId?.get("acc-old-1")?.minorUnits)

        val last = emittedReports.last()
        assertEquals(setOf("acc-new-1"), last.accountSummaries.map { it.accountId }.toSet())
        assertEquals(80_000L, last.summary.totalIncomeEgp.minorUnits)
        assertEquals(280_000L, last.balancesSnapshot?.balancesByAccountId?.get("acc-new-1")?.minorUnits)
        assertEquals(Currency.EGP, last.balancesSnapshot?.balancesByAccountId?.get("acc-new-1")?.currency)
    }

    private suspend fun seedInitialOldLedger() {
        val createdAt = Instant.parse("2026-01-10T00:00:00Z").toEpochMilli()
        val occurredAt = Instant.parse("2026-03-05T10:00:00Z").toEpochMilli()
        database.accountDao().insertAll(
            listOf(
                AccountEntity(
                    id = "acc-old-1",
                    name = "Old Cash",
                    accountType = "CASH",
                    currencyCode = "EGP",
                    createdAtUtc = createdAt,
                    updatedAtUtc = createdAt,
                    archivedAtUtc = null
                )
            )
        )
        database.categoryDao().insertAll(
            listOf(
                CategoryEntity(
                    id = "cat-old-1",
                    name = "Old Food",
                    categoryType = "EXPENSE",
                    createdAtUtc = createdAt,
                    updatedAtUtc = createdAt,
                    archivedAtUtc = null
                )
            )
        )
        database.openingBalanceDao().insertAll(
            listOf(
                OpeningBalanceEntity(
                    id = "ob-old-1",
                    accountId = "acc-old-1",
                    amountMinorUnits = 100_000L,
                    amountCurrencyCode = "EGP",
                    effectiveAtUtc = createdAt,
                    createdAtUtc = createdAt
                )
            )
        )
        database.transactionDao().insertAll(
            listOf(
                TransactionEntity(
                    id = "tx-old-1",
                    transactionType = "EXPENSE",
                    occurredAtUtc = occurredAt,
                    createdAtUtc = occurredAt,
                    note = "Old lunch",
                    voidedAtUtc = null,
                    sourceAccountId = "acc-old-1",
                    destinationAccountId = null,
                    amountMinorUnits = 15_000L,
                    amountCurrencyCode = "EGP",
                    categoryId = "cat-old-1",
                    reportingCurrencyCode = "EGP",
                    reportingEgpPerUnit = "1",
                    reportingRecordedAtUtc = occurredAt,
                    sentAmountMinorUnits = null,
                    sentCurrencyCode = null,
                    receivedAmountMinorUnits = null,
                    receivedCurrencyCode = null,
                    transferRateFromCurrencyCode = null,
                    transferRateToCurrencyCode = null,
                    transferRateToPerFrom = null,
                    transferRateAppliedAtUtc = null,
                    transferFeeForId = null
                )
            )
        )
    }

    private fun validatedDisjointRestore(): BackupImportResult.Ready {
        val createdAt = Instant.parse("2026-02-01T00:00:00Z").toEpochMilli()
        val occurredAt = Instant.parse("2026-03-12T14:00:00Z").toEpochMilli()
        val envelope = BackupEnvelope(
            applicationId = BackupFormatConstants.APPLICATION_ID,
            backupFormatVersion = BackupFormatConstants.FORMAT_VERSION,
            minCompatibleBackupVersion = BackupFormatConstants.MIN_COMPATIBLE_VERSION,
            databaseSchemaVersion = BackupFormatConstants.SUPPORTED_DATABASE_SCHEMA_VERSION,
            createdAtUtc = occurredAt,
            data = BackupDataSnapshot(
                accounts = listOf(
                    AccountBackupRecord(
                        id = "acc-new-1",
                        name = "Restored Bank",
                        accountType = "BANK",
                        currencyCode = "EGP",
                        createdAtUtc = createdAt,
                        updatedAtUtc = createdAt,
                        archivedAtUtc = null
                    )
                ),
                categories = listOf(
                    CategoryBackupRecord(
                        id = "cat-new-1",
                        name = "Restored Salary",
                        categoryType = "INCOME",
                        createdAtUtc = createdAt,
                        updatedAtUtc = createdAt,
                        archivedAtUtc = null
                    )
                ),
                openingBalances = listOf(
                    OpeningBalanceBackupRecord(
                        id = "ob-new-1",
                        accountId = "acc-new-1",
                        amountMinorUnits = 200_000L,
                        amountCurrencyCode = "EGP",
                        effectiveAtUtc = createdAt,
                        createdAtUtc = createdAt
                    )
                ),
                transactions = listOf(
                    TransactionBackupRecord(
                        id = "tx-new-1",
                        transactionType = "INCOME",
                        occurredAtUtc = occurredAt,
                        createdAtUtc = occurredAt,
                        note = "Restored paycheck",
                        voidedAtUtc = null,
                        sourceAccountId = null,
                        destinationAccountId = "acc-new-1",
                        amountMinorUnits = 80_000L,
                        amountCurrencyCode = "EGP",
                        categoryId = "cat-new-1",
                        reportingCurrencyCode = "EGP",
                        reportingEgpPerUnit = "1",
                        reportingRecordedAtUtc = occurredAt,
                        sentAmountMinorUnits = null,
                        sentCurrencyCode = null,
                        receivedAmountMinorUnits = null,
                        receivedCurrencyCode = null,
                        transferRateFromCurrencyCode = null,
                        transferRateToCurrencyCode = null,
                        transferRateToPerFrom = null,
                        transferRateAppliedAtUtc = null,
                        transferFeeForId = null
                    )
                ),
                initializationMarkers = emptyList()
            )
        )
        val result = validator.validate(ParsedBackup(envelope = envelope, hasUnknownKeys = false))
        assertTrue("Expected valid backup envelope, got $result", result is BackupImportResult.Ready)
        return result as BackupImportResult.Ready
    }
}
