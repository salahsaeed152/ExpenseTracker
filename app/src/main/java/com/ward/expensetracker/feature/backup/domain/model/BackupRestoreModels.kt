package com.ward.expensetracker.feature.backup.domain.model

sealed interface BackupRestoreResult {
    data class Success(
        val recordCounts: BackupRecordCounts,
        val createdAtUtc: Long
    ) : BackupRestoreResult

    data class Failure(
        val error: BackupRestoreError
    ) : BackupRestoreResult
}

sealed interface BackupRestoreError {
    data object InvalidRestoreInput : BackupRestoreError
    data object ConstraintViolation : BackupRestoreError
    data object IntegrityCheckFailed : BackupRestoreError
    data object Unexpected : BackupRestoreError
}
