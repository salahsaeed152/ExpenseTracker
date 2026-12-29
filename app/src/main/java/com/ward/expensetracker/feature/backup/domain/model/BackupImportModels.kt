package com.ward.expensetracker.feature.backup.domain.model

/**
 * Result of strictly parsing a backup JSON stream before format-version compatibility decides
 * whether unknown additive keys are acceptable.
 */
data class ParsedBackup(
    val envelope: BackupEnvelope,
    val hasUnknownKeys: Boolean
)

/**
 * Validated, read-only import preview ready for confirmation in a future restore phase.
 * Contains no database mutations and preserves all backup records verbatim.
 */
data class BackupImportPreview(
    val applicationId: String,
    val backupFormatVersion: Int,
    val minCompatibleBackupVersion: Int,
    val databaseSchemaVersion: Int,
    val createdAtUtc: Long,
    val recordCounts: BackupRecordCounts,
    val warnings: List<BackupImportWarning>,
    val envelope: BackupEnvelope
)

sealed interface BackupImportWarning {
    /**
     * The backup has zero categories and does not include the `starter_categories_v1` marker.
     * Existing `StarterCategorySeeder` behavior may populate starter categories on a later database
     * open after restore. Import preserves backup records and markers verbatim without synthesizing
     * categories or markers.
     */
    data object EmptyCategoriesWithoutStarterMarker : BackupImportWarning
}

sealed interface BackupImportResult {
    data class Ready(
        val preview: BackupImportPreview
    ) : BackupImportResult

    data class Failure(
        val error: BackupImportError
    ) : BackupImportResult
}

sealed interface BackupImportError {
    data object StreamUnavailable : BackupImportError
    data object FileTooLarge : BackupImportError
    data object ReadFailed : BackupImportError
    data object MalformedJson : BackupImportError
    data object MissingRequiredField : BackupImportError
    data object DuplicateJsonKey : BackupImportError
    data object UnknownJsonKey : BackupImportError
    data object InvalidFieldType : BackupImportError
    data object InvalidNumericValue : BackupImportError
    data object SafetyLimitExceeded : BackupImportError
    data object IncompatibleApplication : BackupImportError
    data object UnsupportedBackupVersion : BackupImportError
    data object UnsupportedDatabaseSchemaVersion : BackupImportError

    data class ValidationFailed(
        val reason: BackupValidationErrorReason
    ) : BackupImportError

    data object Unexpected : BackupImportError
}

enum class BackupValidationErrorReason {
    INVALID_TIMESTAMP,
    BLANK_IDENTIFIER,
    BLANK_NAME,
    INVALID_ENUM_VALUE,
    INVALID_DECIMAL_FORMAT,
    INVALID_TIMESTAMP_ORDER,
    INVALID_SUBTYPE_COLUMNS,
    DUPLICATE_PRIMARY_KEY,
    DUPLICATE_OPENING_BALANCE_ACCOUNT,
    DUPLICATE_TRANSFER_FEE_PARENT,
    MISSING_ACCOUNT_REFERENCE,
    MISSING_CATEGORY_REFERENCE,
    MISSING_TRANSFER_FEE_PARENT,
    INVALID_TRANSFER_FEE_PARENT,
    CURRENCY_MISMATCH,
    CATEGORY_TYPE_MISMATCH,
    INVALID_AMOUNT,
    INVALID_TRANSFER_ACCOUNTS,
    INVALID_EXCHANGE_RATE,
    ARITHMETIC_OVERFLOW
}

/**
 * Thrown by [com.ward.expensetracker.feature.backup.domain.repository.BackupParser] on strict
 * JSON parsing or structural token errors. Carries only a typed error without payload data.
 */
class BackupParseException(
    val error: BackupImportError
) : RuntimeException("Backup parsing failed: ${error::class.simpleName}")
