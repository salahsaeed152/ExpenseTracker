package com.ward.expensetracker.feature.backup.domain.repository

import com.ward.expensetracker.feature.backup.domain.model.BackupImportPreview
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult

interface BackupRestoreRepository {
    /**
     * Atomically replaces all five persisted tables with the contents of a validated [preview].
     * Never accepts raw/unvalidated JSON payloads and never disables foreign key enforcement.
     */
    suspend fun restore(preview: BackupImportPreview): BackupRestoreResult
}
