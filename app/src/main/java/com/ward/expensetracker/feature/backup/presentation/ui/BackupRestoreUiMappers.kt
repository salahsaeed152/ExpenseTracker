package com.ward.expensetracker.feature.backup.presentation.ui

import androidx.annotation.StringRes
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.formatWholeNumber
import com.ward.expensetracker.core.presentation.localizedDateTimeFormatter
import com.ward.expensetracker.feature.backup.domain.model.BackupExportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreError
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

@StringRes
internal fun BackupExportError.messageRes(): Int = when (this) {
    BackupExportError.StreamUnavailable -> R.string.backup_export_error_stream_unavailable
    BackupExportError.SnapshotReadFailed -> R.string.backup_export_error_snapshot_failed
    BackupExportError.WriteFailed -> R.string.backup_export_error_write_failed
    BackupExportError.Unexpected -> R.string.backup_export_error_unexpected
}

@StringRes
internal fun BackupImportError.messageRes(): Int = when (this) {
    BackupImportError.StreamUnavailable -> R.string.backup_import_error_stream_unavailable
    BackupImportError.FileTooLarge -> R.string.backup_import_error_file_too_large
    BackupImportError.ReadFailed -> R.string.backup_import_error_read_failed
    BackupImportError.MalformedJson -> R.string.backup_import_error_malformed_json
    BackupImportError.IncompatibleApplication -> R.string.backup_import_error_incompatible_app
    BackupImportError.UnsupportedBackupVersion -> R.string.backup_import_error_unsupported_version
    BackupImportError.UnsupportedDatabaseSchemaVersion -> R.string.backup_import_error_unsupported_schema
    BackupImportError.MissingRequiredField,
    BackupImportError.DuplicateJsonKey,
    BackupImportError.UnknownJsonKey,
    BackupImportError.InvalidFieldType,
    BackupImportError.InvalidNumericValue,
    is BackupImportError.ValidationFailed -> R.string.backup_import_error_invalid_contents
    BackupImportError.SafetyLimitExceeded -> R.string.backup_import_error_safety_limit
    BackupImportError.Unexpected -> R.string.backup_import_error_unexpected
}

@StringRes
internal fun BackupRestoreError.messageRes(): Int = when (this) {
    BackupRestoreError.InvalidRestoreInput -> R.string.backup_restore_error_invalid_input
    BackupRestoreError.ConstraintViolation -> R.string.backup_restore_error_constraint
    BackupRestoreError.IntegrityCheckFailed -> R.string.backup_restore_error_integrity
    BackupRestoreError.Unexpected -> R.string.backup_restore_error_unexpected
}

internal fun formatBackupTimestamp(
    epochMillis: Long,
    locale: Locale,
    zoneId: ZoneId = ZoneId.systemDefault()
): String = localizedDateTimeFormatter(locale = locale, zoneId = zoneId)
    .format(Instant.ofEpochMilli(epochMillis))

internal fun formatBackupCount(count: Int, locale: Locale): String =
    formatWholeNumber(value = count, locale = locale, useGrouping = true)
