package com.ward.expensetracker.feature.backup.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.feature.backup.domain.model.BackupImportPreview
import com.ward.expensetracker.ui.theme.AppSize
import com.ward.expensetracker.ui.theme.AppSpacing
import java.util.Locale

@Composable
fun BackupRestoreConfirmDialog(
    preview: BackupImportPreview,
    fileName: String?,
    isRestoring: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val activeLocale = remember(configuration) {
        configuration.locales.get(0) ?: Locale.getDefault()
    }
    val formattedDate = remember(preview.createdAtUtc, activeLocale) {
        formatBackupTimestamp(preview.createdAtUtc, activeLocale)
    }
    val confirmCd = stringResource(R.string.backup_restore_confirm_action_cd)

    AlertDialog(
        onDismissRequest = {
            if (!isRestoring) {
                onDismiss()
            }
        },
        modifier = Modifier.testTag("backup_restore_confirm_dialog"),
        title = {
            Text(
                text = stringResource(R.string.backup_restore_confirm_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)) {
                Text(
                    text = stringResource(R.string.backup_restore_confirm_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!fileName.isNullOrBlank()) {
                    val fileLineDisplay = stringResource(
                        R.string.backup_restore_confirm_file,
                        ltrIsolate(fileName)
                    )
                    val fileLineAccessible = stringResource(
                        R.string.backup_restore_confirm_file,
                        fileName
                    )
                    Text(
                        text = fileLineDisplay,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .semantics { contentDescription = fileLineAccessible }
                            .testTag("backup_restore_confirm_file")
                    )
                }
                Text(
                    text = stringResource(R.string.backup_restore_confirm_date, formattedDate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("backup_restore_confirm_date")
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isRestoring,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("backup_restore_confirm_cancel_button")
            ) {
                Text(text = stringResource(R.string.backup_restore_confirm_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isRestoring,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .semantics { contentDescription = confirmCd }
                    .testTag("backup_restore_confirm_action_button")
            ) {
                if (isRestoring) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(AppSize.IconSmall)
                            .padding(end = AppSpacing.Small),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(
                        if (isRestoring) {
                            R.string.backup_status_restoring
                        } else {
                            R.string.backup_restore_confirm_action
                        }
                    )
                )
            }
        }
    )
}
