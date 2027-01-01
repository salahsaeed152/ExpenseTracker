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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.feature.auth.data.firebase.CredentialManagerGoogleSignInHelper
import com.ward.expensetracker.feature.auth.presentation.ui.AccountLinkingConflictDialog
import com.ward.expensetracker.feature.auth.presentation.ui.CloudAccountAuthDialog
import com.ward.expensetracker.feature.auth.presentation.ui.SettingsCloudAccountSection
import com.ward.expensetracker.feature.auth.presentation.viewmodel.CloudAccountViewModel
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.presentation.ui.BackupRestoreConfirmDialog
import com.ward.expensetracker.feature.backup.presentation.ui.SettingsBackupSection
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupExportFileNameFormatter
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupRestorePhase
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupRestoreViewModel
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import com.ward.expensetracker.feature.settings.presentation.viewmodel.LanguageSwitchUiState
import com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsOperation
import com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsViewModel
import androidx.compose.runtime.remember

@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    onManageCategoriesClick: () -> Unit = {},
    languageSwitchState: LanguageSwitchUiState = LanguageSwitchUiState(),
    onLanguageSelected: (AppLanguage) -> Unit = {},
    onDismissLanguageSwitchError: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    backupViewModel: BackupRestoreViewModel = hiltViewModel(),
    cloudAccountViewModel: CloudAccountViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backupUiState by backupViewModel.uiState.collectAsStateWithLifecycle()
    val cloudAccountUiState by cloudAccountViewModel.uiState.collectAsStateWithLifecycle()
    val googleSignInPrompter = remember(context) {
        CredentialManagerGoogleSignInHelper.createPrompter(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onScreenResumed()
    }

    LaunchedEffect(configuration, languageSwitchState.isSwitching) {
        viewModel.syncActiveLanguage()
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

    val effectiveUiState = uiState.copy(
        activeOperation = if (languageSwitchState.isSwitching) {
            SettingsOperation.UPDATE_LANGUAGE
        } else {
            uiState.activeOperation
        },
        saveError = uiState.saveError ?: languageSwitchState.error
    )

    Box(modifier = modifier.fillMaxSize()) {
        SettingsContent(
            uiState = effectiveUiState,
            onBackClick = onBackClick,
            onLanguageSelected = onLanguageSelected,
            onThemeModeSelected = viewModel::selectThemeMode,
            onDefaultCurrencySelected = viewModel::selectDefaultCurrency,
            onRetryObservation = viewModel::retryObservation,
            onDismissSaveError = {
                viewModel.clearSaveError()
                onDismissLanguageSwitchError()
            },
            isExternalOperationActive = backupUiState.isOperationRunning || cloudAccountUiState.isBusy,
            onManageCategoriesClick = onManageCategoriesClick,
            cloudAccountSection = { controlsEnabled ->
                SettingsCloudAccountSection(
                    uiState = cloudAccountUiState,
                    controlsEnabled = controlsEnabled,
                    onOpenEmailAuthClick = { cloudAccountViewModel.openAuthDialog() },
                    onContinueWithGoogleClick = {
                        cloudAccountViewModel.continueWithGoogle(googleSignInPrompter)
                    },
                    onLinkGoogleClick = {
                        cloudAccountViewModel.linkGoogleAccount(googleSignInPrompter)
                    },
                    onSendVerificationClick = cloudAccountViewModel::sendEmailVerification,
                    onRefreshStatusClick = cloudAccountViewModel::refreshUserStatus,
                    onSendPasswordResetClick = cloudAccountViewModel::sendPasswordResetForSignedInUser,
                    onSignOutClick = cloudAccountViewModel::signOut,
                    onDismissNotice = cloudAccountViewModel::dismissNotice,
                    onDismissError = cloudAccountViewModel::dismissSectionError
                )
            },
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

        CloudAccountAuthDialog(
            state = cloudAccountUiState.authDialog,
            isBusy = cloudAccountUiState.isBusy,
            onSelectTab = cloudAccountViewModel::selectAuthTab,
            onEmailChanged = cloudAccountViewModel::onEmailChanged,
            onPasswordChanged = cloudAccountViewModel::onPasswordChanged,
            onConfirmPasswordChanged = cloudAccountViewModel::onConfirmPasswordChanged,
            onSubmitEmailAuth = cloudAccountViewModel::submitEmailAuth,
            onContinueWithGoogle = {
                cloudAccountViewModel.continueWithGoogle(googleSignInPrompter)
            },
            onDismiss = cloudAccountViewModel::dismissAuthDialog
        )

        cloudAccountUiState.linkDialog?.let { linkDialogState ->
            AccountLinkingConflictDialog(
                state = linkDialogState,
                isBusy = cloudAccountUiState.isBusy,
                onEmailChanged = cloudAccountViewModel::onLinkDialogEmailChanged,
                onPasswordChanged = cloudAccountViewModel::onLinkDialogPasswordChanged,
                onConfirmLink = cloudAccountViewModel::submitAccountLinkResolution,
                onDismiss = cloudAccountViewModel::cancelAccountLinkDialog
            )
        }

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
