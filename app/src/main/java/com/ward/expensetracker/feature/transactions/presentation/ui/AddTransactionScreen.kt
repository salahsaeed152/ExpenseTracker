package com.ward.expensetracker.feature.transactions.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
    val lifecycleOwner = LocalLifecycleOwner.current
    var accountPickerTarget by rememberSaveable { mutableStateOf<AccountPickerTarget?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.syncDefaultDateTime()
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.syncDefaultDateTime()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
        onOccurredDateSelected = viewModel::selectOccurredDate,
        onOccurredTimeSelected = viewModel::selectOccurredTime,
        onTransferFeeAmountChanged = viewModel::updateTransferFeeAmount,
        onTransferFeeCategorySelected = viewModel::selectTransferFeeCategory,
        onTransferFeeReportingRateChanged = viewModel::updateTransferFeeReportingRate,
        onCopyTransferRateToFeeReportingRate = viewModel::copyTransferRateToFeeReportingRate,
        onNoteChanged = viewModel::updateNote,
        onRetryAccounts = viewModel::retryAccountsObservation,
        onRetryCategories = viewModel::retryCategoriesObservation,
        onClearValidationError = viewModel::clearValidationError,
        onClearSubmissionError = viewModel::clearSubmissionError,
        onRefreshDefaultDateTime = viewModel::syncDefaultDateTime,
        onSubmit = { viewModel.submit(onSuccess) }
    )
}
