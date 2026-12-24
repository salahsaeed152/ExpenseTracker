package com.ward.expensetracker.feature.settings.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.feature.settings.presentation.viewmodel.SettingsViewModel

@Composable
fun SettingsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SettingsContent(
        uiState = uiState,
        onBackClick = onBackClick,
        onLanguageSelected = viewModel::selectLanguage,
        onThemeModeSelected = viewModel::selectThemeMode,
        onDefaultCurrencySelected = viewModel::selectDefaultCurrency,
        onRetryObservation = viewModel::retryObservation,
        onDismissSaveError = viewModel::clearSaveError,
        modifier = modifier
    )
}
