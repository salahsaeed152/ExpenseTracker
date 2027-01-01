package com.ward.expensetracker.core.dataspace

import android.content.Context
import com.ward.expensetracker.core.database.ExpenseTrackerDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface LegacyMigrationResult {
    data object NoMigrationNeeded : LegacyMigrationResult
    data object MigratedToGuest : LegacyMigrationResult
    data class Failure(val error: DataSpaceError) : LegacyMigrationResult
}

/**
 * Restart-safe, non-destructive migrator that moves the pre-isolation single database
 * (`expense_tracker.db`, schema v1–v5) into the Guest database (`expense_tracker_guest.db`).
 *
 * Safety guarantees:
 * - Must execute BEFORE any [ExpenseTrackerDatabase] instance is opened.
 * - Never mutates or deletes `expense_tracker.db` until the migrated destination copy passes
 *   Room migrations (1–5), `PRAGMA integrity_check`, `PRAGMA foreign_key_check`, schema-aware
 *   record verification, atomic rename, and durable marker persistence.
 * - Never assigns legacy unowned data to any Firebase UID.
 */
@Singleton
class LegacyDatabaseMigrator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val metaStore: DataSpaceMetaStore
) {
    suspend fun migrateIfNeeded(): LegacyMigrationResult = withContext(Dispatchers.IO) {
        val legacyFile = SqliteClosedSnapshotHelper.databaseFile(
            context,
            ExpenseTrackerDatabase.LEGACY_DATABASE_NAME
        )
        val guestName = LocalDataSpaceFileNaming.GUEST_DATABASE_NAME
        val guestFile = SqliteClosedSnapshotHelper.databaseFile(context, guestName)
        val tempName = guestName + LocalDataSpaceFileNaming.MIGRATING_SUFFIX
        val tempFile = SqliteClosedSnapshotHelper.databaseFile(context, tempName)

        try {
            val alreadyMigrated = metaStore.isLegacyDbMigrated()
            if (alreadyMigrated) {
                // Crash after flag persistence before legacy cleanup: safely remove leftover legacy.
                if (legacyFile.exists()) {
                    SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(legacyFile)
                }
                SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                return@withContext LegacyMigrationResult.NoMigrationNeeded
            }

            if (!legacyFile.exists()) {
                SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                metaStore.setLegacyDbMigrated(true)
                return@withContext LegacyMigrationResult.NoMigrationNeeded
            }

            // Crash recovery: both legacy and renamed Guest DB exist without flag set yet.
            if (guestFile.exists()) {
                return@withContext recoverWhenBothLegacyAndGuestExist(
                    legacyFile = legacyFile,
                    guestName = guestName,
                    tempFile = tempFile
                )
            }

            // Clean any stale partial temp artifact from a previous crashed attempt.
            SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)

            // 1. Quiesce and checkpoint legacy DB cleanly before reading/copying.
            when (val cp = SqliteClosedSnapshotHelper.checkpointAndQuiesceClosedFile(legacyFile)) {
                CheckpointResult.Success -> Unit
                CheckpointResult.BusyOrIncomplete ->
                    return@withContext LegacyMigrationResult.Failure(DataSpaceError.CheckpointFailed)
                is CheckpointResult.Failure ->
                    return@withContext LegacyMigrationResult.Failure(cp.error)
            }

            // 2. Capture schema-aware snapshot expectations (supports v1 through v5).
            val sourceSnapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(legacyFile)

            // 3. Copy single quiesced file to temp destination with fsync.
            val copyError = SqliteClosedSnapshotHelper.copyQuiescedDatabaseFile(legacyFile, tempFile)
            if (copyError != null) {
                return@withContext LegacyMigrationResult.Failure(copyError)
            }

            // 4. Apply Room migrations 1–5 to destination copy & verify schema-aware expectations.
            when (
                val verify = SqliteClosedSnapshotHelper.migrateAndVerifyCandidate(
                    context = context,
                    candidateDbName = tempName,
                    sourceSnapshot = sourceSnapshot,
                    strictExactMatch = false
                )
            ) {
                VerificationResult.Valid -> Unit
                is VerificationResult.Invalid -> {
                    SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                    return@withContext LegacyMigrationResult.Failure(verify.error)
                }
            }

            // 5. Atomic rename into final Guest database filename.
            if (!SqliteClosedSnapshotHelper.atomicRenameDatabase(tempFile, guestFile)) {
                SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
                return@withContext LegacyMigrationResult.Failure(DataSpaceError.MigrationFailed)
            }

            // 6. Persist durable completion flag BEFORE deleting legacy source.
            metaStore.setLegacyDbMigrated(true)

            // 7. Delete legacy source safely (failure here is harmless and retried next launch).
            SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(legacyFile)

            LegacyMigrationResult.MigratedToGuest
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            LegacyMigrationResult.Failure(DataSpaceError.MigrationFailed)
        }
    }

    private suspend fun recoverWhenBothLegacyAndGuestExist(
        legacyFile: File,
        guestName: String,
        tempFile: File
    ): LegacyMigrationResult {
        SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(tempFile)
        when (val cp = SqliteClosedSnapshotHelper.checkpointAndQuiesceClosedFile(legacyFile)) {
            CheckpointResult.Success -> Unit
            CheckpointResult.BusyOrIncomplete ->
                return LegacyMigrationResult.Failure(DataSpaceError.CheckpointFailed)
            is CheckpointResult.Failure ->
                return LegacyMigrationResult.Failure(cp.error)
        }
        val sourceSnapshot = SqliteClosedSnapshotHelper.readSchemaAwareSnapshot(legacyFile)
        val guestCheck = SqliteClosedSnapshotHelper.migrateAndVerifyCandidate(
            context = context,
            candidateDbName = guestName,
            sourceSnapshot = sourceSnapshot,
            strictExactMatch = false
        )
        return when (guestCheck) {
            VerificationResult.Valid -> {
                metaStore.setLegacyDbMigrated(true)
                SqliteClosedSnapshotHelper.deleteDatabaseAndSidecars(legacyFile)
                LegacyMigrationResult.MigratedToGuest
            }
            is VerificationResult.Invalid -> {
                // Keep legacy DB intact; do NOT overwrite or delete source on mismatch.
                LegacyMigrationResult.Failure(guestCheck.error)
            }
        }
    }
}
