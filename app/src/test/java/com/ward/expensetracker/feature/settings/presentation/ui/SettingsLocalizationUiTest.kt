package com.ward.expensetracker.feature.settings.presentation.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.ward.expensetracker.core.presentation.ltrIsolate
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import com.ward.expensetracker.feature.settings.domain.model.AppPreferences
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsSaveError
import com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsUiState
import com.ward.expensetracker.ui.theme.ExpenseTrackerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsLocalizationUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Config(qualifiers = "en")
    fun englishSettings_rendersLocalizedControlsAndCleanDescriptions() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    SettingsContent(
                        uiState = SettingsUiState(
                            preferences = AppPreferences(
                                language = AppLanguage.ENGLISH,
                                themeMode = AppThemeMode.SYSTEM,
                                defaultCurrency = Currency.EGP
                            ),
                            isLoading = false,
                            hasObservedPreferences = true
                        ),
                        onBackClick = {},
                        onLanguageSelected = {},
                        onThemeModeSelected = {},
                        onDefaultCurrencySelected = {},
                        onRetryObservation = {},
                        onDismissSaveError = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Settings").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").assertIsDisplayed()
        composeRule.onNodeWithText("English").assertIsDisplayed()
        composeRule.onNodeWithText("العربية").assertIsDisplayed()
        composeRule.onNodeWithText("System").assertIsDisplayed()
        composeRule.onNodeWithText("Light").assertIsDisplayed()
        composeRule.onNodeWithText("Dark").assertIsDisplayed()

        listOf("EGP", "SAR", "USD").forEach { code ->
            composeRule.onNodeWithText(ltrIsolate(code)).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("settings_currency_${code.lowercase()}")
                .assert(
                    SemanticsMatcher("currency button contentDescription omits bidi chars") { node ->
                        val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                            .joinToString()
                        cd == code && !cd.contains('\u2066') && !cd.contains('\u2069')
                    }
                )
        }

        composeRule.onNodeWithTag("settings_about_version_value")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher("version value contentDescription omits bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.isNotEmpty() && !cd.contains('\u2066') && !cd.contains('\u2069')
                }
            )
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicSettings_rendersRtlLabelsIsolatedCurrenciesAndCleanErrorAndLoadingStates() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsContent(
                        uiState = SettingsUiState(
                            preferences = AppPreferences(
                                language = AppLanguage.ARABIC,
                                themeMode = AppThemeMode.DARK,
                                defaultCurrency = Currency.USD
                            ),
                            isLoading = false,
                            hasObservedPreferences = true,
                            saveError = SettingsSaveError.DefaultCurrencyUpdateFailed
                        ),
                        onBackClick = {},
                        onLanguageSelected = {},
                        onThemeModeSelected = {},
                        onDefaultCurrencySelected = {},
                        onRetryObservation = {},
                        onDismissSaveError = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("الإعدادات").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("رجوع").assertIsDisplayed()
        composeRule.onNodeWithText("التفضيلات").assertIsDisplayed()
        composeRule.onNodeWithText("اللغة").assertIsDisplayed()
        composeRule.onNodeWithText("النظام").assertIsDisplayed()
        composeRule.onNodeWithText("فاتح").assertIsDisplayed()
        composeRule.onNodeWithText("داكن").assertIsDisplayed()
        composeRule.onNodeWithText("تعذر حفظ الإعداد. حاول مرة أخرى.").assertIsDisplayed()

        listOf("EGP", "SAR", "USD").forEach { code ->
            composeRule.onNodeWithText(ltrIsolate(code)).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("settings_currency_${code.lowercase()}")
                .assert(
                    SemanticsMatcher("currency button contentDescription omits bidi chars") { node ->
                        val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                            .joinToString()
                        cd == code && !cd.contains('\u2066') && !cd.contains('\u2069')
                    }
                )
        }

        composeRule.onNodeWithTag("settings_about_version_value")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(
                SemanticsMatcher("version value contentDescription omits bidi chars") { node ->
                    val cd = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .joinToString()
                    cd.isNotEmpty() && !cd.contains('\u2066') && !cd.contains('\u2069')
                }
            )
    }

    @Test
    @Config(qualifiers = "ar")
    fun arabicSettings_loadingStateUsesLocalizedContentDescription() {
        composeRule.setContent {
            ExpenseTrackerTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    SettingsContent(
                        uiState = SettingsUiState(
                            isLoading = true,
                            hasObservedPreferences = false
                        ),
                        onBackClick = {},
                        onLanguageSelected = {},
                        onThemeModeSelected = {},
                        onDefaultCurrencySelected = {},
                        onRetryObservation = {},
                        onDismissSaveError = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_loading_indicator").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("جارٍ تحميل الإعدادات").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun languageSwitchOperation_displaysAnimatedOverlayAndSuppressesInlineSavingBar() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            ExpenseTrackerTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    androidx.compose.foundation.layout.Box {
                        SettingsContent(
                            uiState = SettingsUiState(
                                preferences = AppPreferences(
                                    language = AppLanguage.ENGLISH,
                                    themeMode = AppThemeMode.SYSTEM,
                                    defaultCurrency = Currency.EGP
                                ),
                                isLoading = false,
                                hasObservedPreferences = true,
                                activeOperation = com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsOperation.UPDATE_LANGUAGE
                            ),
                            onBackClick = {},
                            onLanguageSelected = {},
                            onThemeModeSelected = {},
                            onDefaultCurrencySelected = {},
                            onRetryObservation = {},
                            onDismissSaveError = {}
                        )
                        LanguageSwitchLoadingOverlay(visible = true)
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(300L)

        composeRule.onNodeWithTag("settings_saving_indicator").assertDoesNotExist()
        composeRule.onNodeWithTag("language_switch_loading_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("Changing Language...").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en")
    fun inlineSavingIndicatorRemainsActiveForBackupAndThemeUpdatesOnly() {
        composeRule.setContent {
            ExpenseTrackerTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    SettingsContent(
                        uiState = SettingsUiState(
                            preferences = AppPreferences(
                                language = AppLanguage.ENGLISH,
                                themeMode = AppThemeMode.SYSTEM,
                                defaultCurrency = Currency.EGP
                            ),
                            isLoading = false,
                            hasObservedPreferences = true,
                            activeOperation = com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsOperation.UPDATE_THEME_MODE
                        ),
                        onBackClick = {},
                        onLanguageSelected = {},
                        onThemeModeSelected = {},
                        onDefaultCurrencySelected = {},
                        onRetryObservation = {},
                        onDismissSaveError = {},
                        isExternalOperationActive = false
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_saving_indicator").assertIsDisplayed()
    }
}
