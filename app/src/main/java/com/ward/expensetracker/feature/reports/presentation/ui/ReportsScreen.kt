package com.ward.expensetracker.feature.reports.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.feature.reports.presentation.viewmodel.ReportsViewModel

@Composable
fun ReportsScreen(
    viewModel: ReportsViewModel,
    onAddTransaction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshClockIfNeeded()
    }

    ReportsContent(
        uiState = uiState,
        onSelectPreset = viewModel::selectPreset,
        onSelectCustomRange = viewModel::selectCustomDateRange,
        onDismissCustomDatePicker = viewModel::dismissCustomDatePicker,
        onStepPrevious = viewModel::stepPreviousPeriod,
        onStepNext = viewModel::stepNextPeriod,
        onSelectCategoryTab = viewModel::selectCategoryTab,
        onRetry = viewModel::retry,
        onDismissError = viewModel::dismissError,
        onDismissBalancesWarning = viewModel::dismissBalancesWarning,
        onAddTransaction = onAddTransaction,
        modifier = modifier
    )
}
