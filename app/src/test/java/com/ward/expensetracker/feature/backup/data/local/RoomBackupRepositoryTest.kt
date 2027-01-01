package com.ward.expensetracker.feature.backup.data.local

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceEntity
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.transactions.data.local.TransactionEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class RoomBackupRepositoryTest {

    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var repository: RoomBackupRepository

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        repository = RoomBackupRepository(TestDataSpaceFactory.forDatabase(database))
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun readsAllFiveTablesAndLiveSchemaVersionInSingleSnapshot() = runBlocking {
        // Accounts (active + archived)
        database.accountDao().insert(
            AccountEntity(
                id = "acc-b",
                name = "USD Bank",
                accountType = "BANK",
                currencyCode = "USD",
                createdAtUtc = 2_000L,
                updatedAtUtc = 3_000L,
                archivedAtUtc = 3_000L
            )
        )
        database.accountDao().insert(
            AccountEntity(
                id = "acc-a",
                name = "Cash EGP",
                accountType = "CASH",
                currencyCode = "EGP",
                createdAtUtc = 1_000L,
                updatedAtUtc = 1_500L,
                archivedAtUtc = null
            )
        )

        // Categories (active + archived)
        database.categoryDao().insert(
            CategoryEntity(
                id = "cat-old",
                name = "Archived",
                categoryType = "EXPENSE",
                createdAtUtc = 1_000L,
                updatedAtUtc = 4_000L,
                archivedAtUtc = 4_000L
            )
        )
        database.categoryDao().insert(
            CategoryEntity(
                id = "cat-salary",
                name = "Salary",
                categoryType = "INCOME",
                createdAtUtc = 1_100L,
                updatedAtUtc = 1_100L,
                archivedAtUtc = null
            )
        )

        // Opening balance
        database.openingBalanceDao().insert(
            OpeningBalanceEntity(
                id = "ob-1",
                accountId = "acc-a",
                amountMinorUnits = 250_000L,
                amountCurrencyCode = "EGP",
                effectiveAtUtc = 900L,
                createdAtUtc = 1_000L
            )
        )

        // Transactions: income, cross-currency transfer (voided), linked transfer fee (voided)
        database.transactionDao().insert(
            TransactionEntity(
                id = "tx-income",
                transactionType = "INCOME",
                occurredAtUtc = 5_000L,
                createdAtUtc = 5_001L,
                note = "Bonus",
                voidedAtUtc = null,
                sourceAccountId = null,
                destinationAccountId = "acc-a",
                amountMinorUnits = 100_000L,
                amountCurrencyCode = "EGP",
                categoryId = "cat-salary",
                reportingCurrencyCode = "EGP",
                reportingEgpPerUnit = "1.0000",
                reportingRecordedAtUtc = 5_001L,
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
        database.transactionDao().insert(
            TransactionEntity(
                id = "tx-transfer",
                transactionType = "TRANSFER",
                occurredAtUtc = 6_000L,
                createdAtUtc = 6_001L,
                note = null,
                voidedAtUtc = 7_000L,
                sourceAccountId = "acc-a",
                destinationAccountId = "acc-b",
                amountMinorUnits = null,
                amountCurrencyCode = null,
                categoryId = null,
                reportingCurrencyCode = null,
                reportingEgpPerUnit = null,
                reportingRecordedAtUtc = null,
                sentAmountMinorUnits = 50_000L,
                sentCurrencyCode = "EGP",
                receivedAmountMinorUnits = 1_000L,
                receivedCurrencyCode = "USD",
                transferRateFromCurrencyCode = "EGP",
                transferRateToCurrencyCode = "USD",
                transferRateToPerFrom = "0.020000",
                transferRateAppliedAtUtc = 6_000L,
                transferFeeForId = null
            )
        )
        database.transactionDao().insert(
            TransactionEntity(
                id = "tx-fee",
                transactionType = "EXPENSE",
                occurredAtUtc = 6_000L,
                createdAtUtc = 6_002L,
                note = "Transfer fee",
                voidedAtUtc = 7_000L,
                sourceAccountId = "acc-a",
                destinationAccountId = null,
                amountMinorUnits = 1_500L,
                amountCurrencyCode = "EGP",
                categoryId = "cat-old",
                reportingCurrencyCode = "EGP",
                reportingEgpPerUnit = "1",
                reportingRecordedAtUtc = 6_002L,
                sentAmountMinorUnits = null,
                sentCurrencyCode = null,
                receivedAmountMinorUnits = null,
                receivedCurrencyCode = null,
                transferRateFromCurrencyCode = null,
                transferRateToCurrencyCode = null,
                transferRateToPerFrom = null,
                transferRateAppliedAtUtc = null,
                transferFeeForId = "tx-transfer"
            )
        )

        // Initialization markers inserted out of alphabetical key order
        insertMarker("z_marker", 800L)
        insertMarker("a_marker", 900L)

        val snapshotCreatedAt = 9_999_999L
        val envelope = repository.readSnapshot(snapshotCreatedAt)

        assertEquals(BackupFormatConstants.APPLICATION_ID, envelope.applicationId)
        assertEquals(BackupFormatConstants.FORMAT_VERSION, envelope.backupFormatVersion)
        assertEquals(
            BackupFormatConstants.MIN_COMPATIBLE_VERSION,
            envelope.minCompatibleBackupVersion
        )
        assertEquals(5, envelope.databaseSchemaVersion)
        assertEquals(snapshotCreatedAt, envelope.createdAtUtc)

        // Deterministic ordering and verbatim preservation
        assertEquals(listOf("acc-a", "acc-b"), envelope.data.accounts.map { it.id })
        assertNull(envelope.data.accounts[0].archivedAtUtc)
        assertEquals(3_000L, envelope.data.accounts[1].archivedAtUtc)

        assertEquals(listOf("cat-old", "cat-salary"), envelope.data.categories.map { it.id })
        assertEquals(4_000L, envelope.data.categories[0].archivedAtUtc)

        assertEquals(1, envelope.data.openingBalances.size)
        assertEquals(250_000L, envelope.data.openingBalances[0].amountMinorUnits)
        assertEquals("acc-a", envelope.data.openingBalances[0].accountId)

        assertEquals(
            listOf("tx-income", "tx-transfer", "tx-fee"),
            envelope.data.transactions.map { it.id }
        )
        assertEquals("1.0000", envelope.data.transactions[0].reportingEgpPerUnit)
        assertEquals("0.020000", envelope.data.transactions[1].transferRateToPerFrom)
        assertEquals(7_000L, envelope.data.transactions[1].voidedAtUtc)
        assertEquals("tx-transfer", envelope.data.transactions[2].transferFeeForId)
        assertEquals("cat-old", envelope.data.transactions[2].categoryId)

        assertEquals(
            listOf("a_marker", "z_marker"),
            envelope.data.initializationMarkers.map { it.key }
        )
        assertEquals(900L, envelope.data.initializationMarkers[0].completedAtUtc)
        assertEquals(800L, envelope.data.initializationMarkers[1].completedAtUtc)
    }

    @Test
    fun readsEmptyDatabaseSnapshotWithSchemaVersionFive() = runBlocking {
        val envelope = repository.readSnapshot(123L)

        assertEquals(5, envelope.databaseSchemaVersion)
        assertTrue(envelope.data.accounts.isEmpty())
        assertTrue(envelope.data.categories.isEmpty())
        assertTrue(envelope.data.openingBalances.isEmpty())
        assertTrue(envelope.data.transactions.isEmpty())
        assertTrue(envelope.data.initializationMarkers.isEmpty())
    }

    private suspend fun insertMarker(key: String, completedAtUtc: Long) {
        database.useWriterConnection { connection ->
            connection.usePrepared(
                "INSERT INTO initialization_markers (`key`, completedAtUtc) VALUES (?, ?)"
            ) { statement ->
                statement.bindText(1, key)
                statement.bindLong(2, completedAtUtc)
                statement.step()
            }
        }
    }
}
