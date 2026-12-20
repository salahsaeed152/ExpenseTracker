package com.ward.expensetracker.feature.home.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.feature.home.presentation.viewmodel.HomeViewModel

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onAddTransaction: () -> Unit,
    onOpenAccounts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    HomeContent(
        uiState = uiState,
        onAddTransaction = onAddTransaction,
        onOpenAccounts = onOpenAccounts,
        onRetry = viewModel::retry,
        onDismissError = viewModel::dismissError,
        onDismissCategoryWarning = viewModel::dismissCategoryWarning,
        modifier = modifier
    )
}
