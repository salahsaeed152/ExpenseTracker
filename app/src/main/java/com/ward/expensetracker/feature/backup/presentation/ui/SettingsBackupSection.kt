package com.ward.expensetracker.feature.backup.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.feature.backup.domain.model.BackupImportPreview
import com.ward.expensetracker.feature.backup.domain.model.BackupImportWarning
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupRestorePhase
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupRestoreUiState
import com.ward.expensetracker.ui.theme.AppBorder
import com.ward.expensetracker.ui.theme.AppShapes
import com.ward.expensetracker.ui.theme.AppSize
import com.ward.expensetracker.ui.theme.AppSpacing
import java.util.Locale

@Composable
fun SettingsBackupSection(
    uiState: BackupRestoreUiState,
    controlsEnabled: Boolean,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    onRequestRestoreConfirmation: () -> Unit,
    onDismissPreview: () -> Unit,
    onDismissStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actionsEnabled = controlsEnabled && !uiState.isBusy
    val phase = uiState.phase

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_backup_section"),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
    ) {
        Text(
            text = stringResource(R.string.settings_section_backup),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = AppSpacing.Compact)
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_backup_card"),
            shape = AppShapes.Card,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(AppSpacing.Standard),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
            ) {
                Text(
                    text = stringResource(R.string.backup_section_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
                ) {
                    val exportCd = stringResource(R.string.backup_action_export_cd)
                    OutlinedButton(
                        onClick = onExportClick,
                        enabled = actionsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                            .semantics { contentDescription = exportCd }
                            .testTag("backup_export_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_upward),
                            contentDescription = null,
                            modifier = Modifier.size(AppSize.IconSmall)
                        )
                        Text(
                            text = stringResource(R.string.backup_action_export),
                            modifier = Modifier.padding(start = AppSpacing.Small),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    val importCd = stringResource(R.string.backup_action_import_cd)
                    OutlinedButton(
                        onClick = onImportClick,
                        enabled = actionsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                            .semantics { contentDescription = importCd }
                            .testTag("backup_import_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_downward),
                            contentDescription = null,
                            modifier = Modifier.size(AppSize.IconSmall)
                        )
                        Text(
                            text = stringResource(R.string.backup_action_import),
                            modifier = Modifier.padding(start = AppSpacing.Small),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                when (phase) {
                    BackupRestorePhase.Exporting -> BackupProgressBanner(
                        message = stringResource(R.string.backup_status_exporting)
                    )
                    BackupRestorePhase.Importing -> BackupProgressBanner(
                        message = stringResource(R.string.backup_status_importing)
                    )
                    is BackupRestorePhase.Restoring -> BackupProgressBanner(
                        message = stringResource(R.string.backup_status_restoring)
                    )
                    is BackupRestorePhase.ExportSuccess -> BackupStatusBanner(
                        message = stringResource(R.string.backup_export_success),
                        isError = false,
                        testTag = "backup_export_success_banner",
                        onDismiss = onDismissStatus
                    )
                    is BackupRestorePhase.RestoreSuccess -> BackupStatusBanner(
                        message = stringResource(R.string.backup_restore_success),
                        isError = false,
                        testTag = "backup_restore_success_banner",
                        onDismiss = onDismissStatus
                    )
                    is BackupRestorePhase.ExportFailure -> BackupStatusBanner(
                        message = stringResource(phase.error.messageRes()),
                        isError = true,
                        testTag = "backup_export_error_banner",
                        onDismiss = onDismissStatus
                    )
                    is BackupRestorePhase.ImportFailure -> BackupStatusBanner(
                        message = stringResource(phase.error.messageRes()),
                        isError = true,
                        testTag = "backup_import_error_banner",
                        onDismiss = onDismissStatus
                    )
                    is BackupRestorePhase.RestoreFailure -> BackupStatusBanner(
                        message = stringResource(phase.error.messageRes()),
                        isError = true,
                        testTag = "backup_restore_error_banner",
                        onDismiss = onDismissStatus
                    )
                    else -> Unit
                }

                when (phase) {
                    is BackupRestorePhase.PreviewReady -> BackupPreviewCard(
                        preview = phase.importResult.preview,
                        fileName = phase.selectedFileName,
                        isRestoring = false,
                        onRestoreClick = onRequestRestoreConfirmation,
                        onCancelClick = onDismissPreview
                    )
                    is BackupRestorePhase.ConfirmingRestore -> BackupPreviewCard(
                        preview = phase.importResult.preview,
                        fileName = phase.selectedFileName,
                        isRestoring = false,
                        onRestoreClick = onRequestRestoreConfirmation,
                        onCancelClick = onDismissPreview
                    )
                    is BackupRestorePhase.Restoring -> BackupPreviewCard(
                        preview = phase.importResult.preview,
                        fileName = phase.selectedFileName,
                        isRestoring = true,
                        onRestoreClick = onRequestRestoreConfirmation,
                        onCancelClick = onDismissPreview
                    )
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun BackupProgressBanner(message: String) {
    val progressCd = stringResource(R.string.backup_progress_cd)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_progress_row"),
        shape = AppShapes.Control,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.Intermediate),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
        ) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(AppSize.IconSmall)
                    .semantics { contentDescription = progressCd },
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

@Composable
private fun BackupStatusBanner(
    message: String,
    isError: Boolean,
    testTag: String,
    onDismiss: () -> Unit
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = AppShapes.Control,
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = AppSpacing.Standard,
                    end = AppSpacing.Small,
                    top = AppSpacing.Small,
                    bottom = AppSpacing.Small
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                    .testTag("${testTag}_dismiss_button")
            ) {
                Text(
                    text = stringResource(R.string.settings_action_dismiss),
                    color = contentColor
                )
            }
        }
    }
}

@Composable
private fun BackupPreviewCard(
    preview: BackupImportPreview,
    fileName: String?,
    isRestoring: Boolean,
    onRestoreClick: () -> Unit,
    onCancelClick: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val activeLocale = remember(configuration) {
        configuration.locales.get(0) ?: Locale.getDefault()
    }
    val createdAtText = remember(preview.createdAtUtc, activeLocale) {
        formatBackupTimestamp(preview.createdAtUtc, activeLocale)
    }
    val warningIcon = remember { warningTriangleIcon() }
    val showEmptyCategoriesWarning = preview.warnings.any {
        it is BackupImportWarning.EmptyCategoriesWithoutStarterMarker
    }
    val counts = preview.recordCounts

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("backup_preview_card"),
        shape = AppShapes.Control,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(AppBorder.Thin, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.Standard),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.Intermediate)
        ) {
            Text(
                text = stringResource(R.string.backup_preview_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = stringResource(R.string.backup_preview_replace_warning),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("backup_preview_replace_warning")
            )

            if (showEmptyCategoriesWarning) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_empty_categories_warning"),
                    shape = AppShapes.Control,
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AppSpacing.Intermediate),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small)
                    ) {
                        Icon(
                            imageVector = warningIcon,
                            contentDescription = null,
                            modifier = Modifier.size(AppSize.IconSmall),
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = stringResource(R.string.backup_warning_empty_categories_no_marker),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.Small)
            ) {
                if (!fileName.isNullOrBlank()) {
                    PreviewMetadataRow(
                        label = stringResource(R.string.backup_preview_file_label),
                        displayValue = ltrIsolate(fileName),
                        accessibleValue = fileName,
                        testTag = "backup_preview_file"
                    )
                }
                PreviewMetadataRow(
                    label = stringResource(R.string.backup_preview_created_at_label),
                    displayValue = createdAtText,
                    accessibleValue = createdAtText,
                    testTag = "backup_preview_created_at"
                )
                PreviewMetadataRow(
                    label = stringResource(R.string.backup_preview_format_version_label),
                    displayValue = formatBackupCount(preview.backupFormatVersion, activeLocale),
                    accessibleValue = formatBackupCount(preview.backupFormatVersion, activeLocale),
                    testTag = "backup_preview_format_version"
                )
                PreviewMetadataRow(
                    label = stringResource(R.string.backup_preview_schema_version_label),
                    displayValue = formatBackupCount(preview.databaseSchemaVersion, activeLocale),
                    accessibleValue = formatBackupCount(preview.databaseSchemaVersion, activeLocale),
                    testTag = "backup_preview_schema_version"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                PreviewMetadataRow(
                    label = stringResource(R.string.backup_preview_accounts_label),
                    displayValue = formatBackupCount(counts.accounts, activeLocale),
                    accessibleValue = formatBackupCount(counts.accounts, activeLocale),
                    testTag = "backup_preview_accounts_count"
                )
                PreviewMetadataRow(
                    label = stringResource(R.string.backup_preview_categories_label),
                    displayValue = formatBackupCount(counts.categories, activeLocale),
                    accessibleValue = formatBackupCount(counts.categories, activeLocale),
                    testTag = "backup_preview_categories_count"
                )
                PreviewMetadataRow(
                    label = stringResource(R.string.backup_preview_opening_balances_label),
                    displayValue = formatBackupCount(counts.openingBalances, activeLocale),
                    accessibleValue = formatBackupCount(counts.openingBalances, activeLocale),
                    testTag = "backup_preview_opening_balances_count"
                )
                PreviewMetadataRow(
                    label = stringResource(R.string.backup_preview_transactions_label),
                    displayValue = formatBackupCount(counts.transactions, activeLocale),
                    accessibleValue = formatBackupCount(counts.transactions, activeLocale),
                    testTag = "backup_preview_transactions_count"
                )
                PreviewMetadataRow(
                    label = stringResource(R.string.backup_preview_markers_label),
                    displayValue = formatBackupCount(counts.initializationMarkers, activeLocale),
                    accessibleValue = formatBackupCount(counts.initializationMarkers, activeLocale),
                    testTag = "backup_preview_markers_count"
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.Small, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onCancelClick,
                    enabled = !isRestoring,
                    modifier = Modifier
                        .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                        .testTag("backup_preview_cancel_button")
                ) {
                    Text(text = stringResource(R.string.backup_preview_action_cancel))
                }
                Button(
                    onClick = onRestoreClick,
                    enabled = !isRestoring,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = AppSize.MinTouchTarget)
                        .testTag("backup_preview_restore_button")
                ) {
                    Text(text = stringResource(R.string.backup_preview_action_restore))
                }
            }
        }
    }
}

@Composable
private fun PreviewMetadataRow(
    label: String,
    displayValue: String,
    accessibleValue: String,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = displayValue,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(start = AppSpacing.Small)
                .semantics { contentDescription = accessibleValue }
                .testTag(testTag)
        )
    }
}

private fun warningTriangleIcon(): ImageVector = ImageVector.Builder(
    name = "BackupWarningTriangle",
    defaultWidth = AppSize.IconSmall,
    defaultHeight = AppSize.IconSmall,
    viewportWidth = 24f,
    viewportHeight = 24f
).apply {
    path(fill = SolidColor(Color.Black)) {
        moveTo(1f, 21f)
        horizontalLineToRelative(22f)
        lineTo(12f, 2f)
        lineTo(1f, 21f)
        close()
        moveTo(13f, 18f)
        horizontalLineToRelative(-2f)
        verticalLineToRelative(-2f)
        horizontalLineToRelative(2f)
        verticalLineToRelative(2f)
        close()
        moveTo(13f, 14f)
        horizontalLineToRelative(-2f)
        verticalLineToRelative(-4f)
        horizontalLineToRelative(2f)
        verticalLineToRelative(4f)
        close()
    }
}.build()
