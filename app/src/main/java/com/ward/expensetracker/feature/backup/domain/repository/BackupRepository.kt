package com.ward.expensetracker.feature.backup.domain.repository

import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope

interface BackupRepository {
    /** Reads a single consistent snapshot of all persisted financial tables. */
    suspend fun readSnapshot(createdAtUtc: Long): BackupEnvelope
}
