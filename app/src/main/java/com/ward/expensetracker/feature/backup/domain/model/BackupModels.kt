package com.ward.expensetracker.feature.backup.domain.model

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Constants describing the versioned JSON backup envelope (format v1).
 *
 * Compatibility contract:
 * - [FORMAT_VERSION] identifies the backup-format version of the exported envelope layout and
 *   field semantics.
 * - [MIN_COMPATIBLE_VERSION] is the oldest backup-format reader version that can safely deserialize
 *   and restore this envelope.
 * - Both [FORMAT_VERSION] and [MIN_COMPATIBLE_VERSION] are strictly independent of:
 *   - `databaseSchemaVersion` (Room / SQLite `PRAGMA user_version`)
 *   - Android application version
 *   - `versionCode`
 *   - `versionName`
 *
 * Importer rejection contract (for future restore phases):
 * A future importer must reject a backup when any of the following hold:
 * - `backupFormatVersion < 1`
 * - `minCompatibleBackupVersion < 1`
 * - `minCompatibleBackupVersion > backupFormatVersion`
 * - `minCompatibleBackupVersion > importerMaxSupportedReaderVersion`
 *
 * An importer must not reject a backup solely because `backupFormatVersion` exceeds its maximum
 * supported reader version when `minCompatibleBackupVersion` indicates that the older reader can
 * still safely deserialize and restore the additive envelope.
 *
 * Version bump policy:
 * - Additive, backward-compatible changes: increment [FORMAT_VERSION] and keep
 *   [MIN_COMPATIBLE_VERSION] at the oldest reader version that can still safely read the format.
 * - Breaking changes: increment [FORMAT_VERSION] and set [MIN_COMPATIBLE_VERSION] to the lowest
 *   reader version that can safely understand the new format. If only the new reader can understand
 *   it, [MIN_COMPATIBLE_VERSION] must equal [FORMAT_VERSION].
 */
object BackupFormatConstants {
    const val APPLICATION_ID = "com.ward.expensetracker"
    const val FORMAT_VERSION = 1
    const val MIN_COMPATIBLE_VERSION = 1
    const val SUPPORTED_DATABASE_SCHEMA_VERSION = 5
    const val MAX_BACKUP_FILE_SIZE_BYTES = 50L * 1024L * 1024L
    const val MAX_UNKNOWN_SKIP_DEPTH = 32
    const val MAX_JSON_TOKENS = 2_000_000
    const val MAX_DECIMAL_STRING_LENGTH = 64
    const val STARTER_CATEGORIES_MARKER_KEY = "starter_categories_v1"
    const val MIME_TYPE_JSON = "application/json"
}

/** Generates deterministic, locale-independent default filenames for SAF export documents. */
object BackupFileNameGenerator {
    private val FILE_NAME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)
            .withZone(ZoneOffset.UTC)

    fun createFileName(createdAtUtc: Instant = Instant.now()): String =
        "expensetracker-backup-${FILE_NAME_FORMATTER.format(createdAtUtc)}.json"
}

data class BackupEnvelope(
    val applicationId: String,
    val backupFormatVersion: Int,
    val minCompatibleBackupVersion: Int,
    val databaseSchemaVersion: Int,
    val createdAtUtc: Long,
    val data: BackupDataSnapshot
)

data class BackupDataSnapshot(
    val accounts: List<AccountBackupRecord>,
    val categories: List<CategoryBackupRecord>,
    val openingBalances: List<OpeningBalanceBackupRecord>,
    val transactions: List<TransactionBackupRecord>,
    val initializationMarkers: List<InitializationMarkerBackupRecord>
) {
    fun recordCounts(): BackupRecordCounts = BackupRecordCounts(
        accounts = accounts.size,
        categories = categories.size,
        openingBalances = openingBalances.size,
        transactions = transactions.size,
        initializationMarkers = initializationMarkers.size
    )
}

data class AccountBackupRecord(
    val id: String,
    val name: String,
    val accountType: String,
    val currencyCode: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val archivedAtUtc: Long?
)

data class CategoryBackupRecord(
    val id: String,
    val name: String,
    val categoryType: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val archivedAtUtc: Long?
)

data class OpeningBalanceBackupRecord(
    val id: String,
    val accountId: String,
    val amountMinorUnits: Long,
    val amountCurrencyCode: String,
    val effectiveAtUtc: Long,
    val createdAtUtc: Long
)

data class TransactionBackupRecord(
    val id: String,
    val transactionType: String,
    val occurredAtUtc: Long,
    val createdAtUtc: Long,
    val note: String?,
    val voidedAtUtc: Long?,
    val sourceAccountId: String?,
    val destinationAccountId: String?,
    val amountMinorUnits: Long?,
    val amountCurrencyCode: String?,
    val categoryId: String?,
    val reportingCurrencyCode: String?,
    val reportingEgpPerUnit: String?,
    val reportingRecordedAtUtc: Long?,
    val sentAmountMinorUnits: Long?,
    val sentCurrencyCode: String?,
    val receivedAmountMinorUnits: Long?,
    val receivedCurrencyCode: String?,
    val transferRateFromCurrencyCode: String?,
    val transferRateToCurrencyCode: String?,
    val transferRateToPerFrom: String?,
    val transferRateAppliedAtUtc: Long?,
    val transferFeeForId: String?
)

data class InitializationMarkerBackupRecord(
    val key: String,
    val completedAtUtc: Long
)

data class BackupRecordCounts(
    val accounts: Int,
    val categories: Int,
    val openingBalances: Int,
    val transactions: Int,
    val initializationMarkers: Int
) {
    val total: Int
        get() = accounts + categories + openingBalances + transactions + initializationMarkers
}

sealed interface BackupSnapshotResult {
    data class Ready(
        val envelope: BackupEnvelope
    ) : BackupSnapshotResult

    data class Failure(
        val error: BackupExportError
    ) : BackupSnapshotResult
}

sealed interface BackupExportResult {
    data class Success(
        val recordCounts: BackupRecordCounts,
        val createdAtUtc: Long
    ) : BackupExportResult

    data class Failure(
        val error: BackupExportError
    ) : BackupExportResult
}

sealed interface BackupExportError {
    data object StreamUnavailable : BackupExportError
    data object SnapshotReadFailed : BackupExportError
    data object WriteFailed : BackupExportError
    data object Unexpected : BackupExportError
}
