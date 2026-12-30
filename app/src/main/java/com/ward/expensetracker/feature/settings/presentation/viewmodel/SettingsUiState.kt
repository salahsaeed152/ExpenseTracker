package com.ward.expensetracker.feature.settings.presentation.viewmodel

import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import com.ward.expensetracker.feature.settings.domain.model.AppPreferences
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode

data class SettingsUiState(
    val preferences: AppPreferences = AppPreferences(),
    val isLoading: Boolean = true,
    val hasObservedPreferences: Boolean = false,
    val activeOperation: SettingsOperation? = null,
    val observationError: SettingsObservationError? = null,
    val saveError: SettingsSaveError? = null
) {
    val language: AppLanguage get() = preferences.language
    val themeMode: AppThemeMode get() = preferences.themeMode
    val defaultCurrency: Currency get() = preferences.defaultCurrency
    val isLanguageSwitching: Boolean get() = activeOperation == SettingsOperation.UPDATE_LANGUAGE
}

enum class SettingsOperation {
    UPDATE_LANGUAGE,
    UPDATE_THEME_MODE,
    UPDATE_DEFAULT_CURRENCY
}

sealed interface SettingsObservationError {
    data object Unexpected : SettingsObservationError
}

sealed interface SettingsSaveError {
    data object LanguageUpdateFailed : SettingsSaveError
    data object ThemeModeUpdateFailed : SettingsSaveError
    data object DefaultCurrencyUpdateFailed : SettingsSaveError
}
