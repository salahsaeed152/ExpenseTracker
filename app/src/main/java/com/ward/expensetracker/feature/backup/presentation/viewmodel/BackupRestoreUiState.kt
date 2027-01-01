package com.ward.expensetracker.feature.backup.presentation.viewmodel

import com.ward.expensetracker.core.dataspace.LocalDataSpaceId
import com.ward.expensetracker.feature.backup.domain.model.BackupExportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupRecordCounts
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreError
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface BackupRestorePhase {
    data object Idle : BackupRestorePhase
    data object WaitingForExportPicker : BackupRestorePhase
    data object Exporting : BackupRestorePhase

    data class ExportSuccess(
        val recordCounts: BackupRecordCounts,
        val createdAtUtc: Long
    ) : BackupRestorePhase

    data class ExportFailure(
        val error: BackupExportError
    ) : BackupRestorePhase

    data object WaitingForImportPicker : BackupRestorePhase
    data object Importing : BackupRestorePhase

    data class PreviewReady(
        val importResult: BackupImportResult.Ready,
        val selectedFileName: String?,
        val sourceSpaceId: LocalDataSpaceId? = null,
        val sourceGeneration: Long? = null
    ) : BackupRestorePhase

    data class ConfirmingRestore(
        val importResult: BackupImportResult.Ready,
        val selectedFileName: String?,
        val sourceSpaceId: LocalDataSpaceId? = null,
        val sourceGeneration: Long? = null
    ) : BackupRestorePhase

    data class Restoring(
        val importResult: BackupImportResult.Ready,
        val selectedFileName: String?,
        val sourceSpaceId: LocalDataSpaceId? = null,
        val sourceGeneration: Long? = null
    ) : BackupRestorePhase

    data class RestoreSuccess(
        val recordCounts: BackupRecordCounts,
        val createdAtUtc: Long
    ) : BackupRestorePhase

    data class RestoreFailure(
        val error: BackupRestoreError
    ) : BackupRestorePhase

    data class ImportFailure(
        val error: BackupImportError
    ) : BackupRestorePhase
}

data class BackupRestoreUiState(
    val phase: BackupRestorePhase = BackupRestorePhase.Idle
) {
    /** True while a SAF picker is active or an export/import/restore operation is executing. */
    val isBusy: Boolean
        get() = phase is BackupRestorePhase.WaitingForExportPicker ||
            phase is BackupRestorePhase.Exporting ||
            phase is BackupRestorePhase.WaitingForImportPicker ||
            phase is BackupRestorePhase.Importing ||
            phase is BackupRestorePhase.Restoring

    /** True strictly while an async export, import, or restore coroutine is running. */
    val isOperationRunning: Boolean
        get() = phase is BackupRestorePhase.Exporting ||
            phase is BackupRestorePhase.Importing ||
            phase is BackupRestorePhase.Restoring
}

object BackupExportFileNameFormatter {
    private val DATE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
            .withZone(ZoneOffset.UTC)

    fun createSuggestedFileName(instant: Instant = Instant.now()): String =
        "ExpenseTracker_Backup_${DATE_FORMATTER.format(instant)}.json"
}
