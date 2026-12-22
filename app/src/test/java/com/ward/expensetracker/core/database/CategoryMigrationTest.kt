package com.ward.expensetracker.core.database

import android.database.sqlite.SQLiteDatabase
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.categories.data.local.toDomain as categoryToDomain
import com.ward.expensetracker.feature.categories.data.local.toEntity as categoryToEntity
import com.ward.expensetracker.feature.transactions.data.local.toDomain as transactionToDomain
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
class CategoryMigrationTest {
    @Test
    fun migrationFromVersionTwoPreservesAccountsAndTransactionsAndAddsCategoryPersistence() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val databaseName = "category_migration_test.db"
        context.deleteDatabase(databaseName)
        createVersionTwoDatabase(context.getDatabasePath(databaseName))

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
            val expectedTransaction = IncomeTransaction(
                id = "legacy-income",
                occurredAt = occurredAt,
                createdAt = createdAt,
                destinationAccountId = "sample-cash",
                amount = Money(12_345L, Currency.EGP),
                categoryId = "category-not-yet-persisted",
                reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, createdAt)
            )

            assertEquals(expectedCash, database.accountDao().findById(expectedCash.id))
            assertEquals(expectedArchived, database.accountDao().findById(expectedArchived.id))
            assertEquals(
                expectedTransaction,
                database.transactionDao().findById(expectedTransaction.id)?.transactionToDomain()
            )

            val newCategory = Category(
                id = "salary",
                name = "Salary",
                type = CategoryType.INCOME,
                createdAt = createdAt,
                updatedAt = updatedAt
            )
            database.categoryDao().insert(newCategory.categoryToEntity())
            assertEquals(
                newCategory,
                database.categoryDao().findById(newCategory.id)?.categoryToDomain()
            )

            assertEquals(expectedCash, database.accountDao().findById(expectedCash.id))
            assertEquals(expectedArchived, database.accountDao().findById(expectedArchived.id))
            assertEquals(
                expectedTransaction,
                database.transactionDao().findById(expectedTransaction.id)?.transactionToDomain()
            )
        } finally {
            database.close()
            context.deleteDatabase(databaseName)
        }
    }

    private fun createVersionTwoDatabase(file: java.io.File) {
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
                INSERT INTO `accounts` VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>("sample-cash", "Sample cash", "CASH", "EGP", createdAt.toEpochMilli(), updatedAt.toEpochMilli(), null)
            )
            legacy.execSQL(
                """
                INSERT INTO `accounts` VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
                arrayOf<Any?>("sample-archived", "Archived wallet", "WALLET", "SAR", createdAt.toEpochMilli(), updatedAt.toEpochMilli(), updatedAt.toEpochMilli())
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
                    "category-not-yet-persisted",
                    "EGP",
                    "1",
                    createdAt.toEpochMilli()
                )
            )
            legacy.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            legacy.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '$VERSION_TWO_IDENTITY_HASH')"
            )
            legacy.version = 2
        }
    }

    private companion object {
        const val VERSION_TWO_IDENTITY_HASH = "a9077aec6b85898427c2372ec2a738df"
        val createdAt = Instant.parse("2026-12-15T10:00:00Z")
        val updatedAt = Instant.parse("2026-12-15T11:00:00Z")
        val occurredAt = Instant.parse("2026-12-16T09:00:00Z")
    }
}
