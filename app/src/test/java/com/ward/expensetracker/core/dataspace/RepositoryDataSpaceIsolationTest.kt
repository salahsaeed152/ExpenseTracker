package com.ward.expensetracker.core.dataspace

import android.content.Context
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.session.SessionRestoreCoordinator
import com.ward.expensetracker.domain.model.Account
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.ExpenseTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.data.repository.RoomAccountRepository
import com.ward.expensetracker.feature.accounts.data.repository.RoomOpeningBalanceRepository
import com.ward.expensetracker.feature.backup.data.local.RoomBackupRepository
import com.ward.expensetracker.feature.backup.data.local.RoomBackupRestoreRepository
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreError
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult
import com.ward.expensetracker.feature.backup.domain.model.ParsedBackup
import com.ward.expensetracker.feature.backup.domain.validation.BackupSnapshotValidator
import com.ward.expensetracker.feature.categories.data.repository.RoomCategoryRepository
import com.ward.expensetracker.feature.reports.data.repository.RoomReportSnapshotRepository
import com.ward.expensetracker.feature.transactions.data.repository.RoomTransactionRepository
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class RepositoryDataSpaceIsolationTest {
    private lateinit var context: Context
    private lateinit var metaStore: InMemoryDataSpaceMetaStore
    private lateinit var coordinator: SessionRestoreCoordinator
    private lateinit var migrator: LegacyDatabaseMigrator
    private lateinit var dataSpaceManager: LocalDataSpaceManager

    private lateinit var accountRepo: RoomAccountRepository
    private lateinit var openingBalanceRepo: RoomOpeningBalanceRepository
    private lateinit var categoryRepo: RoomCategoryRepository
    private lateinit var transactionRepo: RoomTransactionRepository
    private lateinit var reportSnapshotRepo: RoomReportSnapshotRepository
    private lateinit var backupRepo: RoomBackupRepository
    private lateinit var restoreRepo: RoomBackupRestoreRepository

    private val trackedDbFiles = mutableListOf<File>()
    private val t0 = Instant.parse("2026-12-01T08:00:00Z")
    private val t1 = Instant.parse("2026-12-02T10:00:00Z")
    private val balancesUseCase = CalculateAccountBalancesUseCase()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        metaStore = InMemoryDataSpaceMetaStore()
        coordinator = SessionRestoreCoordinator()
        migrator = LegacyDatabaseMigrator(context, metaStore)
        dataSpaceManager = LocalDataSpaceManager(
            context = context,
            metaStore = metaStore,
            legacyDatabaseMigrator = migrator,
            sessionRestoreCoordinator = coordinator,
            databaseOpener = { dbName ->
                trackedDbFiles.add(SqliteClosedSnapshotHelper.databaseFile(context, dbName))
                ExpenseTrackerDatabase.create(context, dbName)
            }
        )
        accountRepo = RoomAccountRepository(dataSpaceManager)
        openingBalanceRepo = RoomOpeningBalanceRepository(dataSpaceManager)
        categoryRepo = RoomCategoryRepository(dataSpaceManager)
        transactionRepo = RoomTransactionRepository(dataSpaceManager)
        reportSnapshotRepo = RoomReportSnapshotRepository(dataSpaceManager)
        backupRepo = RoomBackupRepository(dataSpaceManager)
        restoreRepo = RoomBackupRestoreRepository(dataSpaceManager)
        cleanDbFiles()
    }

    @After
    fun tearDown() = runBlocking {
        dataSpaceManager.closeActiveSpace()
        cleanDbFiles()
    }

    @Test
    fun readsWritesAndFinancialCalculationsAreIsolatedAcrossGuestUserAAndUserB() = runBlocking {
        // 1. Guest space: 1,000.00 EGP opening balance - 125.00 expense = 875.00 EGP
        switchTo(LocalDataSpaceId.Guest)
        seedLedger(
            accountId = "acc-guest",
            accountName = "Guest Wallet",
            categoryId = "cat-guest",
            openingBalanceMinor = 100_000L,
            expenseId = "tx-guest",
            expenseMinor = 12_500L
        )

        // 2. User A space: 500.00 EGP opening balance - 50.00 expense = 450.00 EGP
        switchTo(LocalDataSpaceId.Account("uid-a"))
        assertTrue(accountRepo.observeAll().first().isEmpty())
        assertTrue(openingBalanceRepo.observeAll().first().isEmpty())
        assertTrue(transactionRepo.observeAll().first().isEmpty())
        seedLedger(
            accountId = "acc-a",
            accountName = "Alice Bank",
            categoryId = "cat-a",
            openingBalanceMinor = 50_000L,
            expenseId = "tx-a",
            expenseMinor = 5_000L
        )

        // 3. User B space: 200.00 EGP opening balance - 20.00 expense = 180.00 EGP
        switchTo(LocalDataSpaceId.Account("uid-b"))
        assertTrue(accountRepo.observeAll().first().isEmpty())
        assertNull(accountRepo.getById("acc-a"))
        assertNull(accountRepo.getById("acc-guest"))
        seedLedger(
            accountId = "acc-b",
            accountName = "Bob Cash",
            categoryId = "cat-b",
            openingBalanceMinor = 20_000L,
            expenseId = "tx-b",
            expenseMinor = 2_000L
        )

        // Verify balances and strict isolation when returning to each space.
        assertSpaceLedger(
            spaceId = LocalDataSpaceId.Guest,
            expectedAccountId = "acc-guest",
            expectedExpenseId = "tx-guest",
            expectedBalanceMinor = 87_500L
        )
        assertSpaceLedger(
            spaceId = LocalDataSpaceId.Account("uid-a"),
            expectedAccountId = "acc-a",
            expectedExpenseId = "tx-a",
            expectedBalanceMinor = 45_000L
        )
        assertSpaceLedger(
            spaceId = LocalDataSpaceId.Account("uid-b"),
            expectedAccountId = "acc-b",
            expectedExpenseId = "tx-b",
            expectedBalanceMinor = 18_000L
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun spaceTransitionCancelsOldReactiveFlowsImmediatelyAndEmitsOnlyNewSpaceData() = runBlocking {
        withTimeout(15_000L) {
            switchTo(LocalDataSpaceId.Guest)
            accountRepo.create(account("acc-guest", "Guest"))

            switchTo(LocalDataSpaceId.Account("uid-a"))
            accountRepo.create(account("acc-a", "Alice"))

            // Start collecting reactive flows on User A BEFORE switching back to Guest.
            val accountEmissions = Channel<List<String>>(Channel.UNLIMITED)
            val snapshotEmissions = Channel<List<String>>(Channel.UNLIMITED)
            val initialAccountsSeen = CompletableDeferred<Unit>()
            val initialSnapshotSeen = CompletableDeferred<Unit>()

            coroutineScope {
                val accountJob = launch(Dispatchers.Default) {
                    accountRepo.observeAll().collect { rows ->
                        accountEmissions.trySend(rows.map { it.id })
                        initialAccountsSeen.complete(Unit)
                    }
                }
                val snapshotJob = launch(Dispatchers.Default) {
                    reportSnapshotRepo.observeSnapshot().collect { snap ->
                        snapshotEmissions.trySend(snap.accounts.map { it.id })
                        initialSnapshotSeen.complete(Unit)
                    }
                }

                initialAccountsSeen.await()
                initialSnapshotSeen.await()
                assertEquals(listOf("acc-a"), accountEmissions.receive())
                assertEquals(listOf("acc-a"), snapshotEmissions.receive())

                // Switch to Guest while collectors are active; must NOT deadlock on awaitDrained().
                switchTo(LocalDataSpaceId.Guest)

                assertEquals(listOf("acc-guest"), accountEmissions.receive())
                assertEquals(listOf("acc-guest"), snapshotEmissions.receive())

                // Mutate Guest DB and verify active collectors see Guest updates only.
                accountRepo.create(account("acc-guest-2", "Guest 2"))
                assertEquals(listOf("acc-guest", "acc-guest-2"), accountEmissions.receive())
                assertEquals(listOf("acc-guest", "acc-guest-2"), snapshotEmissions.receive())

                accountJob.cancel()
                snapshotJob.cancel()
            }

            val guestSpace = dataSpaceManager.currentSpaceOrNull()!!
            assertEquals(0, guestSpace.leaseGate.activeLeaseCount())
        }
    }

    @Test
    fun cancelledReactiveFlowReleasesLeaseCleanly() = runBlocking {
        withTimeout(15_000L) {
            switchTo(LocalDataSpaceId.Guest)
            val space = dataSpaceManager.currentSpaceOrNull()!!
            val entered = CompletableDeferred<Unit>()

            val job = launch(Dispatchers.Default) {
                accountRepo.observeAll().collect {
                    entered.complete(Unit)
                    // Keep collecting until cancelled.
                }
            }

            entered.await()
            assertEquals(1, space.leaseGate.activeLeaseCount())

            job.cancel()
            job.join()
            assertEquals(0, space.leaseGate.activeLeaseCount())
        }
    }

    @Test
    fun oneShotReadReturnsCurrentSpaceDataAndRejectsMidReadSpaceChange() = runBlocking {
        withTimeout(15_000L) {
            switchTo(LocalDataSpaceId.Account("uid-a"))
            accountRepo.create(account("acc-a", "Alice"))
            switchTo(LocalDataSpaceId.Account("uid-b"))
            accountRepo.create(account("acc-b", "Bob"))

            assertNull(accountRepo.getById("acc-a"))
            assertEquals("Bob", accountRepo.getById("acc-b")?.name)

            val bobSpace = dataSpaceManager.currentSpaceOrNull()!!
            val entered = CompletableDeferred<Unit>()
            val allowFinish = CompletableDeferred<Unit>()

            coroutineScope {
                val midRead = launch {
                    try {
                        dataSpaceManager.readInSpace(bobSpace.id, bobSpace.generation) { db ->
                            entered.complete(Unit)
                            allowFinish.await()
                            db.accountDao().findById("acc-b")
                        }
                        fail("Expected DataSpaceChangedException after mid-read space switch")
                    } catch (_: DataSpaceChangedException) {
                        // Expected
                    }
                }

                entered.await()
                val switcher = launch(Dispatchers.Default) {
                    switchTo(LocalDataSpaceId.Account("uid-a"))
                }
                while (!bobSpace.leaseGate.isClosing()) {
                    yield()
                }
                allowFinish.complete(Unit)
                midRead.join()
                switcher.join()
            }

            // Subsequent one-shot read resolves strictly against User A.
            assertEquals("Alice", accountRepo.getById("acc-a")?.name)
            assertNull(accountRepo.getById("acc-b"))
        }
    }

    @Test
    fun backupExportAndRestoreOperateStrictlyWithinActiveDataSpace() = runBlocking {
        switchTo(LocalDataSpaceId.Account("uid-a"))
        seedLedger(
            accountId = "acc-a",
            accountName = "Alice",
            categoryId = "cat-a",
            openingBalanceMinor = 30_000L,
            expenseId = "tx-a",
            expenseMinor = 4_000L
        )
        val aliceEnvelope = backupRepo.readSnapshot(createdAtUtc = 1_765_900_000_000L)
        assertEquals(listOf("acc-a"), aliceEnvelope.data.accounts.map { it.id })

        // Switch to User B with completely separate data.
        switchTo(LocalDataSpaceId.Account("uid-b"))
        seedLedger(
            accountId = "acc-b",
            accountName = "Bob",
            categoryId = "cat-b",
            openingBalanceMinor = 90_000L,
            expenseId = "tx-b",
            expenseMinor = 10_000L
        )

        // Restore Alice's snapshot while User B is active -> replaces User B ONLY.
        val validated = BackupSnapshotValidator(balancesUseCase).validate(
            ParsedBackup(aliceEnvelope, hasUnknownKeys = false)
        ) as BackupImportResult.Ready
        val restoreResult = restoreRepo.restore(validated.preview)
        assertTrue(restoreResult is BackupRestoreResult.Success)
        assertEquals(listOf("acc-a"), accountRepo.observeAll().first().map { it.id })
        assertNull(accountRepo.getById("acc-b"))

        // Mutate User B's restored copy and verify User A remains untouched.
        accountRepo.create(account("acc-b-extra", "Bob Extra"))
        switchTo(LocalDataSpaceId.Account("uid-a"))
        assertEquals(listOf("acc-a"), accountRepo.observeAll().first().map { it.id })
        assertNull(accountRepo.getById("acc-b-extra"))
    }

    @Test
    fun uninitializedAndOpenFailedStatesPropagateErrorsWithoutFallback() = runBlocking {
        // Before any space opens (Initializing): one-shot reads/writes fail closed; restore fails safely.
        try {
            accountRepo.getById("acc-any")
            fail("Expected DataSpaceNotReadyException")
        } catch (_: DataSpaceNotReadyException) {
            // Expected
        }
        try {
            accountRepo.create(account("acc-any", "Any"))
            fail("Expected DataSpaceNotReadyException")
        } catch (_: DataSpaceNotReadyException) {
            // Expected
        }
        try {
            backupRepo.readSnapshot(createdAtUtc = 1L)
            fail("Expected DataSpaceNotReadyException")
        } catch (_: DataSpaceNotReadyException) {
            // Expected
        }

        // Open Guest with real data, then fail opening a target account database.
        val failMeta = InMemoryDataSpaceMetaStore()
        val failingManager = LocalDataSpaceManager(
            context = context,
            metaStore = failMeta,
            legacyDatabaseMigrator = LegacyDatabaseMigrator(context, failMeta),
            sessionRestoreCoordinator = SessionRestoreCoordinator(),
            databaseOpener = { dbName ->
                if (dbName == LocalDataSpaceFileNaming.databaseNameFor(LocalDataSpaceId.Account("uid-fail"))) {
                    throw IllegalStateException("Disk open error")
                }
                trackedDbFiles.add(SqliteClosedSnapshotHelper.databaseFile(context, dbName))
                ExpenseTrackerDatabase.create(context, dbName)
            }
        )
        val failAccountRepo = RoomAccountRepository(failingManager)
        val failRestoreRepo = RoomBackupRestoreRepository(failingManager)
        val failBackupRepo = RoomBackupRepository(failingManager)
        try {
            failingManager.switchToSpace(LocalDataSpaceId.Guest) { null }
            failAccountRepo.create(account("guest-secret", "Guest Secret"))
            val guestEnvelope = failBackupRepo.readSnapshot(createdAtUtc = 2L)
            val ready = BackupSnapshotValidator(balancesUseCase).validate(
                ParsedBackup(guestEnvelope, hasUnknownKeys = false)
            ) as BackupImportResult.Ready

            val openState = failingManager.switchToSpace(LocalDataSpaceId.Account("uid-fail")) { "uid-fail" }
            assertTrue(openState is LocalDataSpaceState.OpenFailed)

            // Reactive flow MUST fail closed instead of falling back to Guest.
            try {
                failAccountRepo.observeAll().first()
                fail("Expected DataSpaceOperationFailedException")
            } catch (e: DataSpaceOperationFailedException) {
                assertEquals(DataSpaceError.DatabaseOpenFailed, e.error)
            }

            // One-shot read MUST fail closed.
            try {
                failAccountRepo.getById("guest-secret")
                fail("Expected DataSpaceNotReadyException")
            } catch (_: DataSpaceNotReadyException) {
                // Expected
            }

            // Restore MUST return Failure instead of touching Guest.
            assertEquals(
                BackupRestoreResult.Failure(BackupRestoreError.Unexpected),
                failRestoreRepo.restore(ready.preview)
            )
        } finally {
            failingManager.closeActiveSpace()
        }
    }

    private suspend fun switchTo(spaceId: LocalDataSpaceId) {
        val uid = (spaceId as? LocalDataSpaceId.Account)?.uid
        val state = dataSpaceManager.switchToSpace(spaceId) { uid }
        assertTrue("Expected Ready state for $spaceId, got $state", state is LocalDataSpaceState.Ready)
    }

    private suspend fun seedLedger(
        accountId: String,
        accountName: String,
        categoryId: String,
        openingBalanceMinor: Long,
        expenseId: String,
        expenseMinor: Long
    ) {
        accountRepo.create(account(accountId, accountName))
        openingBalanceRepo.create(
            OpeningBalance(
                id = "ob-$accountId",
                accountId = accountId,
                amount = Money(openingBalanceMinor, Currency.EGP),
                effectiveAt = t0,
                createdAt = t0
            )
        )
        categoryRepo.create(
            Category(
                id = categoryId,
                name = "Expense $categoryId",
                type = CategoryType.EXPENSE,
                createdAt = t0,
                updatedAt = t0
            )
        )
        transactionRepo.create(
            ExpenseTransaction(
                id = expenseId,
                sourceAccountId = accountId,
                amount = Money(expenseMinor, Currency.EGP),
                categoryId = categoryId,
                reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, t1),
                occurredAt = t1,
                createdAt = t1,
                note = "Note for $expenseId"
            )
        )
    }

    private suspend fun assertSpaceLedger(
        spaceId: LocalDataSpaceId,
        expectedAccountId: String,
        expectedExpenseId: String,
        expectedBalanceMinor: Long
    ) {
        switchTo(spaceId)
        val accounts = accountRepo.observeAll().first()
        val openingBalances = openingBalanceRepo.observeAll().first()
        val transactions = transactionRepo.observeAll().first()
        val snapshot = reportSnapshotRepo.observeSnapshot().first()

        assertEquals(listOf(expectedAccountId), accounts.map { it.id })
        assertEquals(listOf("ob-$expectedAccountId"), openingBalances.map { it.id })
        assertEquals(listOf(expectedExpenseId), transactions.map { it.id })
        assertEquals(listOf(expectedAccountId), snapshot.accounts.map { it.id })
        assertEquals(listOf(expectedExpenseId), snapshot.transactions.map { it.id })

        val computed = balancesUseCase(
            accounts = accounts,
            openingBalances = openingBalances,
            transactions = transactions
        )
        assertEquals(expectedBalanceMinor, computed.balancesByAccountId[expectedAccountId]?.minorUnits)
    }

    private fun account(id: String, name: String): Account = Account(
        id = id,
        name = name,
        type = AccountType.CASH,
        currency = Currency.EGP,
        createdAt = t0,
        updatedAt = t0
    )

    private fun cleanDbFiles() {
        trackedDbFiles.forEach { SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(it) }
        trackedDbFiles.clear()
        SqliteClosedSnapshotHelper.databaseDirectory(context)
            .listFiles()
            ?.filter { it.name.startsWith("expense_tracker") }
            ?.forEach { it.delete() }
    }
}
