package com.ward.expensetracker.core.database

import android.database.sqlite.SQLiteDatabase
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.transactions.data.local.toDomain
import com.ward.expensetracker.feature.transactions.data.local.toEntity
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class TransactionMigrationTest {
    @Test
    fun migrationFromVersionOnePreservesAccountsAndSupportsTransactions() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "transaction_migration_test.db"
        context.deleteDatabase(databaseName)
        createVersionOneDatabase(context.getDatabasePath(databaseName))

        val database = Room.databaseBuilder<ExpenseTrackerDatabase>(context, databaseName)
            .setDriver(AndroidSQLiteDriver())
            .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5)
            .build()
        try {
            val expectedAccount = AccountEntity(
                id = "sample-cash",
                name = "Sample cash",
                accountType = "CASH",
                currencyCode = "EGP",
                createdAtUtc = createdAt.toEpochMilli(),
                updatedAtUtc = updatedAt.toEpochMilli(),
                archivedAtUtc = null
            )
            val expectedArchivedAccount = AccountEntity(
                id = "sample-archived",
                name = "Archived wallet",
                accountType = "WALLET",
                currencyCode = "SAR",
                createdAtUtc = createdAt.toEpochMilli(),
                updatedAtUtc = updatedAt.toEpochMilli(),
                archivedAtUtc = updatedAt.toEpochMilli()
            )
            assertEquals(expectedAccount, database.accountDao().findById("sample-cash"))
            assertEquals(expectedArchivedAccount, database.accountDao().findById("sample-archived"))

            val transaction = IncomeTransaction(
                id = "migrated-income",
                occurredAt = occurredAt,
                createdAt = createdAt,
                destinationAccountId = "sample-cash",
                amount = Money(12_345L, Currency.EGP),
                reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, createdAt)
            )
            database.transactionDao().insert(transaction.toEntity())

            assertEquals(transaction, database.transactionDao().findById(transaction.id)?.toDomain())
            assertEquals(expectedAccount, database.accountDao().findById(expectedAccount.id))
            assertEquals(
                expectedArchivedAccount,
                database.accountDao().findById(expectedArchivedAccount.id)
            )
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun createVersionOneDatabase(file: java.io.File) {
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
            legacy.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `accounts` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `accountType` TEXT NOT NULL,
                    `currencyCode` TEXT NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    `archivedAtUtc` INTEGER,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            legacy.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_accounts_archivedAtUtc` ON `accounts` (`archivedAtUtc`)"
            )
            legacy.execSQL(
                """
                INSERT INTO `accounts` (
                    `id`, `name`, `accountType`, `currencyCode`,
                    `createdAtUtc`, `updatedAtUtc`, `archivedAtUtc`
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    "sample-cash",
                    "Sample cash",
                    "CASH",
                    "EGP",
                    createdAt.toEpochMilli(),
                    updatedAt.toEpochMilli(),
                    null
                )
            )
            legacy.execSQL(
                """
                INSERT INTO `accounts` (
                    `id`, `name`, `accountType`, `currencyCode`,
                    `createdAtUtc`, `updatedAtUtc`, `archivedAtUtc`
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    "sample-archived",
                    "Archived wallet",
                    "WALLET",
                    "SAR",
                    createdAt.toEpochMilli(),
                    updatedAt.toEpochMilli(),
                    updatedAt.toEpochMilli()
                )
            )
            legacy.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            legacy.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '$VERSION_ONE_IDENTITY_HASH')"
            )
            legacy.version = 1
        }
    }

    private companion object {
        const val VERSION_ONE_IDENTITY_HASH = "36da53d0901badd76d83d37ffa558db2"
        val createdAt = Instant.parse("2026-12-15T10:00:00Z")
        val updatedAt = Instant.parse("2026-12-15T11:00:00Z")
        val occurredAt = Instant.parse("2026-12-16T09:00:00Z")
    }
}
