package com.ward.expensetracker.core.database

import android.database.sqlite.SQLiteDatabase
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.domain.model.IncomeTransaction
import com.ward.expensetracker.domain.model.Money
import com.ward.expensetracker.domain.model.ReportingRateSnapshot
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.transactions.data.local.toDomain as transactionToDomain
import java.io.File
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class StarterCategorySeederTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun freshDatabaseInsertsAllElevenStarterCategoriesAndCompletionMarker() = runBlocking {
        val dbName = "starter_fresh_test.db"
        context.deleteDatabase(dbName)
        val database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        try {
            val categories = database.categoryDao().observeAll().first()
            assertEquals(11, categories.size)
            assertEquals(
                StarterCategorySeeder.STARTER_CATEGORIES.map { Triple(it.id, it.name, it.categoryType) }.toSet(),
                categories.map { Triple(it.id, it.name, it.categoryType) }.toSet()
            )
            assertTrue(categories.all { it.archivedAtUtc == null })
            assertTrue(categories.all { it.createdAtUtc == INITIAL_TIME.toEpochMilli() })
            assertTrue(categories.all { it.updatedAtUtc == INITIAL_TIME.toEpochMilli() })

            val marker = database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
            assertNotNull(marker)
            assertEquals(INITIAL_TIME.toEpochMilli(), marker?.completedAtUtc)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun existingEmptyVersionThreeDatabaseReceivesAllStarterCategories() = runBlocking {
        val dbName = "starter_v3_empty_test.db"
        context.deleteDatabase(dbName)
        createVersionThreeDatabase(context.getDatabasePath(dbName))

        val database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        try {
            val categories = database.categoryDao().observeAll().first()
            assertEquals(11, categories.size)
            assertEquals(
                StarterCategorySeeder.STARTER_CATEGORIES.map { it.id }.toSet(),
                categories.map { it.id }.toSet()
            )
            val marker = database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
            assertEquals(INITIAL_TIME.toEpochMilli(), marker?.completedAtUtc)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun existingDatabaseWithActiveCustomCategoriesAddsNoStarterCategories() = runBlocking {
        val dbName = "starter_v3_active_custom_test.db"
        context.deleteDatabase(dbName)
        val custom = CategoryEntity(
            id = "custom-rent",
            name = "Rent",
            categoryType = "EXPENSE",
            createdAtUtc = LEGACY_TIME.toEpochMilli(),
            updatedAtUtc = LEGACY_TIME.toEpochMilli(),
            archivedAtUtc = null
        )
        createVersionThreeDatabase(context.getDatabasePath(dbName), categories = listOf(custom))

        val database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        try {
            val categories = database.categoryDao().observeAll().first()
            assertEquals(listOf(custom), categories)
            val marker = database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
            assertEquals(INITIAL_TIME.toEpochMilli(), marker?.completedAtUtc)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun existingDatabaseWithOnlyArchivedCategoriesAddsNoStarterCategories() = runBlocking {
        val dbName = "starter_v3_archived_test.db"
        context.deleteDatabase(dbName)
        val archived = CategoryEntity(
            id = "legacy-archived",
            name = "Old Hobby",
            categoryType = "EXPENSE",
            createdAtUtc = LEGACY_TIME.toEpochMilli(),
            updatedAtUtc = LEGACY_UPDATED_TIME.toEpochMilli(),
            archivedAtUtc = LEGACY_UPDATED_TIME.toEpochMilli()
        )
        createVersionThreeDatabase(context.getDatabasePath(dbName), categories = listOf(archived))

        val database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        try {
            val categories = database.categoryDao().observeAll().first()
            assertEquals(listOf(archived), categories)
            val marker = database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
            assertEquals(INITIAL_TIME.toEpochMilli(), marker?.completedAtUtc)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun repeatedInitializationProducesNoDuplicatesAndKeepsOriginalMarker() = runBlocking {
        val dbName = "starter_repeat_test.db"
        context.deleteDatabase(dbName)

        var database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        database.categoryDao().observeAll().first()
        database.close()

        // Reopen with a later clock and also invoke seedIfNeeded directly on a raw connection.
        database = openDatabase(dbName, fixedClock(LATER_TIME))
        try {
            SQLiteDatabase.openDatabase(
                context.getDatabasePath(dbName).path,
                null,
                SQLiteDatabase.OPEN_READWRITE
            ).use { rawDb ->
                StarterCategorySeeder.seedIfNeeded(
                    AndroidSQLiteConnection(rawDb),
                    fixedClock(LATER_TIME)
                )
            }

            val categories = database.categoryDao().observeAll().first()
            assertEquals(11, categories.size)
            val marker = database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
            assertEquals(INITIAL_TIME.toEpochMilli(), marker?.completedAtUtc)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun renamedCategoryRemainsUnchangedAfterReopening() = runBlocking {
        val dbName = "starter_rename_test.db"
        context.deleteDatabase(dbName)

        var database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        database.categoryDao().updateName("seed-expense-food", "Dining Out", LATER_TIME.toEpochMilli())
        database.close()

        database = openDatabase(dbName, fixedClock(LATER_TIME))
        try {
            val food = database.categoryDao().findById("seed-expense-food")
            assertEquals("Dining Out", food?.name)
            assertEquals(11, database.categoryDao().observeAll().first().size)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun archivedStarterCategoryRemainsArchivedAfterReopening() = runBlocking {
        val dbName = "starter_archive_one_test.db"
        context.deleteDatabase(dbName)

        var database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        database.categoryDao().archive("seed-expense-shopping", LATER_TIME.toEpochMilli())
        database.close()

        database = openDatabase(dbName, fixedClock(LATER_TIME))
        try {
            val shopping = database.categoryDao().findById("seed-expense-shopping")
            assertEquals(LATER_TIME.toEpochMilli(), shopping?.archivedAtUtc)
            assertEquals(10, database.categoryDao().observeActive().first().size)
            assertEquals(11, database.categoryDao().observeAll().first().size)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun allCategoriesArchivedAfterInitializationAreNotRecreated() = runBlocking {
        val dbName = "starter_archive_all_test.db"
        context.deleteDatabase(dbName)

        var database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        val initialCategories = database.categoryDao().observeAll().first()
        initialCategories.forEach { category ->
            database.categoryDao().archive(category.id, LATER_TIME.toEpochMilli())
        }
        database.close()

        database = openDatabase(dbName, fixedClock(LATER_TIME))
        try {
            assertTrue(database.categoryDao().observeActive().first().isEmpty())
            val all = database.categoryDao().observeAll().first()
            assertEquals(11, all.size)
            assertTrue(all.all { it.archivedAtUtc == LATER_TIME.toEpochMilli() })
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun hardDeletedCategoriesAfterInitializationAreNotRecreated() = runBlocking {
        val dbName = "starter_hard_delete_test.db"
        context.deleteDatabase(dbName)

        var database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        database.categoryDao().observeAll().first()
        database.close()

        SQLiteDatabase.openDatabase(
            context.getDatabasePath(dbName).path,
            null,
            SQLiteDatabase.OPEN_READWRITE
        ).use { rawDb ->
            rawDb.execSQL("DELETE FROM `categories`")
        }

        database = openDatabase(dbName, fixedClock(LATER_TIME))
        try {
            assertTrue(database.categoryDao().observeAll().first().isEmpty())
            assertNotNull(database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY))
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun migrationThreeToFourPreservesAccountsTransactionsAndCategories() = runBlocking {
        val dbName = "migration_3_to_4_test.db"
        context.deleteDatabase(dbName)

        val expectedAccount = AccountEntity(
            id = "acc-1",
            name = "Main Cash",
            accountType = "CASH",
            currencyCode = "EGP",
            createdAtUtc = LEGACY_TIME.toEpochMilli(),
            updatedAtUtc = LEGACY_UPDATED_TIME.toEpochMilli(),
            archivedAtUtc = null
        )
        val expectedCategory = CategoryEntity(
            id = "cat-1",
            name = "Groceries",
            categoryType = "EXPENSE",
            createdAtUtc = LEGACY_TIME.toEpochMilli(),
            updatedAtUtc = LEGACY_UPDATED_TIME.toEpochMilli(),
            archivedAtUtc = null
        )
        val expectedTransaction = IncomeTransaction(
            id = "tx-1",
            occurredAt = LEGACY_UPDATED_TIME,
            createdAt = LEGACY_TIME,
            destinationAccountId = "acc-1",
            amount = Money(50_000L, Currency.EGP),
            categoryId = "cat-1",
            reportingRate = ReportingRateSnapshot(Currency.EGP, BigDecimal.ONE, LEGACY_TIME)
        )

        createVersionThreeDatabase(
            file = context.getDatabasePath(dbName),
            accounts = listOf(expectedAccount),
            categories = listOf(expectedCategory),
            includeSampleTransaction = true
        )

        val database = openDatabase(dbName, fixedClock(INITIAL_TIME))
        try {
            assertEquals(expectedAccount, database.accountDao().findById("acc-1"))
            assertEquals(expectedCategory, database.categoryDao().findById("cat-1"))
            assertEquals(
                expectedTransaction,
                database.transactionDao().findById("tx-1")?.transactionToDomain()
            )
            // Existing category row prevented starter categories from being inserted.
            assertEquals(listOf(expectedCategory), database.categoryDao().observeAll().first())
            val marker = database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
            assertEquals(INITIAL_TIME.toEpochMilli(), marker?.completedAtUtc)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun missingMarkerAfterMigrationRetriesCleanly() = runBlocking {
        val dbName = "starter_retry_test.db"
        context.deleteDatabase(dbName)
        createVersionThreeDatabase(context.getDatabasePath(dbName))

        // Migrate schema to v4 without running callback to simulate a prior aborted seed leaving no marker.
        var database = Room.databaseBuilder<ExpenseTrackerDatabase>(context, dbName)
            .setDriver(AndroidSQLiteDriver())
            .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5)
            .build()
        assertNull(database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY))
        assertTrue(database.categoryDao().observeAll().first().isEmpty())
        database.close()

        // Reopen with StarterCategoryDatabaseCallback — retries and completes atomically.
        database = openDatabase(dbName, fixedClock(LATER_TIME))
        try {
            assertEquals(11, database.categoryDao().observeAll().first().size)
            val marker = database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
            assertEquals(LATER_TIME.toEpochMilli(), marker?.completedAtUtc)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun seedIfNeededInsideActiveOuterTransactionUsesSavepointAndPreservesOuterTransaction() = runBlocking {
        val dbName = "starter_savepoint_test.db"
        context.deleteDatabase(dbName)
        createVersionThreeDatabase(context.getDatabasePath(dbName))

        // Migrate schema to v4 without running callback so the DB is empty with no marker.
        var database = Room.databaseBuilder<ExpenseTrackerDatabase>(context, dbName)
            .setDriver(AndroidSQLiteDriver())
            .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5)
            .build()
        database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
        database.close()

        SQLiteDatabase.openDatabase(
            context.getDatabasePath(dbName).path,
            null,
            SQLiteDatabase.OPEN_READWRITE
        ).use { rawDb ->
            rawDb.beginTransaction()
            try {
                StarterCategorySeeder.seedIfNeeded(
                    AndroidSQLiteConnection(rawDb),
                    fixedClock(INITIAL_TIME)
                )

                assertTrue(rawDb.inTransaction())
                assertEquals(11, queryCount(rawDb, "SELECT COUNT(*) FROM `categories`"))
                assertEquals(
                    INITIAL_TIME.toEpochMilli(),
                    queryMarkerTimestamp(rawDb, StarterCategorySeeder.MARKER_KEY)
                )

                rawDb.setTransactionSuccessful()
            } finally {
                rawDb.endTransaction()
            }
        }

        // Reopen with callback and later clock: no duplicates and original marker retained.
        database = openDatabase(dbName, fixedClock(LATER_TIME))
        try {
            val categories = database.categoryDao().observeAll().first()
            assertEquals(11, categories.size)
            val marker = database.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
            assertEquals(INITIAL_TIME.toEpochMilli(), marker?.completedAtUtc)
        } finally {
            database.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun midSeedInsertionFailureRollsBackPartialCategoriesAndMarkerThenRetrySucceeds(): Unit = runBlocking {
        val dbName = "starter_atomic_failure_test.db"
        context.deleteDatabase(dbName)
        try {
            createVersionThreeDatabase(context.getDatabasePath(dbName))

            // Migrate schema to v4 without running callback so the DB is empty with no marker.
            val migratedDb = Room.databaseBuilder<ExpenseTrackerDatabase>(context, dbName)
                .setDriver(AndroidSQLiteDriver())
                .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5)
                .build()
            migratedDb.initializationMarkerDao().findByKey(StarterCategorySeeder.MARKER_KEY)
            migratedDb.close()

            SQLiteDatabase.openDatabase(
                context.getDatabasePath(dbName).path,
                null,
                SQLiteDatabase.OPEN_READWRITE
            ).use { rawDb ->
                // Fail on the 5th starter category so earlier inserts must be rolled back.
                rawDb.execSQL(
                    """
                    CREATE TRIGGER `fail_on_health_category`
                    BEFORE INSERT ON `categories`
                    WHEN NEW.`id` = 'seed-expense-health'
                    BEGIN
                        SELECT RAISE(ABORT, 'forced mid-seed failure');
                    END
                    """.trimIndent()
                )

                var caughtFailure: Exception? = null
                try {
                    StarterCategorySeeder.seedIfNeeded(
                        AndroidSQLiteConnection(rawDb),
                        fixedClock(INITIAL_TIME)
                    )
                } catch (failure: Exception) {
                    caughtFailure = failure
                }

                assertNotNull(caughtFailure)
                assertEquals(0, queryCount(rawDb, "SELECT COUNT(*) FROM `categories`"))
                assertNull(queryMarkerTimestamp(rawDb, StarterCategorySeeder.MARKER_KEY))

                rawDb.execSQL("DROP TRIGGER `fail_on_health_category`")

                StarterCategorySeeder.seedIfNeeded(
                    AndroidSQLiteConnection(rawDb),
                    fixedClock(LATER_TIME)
                )

                assertEquals(11, queryCount(rawDb, "SELECT COUNT(*) FROM `categories`"))
                assertEquals(
                    LATER_TIME.toEpochMilli(),
                    queryMarkerTimestamp(rawDb, StarterCategorySeeder.MARKER_KEY)
                )
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    private fun queryCount(db: SQLiteDatabase, sql: String): Int =
        db.rawQuery(sql, null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            cursor.getInt(0)
        }

    private fun queryMarkerTimestamp(db: SQLiteDatabase, key: String): Long? =
        db.rawQuery(
            "SELECT `completedAtUtc` FROM `initialization_markers` WHERE `key` = ?",
            arrayOf(key)
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else null
        }

    private fun openDatabase(name: String, clock: Clock): ExpenseTrackerDatabase =
        Room.databaseBuilder<ExpenseTrackerDatabase>(context, name)
            .setDriver(AndroidSQLiteDriver())
            .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5)
            .addCallback(StarterCategoryDatabaseCallback(clock))
            .build()

    private fun createVersionThreeDatabase(
        file: File,
        accounts: List<AccountEntity> = emptyList(),
        categories: List<CategoryEntity> = emptyList(),
        includeSampleTransaction: Boolean = false
    ) {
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
            legacy.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_archivedAtUtc` ON `categories` (`archivedAtUtc`)")

            accounts.forEach { account ->
                legacy.execSQL(
                    "INSERT INTO `accounts` VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>(
                        account.id,
                        account.name,
                        account.accountType,
                        account.currencyCode,
                        account.createdAtUtc,
                        account.updatedAtUtc,
                        account.archivedAtUtc
                    )
                )
            }
            categories.forEach { category ->
                legacy.execSQL(
                    "INSERT INTO `categories` VALUES (?, ?, ?, ?, ?, ?)",
                    arrayOf<Any?>(
                        category.id,
                        category.name,
                        category.categoryType,
                        category.createdAtUtc,
                        category.updatedAtUtc,
                        category.archivedAtUtc
                    )
                )
            }
            if (includeSampleTransaction) {
                legacy.execSQL(
                    """
                    INSERT INTO `transactions` (
                        `id`, `transactionType`, `occurredAtUtc`, `createdAtUtc`,
                        `destinationAccountId`, `amountMinorUnits`, `amountCurrencyCode`, `categoryId`,
                        `reportingCurrencyCode`, `reportingEgpPerUnit`, `reportingRecordedAtUtc`
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """.trimIndent(),
                    arrayOf<Any?>(
                        "tx-1",
                        "INCOME",
                        LEGACY_UPDATED_TIME.toEpochMilli(),
                        LEGACY_TIME.toEpochMilli(),
                        "acc-1",
                        50_000L,
                        "EGP",
                        "cat-1",
                        "EGP",
                        "1",
                        LEGACY_TIME.toEpochMilli()
                    )
                )
            }

            legacy.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            legacy.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '$VERSION_THREE_IDENTITY_HASH')"
            )
            legacy.version = 3
        }
    }

    private fun fixedClock(instant: Instant): Clock = Clock.fixed(instant, ZoneOffset.UTC)

    private companion object {
        const val VERSION_THREE_IDENTITY_HASH = "bdcdc013ee6087b1cdd5e0dbdee606ca"
        val LEGACY_TIME: Instant = Instant.parse("2026-12-10T08:00:00Z")
        val LEGACY_UPDATED_TIME: Instant = Instant.parse("2026-12-10T09:00:00Z")
        val INITIAL_TIME: Instant = Instant.parse("2026-12-20T10:00:00Z")
        val LATER_TIME: Instant = Instant.parse("2026-12-21T10:00:00Z")
    }
}
