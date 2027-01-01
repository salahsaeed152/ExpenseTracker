package com.ward.expensetracker.feature.backup.data.local

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.room3.withReadTransaction
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreError
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class RoomBackupRestoreConcurrencyTest {

    @Test
    fun cancellationAfterDestructiveDeletesPropagatesAndRollsBackAllFiveTables() = runBlocking {
        val armed = AtomicBoolean(false)
        val deletesConfirmed = AtomicBoolean(false)
        val cancellationTriggered = AtomicBoolean(false)
        var restoreJob: kotlinx.coroutines.Job? = null

        val driver = InterceptingDriver(AndroidSQLiteDriver()) { sql, connection ->
            if (armed.get() &&
                sql.contains("INSERT", ignoreCase = true) &&
                sql.contains("accounts", ignoreCase = true)
            ) {
                // Confirm we are inside the write transaction and ALL five tables were already cleared.
                val remainingRows = listOf(
                    "transactions",
                    "opening_balances",
                    "accounts",
                    "categories",
                    "initialization_markers"
                ).sumOf { table ->
                    connection.prepare("SELECT COUNT(*) FROM `$table`").use { stmt ->
                        assertTrue(stmt.step())
                        stmt.getLong(0)
                    }
                }
                assertTrue("Expected active write transaction", connection.inTransaction())
                assertEquals("Expected all 5 tables cleared before cancellation", 0L, remainingRows)
                deletesConfirmed.set(true)
                cancellationTriggered.set(true)
                restoreJob?.cancel()
                throw CancellationException("Cancelled after destructive deletes inside write transaction")
            }
        }

        val database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(driver)
            .build()
        try {
            BackupRestoreTestFixtures.seedBaseline(database)
            val baseline = BackupRestoreTestFixtures.dumpTables(database)
            val repository = RoomBackupRestoreRepository(TestDataSpaceFactory.forDatabase(database))
            val validated = BackupRestoreTestFixtures.validatedReplacementResult()

            armed.set(true)
            var propagatedCancellation = false
            restoreJob = launch {
                try {
                    repository.restore(validated.preview)
                } catch (e: CancellationException) {
                    propagatedCancellation = true
                    throw e
                }
            }
            restoreJob.join()

            assertTrue("Expected destructive deletes to execute before cancellation", deletesConfirmed.get())
            assertTrue("Expected cancellation to be triggered inside transaction", cancellationTriggered.get())
            assertTrue("Expected CancellationException to propagate", propagatedCancellation)
            assertTrue(restoreJob.isCancelled)
            assertEquals(baseline, BackupRestoreTestFixtures.dumpTables(database))
        } finally {
            database.close()
        }
    }

    @Test
    fun eachTableFlowAndTransactionalSnapshotFlowNeverExposeIntermediateStatesOnCommit() =
        runBlocking {
            val database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
                RuntimeEnvironment.getApplication()
            )
                .setDriver(AndroidSQLiteDriver())
                .build()
            try {
                BackupRestoreTestFixtures.seedBaseline(database)
                val baseline = BackupRestoreTestFixtures.dumpTables(database)
                val validated = BackupRestoreTestFixtures.validatedReplacementResult()
                val newData = validated.preview.envelope.data

                val accountEmissions = Channel<Set<String>>(capacity = Channel.UNLIMITED)
                val categoryEmissions = Channel<Set<String>>(capacity = Channel.UNLIMITED)
                val openingBalanceEmissions = Channel<Set<String>>(capacity = Channel.UNLIMITED)
                val transactionEmissions = Channel<Set<String>>(capacity = Channel.UNLIMITED)
                val snapshotEmissions = Channel<ObservedSnapshot>(capacity = Channel.UNLIMITED)

                val allInitialSeen = List(5) { CompletableDeferred<Unit>() }
                val jobs = listOf(
                    launch {
                        database.accountDao().observeAll().collect { rows ->
                            accountEmissions.trySend(rows.map { it.id }.toSet())
                            allInitialSeen[0].complete(Unit)
                        }
                    },
                    launch {
                        database.categoryDao().observeAll().collect { rows ->
                            categoryEmissions.trySend(rows.map { it.id }.toSet())
                            allInitialSeen[1].complete(Unit)
                        }
                    },
                    launch {
                        database.openingBalanceDao().observeAll().collect { rows ->
                            openingBalanceEmissions.trySend(rows.map { it.id }.toSet())
                            allInitialSeen[2].complete(Unit)
                        }
                    },
                    launch {
                        database.transactionDao().observeAll().collect { rows ->
                            transactionEmissions.trySend(rows.map { it.id }.toSet())
                            allInitialSeen[3].complete(Unit)
                        }
                    },
                    launch {
                        database.invalidationTracker.createFlow(
                            "accounts",
                            "categories",
                            "opening_balances",
                            "transactions",
                            emitInitialState = true
                        ).map {
                            database.withReadTransaction {
                                ObservedSnapshot(
                                    accountIds = database.accountDao().getAll().map { it.id }.toSet(),
                                    categoryIds = database.categoryDao().getAll().map { it.id }.toSet(),
                                    openingBalanceIds = database.openingBalanceDao().getAll().map { it.id }.toSet(),
                                    transactionIds = database.transactionDao().getAll().map { it.id }.toSet()
                                )
                            }
                        }.collect { snapshot ->
                            snapshotEmissions.trySend(snapshot)
                            allInitialSeen[4].complete(Unit)
                        }
                    }
                )

                withTimeout(5_000L) { allInitialSeen.forEach { it.await() } }

                val baseAccounts = baseline.accounts.map { it.id }.toSet()
                val baseCategories = baseline.categories.map { it.id }.toSet()
                val baseOpeningBalances = baseline.openingBalances.map { it.id }.toSet()
                val baseTransactions = baseline.transactions.map { it.id }.toSet()
                val baseSnapshot = ObservedSnapshot(baseAccounts, baseCategories, baseOpeningBalances, baseTransactions)

                val newAccounts = newData.accounts.map { it.id }.toSet()
                val newCategories = newData.categories.map { it.id }.toSet()
                val newOpeningBalances = newData.openingBalances.map { it.id }.toSet()
                val newTransactions = newData.transactions.map { it.id }.toSet()
                val newSnapshot = ObservedSnapshot(newAccounts, newCategories, newOpeningBalances, newTransactions)

                assertEquals(baseAccounts, withTimeout(5_000L) { accountEmissions.receive() })
                assertEquals(baseCategories, withTimeout(5_000L) { categoryEmissions.receive() })
                assertEquals(baseOpeningBalances, withTimeout(5_000L) { openingBalanceEmissions.receive() })
                assertEquals(baseTransactions, withTimeout(5_000L) { transactionEmissions.receive() })
                assertEquals(baseSnapshot, withTimeout(5_000L) { snapshotEmissions.receive() })

                val result = RoomBackupRestoreRepository(TestDataSpaceFactory.forDatabase(database)).restore(validated.preview)
                assertTrue(result is BackupRestoreResult.Success)

                // Every single-table Flow transitions strictly from full baseline to full restored state.
                assertOnlyAllowedStates(accountEmissions, setOf(baseAccounts, newAccounts), newAccounts)
                assertOnlyAllowedStates(categoryEmissions, setOf(baseCategories, newCategories), newCategories)
                assertOnlyAllowedStates(openingBalanceEmissions, setOf(baseOpeningBalances, newOpeningBalances), newOpeningBalances)
                assertOnlyAllowedStates(transactionEmissions, setOf(baseTransactions, newTransactions), newTransactions)

                // Multi-table snapshot Flow backed by withReadTransaction sees zero cross-table skew.
                assertOnlyAllowedStates(snapshotEmissions, setOf(baseSnapshot, newSnapshot), newSnapshot)

                jobs.forEach { it.cancel() }
            } finally {
                database.close()
            }
        }

    @Test
    fun failedRestoreDoesNotExposePartialStateToExistingObservers() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        try {
            BackupRestoreTestFixtures.seedBaseline(database)
            val baseline = BackupRestoreTestFixtures.dumpTables(database)
            val validated = BackupRestoreTestFixtures.validatedReplacementResult()

            val baseSnapshot = ObservedSnapshot(
                accountIds = baseline.accounts.map { it.id }.toSet(),
                categoryIds = baseline.categories.map { it.id }.toSet(),
                openingBalanceIds = baseline.openingBalances.map { it.id }.toSet(),
                transactionIds = baseline.transactions.map { it.id }.toSet()
            )
            val emissions = Channel<ObservedSnapshot>(capacity = Channel.UNLIMITED)
            val initialSeen = CompletableDeferred<Unit>()
            val observerJob = launch {
                database.invalidationTracker.createFlow(
                    "accounts",
                    "categories",
                    "opening_balances",
                    "transactions",
                    emitInitialState = true
                ).map {
                    database.withReadTransaction {
                        ObservedSnapshot(
                            accountIds = database.accountDao().getAll().map { it.id }.toSet(),
                            categoryIds = database.categoryDao().getAll().map { it.id }.toSet(),
                            openingBalanceIds = database.openingBalanceDao().getAll().map { it.id }.toSet(),
                            transactionIds = database.transactionDao().getAll().map { it.id }.toSet()
                        )
                    }
                }.collect { snapshot ->
                    emissions.trySend(snapshot)
                    initialSeen.complete(Unit)
                }
            }

            withTimeout(5_000L) { initialSeen.await() }
            assertEquals(baseSnapshot, withTimeout(5_000L) { emissions.receive() })

            // Inject failure after all deletes and after accounts/categories/opening balances/transactions inserted.
            database.useWriterConnection { connection ->
                connection.usePrepared(
                    """
                    CREATE TRIGGER fail_flow_test
                    BEFORE INSERT ON initialization_markers
                    BEGIN
                        SELECT RAISE(ABORT, 'abort before commit');
                    END
                    """.trimIndent()
                ) { it.step() }
            }

            val result = RoomBackupRestoreRepository(TestDataSpaceFactory.forDatabase(database)).restore(validated.preview)
            assertEquals(
                BackupRestoreResult.Failure(BackupRestoreError.ConstraintViolation),
                result
            )

            // Confirm no intermediate/partial emission was delivered after rollback.
            val queued = mutableListOf<ObservedSnapshot>()
            while (true) {
                queued.add(emissions.tryReceive().getOrNull() ?: break)
            }
            assertTrue(
                "Observed partial state after rolled-back restore: $queued",
                queued.all { it == baseSnapshot }
            )

            observerJob.cancel()
            assertEquals(baseline, BackupRestoreTestFixtures.dumpTables(database))
        } finally {
            database.close()
        }
    }

    private suspend fun <T> assertOnlyAllowedStates(
        channel: Channel<T>,
        allowed: Set<T>,
        target: T
    ) {
        val observed = mutableListOf<T>()
        withTimeout(5_000L) {
            while (true) {
                val next = channel.receive()
                observed.add(next)
                assertTrue("Observed unexpected intermediate state: $next (allowed=$allowed)", next in allowed)
                if (next == target) break
            }
        }
        assertTrue(observed.contains(target))
    }

    private data class ObservedSnapshot(
        val accountIds: Set<String>,
        val categoryIds: Set<String>,
        val openingBalanceIds: Set<String>,
        val transactionIds: Set<String>
    )

    private class InterceptingDriver(
        private val delegate: SQLiteDriver,
        private val onBeforeStep: (String, SQLiteConnection) -> Unit
    ) : SQLiteDriver {
        override fun open(fileName: String): SQLiteConnection {
            val raw = delegate.open(fileName)
            return object : SQLiteConnection by raw {
                override fun prepare(sql: String): SQLiteStatement {
                    val stmt = raw.prepare(sql)
                    return object : SQLiteStatement by stmt {
                        override fun step(): Boolean {
                            onBeforeStep(sql, raw)
                            return stmt.step()
                        }
                    }
                }
            }
        }
    }
}
