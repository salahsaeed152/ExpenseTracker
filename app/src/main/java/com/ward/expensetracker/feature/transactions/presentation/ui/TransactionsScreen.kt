package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionDetailSheet
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionOperation
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionsViewModel

@Composable
fun TransactionsScreen(
    viewModel: TransactionsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTransactionId by rememberSaveable { mutableStateOf<String?>(null) }
    var isConfirmingVoid by rememberSaveable { mutableStateOf(false) }

    val selectedTransaction = selectedTransactionId?.let { id ->
        uiState.transactions.firstOrNull { it.id == id }
    }

    // Clear selection gracefully if a filter or data update removes the currently open item.
    LaunchedEffect(selectedTransactionId, selectedTransaction, uiState.isLoading, uiState.hasObservedTransactions) {
        if (
            selectedTransactionId != null &&
            selectedTransaction == null &&
            uiState.hasObservedTransactions &&
            !uiState.isLoading
        ) {
            selectedTransactionId = null
            isConfirmingVoid = false
        }
    }

    TransactionsContent(
        uiState = uiState,
        onTypeFilterSelected = viewModel::setTypeFilter,
        onAccountFilterSelected = viewModel::setAccountFilter,
        onShowVoidedChanged = viewModel::setShowVoided,
        onClearFilters = viewModel::clearFilters,
        onRetry = viewModel::retry,
        onDismissObservationError = viewModel::clearObservationError,
        onDismissAccountsObservationError = viewModel::clearAccountsObservationError,
        onDismissCategoriesObservationError = viewModel::clearCategoriesObservationError,
        onTransactionClick = { id ->
            viewModel.clearMutationError()
            selectedTransactionId = id
            isConfirmingVoid = false
        },
        modifier = modifier
    )

    selectedTransaction?.let { item ->
        TransactionDetailSheet(
            item = item,
            isConfirmingVoid = isConfirmingVoid,
            isVoiding = uiState.activeOperation == TransactionOperation.VOID,
            mutationError = uiState.mutationError,
            onRequestVoidConfirm = {
                viewModel.clearMutationError()
                isConfirmingVoid = true
            },
            onConfirmVoid = {
                viewModel.voidTransaction(item.id) {
                    isConfirmingVoid = false
                }
            },
            onDismissVoidConfirm = {
                viewModel.clearMutationError()
                isConfirmingVoid = false
            },
            onDismissSheet = {
                viewModel.clearMutationError()
                isConfirmingVoid = false
                selectedTransactionId = null
            }
        )
    }
}
