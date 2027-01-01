package com.ward.expensetracker.core.dataspace

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.database.StarterCategorySeeder
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class LegacyDatabaseMigratorTest {
    private lateinit var context: Context
    private lateinit var metaStore: InMemoryDataSpaceMetaStore
    private lateinit var migrator: LegacyDatabaseMigrator
    private lateinit var legacyFile: File
    private lateinit var guestFile: File
    private lateinit var tempFile: File

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        metaStore = InMemoryDataSpaceMetaStore()
        migrator = LegacyDatabaseMigrator(context, metaStore)
        legacyFile = SqliteClosedSnapshotHelper.databaseFile(
            context,
            ExpenseTrackerDatabase.LEGACY_DATABASE_NAME
        )
        guestFile = SqliteClosedSnapshotHelper.databaseFile(
            context,
            LocalDataSpaceFileNaming.GUEST_DATABASE_NAME
        )
        tempFile = SqliteClosedSnapshotHelper.databaseFile(
            context,
            LocalDataSpaceFileNaming.GUEST_DATABASE_NAME + LocalDataSpaceFileNaming.MIGRATING_SUFFIX
        )
        cleanAllDatabaseFiles()
    }

    @After
    fun tearDown() {
        cleanAllDatabaseFiles()
    }

    @Test
    fun `missing legacy database marks migrated flag and returns NoMigrationNeeded`() = runBlocking {
        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.NoMigrationNeeded, result)
        assertTrue(metaStore.isLegacyDbMigrated())
        assertFalse(legacyFile.exists())
        assertFalse(guestFile.exists())
    }

    @Test
    fun `migrates legacy v1 schema preserving accounts and adding starter categories and marker`() = runBlocking {
        createLegacyDatabase(version = 1) { db ->
            insertAccount(db, id = "acc-v1", name = "Cash Wallet", currency = "EGP")
        }

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.MigratedToGuest, result)
        assertTrue(metaStore.isLegacyDbMigrated())
        assertFalse(legacyFile.exists())
        assertTrue(guestFile.exists())

        val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(5, snapshot.userVersion)
        assertEquals(listOf("acc-v1"), snapshot.accounts.map { it.id })
        assertEquals("Cash Wallet", snapshot.accounts.single().name)
        assertEquals(
            StarterCategoryDefinitions.ALL.map { it.id }.toSet(),
            snapshot.categories.map { it.id }.toSet()
        )
        assertTrue(snapshot.initializationMarkers.any { it.key == StarterCategorySeeder.MARKER_KEY })
        assertTrue(snapshot.transactions.isEmpty())
        assertTrue(snapshot.openingBalances.isEmpty())
    }

    @Test
    fun `migrates legacy v2 schema preserving accounts and transactions plus starter categories`() = runBlocking {
        createLegacyDatabase(version = 2) { db ->
            insertAccount(db, id = "acc-v2", name = "Bank", currency = "USD")
            insertExpenseTransaction(db, id = "tx-v2", accountId = "acc-v2", amountMinor = 15_500L, currency = "USD")
        }

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.MigratedToGuest, result)
        val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(5, snapshot.userVersion)
        assertEquals(listOf("acc-v2"), snapshot.accounts.map { it.id })
        assertEquals(listOf("tx-v2"), snapshot.transactions.map { it.id })
        assertEquals(15_500L, snapshot.transactions.single().amountMinorUnits)
        assertEquals(StarterCategoryDefinitions.ALL.size, snapshot.categories.size)
        assertTrue(snapshot.initializationMarkers.any { it.key == StarterCategorySeeder.MARKER_KEY })
    }

    @Test
    fun `migrates legacy v3 schema with user categories without duplicating starters`() = runBlocking {
        createLegacyDatabase(version = 3) { db ->
            insertAccount(db, id = "acc-v3", name = "Card", currency = "EGP")
            insertCategory(db, id = "cat-custom", name = "Custom Pets", type = "EXPENSE")
        }

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.MigratedToGuest, result)
        val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(5, snapshot.userVersion)
        assertEquals(listOf("cat-custom"), snapshot.categories.map { it.id })
        assertEquals("Custom Pets", snapshot.categories.single().name)
        assertEquals(listOf(StarterCategorySeeder.MARKER_KEY), snapshot.initializationMarkers.map { it.key })
    }

    @Test
    fun `migrates empty legacy v3 schema by seeding exact canonical starter categories`() = runBlocking {
        createLegacyDatabase(version = 3) { db ->
            insertAccount(db, id = "acc-v3-empty", name = "Wallet", currency = "EGP")
        }

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.MigratedToGuest, result)
        val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(5, snapshot.userVersion)
        assertEquals(StarterCategoryDefinitions.ALL.size, snapshot.categories.size)
        assertEquals(listOf(StarterCategorySeeder.MARKER_KEY), snapshot.initializationMarkers.map { it.key })
    }

    @Test
    fun `migrates legacy v4 schema with marker guard preventing starter re-seeding`() = runBlocking {
        createLegacyDatabase(version = 4) { db ->
            insertAccount(db, id = "acc-v4", name = "Main", currency = "EGP")
            insertMarker(db, key = StarterCategorySeeder.MARKER_KEY, completedAtUtc = 999L)
            insertMarker(db, key = "custom_flag", completedAtUtc = 1234L)
        }

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.MigratedToGuest, result)
        val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(5, snapshot.userVersion)
        assertTrue("Marker-guarded empty categories must stay empty", snapshot.categories.isEmpty())
        val markers = snapshot.initializationMarkers.associateBy { it.key }
        assertEquals(999L, markers[StarterCategorySeeder.MARKER_KEY]?.completedAtUtc)
        assertEquals(1234L, markers["custom_flag"]?.completedAtUtc)
    }

    @Test
    fun `migrates legacy v4 schema without marker by seeding starters and preserving existing marker`() = runBlocking {
        createLegacyDatabase(version = 4) { db ->
            insertAccount(db, id = "acc-v4-nomark", name = "Main", currency = "EGP")
            insertMarker(db, key = "other_marker", completedAtUtc = 555L)
        }

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.MigratedToGuest, result)
        val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(5, snapshot.userVersion)
        assertEquals(StarterCategoryDefinitions.ALL.size, snapshot.categories.size)
        val markers = snapshot.initializationMarkers.associateBy { it.key }
        assertEquals(555L, markers["other_marker"]?.completedAtUtc)
        assertTrue(StarterCategorySeeder.MARKER_KEY in markers)
    }

    @Test
    fun `migrates legacy v5 schema preserving all tables including opening balances and transfer fees`() = runBlocking {
        createLegacyDatabase(version = 5) { db ->
            insertAccount(db, id = "acc-src", name = "Checking", currency = "EGP")
            insertAccount(db, id = "acc-dst", name = "Savings", currency = "USD")
            insertCategory(db, id = "cat-1", name = "Bills", type = "EXPENSE")
            insertMarker(db, key = StarterCategorySeeder.MARKER_KEY, completedAtUtc = 100L)
            insertOpeningBalance(db, id = "ob-1", accountId = "acc-src", amountMinor = 500_000L, currency = "EGP")
            insertTransferTransaction(db, id = "tx-transfer", sourceId = "acc-src", destId = "acc-dst")
            insertTransferFeeTransaction(db, id = "tx-fee", sourceId = "acc-src", feeForId = "tx-transfer")
        }

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.MigratedToGuest, result)
        val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(5, snapshot.userVersion)
        assertEquals(setOf("acc-src", "acc-dst"), snapshot.accounts.map { it.id }.toSet())
        assertEquals(listOf("cat-1"), snapshot.categories.map { it.id })
        assertEquals(listOf("ob-1"), snapshot.openingBalances.map { it.id })
        assertEquals(500_000L, snapshot.openingBalances.single().amountMinorUnits)
        assertEquals(setOf("tx-transfer", "tx-fee"), snapshot.transactions.map { it.id }.toSet())
        assertEquals(
            "tx-transfer",
            snapshot.transactions.first { it.id == "tx-fee" }.transferFeeForId
        )
    }

    @Test
    fun `migrates WAL mode legacy database with uncheckpointed rows cleanly`() = runBlocking {
        legacyFile.parentFile?.mkdirs()
        val rawDb = SQLiteDatabase.openOrCreateDatabase(legacyFile, null)
        rawDb.enableWriteAheadLogging()
        createSchemaUpToVersion(rawDb, version = 5)
        insertAccount(rawDb, id = "acc-wal", name = "WAL Account", currency = "EGP")
        insertCategory(rawDb, id = "cat-wal", name = "WAL Category", type = "EXPENSE")
        insertMarker(rawDb, key = StarterCategorySeeder.MARKER_KEY, completedAtUtc = 42L)
        insertExpenseTransaction(
            rawDb,
            id = "tx-wal",
            accountId = "acc-wal",
            amountMinor = 88_800L,
            currency = "EGP"
        )
        rawDb.close()

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.MigratedToGuest, result)
        val snapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(guestFile)
        assertEquals(listOf("acc-wal"), snapshot.accounts.map { it.id })
        assertEquals(listOf("tx-wal"), snapshot.transactions.map { it.id })
        assertEquals(88_800L, snapshot.transactions.single().amountMinorUnits)
    }

    @Test
    fun `crash recovery after rename before flag persists marker and removes legacy`() = runBlocking {
        createLegacyDatabase(version = 5) { db ->
            insertAccount(db, id = "acc-crash", name = "Recovered", currency = "EGP")
            insertMarker(db, key = StarterCategorySeeder.MARKER_KEY, completedAtUtc = 10L)
        }
        // Simulate already-copied valid guest DB before flag was persisted.
        SqliteClosedSnapshotHelper.checkpointAndQuiesceClosedFile(legacyFile)
        assertEquals(null, SqliteClosedSnapshotHelper.copyQuiescedDatabaseFile(legacyFile, guestFile))
        assertFalse(metaStore.isLegacyDbMigrated())

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.MigratedToGuest, result)
        assertTrue(metaStore.isLegacyDbMigrated())
        assertFalse(legacyFile.exists())
        assertTrue(guestFile.exists())
    }

    @Test
    fun `crash recovery after flag before delete cleans leftover legacy and temp files`() = runBlocking {
        createLegacyDatabase(version = 5) { db ->
            insertAccount(db, id = "acc-leftover", name = "Leftover", currency = "EGP")
        }
        tempFile.writeText("partial")
        metaStore.setLegacyDbMigrated(true)

        val result = migrator.migrateIfNeeded()

        assertEquals(LegacyMigrationResult.NoMigrationNeeded, result)
        assertFalse(legacyFile.exists())
        assertFalse(tempFile.exists())
    }

    @Test
    fun `corrupt destination mismatch during recovery preserves legacy database untouched`() = runBlocking {
        createLegacyDatabase(version = 5) { db ->
            insertAccount(db, id = "acc-real", name = "Real Data", currency = "EGP")
            insertMarker(db, key = StarterCategorySeeder.MARKER_KEY, completedAtUtc = 10L)
        }
        // Create mismatched guest DB missing the account row.
        val badGuest = SQLiteDatabase.openOrCreateDatabase(guestFile, null)
        createSchemaUpToVersion(badGuest, version = 5)
        insertMarker(badGuest, key = StarterCategorySeeder.MARKER_KEY, completedAtUtc = 10L)
        badGuest.close()

        val result = migrator.migrateIfNeeded()

        assertTrue(result is LegacyMigrationResult.Failure)
        assertEquals(DataSpaceError.VerificationFailed, (result as LegacyMigrationResult.Failure).error)
        assertFalse(metaStore.isLegacyDbMigrated())
        assertTrue("Legacy source MUST remain untouched on mismatch", legacyFile.exists())
        val legacySnapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(legacyFile)
        assertEquals(listOf("acc-real"), legacySnapshot.accounts.map { it.id })
    }

    private fun cleanAllDatabaseFiles() {
        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(legacyFile)
        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(guestFile)
        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
    }

    private fun createLegacyDatabase(version: Int, seed: (SQLiteDatabase) -> Unit) {
        legacyFile.parentFile?.mkdirs()
        val db = SQLiteDatabase.openOrCreateDatabase(legacyFile, null)
        try {
            createSchemaUpToVersion(db, version)
            seed(db)
        } finally {
            db.close()
        }
    }

    private fun createSchemaUpToVersion(db: SQLiteDatabase, version: Int) {
        db.execSQL(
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
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_accounts_archivedAtUtc` ON `accounts` (`archivedAtUtc`)"
        )
        if (version >= 2) {
            db.execSQL(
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
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_occurredAtUtc` ON `transactions` (`occurredAtUtc`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_sourceAccountId_occurredAtUtc` ON `transactions` (`sourceAccountId`, `occurredAtUtc`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_destinationAccountId_occurredAtUtc` ON `transactions` (`destinationAccountId`, `occurredAtUtc`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryId_occurredAtUtc` ON `transactions` (`categoryId`, `occurredAtUtc`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_transferFeeForId` ON `transactions` (`transferFeeForId`)")
        }
        if (version >= 3) {
            db.execSQL(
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
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_archivedAtUtc` ON `categories` (`archivedAtUtc`)")
        }
        if (version >= 4) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `initialization_markers` (
                    `key` TEXT NOT NULL,
                    `completedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`key`)
                )
                """.trimIndent()
            )
        }
        if (version >= 5) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `opening_balances` (
                    `id` TEXT NOT NULL,
                    `accountId` TEXT NOT NULL,
                    `amountMinorUnits` INTEGER NOT NULL,
                    `amountCurrencyCode` TEXT NOT NULL,
                    `effectiveAtUtc` INTEGER NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_opening_balances_accountId` ON `opening_balances` (`accountId`)")
        }
        val hash = when (version) {
            1 -> "36da53d0901badd76d83d37ffa558db2"
            2 -> "a9077aec6b85898427c2372ec2a738df"
            3 -> "bdcdc013ee6087b1cdd5e0dbdee606ca"
            4 -> "c7ecefdc7d68fcd545edaa6b90a27b5c"
            5 -> "185ac779b2bd273455da1f5f648ab8ac"
            else -> error("Unsupported version $version")
        }
        db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '$hash')")
        db.version = version
    }

    private fun insertAccount(db: SQLiteDatabase, id: String, name: String, currency: String) {
        db.execSQL(
            "INSERT INTO accounts (id, name, accountType, currencyCode, createdAtUtc, updatedAtUtc, archivedAtUtc) " +
                "VALUES (?, ?, 'CASH', ?, 1000, 1000, NULL)",
            arrayOf<Any>(id, name, currency)
        )
    }

    private fun insertCategory(db: SQLiteDatabase, id: String, name: String, type: String) {
        db.execSQL(
            "INSERT INTO categories (id, name, categoryType, createdAtUtc, updatedAtUtc, archivedAtUtc) " +
                "VALUES (?, ?, ?, 1000, 1000, NULL)",
            arrayOf<Any>(id, name, type)
        )
    }

    private fun insertMarker(db: SQLiteDatabase, key: String, completedAtUtc: Long) {
        db.execSQL(
            "INSERT INTO initialization_markers (`key`, completedAtUtc) VALUES (?, ?)",
            arrayOf<Any>(key, completedAtUtc)
        )
    }

    private fun insertOpeningBalance(
        db: SQLiteDatabase,
        id: String,
        accountId: String,
        amountMinor: Long,
        currency: String
    ) {
        db.execSQL(
            "INSERT INTO opening_balances (id, accountId, amountMinorUnits, amountCurrencyCode, effectiveAtUtc, createdAtUtc) " +
                "VALUES (?, ?, ?, ?, 1000, 1000)",
            arrayOf<Any>(id, accountId, amountMinor, currency)
        )
    }

    private fun insertExpenseTransaction(
        db: SQLiteDatabase,
        id: String,
        accountId: String,
        amountMinor: Long,
        currency: String
    ) {
        db.execSQL(
            """
            INSERT INTO transactions (
                id, transactionType, occurredAtUtc, createdAtUtc, sourceAccountId,
                amountMinorUnits, amountCurrencyCode
            ) VALUES (?, 'EXPENSE', 2000, 2000, ?, ?, ?)
            """.trimIndent(),
            arrayOf<Any>(id, accountId, amountMinor, currency)
        )
    }

    private fun insertTransferTransaction(
        db: SQLiteDatabase,
        id: String,
        sourceId: String,
        destId: String
    ) {
        db.execSQL(
            """
            INSERT INTO transactions (
                id, transactionType, occurredAtUtc, createdAtUtc,
                sourceAccountId, destinationAccountId,
                sentAmountMinorUnits, sentCurrencyCode,
                receivedAmountMinorUnits, receivedCurrencyCode,
                transferRateFromCurrencyCode, transferRateToCurrencyCode,
                transferRateToPerFrom, transferRateAppliedAtUtc
            ) VALUES (?, 'TRANSFER', 3000, 3000, ?, ?, 50000, 'EGP', 1000, 'USD', 'EGP', 'USD', '0.02', 3000)
            """.trimIndent(),
            arrayOf<Any>(id, sourceId, destId)
        )
    }

    private fun insertTransferFeeTransaction(
        db: SQLiteDatabase,
        id: String,
        sourceId: String,
        feeForId: String
    ) {
        db.execSQL(
            """
            INSERT INTO transactions (
                id, transactionType, occurredAtUtc, createdAtUtc, sourceAccountId,
                amountMinorUnits, amountCurrencyCode, transferFeeForId
            ) VALUES (?, 'EXPENSE', 3001, 3001, ?, 500, 'EGP', ?)
            """.trimIndent(),
            arrayOf<Any>(id, sourceId, feeForId)
        )
    }
}
