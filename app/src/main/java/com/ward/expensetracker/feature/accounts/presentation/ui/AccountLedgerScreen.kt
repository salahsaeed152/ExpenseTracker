package com.ward.expensetracker.feature.accounts.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.feature.accounts.presentation.model.AccountLedgerEntryUiModel
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountLedgerViewModel
import com.ward.expensetracker.feature.transactions.presentation.ui.components.TransactionDetailSheet
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.TransactionOperation

@Composable
fun AccountLedgerScreen(
    viewModel: AccountLedgerViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTransactionId by rememberSaveable { mutableStateOf<String?>(null) }
    var isConfirmingVoid by rememberSaveable { mutableStateOf(false) }

    val selectedTransaction = selectedTransactionId?.let { id ->
        uiState.entries
            .filterIsInstance<AccountLedgerEntryUiModel.TransactionEntry>()
            .firstOrNull { it.item.id == id }
            ?.item
    }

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

    AccountLedgerContent(
        uiState = uiState,
        onBack = onBack,
        onTypeFilterSelected = viewModel::setTypeFilter,
        onShowVoidedChanged = viewModel::setShowVoided,
        onClearFilters = viewModel::clearFilters,
        onRetry = viewModel::retry,
        onDismissObservationError = viewModel::clearObservationError,
        onDismissAccountsObservationError = viewModel::clearAccountsObservationError,
        onDismissOpeningBalancesObservationError = viewModel::clearOpeningBalancesObservationError,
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
