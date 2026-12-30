package com.ward.expensetracker.feature.settings.presentation.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.presentation.ui.BackupRestoreConfirmDialog
import com.ward.expensetracker.feature.backup.presentation.ui.SettingsBackupSection
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupExportFileNameFormatter
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupRestorePhase
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupRestoreViewModel
import com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsViewModel

@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    onManageCategoriesClick: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    backupViewModel: BackupRestoreViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backupUiState by backupViewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onScreenResumed()
    }

    val exportDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BackupFormatConstants.MIME_TYPE_JSON)
    ) { uri ->
        backupViewModel.onExportUriSelected(uri)
    }

    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val displayName = uri?.let { queryDocumentDisplayName(context, it) }
        backupViewModel.onImportUriSelected(uri = uri, displayName = displayName)
    }

    Box(modifier = modifier.fillMaxSize()) {
        SettingsContent(
            uiState = uiState,
            onBackClick = onBackClick,
            onLanguageSelected = viewModel::selectLanguage,
            onThemeModeSelected = viewModel::selectThemeMode,
            onDefaultCurrencySelected = viewModel::selectDefaultCurrency,
            onRetryObservation = viewModel::retryObservation,
            onDismissSaveError = viewModel::clearSaveError,
            isExternalOperationActive = backupUiState.isOperationRunning,
            onManageCategoriesClick = onManageCategoriesClick,
            backupSection = { controlsEnabled ->
                SettingsBackupSection(
                    uiState = backupUiState,
                    controlsEnabled = controlsEnabled,
                    onExportClick = {
                        if (backupViewModel.requestExport()) {
                            try {
                                exportDocumentLauncher.launch(
                                    BackupExportFileNameFormatter.createSuggestedFileName()
                                )
                            } catch (_: ActivityNotFoundException) {
                                backupViewModel.onExportPickerLaunchFailed()
                            } catch (_: RuntimeException) {
                                backupViewModel.onExportPickerLaunchFailed()
                            }
                        }
                    },
                    onImportClick = {
                        if (backupViewModel.requestImport()) {
                            try {
                                importDocumentLauncher.launch(
                                    arrayOf(BackupFormatConstants.MIME_TYPE_JSON)
                                )
                            } catch (_: ActivityNotFoundException) {
                                backupViewModel.onImportPickerLaunchFailed()
                            } catch (_: RuntimeException) {
                                backupViewModel.onImportPickerLaunchFailed()
                            }
                        }
                    },
                    onRequestRestoreConfirmation = backupViewModel::requestRestoreConfirmation,
                    onDismissPreview = backupViewModel::dismissPreview,
                    onDismissStatus = backupViewModel::dismissStatus
                )
            },
            modifier = Modifier.fillMaxSize()
        )

        when (val phase = backupUiState.phase) {
            is BackupRestorePhase.ConfirmingRestore -> BackupRestoreConfirmDialog(
                preview = phase.importResult.preview,
                fileName = phase.selectedFileName,
                isRestoring = false,
                onConfirm = backupViewModel::confirmRestore,
                onDismiss = backupViewModel::dismissRestoreConfirmation
            )
            is BackupRestorePhase.Restoring -> BackupRestoreConfirmDialog(
                preview = phase.importResult.preview,
                fileName = phase.selectedFileName,
                isRestoring = true,
                onConfirm = {},
                onDismiss = {}
            )
            else -> Unit
        }

        LanguageSwitchLoadingOverlay(visible = uiState.isLanguageSwitching)
    }
}

private fun queryDocumentDisplayName(context: Context, uri: Uri): String? = try {
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && !cursor.isNull(index)) {
                cursor.getString(index)?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        } else {
            null
        }
    }
} catch (_: Exception) {
    null
}
