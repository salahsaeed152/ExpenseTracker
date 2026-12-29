package com.ward.expensetracker.feature.backup.presentation.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.ward.expensetracker.feature.backup.domain.model.BackupDataSnapshot
import com.ward.expensetracker.feature.backup.domain.model.BackupEnvelope
import com.ward.expensetracker.feature.backup.domain.model.BackupFormatConstants
import com.ward.expensetracker.feature.backup.domain.model.BackupImportPreview
import com.ward.expensetracker.feature.backup.domain.model.BackupImportResult
import com.ward.expensetracker.feature.backup.domain.model.BackupImportWarning
import com.ward.expensetracker.feature.backup.domain.model.BackupRecordCounts
import com.ward.expensetracker.feature.backup.domain.model.BackupRestoreError
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupRestorePhase
import com.ward.expensetracker.feature.backup.presentation.viewmodel.BackupRestoreUiState
import com.ward.expensetracker.feature.settings.presentation.ui.SettingsContent
import com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsUiState
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsBackupUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "en")
    fun englishBackupSectionAndPreviewWithEmptyCategoriesWarningRenderCorrectly() {
        val ready = sampleReady(
            warnings = listOf(BackupImportWarning.EmptyCategoriesWithoutStarterMarker)
        )
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    SettingsContent(
                        uiState = SettingsUiState(isLoading = false, hasObservedPreferences = true),
                        onBackClick = {},
                        onLanguageSelected = {},
                        onThemeModeSelected = {},
                        onDefaultCurrencySelected = {},
                        onRetryObservation = {},
                        onDismissSaveError = {},
                        backupSection = { enabled ->
                            SettingsBackupSection(
                                uiState = BackupRestoreUiState(
                                    phase = BackupRestorePhase.PreviewReady(
                                        importResult = ready,
                                        selectedFileName = "ExpenseTracker_Backup_2026-12-29.json"
                                    )
                                ),
                                controlsEnabled = enabled,
                                onExportClick = {},
                                onImportClick = {},
                                onRequestRestoreConfirmation = {},
                                onDismissPreview = {},
                                onDismissStatus = {}
                            )
                        }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Backup & Restore").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("backup_export_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("backup_import_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("backup_preview_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Restoring this backup will replace all current app data.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("backup_empty_categories_warning").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("backup_preview_file")
            .performScrollTo()
            .assert(contentDescriptionOmitsBidi("ExpenseTracker_Backup_2026-12-29.json"))
        composeRule.onNodeWithTag("backup_preview_accounts_count")
            .performScrollTo()
            .assert(contentDescriptionOmitsBidi("2"))
        composeRule.onNodeWithTag("backup_preview_transactions_count")
            .performScrollTo()
            .assert(contentDescriptionOmitsBidi("12"))
    }

    @Test
    @Config(qualifiers = "en")
    fun restoreConfirmationCancelDoesNotInvokeConfirmAndRestoringDisablesButtons() {
        var confirmCalls = 0
        var dismissCalls = 0
        val ready = sampleReady(warnings = emptyList())

        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    BackupRestoreConfirmDialog(
                        preview = ready.preview,
                        fileName = "backup.json",
                        isRestoring = false,
                        onConfirm = { confirmCalls++ },
                        onDismiss = { dismissCalls++ }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("backup_restore_confirm_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Replace all app data?").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_restore_confirm_cancel_button").performClick()
        assertEquals(0, confirmCalls)
        assertEquals(1, dismissCalls)
    }

    @Test
    @Config(qualifiers = "en")
    fun restoreButtonsAreDisabledWhileRestoring() {
        val ready = sampleReady(warnings = emptyList())
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    SettingsBackupSection(
                        uiState = BackupRestoreUiState(
                            phase = BackupRestorePhase.Restoring(
                                importResult = ready,
                                selectedFileName = "backup.json"
                            )
                        ),
                        controlsEnabled = false,
                        onExportClick = {},
                        onImportClick = {},
                        onRequestRestoreConfirmation = {},
                        onDismissPreview = {},
                        onDismissStatus = {}
                    )
                    BackupRestoreConfirmDialog(
                        preview = ready.preview,
                        fileName = "backup.json",
                        isRestoring = true,
                        onConfirm = {},
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("backup_restore_confirm_action_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("backup_restore_confirm_cancel_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("backup_preview_restore_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("backup_export_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("backup_import_button").assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicBackupSectionRendersRtlLabelsLocalizedDigitsWarningAndErrors() {
        val ready = sampleReady(
            warnings = listOf(BackupImportWarning.EmptyCategoriesWithoutStarterMarker)
        )
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsBackupSection(
                        uiState = BackupRestoreUiState(
                            phase = BackupRestorePhase.PreviewReady(
                                importResult = ready,
                                selectedFileName = "ExpenseTracker_Backup_2026-12-29.json"
                            )
                        ),
                        controlsEnabled = true,
                        onExportClick = {},
                        onImportClick = {},
                        onRequestRestoreConfirmation = {},
                        onDismissPreview = {},
                        onDismissStatus = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("النسخ الاحتياطي والاستعادة").assertIsDisplayed()
        composeRule.onNodeWithText("تصدير نسخة احتياطية").assertIsDisplayed()
        composeRule.onNodeWithText("استيراد نسخة احتياطية").assertIsDisplayed()
        composeRule.onNodeWithText("معاينة النسخة الاحتياطية").assertIsDisplayed()
        composeRule.onNodeWithText("ستؤدي استعادة هذه النسخة الاحتياطية إلى استبدال جميع البيانات الحالية للتطبيق.")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("backup_empty_categories_warning").assertIsDisplayed()
        composeRule.onNodeWithTag("backup_preview_file")
            .assert(contentDescriptionOmitsBidi("ExpenseTracker_Backup_2026-12-29.json"))

        val expectedArabicTransactions = formatBackupCount(12, Locale.forLanguageTag("ar"))
        composeRule.onNodeWithTag("backup_preview_transactions_count")
            .assert(contentDescriptionOmitsBidi(expectedArabicTransactions))
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicRestoreFailureBannerRendersLocalizedNoDataChangedMessage() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsBackupSection(
                        uiState = BackupRestoreUiState(
                            phase = BackupRestorePhase.RestoreFailure(BackupRestoreError.IntegrityCheckFailed)
                        ),
                        controlsEnabled = true,
                        onExportClick = {},
                        onImportClick = {},
                        onRequestRestoreConfirmation = {},
                        onDismissPreview = {},
                        onDismissStatus = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("backup_restore_error_banner").assertIsDisplayed()
        composeRule.onNodeWithText("فشلت الاستعادة أثناء التحقق من سلامة البيانات. لم تتغير بياناتك الحالية.")
            .assertIsDisplayed()
    }

    private fun contentDescriptionOmitsBidi(expected: String): SemanticsMatcher =
        SemanticsMatcher("contentDescription equals '$expected' without bidi isolate chars") { node ->
            val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                .joinToString()
            cd == expected && !cd.contains('\u2066') && !cd.contains('\u2069')
        }

    private fun sampleReady(warnings: List<BackupImportWarning>): BackupImportResult.Ready {
        val envelope = BackupEnvelope(
            applicationId = BackupFormatConstants.APPLICATION_ID,
            backupFormatVersion = 1,
            minCompatibleBackupVersion = 1,
            databaseSchemaVersion = 5,
            createdAtUtc = 1_798_556_789_000L,
            data = BackupDataSnapshot(
                accounts = emptyList(),
                categories = emptyList(),
                openingBalances = emptyList(),
                transactions = emptyList(),
                initializationMarkers = emptyList()
            )
        )
        return BackupImportResult.Ready(
            BackupImportPreview(
                applicationId = envelope.applicationId,
                backupFormatVersion = envelope.backupFormatVersion,
                minCompatibleBackupVersion = envelope.minCompatibleBackupVersion,
                databaseSchemaVersion = envelope.databaseSchemaVersion,
                createdAtUtc = envelope.createdAtUtc,
                recordCounts = BackupRecordCounts(
                    accounts = 2,
                    categories = 0,
                    openingBalances = 2,
                    transactions = 12,
                    initializationMarkers = 0
                ),
                warnings = warnings,
                envelope = envelope
            )
        )
    }
}
