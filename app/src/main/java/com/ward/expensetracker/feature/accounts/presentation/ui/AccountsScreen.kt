package com.ward.expensetracker.feature.accounts.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsViewModel

@Composable
fun AccountsScreen(
    viewModel: AccountsViewModel,
    onBack: () -> Unit,
    onAccountSelected: (String) -> Unit,
    onAccountActions: (String) -> Unit,
    showBackButton: Boolean = true
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var isAddAccountSheetVisible by remember { mutableStateOf(false) }
    var addAccountInitialCurrency by remember { mutableStateOf<Currency?>(null) }
    var accountForOpeningBalance by remember { mutableStateOf<AccountUiModel?>(null) }
    var accountToRename by remember { mutableStateOf<AccountUiModel?>(null) }
    var accountToArchive by remember { mutableStateOf<AccountUiModel?>(null) }
    var accountToRestore by remember { mutableStateOf<AccountUiModel?>(null) }

    AccountsContent(
        uiState = uiState,
        onBack = onBack,
        showBackButton = showBackButton,
        onFilterChanged = viewModel::setFilter,
        onAddAccount = {
            viewModel.clearMutationError()
            addAccountInitialCurrency = uiState.defaultCurrency
            isAddAccountSheetVisible = true
        },
        onAccountSelected = onAccountSelected,
        onAccountActions = onAccountActions,
        onSetOpeningBalance = {
            viewModel.clearOpeningBalanceMutationError()
            accountForOpeningBalance = it
        },
        onRenameAccount = {
            viewModel.clearMutationError()
            accountToRename = it
        },
        onArchiveAccount = {
            viewModel.clearMutationError()
            accountToArchive = it
        },
        onRestoreAccount = {
            viewModel.clearMutationError()
            accountToRestore = it
        },
        onRetryObservation = viewModel::retry,
        onDismissMutationError = viewModel::clearMutationError,
        onDismissObservationError = viewModel::clearObservationError,
        onDismissBalancesObservationError = viewModel::clearBalancesObservationError,
        onDismissOpeningBalancesObservationError = viewModel::clearOpeningBalancesObservationError
    )

    if (isAddAccountSheetVisible) {
        AddAccountBottomSheet(
            uiState = uiState,
            initialCurrency = addAccountInitialCurrency ?: uiState.defaultCurrency,
            onCreateAccount = { name, type, currency, onSuccess ->
                viewModel.createAccount(name, type, currency, onSuccess)
            },
            onDismissMutationError = viewModel::clearMutationError,
            onDismiss = {
                viewModel.clearMutationError()
                isAddAccountSheetVisible = false
                addAccountInitialCurrency = null
            },
            onCreated = {
                isAddAccountSheetVisible = false
                addAccountInitialCurrency = null
            }
        )
    }

    accountForOpeningBalance?.let { account ->
        SetOpeningBalanceDialog(
            account = account,
            uiState = uiState,
            onCreateOpeningBalance = { accountId, amountText, onSuccess ->
                viewModel.createOpeningBalance(accountId, amountText, onSuccess)
            },
            onDismissMutationError = viewModel::clearOpeningBalanceMutationError,
            onDismiss = {
                viewModel.clearOpeningBalanceMutationError()
                accountForOpeningBalance = null
            },
            onCreated = { accountForOpeningBalance = null }
        )
    }

    accountToRename?.let { account ->
        RenameAccountDialog(
            account = account,
            uiState = uiState,
            onUpdateName = { id, name, onSuccess ->
                viewModel.updateAccountName(id, name, onSuccess)
            },
            onDismissMutationError = viewModel::clearMutationError,
            onDismiss = {
                viewModel.clearMutationError()
                accountToRename = null
            },
            onUpdated = { accountToRename = null }
        )
    }

    accountToArchive?.let { account ->
        ArchiveAccountDialog(
            account = account,
            uiState = uiState,
            onArchive = { id, onSuccess -> viewModel.archiveAccount(id, onSuccess) },
            onDismissMutationError = viewModel::clearMutationError,
            onDismiss = {
                viewModel.clearMutationError()
                accountToArchive = null
            },
            onArchived = { accountToArchive = null }
        )
    }

    accountToRestore?.let { account ->
        RestoreAccountDialog(
            account = account,
            uiState = uiState,
            onRestore = { id, onSuccess -> viewModel.unarchiveAccount(id, onSuccess) },
            onDismissMutationError = viewModel::clearMutationError,
            onDismiss = {
                viewModel.clearMutationError()
                accountToRestore = null
            },
            onRestored = { accountToRestore = null }
        )
    }
}
