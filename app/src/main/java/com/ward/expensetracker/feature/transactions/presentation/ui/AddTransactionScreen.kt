package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionViewModel

@Composable
fun AddTransactionScreen(
    viewModel: AddTransactionViewModel,
    onBack: () -> Unit,
    onSuccess: () -> Unit = {},
    onAddAccount: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var accountPickerTarget by rememberSaveable { mutableStateOf<AccountPickerTarget?>(null) }

    AddTransactionContent(
        uiState = uiState,
        accountPickerTarget = accountPickerTarget,
        onBack = onBack,
        onTypeSelected = viewModel::selectType,
        onAccountPickerRequested = { target -> accountPickerTarget = target },
        onAccountPickerDismissed = { accountPickerTarget = null },
        onAccountSelected = { target, id ->
            when (target) {
                AccountPickerTarget.SOURCE -> viewModel.selectSourceAccount(id)
                AccountPickerTarget.DESTINATION -> viewModel.selectDestinationAccount(id)
            }
            accountPickerTarget = null
        },
        onAddAccount = onAddAccount,
        onCategorySelected = viewModel::selectCategory,
        onAmountChanged = viewModel::updateAmount,
        onReceivedAmountChanged = viewModel::updateReceivedAmount,
        onReportingRateChanged = viewModel::updateReportingRate,
        onTransferRateChanged = viewModel::updateTransferRate,
        onNoteChanged = viewModel::updateNote,
        onRetryAccounts = viewModel::retryAccountsObservation,
        onRetryCategories = viewModel::retryCategoriesObservation,
        onClearValidationError = viewModel::clearValidationError,
        onClearSubmissionError = viewModel::clearSubmissionError,
        onSubmit = { viewModel.submit(onSuccess) }
    )
}
