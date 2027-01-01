package com.ward.expensetracker.core.dataspace

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteFullException
import androidx.room3.withReadTransaction
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import com.ward.expensetracker.core.database.InitializationMarkerEntity
import com.ward.expensetracker.core.database.StarterCategorySeeder
import com.ward.expensetracker.feature.accounts.data.local.AccountEntity
import com.ward.expensetracker.feature.accounts.data.local.OpeningBalanceEntity
import com.ward.expensetracker.feature.categories.data.local.CategoryEntity
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions
import com.ward.expensetracker.feature.transactions.data.local.TransactionEntity
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/** Schema-aware snapshot read from a quiesced SQLite database (supports legacy v1 through v5). */
data class SchemaAwareDatabaseSnapshot(
    val userVersion: Int,
    val presentTables: Set<String>,
    val accounts: List<AccountEntity>,
    val transactions: List<TransactionEntity>,
    val categories: List<CategoryEntity>,
    val initializationMarkers: List<InitializationMarkerEntity>,
    val openingBalances: List<OpeningBalanceEntity>
) {
    fun recordCounts(): DataSpaceRecordCounts = DataSpaceRecordCounts(
        accounts = accounts.size,
        categories = categories.size,
        openingBalances = openingBalances.size,
        transactions = transactions.size,
        initializationMarkers = initializationMarkers.size
    )
}

sealed interface CheckpointResult {
    data object Success : CheckpointResult
    data object BusyOrIncomplete : CheckpointResult
    data class Failure(val error: DataSpaceError) : CheckpointResult
}

sealed interface VerificationResult {
    data object Valid : VerificationResult
    data class Invalid(val error: DataSpaceError) : VerificationResult
}

/**
 * Low-level safe SQLite snapshot, copy, sidecar cleanup, and schema-aware verification helper.
 *
 * Compatible across Android API 24–37+ without requiring `VACUUM INTO` (SQLite 3.27+) or the
 * native `sqlite3_backup_*` C API unavailable through `AndroidSQLiteDriver`.
 */
object SqliteClosedSnapshotHelper {

    private const val COPY_BUFFER_SIZE = 64 * 1024
    const val TABLE_ACCOUNTS = "accounts"
    const val TABLE_TRANSACTIONS = "transactions"
    const val TABLE_CATEGORIES = "categories"
    const val TABLE_INITIALIZATION_MARKERS = "initialization_markers"
    const val TABLE_OPENING_BALANCES = "opening_balances"
    const val SUPPORTED_V5_SCHEMA = 5

    fun databaseDirectory(context: Context): File {
        val dir = context.getDatabasePath(LocalDataSpaceFileNaming.GUEST_DATABASE_NAME).parentFile
            ?: File(context.applicationInfo.dataDir, "databases")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun databaseFile(context: Context, databaseName: String): File =
        context.getDatabasePath(databaseName)

    fun sidecarFiles(dbFile: File): List<File> =
        LocalDataSpaceFileNaming.SQLITE_SIDECAR_SUFFIXES.map { suffix ->
            File(dbFile.parentFile, dbFile.name + suffix)
        }

    fun deleteDatabaseAndSidecars(dbFile: File): Boolean {
        var allDeleted = true
        for (sidecar in sidecarFiles(dbFile)) {
            if (sidecar.exists() && !sidecar.delete()) {
                allDeleted = false
            }
        }
        if (dbFile.exists() && !dbFile.delete()) {
            allDeleted = false
        }
        return allDeleted
    }

    fun deleteSidecarsOnly(dbFile: File) {
        for (sidecar in sidecarFiles(dbFile)) {
            if (sidecar.exists()) {
                sidecar.delete()
            }
        }
    }

    /**
     * Checkpoints WAL contents into an already-closed SQLite file using a single raw
     * `SQLiteDatabase` handle (never running Room migrations or changing `user_version`), closes
     * the handle, and confirms no non-empty `-wal` file remains.
     */
    fun checkpointAndQuiesceClosedFile(dbFile: File): CheckpointResult {
        if (!dbFile.exists()) return CheckpointResult.Failure(DataSpaceError.CopyFailed)
        return try {
            val rawDb = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READWRITE
            )
            val busy = try {
                rawDb.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { cursor ->
                    if (cursor.moveToFirst() && cursor.columnCount >= 1) {
                        cursor.getInt(0)
                    } else {
                        0
                    }
                }
            } finally {
                rawDb.close()
            }
            if (busy != 0) {
                return CheckpointResult.BusyOrIncomplete
            }
            val walFile = File(dbFile.parentFile, dbFile.name + "-wal")
            if (walFile.exists() && walFile.length() > 0L) {
                return CheckpointResult.BusyOrIncomplete
            }
            CheckpointResult.Success
        } catch (e: SQLiteFullException) {
            CheckpointResult.Failure(DataSpaceError.InsufficientStorage)
        } catch (e: Exception) {
            CheckpointResult.Failure(mapIoError(e, defaultError = DataSpaceError.CheckpointFailed))
        }
    }

    /**
     * Copies a single quiesced `.db` file to [destFile] with `fsync`. Never copies WAL/SHM
     * sidecars independently.
     */
    fun copyQuiescedDatabaseFile(sourceFile: File, destFile: File): DataSpaceError? {
        if (!sourceFile.exists()) return DataSpaceError.CopyFailed
        val walFile = File(sourceFile.parentFile, sourceFile.name + "-wal")
        if (walFile.exists() && walFile.length() > 0L) {
            return DataSpaceError.CheckpointFailed
        }
        return try {
            deleteDatabaseAndSidecars(destFile)
            destFile.parentFile?.mkdirs()
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            null
        } catch (e: Exception) {
            deleteDatabaseAndSidecars(destFile)
            mapIoError(e, defaultError = DataSpaceError.CopyFailed)
        }
    }

    /** Atomically renames [tempFile] into [targetFile] within the same directory. */
    fun atomicRenameDatabase(tempFile: File, targetFile: File): Boolean {
        if (!tempFile.exists()) return false
        deleteSidecarsOnly(tempFile)
        deleteSidecarsOnly(targetFile)
        if (tempFile.renameTo(targetFile)) {
            return true
        }
        return false
    }

    /**
     * Opens [dbFile] strictly read-only and captures `user_version`, present table names, and all
     * rows from whichever of the 5 ExpenseTracker tables exist in that schema version.
     */
    fun readSchemaAwareSnapshot(dbFile: File): SchemaAwareDatabaseSnapshot {
        val rawDb = SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        try {
            val userVersion = rawDb.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else 0
            }
            val tables = readTableNames(rawDb)
            return SchemaAwareDatabaseSnapshot(
                userVersion = userVersion,
                presentTables = tables,
                accounts = if (TABLE_ACCOUNTS in tables) readAccounts(rawDb) else emptyList(),
                transactions = if (TABLE_TRANSACTIONS in tables) {
                    readTransactions(rawDb)
                } else {
                    emptyList()
                },
                categories = if (TABLE_CATEGORIES in tables) readCategories(rawDb) else emptyList(),
                initializationMarkers = if (TABLE_INITIALIZATION_MARKERS in tables) {
                    readInitializationMarkers(rawDb)
                } else {
                    emptyList()
                },
                openingBalances = if (TABLE_OPENING_BALANCES in tables) {
                    readOpeningBalances(rawDb)
                } else {
                    emptyList()
                }
            )
        } finally {
            rawDb.close()
        }
    }

    /**
     * Opens [candidateDbName] with Room (applying existing Migrations 1–5 when migrating a pre-v5
     * copy and running [StarterCategorySeeder] idempotently), verifies `user_version == 5`,
     * `integrity_check`, `foreign_key_check`, and exact schema-aware row expectations, then
     * checkpoints and closes the candidate database cleanly.
     */
    suspend fun migrateAndVerifyCandidate(
        context: Context,
        candidateDbName: String,
        sourceSnapshot: SchemaAwareDatabaseSnapshot,
        strictExactMatch: Boolean
    ): VerificationResult {
        val candidateFile = databaseFile(context, candidateDbName)
        if (!candidateFile.exists()) {
            return VerificationResult.Invalid(DataSpaceError.VerificationFailed)
        }
        if (!isValidExistingSqliteFile(candidateFile, allowedVersions = 1..SUPPORTED_V5_SCHEMA)) {
            return VerificationResult.Invalid(DataSpaceError.VerificationFailed)
        }
        var db: ExpenseTrackerDatabase? = null
        return try {
            val roomDb = ExpenseTrackerDatabase.create(context, candidateDbName)
            db = roomDb
            val valid = roomDb.withReadTransaction {
                val schemaVersion = usePrepared("PRAGMA user_version") { stmt ->
                    check(stmt.step()) { "Unable to read user_version" }
                    stmt.getLong(0).toInt()
                }
                if (schemaVersion != SUPPORTED_V5_SCHEMA) {
                    return@withReadTransaction false
                }
                val integrityOk = usePrepared("PRAGMA integrity_check") { stmt ->
                    stmt.step() && stmt.getText(0).equals("ok", ignoreCase = true) && !stmt.step()
                }
                if (!integrityOk) return@withReadTransaction false

                val hasFkViolation = usePrepared("PRAGMA foreign_key_check") { stmt ->
                    stmt.step()
                }
                if (hasFkViolation) return@withReadTransaction false

                val actualAccounts = roomDb.accountDao().getAll()
                val actualTransactions = roomDb.transactionDao().getAll()
                val actualCategories = roomDb.categoryDao().getAll()
                val actualMarkers = roomDb.initializationMarkerDao().getAll()
                val actualOpeningBalances = roomDb.openingBalanceDao().getAll()

                if (strictExactMatch) {
                    matchesExactSnapshot(
                        source = sourceSnapshot,
                        actualAccounts = actualAccounts,
                        actualTransactions = actualTransactions,
                        actualCategories = actualCategories,
                        actualMarkers = actualMarkers,
                        actualOpeningBalances = actualOpeningBalances
                    )
                } else {
                    matchesSchemaAwareMigration(
                        source = sourceSnapshot,
                        actualAccounts = actualAccounts,
                        actualTransactions = actualTransactions,
                        actualCategories = actualCategories,
                        actualMarkers = actualMarkers,
                        actualOpeningBalances = actualOpeningBalances
                    )
                }
            }
            if (!valid) {
                return VerificationResult.Invalid(DataSpaceError.VerificationFailed)
            }
            // Checkpoint and close candidate cleanly before caller performs atomic rename.
            db.close()
            db = null
            when (checkpointAndQuiesceClosedFile(candidateFile)) {
                CheckpointResult.Success -> VerificationResult.Valid
                CheckpointResult.BusyOrIncomplete ->
                    VerificationResult.Invalid(DataSpaceError.CheckpointFailed)
                is CheckpointResult.Failure ->
                    VerificationResult.Invalid(DataSpaceError.CheckpointFailed)
            }
        } catch (_: Exception) {
            VerificationResult.Invalid(DataSpaceError.VerificationFailed)
        } finally {
            try {
                db?.close()
            } catch (_: Exception) {
                // Closing after failed verification must not mask the verification failure.
            }
        }
    }

    /**
     * Verifies an already-renamed v5 database file against expected row counts plus SQLite
     * structural integrity (`integrity_check`, `foreign_key_check`). Used during crash recovery.
     */
    suspend fun verifyStandaloneV5File(
        context: Context,
        databaseName: String,
        expectedCounts: DataSpaceRecordCounts?
    ): VerificationResult {
        val file = databaseFile(context, databaseName)
        if (!file.exists()) return VerificationResult.Invalid(DataSpaceError.VerificationFailed)
        if (!isValidExistingSqliteFile(
                file = file,
                allowedVersions = SUPPORTED_V5_SCHEMA..SUPPORTED_V5_SCHEMA,
                requiredTables = REQUIRED_V5_TABLES
            )
        ) {
            return VerificationResult.Invalid(DataSpaceError.VerificationFailed)
        }
        var db: ExpenseTrackerDatabase? = null
        return try {
            val roomDb = ExpenseTrackerDatabase.create(context, databaseName)
            db = roomDb
            val valid = roomDb.withReadTransaction {
                val version = usePrepared("PRAGMA user_version") { stmt ->
                    check(stmt.step())
                    stmt.getLong(0).toInt()
                }
                if (version != SUPPORTED_V5_SCHEMA) return@withReadTransaction false
                val integrityOk = usePrepared("PRAGMA integrity_check") { stmt ->
                    stmt.step() && stmt.getText(0).equals("ok", ignoreCase = true) && !stmt.step()
                }
                if (!integrityOk) return@withReadTransaction false
                val hasFkViolation = usePrepared("PRAGMA foreign_key_check") { stmt ->
                    stmt.step()
                }
                if (hasFkViolation) return@withReadTransaction false
                if (expectedCounts != null) {
                    val actualCounts = DataSpaceRecordCounts(
                        accounts = roomDb.accountDao().getAll().size,
                        categories = roomDb.categoryDao().getAll().size,
                        openingBalances = roomDb.openingBalanceDao().getAll().size,
                        transactions = roomDb.transactionDao().getAll().size,
                        initializationMarkers = roomDb.initializationMarkerDao().getAll().size
                    )
                    if (actualCounts != expectedCounts) return@withReadTransaction false
                }
                true
            }
            db.close()
            db = null
            if (!valid) {
                VerificationResult.Invalid(DataSpaceError.VerificationFailed)
            } else {
                when (checkpointAndQuiesceClosedFile(file)) {
                    CheckpointResult.Success -> VerificationResult.Valid
                    else -> VerificationResult.Invalid(DataSpaceError.CheckpointFailed)
                }
            }
        } catch (_: Exception) {
            VerificationResult.Invalid(DataSpaceError.VerificationFailed)
        } finally {
            try {
                db?.close()
            } catch (_: Exception) {
            }
        }
    }

    fun computeGuestDataSummary(snapshot: SchemaAwareDatabaseSnapshot): GuestDataSummary {
        val counts = snapshot.recordCounts()
        val hasNonStarterOrModifiedCategory = snapshot.categories.any { category ->
            val starter = StarterCategoryDefinitions.findExactMatch(category.id, category.name)
            starter == null ||
                starter.categoryType != category.categoryType ||
                category.archivedAtUtc != null
        }
        val hasUserData = counts.accounts > 0 ||
            counts.transactions > 0 ||
            counts.openingBalances > 0 ||
            hasNonStarterOrModifiedCategory
        return GuestDataSummary(counts = counts, hasUserAuthoredData = hasUserData)
    }

    internal fun matchesExactSnapshot(
        source: SchemaAwareDatabaseSnapshot,
        actualAccounts: List<AccountEntity>,
        actualTransactions: List<TransactionEntity>,
        actualCategories: List<CategoryEntity>,
        actualMarkers: List<InitializationMarkerEntity>,
        actualOpeningBalances: List<OpeningBalanceEntity>
    ): Boolean =
        actualAccounts.associateBy(AccountEntity::id) ==
            source.accounts.associateBy(AccountEntity::id) &&
            actualTransactions.associateBy(TransactionEntity::id) ==
            source.transactions.associateBy(TransactionEntity::id) &&
            actualCategories.associateBy(CategoryEntity::id) ==
            source.categories.associateBy(CategoryEntity::id) &&
            actualMarkers.associateBy(InitializationMarkerEntity::key) ==
            source.initializationMarkers.associateBy(InitializationMarkerEntity::key) &&
            actualOpeningBalances.associateBy(OpeningBalanceEntity::id) ==
            source.openingBalances.associateBy(OpeningBalanceEntity::id)

    internal fun matchesSchemaAwareMigration(
        source: SchemaAwareDatabaseSnapshot,
        actualAccounts: List<AccountEntity>,
        actualTransactions: List<TransactionEntity>,
        actualCategories: List<CategoryEntity>,
        actualMarkers: List<InitializationMarkerEntity>,
        actualOpeningBalances: List<OpeningBalanceEntity>
    ): Boolean {
        if (actualAccounts.associateBy(AccountEntity::id) !=
            source.accounts.associateBy(AccountEntity::id)
        ) {
            return false
        }
        if (actualTransactions.associateBy(TransactionEntity::id) !=
            source.transactions.associateBy(TransactionEntity::id)
        ) {
            return false
        }
        if (actualOpeningBalances.associateBy(OpeningBalanceEntity::id) !=
            source.openingBalances.associateBy(OpeningBalanceEntity::id)
        ) {
            return false
        }

        val sourceMarkerMap = source.initializationMarkers.associateBy(InitializationMarkerEntity::key)
        val actualMarkerMap = actualMarkers.associateBy(InitializationMarkerEntity::key)
        val sourceHadStarterMarker = StarterCategorySeeder.MARKER_KEY in sourceMarkerMap
        val sourceHadCategories = source.categories.isNotEmpty()

        // Verify initialization markers: preserve all source markers verbatim; only starter marker
        // may be added by StarterCategorySeeder when absent in source.
        if (sourceHadStarterMarker) {
            if (actualMarkerMap != sourceMarkerMap) return false
        } else {
            val expectedKeys = sourceMarkerMap.keys + StarterCategorySeeder.MARKER_KEY
            if (actualMarkerMap.keys != expectedKeys) return false
            for ((key, marker) in sourceMarkerMap) {
                if (actualMarkerMap[key] != marker) return false
            }
        }

        // Verify categories: existing user categories (or marker-guarded empty DB) remain exact;
        // empty pre-marker DBs (v1, v2, or unseeded v3–v5) receive the exact canonical starter set.
        return if (sourceHadStarterMarker || sourceHadCategories) {
            actualCategories.associateBy(CategoryEntity::id) ==
                source.categories.associateBy(CategoryEntity::id)
        } else {
            val expectedStarters = StarterCategoryDefinitions.ALL.associateBy { it.id }
            if (actualCategories.size != expectedStarters.size) return false
            actualCategories.all { actual ->
                val expected = expectedStarters[actual.id] ?: return@all false
                actual.name == expected.name &&
                    actual.categoryType == expected.categoryType &&
                    actual.archivedAtUtc == null
            }
        }
    }

    private fun readTableNames(db: SQLiteDatabase): Set<String> {
        val tables = HashSet<String>()
        db.rawQuery(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                tables.add(cursor.getString(0))
            }
        }
        return tables
    }

    private fun readAccounts(db: SQLiteDatabase): List<AccountEntity> {
        val rows = ArrayList<AccountEntity>()
        db.rawQuery("SELECT * FROM `$TABLE_ACCOUNTS`", null).use { c ->
            while (c.moveToNext()) {
                rows.add(
                    AccountEntity(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        accountType = c.getString(c.getColumnIndexOrThrow("accountType")),
                        currencyCode = c.getString(c.getColumnIndexOrThrow("currencyCode")),
                        createdAtUtc = c.getLong(c.getColumnIndexOrThrow("createdAtUtc")),
                        updatedAtUtc = c.getLong(c.getColumnIndexOrThrow("updatedAtUtc")),
                        archivedAtUtc = c.getNullableLong("archivedAtUtc")
                    )
                )
            }
        }
        return rows
    }

    private fun readCategories(db: SQLiteDatabase): List<CategoryEntity> {
        val rows = ArrayList<CategoryEntity>()
        db.rawQuery("SELECT * FROM `$TABLE_CATEGORIES`", null).use { c ->
            while (c.moveToNext()) {
                rows.add(
                    CategoryEntity(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        categoryType = c.getString(c.getColumnIndexOrThrow("categoryType")),
                        createdAtUtc = c.getLong(c.getColumnIndexOrThrow("createdAtUtc")),
                        updatedAtUtc = c.getLong(c.getColumnIndexOrThrow("updatedAtUtc")),
                        archivedAtUtc = c.getNullableLong("archivedAtUtc")
                    )
                )
            }
        }
        return rows
    }

    private fun readOpeningBalances(db: SQLiteDatabase): List<OpeningBalanceEntity> {
        val rows = ArrayList<OpeningBalanceEntity>()
        db.rawQuery("SELECT * FROM `$TABLE_OPENING_BALANCES`", null).use { c ->
            while (c.moveToNext()) {
                rows.add(
                    OpeningBalanceEntity(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        accountId = c.getString(c.getColumnIndexOrThrow("accountId")),
                        amountMinorUnits = c.getLong(c.getColumnIndexOrThrow("amountMinorUnits")),
                        amountCurrencyCode = c.getString(c.getColumnIndexOrThrow("amountCurrencyCode")),
                        effectiveAtUtc = c.getLong(c.getColumnIndexOrThrow("effectiveAtUtc")),
                        createdAtUtc = c.getLong(c.getColumnIndexOrThrow("createdAtUtc"))
                    )
                )
            }
        }
        return rows
    }

    private fun readInitializationMarkers(db: SQLiteDatabase): List<InitializationMarkerEntity> {
        val rows = ArrayList<InitializationMarkerEntity>()
        db.rawQuery("SELECT * FROM `$TABLE_INITIALIZATION_MARKERS`", null).use { c ->
            while (c.moveToNext()) {
                rows.add(
                    InitializationMarkerEntity(
                        key = c.getString(c.getColumnIndexOrThrow("key")),
                        completedAtUtc = c.getLong(c.getColumnIndexOrThrow("completedAtUtc"))
                    )
                )
            }
        }
        return rows
    }

    private fun readTransactions(db: SQLiteDatabase): List<TransactionEntity> {
        val rows = ArrayList<TransactionEntity>()
        db.rawQuery("SELECT * FROM `$TABLE_TRANSACTIONS`", null).use { c ->
            while (c.moveToNext()) {
                rows.add(
                    TransactionEntity(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        transactionType = c.getString(c.getColumnIndexOrThrow("transactionType")),
                        occurredAtUtc = c.getLong(c.getColumnIndexOrThrow("occurredAtUtc")),
                        createdAtUtc = c.getLong(c.getColumnIndexOrThrow("createdAtUtc")),
                        note = c.getNullableString("note"),
                        voidedAtUtc = c.getNullableLong("voidedAtUtc"),
                        sourceAccountId = c.getNullableString("sourceAccountId"),
                        destinationAccountId = c.getNullableString("destinationAccountId"),
                        amountMinorUnits = c.getNullableLong("amountMinorUnits"),
                        amountCurrencyCode = c.getNullableString("amountCurrencyCode"),
                        categoryId = c.getNullableString("categoryId"),
                        reportingCurrencyCode = c.getNullableString("reportingCurrencyCode"),
                        reportingEgpPerUnit = c.getNullableString("reportingEgpPerUnit"),
                        reportingRecordedAtUtc = c.getNullableLong("reportingRecordedAtUtc"),
                        sentAmountMinorUnits = c.getNullableLong("sentAmountMinorUnits"),
                        sentCurrencyCode = c.getNullableString("sentCurrencyCode"),
                        receivedAmountMinorUnits = c.getNullableLong("receivedAmountMinorUnits"),
                        receivedCurrencyCode = c.getNullableString("receivedCurrencyCode"),
                        transferRateFromCurrencyCode = c.getNullableString("transferRateFromCurrencyCode"),
                        transferRateToCurrencyCode = c.getNullableString("transferRateToCurrencyCode"),
                        transferRateToPerFrom = c.getNullableString("transferRateToPerFrom"),
                        transferRateAppliedAtUtc = c.getNullableLong("transferRateAppliedAtUtc"),
                        transferFeeForId = c.getNullableString("transferFeeForId")
                    )
                )
            }
        }
        return rows
    }

    private fun Cursor.getNullableString(columnName: String): String? {
        val idx = getColumnIndexOrThrow(columnName)
        return if (isNull(idx)) null else getString(idx)
    }

    private fun Cursor.getNullableLong(columnName: String): Long? {
        val idx = getColumnIndexOrThrow(columnName)
        return if (isNull(idx)) null else getLong(idx)
    }

    private val SQLITE_MAGIC_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
    private val REQUIRED_V5_TABLES = setOf(
        TABLE_ACCOUNTS,
        TABLE_TRANSACTIONS,
        TABLE_CATEGORIES,
        TABLE_INITIALIZATION_MARKERS,
        TABLE_OPENING_BALANCES
    )

    private fun isValidExistingSqliteFile(
        file: File,
        allowedVersions: IntRange,
        requiredTables: Set<String> = emptySet()
    ): Boolean {
        if (!file.exists() || file.length() < SQLITE_MAGIC_HEADER.size) return false
        val headerValid = try {
            val header = ByteArray(SQLITE_MAGIC_HEADER.size)
            FileInputStream(file).use { input ->
                var offset = 0
                while (offset < header.size) {
                    val read = input.read(header, offset, header.size - offset)
                    if (read <= 0) return@use false
                    offset += read
                }
                header.contentEquals(SQLITE_MAGIC_HEADER)
            }
        } catch (_: Exception) {
            false
        }
        if (!headerValid) return false

        var rawDb: SQLiteDatabase? = null
        return try {
            rawDb = SQLiteDatabase.openDatabase(
                file.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )
            val version = rawDb.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else -1
            }
            if (version !in allowedVersions) return false
            val integrityOk = rawDb.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                cursor.moveToFirst() &&
                    cursor.getString(0).equals("ok", ignoreCase = true) &&
                    !cursor.moveToNext()
            }
            if (!integrityOk) return false
            if (requiredTables.isNotEmpty()) {
                val tables = readTableNames(rawDb)
                if (!tables.containsAll(requiredTables)) return false
            }
            true
        } catch (_: Exception) {
            false
        } finally {
            try {
                rawDb?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun mapIoError(error: Exception, defaultError: DataSpaceError): DataSpaceError =
        if (error is IOException &&
            (error.message?.contains("ENOSPC", ignoreCase = true) == true ||
                error.message?.contains("No space left", ignoreCase = true) == true)
        ) {
            DataSpaceError.InsufficientStorage
        } else if (error is SQLiteFullException) {
            DataSpaceError.InsufficientStorage
        } else {
            defaultError
        }
}
