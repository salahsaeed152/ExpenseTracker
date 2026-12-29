package com.ward.expensetracker.feature.backup.domain.usecase

import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult
import com.ward.expensetracker.feature.backup.domain.repository.BackupRestoreRepository
import javax.inject.Inject

/**
 * Commits a previously validated backup import preview as an atomic full-database replacement.
 * Accepts only [BackupImportResult.Ready] so unvalidated payloads cannot reach the restore engine.
 */
class RestoreBackupUseCase @Inject constructor(
    private val backupRestoreRepository: BackupRestoreRepository
) {
    suspend operator fun invoke(importResult: BackupImportResult.Ready): BackupRestoreResult =
        backupRestoreRepository.restore(importResult.preview)
}
