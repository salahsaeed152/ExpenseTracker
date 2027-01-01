package com.ward.expensetracker.feature.backup.data.local

import androidx.room3.Room
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.dataspace.TestDataSpaceFactory
import com.ward.expensetracker.core.database.Migration1To2
import com.ward.expensetracker.core.database.Migration2To3
import com.ward.expensetracker.core.database.Migration3To4
import com.ward.expensetracker.core.database.Migration4To5
import com.ward.expensetracker.core.database.StarterCategoryDatabaseCallback
import com.ward.expensetracker.domain.usecase.CalculateAccountBalancesUseCase
import com.ward.expensetracker.feature.accounts.data.local.toDomain as accountToDomain
import com.ward.expensetracker.feature.accounts.data.local.toDomain as openingBalanceToDomain
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportPreview
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupRecordCounts
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreError
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult
import com.ward.expensetracker.feature.backup.domain.model.ParsedBackup
import com.ward.expensetracker.feature.backup.domain.usecase.RestoreBackupUseCase
import com.ward.expensetracker.feature.transactions.data.local.toDomain as transactionToDomain
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class RoomBackupRestoreRepositoryTest {

    private lateinit var database: ExpenseTrackerDatabase
    private lateinit var restoreRepository: RoomBackupRestoreRepository
    private lateinit var restoreUseCase: RestoreBackupUseCase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder<ExpenseTrackerDatabase>(
            RuntimeEnvironment.getApplication()
        )
            .setDriver(AndroidSQLiteDriver())
            .build()
        restoreRepository = RoomBackupRestoreRepository(TestDataSpaceFactory.forDatabase(database))
        restoreUseCase = RestoreBackupUseCase(restoreRepository)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun successfulRestoreReplacesAllTablesVerbatimAndComputesExpectedBalances() = runBlocking {
        BackupRestoreTestFixtures.seedBaseline(database)
        val validated = BackupRestoreTestFixtures.validatedReplacementResult()
        val expectedEnvelope = validated.preview.envelope

        val result = restoreUseCase(validated)

        assertEquals(
            BackupRestoreResult.Success(
                recordCounts = expectedEnvelope.data.recordCounts(),
                createdAtUtc = expectedEnvelope.createdAtUtc
            ),
            result
        )

        val actual = BackupRestoreTestFixtures.dumpTables(database)
        // Old baseline records are completely removed (full replacement, not merge).
        assertTrue(actual.accounts.none { it.id.startsWith("base-") })
        assertTrue(actual.categories.none { it.id.startsWith("base-") })
        assertTrue(actual.openingBalances.none { it.id.startsWith("base-") })
        assertTrue(actual.transactions.none { it.id.startsWith("base-") })
        assertTrue(actual.markers.none { it.key == "base_marker_a" })

        // Verbatim counts and preserved IDs/fields.
        assertEquals(3, actual.accounts.size)
        assertEquals(3, actual.categories.size)
        assertEquals(3, actual.openingBalances.size)
        assertEquals(6, actual.transactions.size)
        assertEquals(2, actual.markers.size)

        assertEquals(10_500L, actual.accounts.first { it.id == "new-acc-sar" }.archivedAtUtc)
        assertEquals(10_600L, actual.categories.first { it.id == "new-cat-exp-arch" }.archivedAtUtc)
        assertEquals(0L, actual.openingBalances.first { it.id == "new-ob-usd" }.amountMinorUnits)
        assertEquals(-500L, actual.openingBalances.first { it.id == "new-ob-sar" }.amountMinorUnits)

        val usdIncome = actual.transactions.first { it.id == "new-tx-inc-usd" }
        assertEquals("49.12345678", usdIncome.reportingEgpPerUnit)
        val voidedTransfer = actual.transactions.first { it.id == "new-tx-tr-cross-void" }
        assertEquals(11_400L, voidedTransfer.voidedAtUtc)
        assertEquals("0.02035", voidedTransfer.transferRateToPerFrom)
        val feeOnVoid = actual.transactions.first { it.id == "new-tx-fee-on-void" }
        assertEquals("new-tx-tr-cross-void", feeOnVoid.transferFeeForId)
        assertEquals("new-cat-exp-arch", feeOnVoid.categoryId)
        assertNull(actual.transactions.first { it.id == "new-tx-inc-null" }.categoryId)

        assertEquals(
            mapOf("new_marker_a" to 12_000L, "starter_categories_v1" to 12_100L),
            actual.markers.associate { it.key to it.completedAtUtc }
        )

        // PRAGMA foreign_key_check passes.
        val hasFkViolation = database.useWriterConnection { connection ->
            connection.usePrepared("PRAGMA foreign_key_check") { it.step() }
        }
        assertFalse(hasFkViolation)

        // Domain balance calculation matches expected post-restore values:
        // EGP: 200_000 (ob) + 40_000 (income) - 15_000 (expense) - 10_000 (active transfer out) = 215_000
        //      (voided transfer and fee attached to voided transfer are excluded by domain rules)
        // USD: 0 (ob) + 5_000 (income) = 5_000
        // SAR: -500 (ob) + 750 (active transfer in) = 250
        val balances = CalculateAccountBalancesUseCase()(
            accounts = actual.accounts.map { it.accountToDomain() },
            transactions = actual.transactions.map { it.transactionToDomain() },
            openingBalances = actual.openingBalances.map { it.openingBalanceToDomain() }
        )
        assertEquals(215_000L, balances.balancesByAccountId["new-acc-egp"]?.minorUnits)
        assertEquals(5_000L, balances.balancesByAccountId["new-acc-usd"]?.minorUnits)
        assertEquals(250L, balances.balancesByAccountId["new-acc-sar"]?.minorUnits)
    }

    @Test
    fun rollbackStageA_failureAfterDeletingTransferFeeRowsPreservesAllTables() =
        assertRollbackWithTrigger(
            triggerSql = """
                CREATE TRIGGER fail_stage_a
                BEFORE DELETE ON transactions
                WHEN OLD.transferFeeForId IS NULL
                 AND (SELECT COUNT(*) FROM transactions WHERE transferFeeForId IS NOT NULL) = 0
                BEGIN
                    SELECT RAISE(ABORT, 'stage A failure');
                END
            """.trimIndent(),
            expectedError = BackupRestoreError.ConstraintViolation
        )

    @Test
    fun rollbackStageB_failureAfterDeletingAllExistingRowsPreservesAllTables() =
        assertRollbackWithTrigger(
            triggerSql = """
                CREATE TRIGGER fail_stage_b
                BEFORE INSERT ON accounts
                WHEN (SELECT COUNT(*) FROM transactions) = 0
                 AND (SELECT COUNT(*) FROM opening_balances) = 0
                 AND (SELECT COUNT(*) FROM accounts) = 0
                 AND (SELECT COUNT(*) FROM categories) = 0
                 AND (SELECT COUNT(*) FROM initialization_markers) = 0
                BEGIN
                    SELECT RAISE(ABORT, 'stage B failure');
                END
            """.trimIndent(),
            expectedError = BackupRestoreError.ConstraintViolation
        )

    @Test
    fun rollbackStageC_failureDuringAccountInsertionPreservesAllTables() =
        assertRollbackWithTrigger(
            triggerSql = """
                CREATE TRIGGER fail_stage_c
                BEFORE INSERT ON accounts
                WHEN NEW.id = 'new-acc-usd'
                 AND (SELECT COUNT(*) FROM accounts) = 1
                BEGIN
                    SELECT RAISE(ABORT, 'stage C failure');
                END
            """.trimIndent(),
            expectedError = BackupRestoreError.ConstraintViolation
        )

    @Test
    fun rollbackStageD_failureDuringCategoryInsertionPreservesAllTables() =
        assertRollbackWithTrigger(
            triggerSql = """
                CREATE TRIGGER fail_stage_d
                BEFORE INSERT ON categories
                WHEN NEW.id = 'new-cat-exp'
                 AND (SELECT COUNT(*) FROM categories) = 1
                BEGIN
                    SELECT RAISE(ABORT, 'stage D failure');
                END
            """.trimIndent(),
            expectedError = BackupRestoreError.ConstraintViolation
        )

    @Test
    fun rollbackStageE_failureDuringOpeningBalanceInsertionPreservesAllTables() =
        assertRollbackWithTrigger(
            triggerSql = """
                CREATE TRIGGER fail_stage_e
                BEFORE INSERT ON opening_balances
                WHEN NEW.id = 'new-ob-usd'
                 AND (SELECT COUNT(*) FROM opening_balances) = 1
                BEGIN
                    SELECT RAISE(ABORT, 'stage E failure');
                END
            """.trimIndent(),
            expectedError = BackupRestoreError.ConstraintViolation
        )

    @Test
    fun rollbackStageF_failureDuringNonFeeTransactionInsertionPreservesAllTables() =
        assertRollbackWithTrigger(
            triggerSql = """
                CREATE TRIGGER fail_stage_f
                BEFORE INSERT ON transactions
                WHEN NEW.transferFeeForId IS NULL
                 AND NEW.id = 'new-tx-exp'
                 AND (SELECT COUNT(*) FROM transactions) >= 1
                BEGIN
                    SELECT RAISE(ABORT, 'stage F failure');
                END
            """.trimIndent(),
            expectedError = BackupRestoreError.ConstraintViolation
        )

    @Test
    fun rollbackStageG_failureDuringTransferFeeInsertionPreservesAllTables() =
        assertRollbackWithTrigger(
            triggerSql = """
                CREATE TRIGGER fail_stage_g
                BEFORE INSERT ON transactions
                WHEN NEW.transferFeeForId IS NOT NULL
                 AND (SELECT COUNT(*) FROM transactions WHERE transferFeeForId IS NULL) = 5
                BEGIN
                    SELECT RAISE(ABORT, 'stage G failure');
                END
            """.trimIndent(),
            expectedError = BackupRestoreError.ConstraintViolation
        )

    @Test
    fun rollbackStageH_failureDuringInitializationMarkerInsertionPreservesAllTables() =
        assertRollbackWithTrigger(
            triggerSql = """
                CREATE TRIGGER fail_stage_h
                BEFORE INSERT ON initialization_markers
                WHEN NEW.`key` = 'starter_categories_v1'
                 AND (SELECT COUNT(*) FROM initialization_markers) = 1
                BEGIN
                    SELECT RAISE(ABORT, 'stage H failure');
                END
            """.trimIndent(),
            expectedError = BackupRestoreError.ConstraintViolation
        )

    @Test
    fun rollbackStageI_failureDuringFinalIntegrityVerificationPreservesAllTables() =
        assertRollbackWithTrigger(
            triggerSql = """
                CREATE TRIGGER fail_stage_i
                AFTER INSERT ON initialization_markers
                WHEN NEW.`key` = 'starter_categories_v1'
                BEGIN
                    INSERT INTO initialization_markers (`key`, completedAtUtc)
                    VALUES ('__rogue_marker__', 1);
                END
            """.trimIndent(),
            expectedError = BackupRestoreError.IntegrityCheckFailed
        )

    @Test
    fun foreignKeyEnforcementRemainsActiveAndRollsBackInvalidFeeParent() = runBlocking {
        BackupRestoreTestFixtures.seedBaseline(database)
        val baseline = BackupRestoreTestFixtures.dumpTables(database)

        val validEnvelope = BackupRestoreTestFixtures.replacementEnvelope()
        val brokenTransactions = validEnvelope.data.transactions.map { record ->
            if (record.transferFeeForId != null) {
                record.copy(transferFeeForId = "missing-transfer-parent")
            } else {
                record
            }
        }
        val brokenEnvelope = validEnvelope.copy(
            data = validEnvelope.data.copy(transactions = brokenTransactions)
        )
        val unvalidatedPreview = BackupImportPreview(
            applicationId = brokenEnvelope.applicationId,
            backupFormatVersion = brokenEnvelope.backupFormatVersion,
            minCompatibleBackupVersion = brokenEnvelope.minCompatibleBackupVersion,
            databaseSchemaVersion = brokenEnvelope.databaseSchemaVersion,
            createdAtUtc = brokenEnvelope.createdAtUtc,
            recordCounts = brokenEnvelope.data.recordCounts(),
            warnings = emptyList(),
            envelope = brokenEnvelope
        )

        val result = restoreRepository.restore(unvalidatedPreview)

        assertEquals(
            BackupRestoreResult.Failure(BackupRestoreError.ConstraintViolation),
            result
        )
        assertEquals(baseline, BackupRestoreTestFixtures.dumpTables(database))
    }

    @Test
    fun rejectsInconsistentPreviewMetadataWithoutTouchingDatabase() = runBlocking {
        BackupRestoreTestFixtures.seedBaseline(database)
        val baseline = BackupRestoreTestFixtures.dumpTables(database)

        val validated = BackupRestoreTestFixtures.validatedReplacementResult()
        val inconsistent = validated.preview.copy(
            recordCounts = BackupRecordCounts(0, 0, 0, 0, 0)
        )

        val result = restoreRepository.restore(inconsistent)

        assertEquals(
            BackupRestoreResult.Failure(BackupRestoreError.InvalidRestoreInput),
            result
        )
        assertEquals(baseline, BackupRestoreTestFixtures.dumpTables(database))
    }

    @Test
    fun emptyCategoriesWithoutStarterMarkerPreservedWithoutReseedingInOpenSession() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val dbName = "restore_empty_categories_callback_test.db"
        context.deleteDatabase(dbName)
        val fixedClock = Clock.fixed(Instant.parse("2026-12-20T10:00:00Z"), ZoneOffset.UTC)
        val fileDb = Room.databaseBuilder<ExpenseTrackerDatabase>(context, dbName)
            .setDriver(AndroidSQLiteDriver())
            .addMigrations(Migration1To2, Migration2To3, Migration3To4, Migration4To5)
            .addCallback(StarterCategoryDatabaseCallback(fixedClock))
            .build()
        try {
            // Confirm callback seeded starter categories on open.
            assertEquals(11, fileDb.categoryDao().getAll().size)

            val emptyEnvelope = BackupEnvelope(
                applicationId = BackupFormatConstants.APPLICATION_ID,
                backupFormatVersion = BackupFormatConstants.FORMAT_VERSION,
                minCompatibleBackupVersion = BackupFormatConstants.MIN_COMPATIBLE_VERSION,
                databaseSchemaVersion = BackupFormatConstants.SUPPORTED_DATABASE_SCHEMA_VERSION,
                createdAtUtc = 5_000L,
                data = BackupDataSnapshot(
                    accounts = emptyList(),
                    categories = emptyList(),
                    openingBalances = emptyList(),
                    transactions = emptyList(),
                    initializationMarkers = emptyList()
                )
            )
            val ready = BackupRestoreTestFixtures.validator.validate(
                ParsedBackup(emptyEnvelope, hasUnknownKeys = false)
            ) as BackupImportResult.Ready

            val result = RoomBackupRestoreRepository(TestDataSpaceFactory.forDatabase(fileDb)).restore(ready.preview)
            assertTrue(result is BackupRestoreResult.Success)

            // Current open database session preserves empty categories and absence of marker.
            assertTrue(fileDb.categoryDao().getAll().isEmpty())
            assertTrue(fileDb.initializationMarkerDao().getAll().isEmpty())
        } finally {
            fileDb.close()
            context.deleteDatabase(dbName)
        }
    }

    private fun assertRollbackWithTrigger(
        triggerSql: String,
        expectedError: BackupRestoreError
    ) = runBlocking {
        BackupRestoreTestFixtures.seedBaseline(database)
        val baseline = BackupRestoreTestFixtures.dumpTables(database)
        val validated = BackupRestoreTestFixtures.validatedReplacementResult()

        execSql(triggerSql)

        val result = restoreUseCase(validated)

        assertEquals(BackupRestoreResult.Failure(expectedError), result)
        assertEquals(baseline, BackupRestoreTestFixtures.dumpTables(database))
    }

    private suspend fun execSql(sql: String) {
        database.useWriterConnection { connection ->
            connection.usePrepared(sql) { it.step() }
        }
    }
}
