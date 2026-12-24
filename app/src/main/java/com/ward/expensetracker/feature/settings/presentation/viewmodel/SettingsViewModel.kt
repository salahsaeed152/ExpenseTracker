package com.ward.expensetracker.feature.settings.presentation.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.settings.data.locale.AppLanguageController
import com.ward.expensetracker.feature.settings.domain.model.AppLanguage
import com.ward.expensetracker.feature.settings.domain.model.AppPreferences
import com.ward.expensetracker.feature.settings.domain.model.AppThemeMode
import com.ward.expensetracker.feature.settings.domain.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val appLanguageController: AppLanguageController
) : ViewModel() {

    private val mutationLock = Any()
    private val _uiState = MutableStateFlow(SettingsUiState(preferences = initialPreferences()))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private var observationJob: Job? = null

    init {
        startPreferencesObservation()
    }

    fun retryObservation() {
        if (_uiState.value.observationError != null || observationJob?.isActive != true) {
            startPreferencesObservation()
        }
    }

    fun selectLanguage(language: AppLanguage) {
        val accepted = synchronized(mutationLock) {
            if (_uiState.value.activeOperation != null) {
                false
            } else {
                _uiState.update {
                    it.copy(
                        activeOperation = SettingsOperation.UPDATE_LANGUAGE,
                        saveError = null
                    )
                }
                true
            }
        }
        if (!accepted) return

        try {
            val activeLanguage = appLanguageController.getActiveLanguage()
            if (activeLanguage == language) {
                return
            }
            appLanguageController.setLanguage(language)
            val updatedLanguage = appLanguageController.getActiveLanguage()
            _uiState.update { current ->
                current.copy(preferences = current.preferences.copy(language = updatedLanguage))
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            _uiState.update { it.copy(saveError = SettingsSaveError.LanguageUpdateFailed) }
        } finally {
            synchronized(mutationLock) {
                if (_uiState.value.activeOperation == SettingsOperation.UPDATE_LANGUAGE) {
                    _uiState.update { it.copy(activeOperation = null) }
                }
            }
        }
    }

    fun selectThemeMode(mode: AppThemeMode) {
        if (_uiState.value.hasObservedPreferences && _uiState.value.themeMode == mode) {
            return
        }
        runPreferenceUpdate(
            operation = SettingsOperation.UPDATE_THEME_MODE,
            failureError = SettingsSaveError.ThemeModeUpdateFailed
        ) {
            preferencesRepository.updateThemeMode(mode)
        }
    }

    fun selectDefaultCurrency(currency: Currency) {
        if (_uiState.value.hasObservedPreferences && _uiState.value.defaultCurrency == currency) {
            return
        }
        runPreferenceUpdate(
            operation = SettingsOperation.UPDATE_DEFAULT_CURRENCY,
            failureError = SettingsSaveError.DefaultCurrencyUpdateFailed
        ) {
            preferencesRepository.updateDefaultCurrency(currency)
        }
    }

    fun clearSaveError() {
        _uiState.update { it.copy(saveError = null) }
    }

    fun clearObservationError() {
        _uiState.update { it.copy(observationError = null) }
    }

    private fun initialPreferences(): AppPreferences = try {
        AppPreferences(language = appLanguageController.getActiveLanguage())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        AppPreferences()
    }

    private fun startPreferencesObservation() {
        observationJob?.cancel()
        _uiState.update { it.copy(isLoading = !it.hasObservedPreferences, observationError = null) }
        observationJob = viewModelScope.launch {
            preferencesRepository.preferences
                .catch { failure ->
                    if (failure is CancellationException) throw failure
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            observationError = SettingsObservationError.Unexpected
                        )
                    }
                }
                .collect { preferences ->
                    _uiState.update {
                        it.copy(
                            preferences = preferences,
                            isLoading = false,
                            hasObservedPreferences = true,
                            observationError = null
                        )
                    }
                }
        }
    }

    private fun runPreferenceUpdate(
        operation: SettingsOperation,
        failureError: SettingsSaveError,
        action: suspend () -> Unit
    ) {
        val accepted = synchronized(mutationLock) {
            if (_uiState.value.activeOperation != null) {
                false
            } else {
                _uiState.update {
                    it.copy(
                        activeOperation = operation,
                        saveError = null
                    )
                }
                true
            }
        }
        if (!accepted) return

        val updateJob = viewModelScope.launch {
            try {
                action()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update { it.copy(saveError = failureError) }
            }
        }
        updateJob.invokeOnCompletion {
            synchronized(mutationLock) {
                if (_uiState.value.activeOperation == operation) {
                    _uiState.update { it.copy(activeOperation = null) }
                }
            }
        }
    }
}
