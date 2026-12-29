package com.ward.expensetracker.feature.backup.presentation.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.feature.backup.data.saf.SafBackupExporter
import com.ward.expensetracker.feature.backup.data.saf.SafBackupImporter
import com.ward.expensetracker.feature.backup.domain.model.BackupExportError
import com.ward.expensetracker.feature.backup.domain.model.BackupExportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupImportError
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreError
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreResult
import com.ward.expensetracker.feature.backup.domain.usecase.RestoreBackupUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates Settings Backup & Restore UI state using the accepted C-7.2/C-7.3.2/C-7.3.3 engines.
 *
 * Holds no `Activity` or `Context` references; SAF document launchers live in `SettingsScreen`.
 * All operations are mutually exclusive to prevent duplicate or concurrent export/import/restore.
 */
@HiltViewModel
class BackupRestoreViewModel @Inject constructor(
    private val safBackupExporter: SafBackupExporter,
    private val safBackupImporter: SafBackupImporter,
    private val restoreBackupUseCase: RestoreBackupUseCase
) : ViewModel() {

    private val operationLock = Any()
    private val _uiState = MutableStateFlow(BackupRestoreUiState())
    val uiState: StateFlow<BackupRestoreUiState> = _uiState.asStateFlow()

    /** Returns true only when the export picker should be launched. */
    fun requestExport(): Boolean = synchronized(operationLock) {
        if (_uiState.value.isBusy) {
            false
        } else {
            _uiState.update { it.copy(phase = BackupRestorePhase.WaitingForExportPicker) }
            true
        }
    }

    fun onExportPickerLaunchFailed() {
        synchronized(operationLock) {
            if (_uiState.value.phase is BackupRestorePhase.WaitingForExportPicker) {
                _uiState.update {
                    it.copy(phase = BackupRestorePhase.ExportFailure(BackupExportError.StreamUnavailable))
                }
            }
        }
    }

    fun onExportUriSelected(uri: Uri?) {
        val accepted = synchronized(operationLock) {
            if (_uiState.value.phase !is BackupRestorePhase.WaitingForExportPicker) {
                return
            }
            if (uri == null) {
                _uiState.update { it.copy(phase = BackupRestorePhase.Idle) }
                false
            } else {
                _uiState.update { it.copy(phase = BackupRestorePhase.Exporting) }
                true
            }
        }
        if (!accepted || uri == null) return

        viewModelScope.launch {
            try {
                val result = safBackupExporter.exportToUri(uri)
                val nextPhase = when (result) {
                    is BackupExportResult.Success -> BackupRestorePhase.ExportSuccess(
                        recordCounts = result.recordCounts,
                        createdAtUtc = result.createdAtUtc
                    )
                    is BackupExportResult.Failure -> BackupRestorePhase.ExportFailure(result.error)
                }
                synchronized(operationLock) {
                    _uiState.update { it.copy(phase = nextPhase) }
                }
            } catch (e: CancellationException) {
                resetIfPhase<BackupRestorePhase.Exporting>()
                throw e
            } catch (_: Exception) {
                synchronized(operationLock) {
                    _uiState.update {
                        it.copy(phase = BackupRestorePhase.ExportFailure(BackupExportError.Unexpected))
                    }
                }
            }
        }
    }

    /** Returns true only when the import picker should be launched. */
    fun requestImport(): Boolean = synchronized(operationLock) {
        if (_uiState.value.isBusy) {
            false
        } else {
            _uiState.update { it.copy(phase = BackupRestorePhase.WaitingForImportPicker) }
            true
        }
    }

    fun onImportPickerLaunchFailed() {
        synchronized(operationLock) {
            if (_uiState.value.phase is BackupRestorePhase.WaitingForImportPicker) {
                _uiState.update {
                    it.copy(phase = BackupRestorePhase.ImportFailure(BackupImportError.StreamUnavailable))
                }
            }
        }
    }

    fun onImportUriSelected(uri: Uri?, displayName: String? = null) {
        val accepted = synchronized(operationLock) {
            if (_uiState.value.phase !is BackupRestorePhase.WaitingForImportPicker) {
                return
            }
            if (uri == null) {
                _uiState.update { it.copy(phase = BackupRestorePhase.Idle) }
                false
            } else {
                _uiState.update { it.copy(phase = BackupRestorePhase.Importing) }
                true
            }
        }
        if (!accepted || uri == null) return

        val sanitizedName = displayName?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            try {
                val result = safBackupImporter.prepareImport(uri)
                val nextPhase = when (result) {
                    is BackupImportResult.Ready -> BackupRestorePhase.PreviewReady(
                        importResult = result,
                        selectedFileName = sanitizedName
                    )
                    is BackupImportResult.Failure -> BackupRestorePhase.ImportFailure(result.error)
                }
                synchronized(operationLock) {
                    _uiState.update { it.copy(phase = nextPhase) }
                }
            } catch (e: CancellationException) {
                resetIfPhase<BackupRestorePhase.Importing>()
                throw e
            } catch (_: Exception) {
                synchronized(operationLock) {
                    _uiState.update {
                        it.copy(phase = BackupRestorePhase.ImportFailure(BackupImportError.Unexpected))
                    }
                }
            }
        }
    }

    fun requestRestoreConfirmation() {
        synchronized(operationLock) {
            val current = _uiState.value.phase
            if (current is BackupRestorePhase.PreviewReady) {
                _uiState.update {
                    it.copy(
                        phase = BackupRestorePhase.ConfirmingRestore(
                            importResult = current.importResult,
                            selectedFileName = current.selectedFileName
                        )
                    )
                }
            }
        }
    }

    fun dismissRestoreConfirmation() {
        synchronized(operationLock) {
            val current = _uiState.value.phase
            if (current is BackupRestorePhase.ConfirmingRestore) {
                _uiState.update {
                    it.copy(
                        phase = BackupRestorePhase.PreviewReady(
                            importResult = current.importResult,
                            selectedFileName = current.selectedFileName
                        )
                    )
                }
            }
        }
    }

    fun confirmRestore() {
        val confirming = synchronized(operationLock) {
            val current = _uiState.value.phase
            if (current !is BackupRestorePhase.ConfirmingRestore) {
                return
            }
            _uiState.update {
                it.copy(
                    phase = BackupRestorePhase.Restoring(
                        importResult = current.importResult,
                        selectedFileName = current.selectedFileName
                    )
                )
            }
            current
        }

        viewModelScope.launch {
            try {
                val result = restoreBackupUseCase(confirming.importResult)
                val nextPhase = when (result) {
                    is BackupRestoreResult.Success -> BackupRestorePhase.RestoreSuccess(
                        recordCounts = result.recordCounts,
                        createdAtUtc = result.createdAtUtc
                    )
                    is BackupRestoreResult.Failure -> BackupRestorePhase.RestoreFailure(result.error)
                }
                synchronized(operationLock) {
                    _uiState.update { it.copy(phase = nextPhase) }
                }
            } catch (e: CancellationException) {
                resetIfPhase<BackupRestorePhase.Restoring>()
                throw e
            } catch (_: Exception) {
                synchronized(operationLock) {
                    _uiState.update {
                        it.copy(phase = BackupRestorePhase.RestoreFailure(BackupRestoreError.Unexpected))
                    }
                }
            }
        }
    }

    fun dismissPreview() {
        synchronized(operationLock) {
            val current = _uiState.value.phase
            if (current is BackupRestorePhase.PreviewReady ||
                current is BackupRestorePhase.ConfirmingRestore
            ) {
                _uiState.update { it.copy(phase = BackupRestorePhase.Idle) }
            }
        }
    }

    fun dismissStatus() {
        synchronized(operationLock) {
            val current = _uiState.value.phase
            if (current is BackupRestorePhase.ExportSuccess ||
                current is BackupRestorePhase.ExportFailure ||
                current is BackupRestorePhase.ImportFailure ||
                current is BackupRestorePhase.RestoreSuccess ||
                current is BackupRestorePhase.RestoreFailure
            ) {
                _uiState.update { it.copy(phase = BackupRestorePhase.Idle) }
            }
        }
    }

    private inline fun <reified T : BackupRestorePhase> resetIfPhase() {
        synchronized(operationLock) {
            if (_uiState.value.phase is T) {
                _uiState.update { it.copy(phase = BackupRestorePhase.Idle) }
            }
        }
    }
}
