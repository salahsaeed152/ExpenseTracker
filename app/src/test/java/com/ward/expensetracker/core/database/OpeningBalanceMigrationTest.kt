package com.ward.expensetracker.core.database

import android.database.sqlite.SQLiteDatabase
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.OpeningBalance
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.accounts.data.local.toDomain as openingBalanceToDomain
import com.ward.expensetracker.feature.accounts.data.local.toEntity as openingBalanceToEntity
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.transactions.data.local.toDomain as transactionToDomain
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class OpeningBalanceMigrationTest {
    @Test
    fun migrationFromVersionFourPreservesLegacyTablesAndEnforcesOpeningBalanceConstraints() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "opening_balance_migration_test.db"
        context.deleteDatabase(databaseName)
        createVersionFourDatabase(context.getDatabasePath(databaseName))

        val database = Room.databaseBuilder<ExpenseTrackerDatabase>(context, databaseName)
            .setDriver(AndroidSQLiteDriver())
            .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5)
            .build()
        try {
            val expectedCash = AccountEntity(
                id = "sample-cash",
                name = "Sample cash",
                accountType = "CASH",
                currencyCode = "EGP",
                createdAtUtc = createdAt.toEpochMilli(),
                updatedAtUtc = updatedAt.toEpochMilli(),
                archivedAtUtc = null
            )
            val expectedArchived = AccountEntity(
                id = "sample-archived",
                name = "Archived wallet",
                accountType = "WALLET",
                currencyCode = "SAR",
                createdAtUtc = createdAt.toEpochMilli(),
                updatedAtUtc = updatedAt.toEpochMilli(),
                archivedAtUtc = updatedAt.toEpochMilli()
            )
            val expectedCategory = CategoryEntity(
                id = "cat-salary",
                name = "Salary",
                categoryType = "INCOME",
                createdAtUtc = createdAt.toEpochMilli(),
                updatedAtUtc = updatedAt.toEpochMilli(),
                archivedAtUtc = null
            )
            val expectedTransaction = IncomeTransaction(
                id = "legacy-income",
                occurredAt = occurredAt,
                createdAt = createdAt,
                destinationAccountId = "sample-cash",
                amount = Money(12_345L, Currency.EGP),
                categoryId = "cat-salary",
                reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, createdAt)
            )
            val expectedMarker = InitializationMarkerEntity(
                key = StarterCategorySeeder.MARKER_KEY,
                completedAtUtc = createdAt.toEpochMilli()
            )

            assertEquals(expectedCash, database.accountDao().findById(expectedCash.id))
            assertEquals(expectedArchived, database.accountDao().findById(expectedArchived.id))
            assertEquals(expectedCategory, database.categoryDao().findById(expectedCategory.id))
            assertEquals(
                expectedTransaction,
                database.transactionDao().findById(expectedTransaction.id)?.transactionToDomain()
            )
            assertEquals(expectedMarker, database.initializationMarkerDao().findByKey(expectedMarker.key))

            val negativeOpening = OpeningBalance(
                id = "ob-cash",
                accountId = "sample-cash",
                amount = Money(-10_500L, Currency.EGP),
                effectiveAt = createdAt,
                createdAt = updatedAt
            )
            val zeroOpening = OpeningBalance(
                id = "ob-archived",
                accountId = "sample-archived",
                amount = Money(0L, Currency.SAR),
                effectiveAt = createdAt,
                createdAt = updatedAt
            )
            database.openingBalanceDao().insert(negativeOpening.openingBalanceToEntity())
            database.openingBalanceDao().insert(zeroOpening.openingBalanceToEntity())

            assertEquals(
                negativeOpening,
                database.openingBalanceDao().findById("ob-cash")?.openingBalanceToDomain()
            )
            assertEquals(
                zeroOpening,
                database.openingBalanceDao().findByAccountId("sample-archived")?.openingBalanceToDomain()
            )
            assertEquals(2, database.openingBalanceDao().observeAll().first().size)

            // Unique index on accountId must reject a second opening balance on the same account.
            assertThrows(RuntimeException::class.java) {
                runBlocking {
                    database.openingBalanceDao().insert(
                        OpeningBalance(
                            id = "ob-duplicate-account",
                            accountId = "sample-cash",
                            amount = Money(5_000L, Currency.EGP),
                            effectiveAt = occurredAt,
                            createdAt = occurredAt
                        ).openingBalanceToEntity()
                    )
                }
            }

            // Foreign key to accounts(id) must reject an opening balance for a nonexistent account.
            assertThrows(RuntimeException::class.java) {
                runBlocking {
                    database.openingBalanceDao().insert(
                        OpeningBalance(
                            id = "ob-orphan",
                            accountId = "nonexistent-account",
                            amount = Money(1_000L, Currency.EGP),
                            effectiveAt = occurredAt,
                            createdAt = occurredAt
                        ).openingBalanceToEntity()
                    )
                }
            }

            // Verify legacy rows remain intact after opening balance writes and rejected inserts.
            assertEquals(expectedCash, database.accountDao().findById(expectedCash.id))
            assertEquals(expectedArchived, database.accountDao().findById(expectedArchived.id))
            assertEquals(expectedCategory, database.categoryDao().findById(expectedCategory.id))
            assertEquals(
                expectedTransaction,
                database.transactionDao().findById(expectedTransaction.id)?.transactionToDomain()
            )
            assertEquals(expectedMarker, database.initializationMarkerDao().findByKey(expectedMarker.key))
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun createVersionFourDatabase(file: File) {
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { legacy ->
            legacy.setForeignKeyConstraintsEnabled(true)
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
                CREATE TABLE IF NOT EXISTS `transactions` (
                    `id` TEXT NOT NULL,
                    `transactionType` TEXT NOT NULL,
                    `occurredAtUtc` INTEGER NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    `note` TEXT,
                    `voidedAtUtc` INTEGER,
                    `sourceAccountId` TEXT,
                    `destinationAccountId` TEXT,
                    `amountMinorUnits` INTEGER,
                    `amountCurrencyCode` TEXT,
                    `categoryId` TEXT,
                    `reportingCurrencyCode` TEXT,
                    `reportingEgpPerUnit` TEXT,
                    `reportingRecordedAtUtc` INTEGER,
                    `sentAmountMinorUnits` INTEGER,
                    `sentCurrencyCode` TEXT,
                    `receivedAmountMinorUnits` INTEGER,
                    `receivedCurrencyCode` TEXT,
                    `transferRateFromCurrencyCode` TEXT,
                    `transferRateToCurrencyCode` TEXT,
                    `transferRateToPerFrom` TEXT,
                    `transferRateAppliedAtUtc` INTEGER,
                    `transferFeeForId` TEXT,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`sourceAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(`destinationAccountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                    FOREIGN KEY(`transferFeeForId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent()
            )
            legacy.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_occurredAtUtc` ON `transactions` (`occurredAtUtc`)")
            legacy.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_sourceAccountId_occurredAtUtc` ON `transactions` (`sourceAccountId`, `occurredAtUtc`)")
            legacy.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_destinationAccountId_occurredAtUtc` ON `transactions` (`destinationAccountId`, `occurredAtUtc`)")
            legacy.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId_occurredAtUtc` ON `transactions` (`categoryId`, `occurredAtUtc`)")
            legacy.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_transferFeeForId` ON `transactions` (`transferFeeForId`)")
            legacy.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `categories` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `categoryType` TEXT NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    `archivedAtUtc` INTEGER,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent()
            )
            legacy.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_categories_archivedAtUtc` ON `categories` (`archivedAtUtc`)"
            )
            legacy.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `initialization_markers` (
                    `key` TEXT NOT NULL,
                    `completedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`key`)
                )
                """.trimIndent()
            )

            legacy.execSQL(
                "INSERT INTO `accounts` VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("sample-cash", "Sample cash", "CASH", "EGP", createdAt.toEpochMilli(), updatedAt.toEpochMilli(), null)
            )
            legacy.execSQL(
                "INSERT INTO `accounts` VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("sample-archived", "Archived wallet", "WALLET", "SAR", createdAt.toEpochMilli(), updatedAt.toEpochMilli(), updatedAt.toEpochMilli())
            )
            legacy.execSQL(
                "INSERT INTO `categories` VALUES (?, ?, ?, ?, ?, ?)",
                arrayOf<Any?>("cat-salary", "Salary", "INCOME", createdAt.toEpochMilli(), updatedAt.toEpochMilli(), null)
            )
            legacy.execSQL(
                """
                INSERT INTO `transactions` (
                    `id`, `transactionType`, `occurredAtUtc`, `createdAtUtc`,
                    `destinationAccountId`, `amountMinorUnits`, `amountCurrencyCode`, `categoryId`,
                    `reportingCurrencyCode`, `reportingEgpPerUnit`, `reportingRecordedAtUtc`
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>(
                    "legacy-income",
                    "INCOME",
                    occurredAt.toEpochMilli(),
                    createdAt.toEpochMilli(),
                    "sample-cash",
                    12_345L,
                    "EGP",
                    "cat-salary",
                    "EGP",
                    "1",
                    createdAt.toEpochMilli()
                )
            )
            legacy.execSQL(
                "INSERT INTO `initialization_markers` (`key`, `completedAtUtc`) VALUES (?, ?)",
                arrayOf<Any?>(StarterCategorySeeder.MARKER_KEY, createdAt.toEpochMilli())
            )
            legacy.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            legacy.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '$VERSION_FOUR_IDENTITY_HASH')"
            )
            legacy.version = 4
        }
    }

    private companion object {
        const val VERSION_FOUR_IDENTITY_HASH = "c7ecefdc7d68fcd545edaa6b90a27b5c"
        val createdAt: Instant = Instant.parse("2026-12-15T10:00:00Z")
        val updatedAt: Instant = Instant.parse("2026-12-15T11:00:00Z")
        val occurredAt: Instant = Instant.parse("2026-12-16T09:00:00Z")
    }
}
