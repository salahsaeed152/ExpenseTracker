package com.ward.expensetracker.feature.accounts.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.components.AccountRow
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsMutationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsObservationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsUiState

import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.platform.testTag
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsFilter

@Composable
fun AccountsContent(
    uiState: AccountsUiState,
    onBack: () -> Unit,
    onFilterChanged: (AccountsFilter) -> Unit = {},
    onAddAccount: () -> Unit,
    onAccountSelected: (String) -> Unit,
    onAccountActions: (String) -> Unit,
    onSetOpeningBalance: (AccountUiModel) -> Unit,
    onRenameAccount: (AccountUiModel) -> Unit,
    onArchiveAccount: (AccountUiModel) -> Unit,
    onRestoreAccount: (AccountUiModel) -> Unit = {},
    onRetryObservation: () -> Unit,
    onDismissMutationError: () -> Unit,
    onDismissObservationError: () -> Unit,
    onDismissBalancesObservationError: () -> Unit,
    onDismissOpeningBalancesObservationError: () -> Unit,
    showBackButton: Boolean = true
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            AccountsHeader(onBack = onBack, showBackButton = showBackButton)
            if (uiState.hasObservedAccounts) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("accounts_filter_row")
                ) {
                    SegmentedButton(
                        selected = uiState.filter == AccountsFilter.ACTIVE,
                        onClick = { onFilterChanged(AccountsFilter.ACTIVE) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("accounts_filter_active"),
                        label = { Text(stringResource(R.string.accounts_filter_active)) }
                    )
                    SegmentedButton(
                        selected = uiState.filter == AccountsFilter.ARCHIVED,
                        onClick = { onFilterChanged(AccountsFilter.ARCHIVED) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("accounts_filter_archived"),
                        label = { Text(stringResource(R.string.accounts_filter_archived)) }
                    )
                }
            }
            uiState.mutationError?.let {
                MutationErrorBanner(it, onDismiss = onDismissMutationError)
            }

            when {
                uiState.isLoading && !uiState.hasObservedAccounts ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        InitialLoadingState()
                    }

                uiState.observationError != null && uiState.accounts.isEmpty() ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        InitialObservationErrorState(
                            error = uiState.observationError,
                            onRetry = onRetryObservation,
                            onDismiss = onDismissObservationError
                        )
                    }

                !uiState.hasObservedAccounts ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        ObservationUnavailableState()
                    }

                uiState.accounts.isEmpty() ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        if (uiState.filter == AccountsFilter.ARCHIVED) {
                            EmptyArchivedAccountsState()
                        } else {
                            EmptyAccountsState(onAddAccount = onAddAccount)
                        }
                    }

                else ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        AccountsListState(
                            accounts = uiState.accounts,
                            filter = uiState.filter,
                            isLoading = uiState.isLoading,
                            canSetOpeningBalance = uiState.hasObservedOpeningBalances &&
                                uiState.openingBalancesObservationError == null,
                            observationError = uiState.observationError,
                            balancesObservationError = uiState.balancesObservationError,
                            openingBalancesObservationError =
                                uiState.openingBalancesObservationError,
                            onAddAccount = onAddAccount,
                            onAccountSelected = onAccountSelected,
                            onAccountActions = onAccountActions,
                            onSetOpeningBalance = onSetOpeningBalance,
                            onRenameAccount = onRenameAccount,
                            onArchiveAccount = onArchiveAccount,
                            onRestoreAccount = onRestoreAccount,
                            onRetryObservation = onRetryObservation,
                            onDismissObservationError = onDismissObservationError,
                            onDismissBalancesObservationError = onDismissBalancesObservationError,
                            onDismissOpeningBalancesObservationError =
                                onDismissOpeningBalancesObservationError
                        )
                    }
            }
        }
    }
}

@Composable
private fun AccountsHeader(
    onBack: () -> Unit,
    showBackButton: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = if (showBackButton) 12.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showBackButton) {
            TextButton(onClick = onBack) {
                Text(stringResource(R.string.account_ledger_action_back))
            }
        }
        Text(
            text = stringResource(R.string.nav_accounts),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun InitialLoadingState() {
    val loadingCd = stringResource(R.string.accounts_loading_cd)
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.semantics { contentDescription = loadingCd },
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun InitialObservationErrorState(
    error: AccountsObservationError,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(error.messageRes()),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.accounts_action_retry))
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.accounts_action_dismiss))
            }
        }
    }
}

@Composable
private fun ObservationUnavailableState() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.accounts_data_unavailable),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyAccountsState(onAddAccount: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.accounts_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.accounts_empty_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAddAccount) {
            Text(stringResource(R.string.accounts_action_add))
        }
    }
}

@Composable
private fun EmptyArchivedAccountsState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.accounts_empty_archived),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AccountsListState(
    accounts: List<AccountUiModel>,
    filter: AccountsFilter,
    isLoading: Boolean,
    canSetOpeningBalance: Boolean,
    observationError: AccountsObservationError?,
    balancesObservationError: AccountsObservationError?,
    openingBalancesObservationError: AccountsObservationError?,
    onAddAccount: () -> Unit,
    onAccountSelected: (String) -> Unit,
    onAccountActions: (String) -> Unit,
    onSetOpeningBalance: (AccountUiModel) -> Unit,
    onRenameAccount: (AccountUiModel) -> Unit,
    onArchiveAccount: (AccountUiModel) -> Unit,
    onRestoreAccount: (AccountUiModel) -> Unit,
    onRetryObservation: () -> Unit,
    onDismissObservationError: () -> Unit,
    onDismissBalancesObservationError: () -> Unit,
    onDismissOpeningBalancesObservationError: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (isLoading) {
            val loadingCd = stringResource(R.string.accounts_loading_cd)
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = loadingCd },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }

        observationError?.let {
            ObservationErrorBanner(
                message = stringResource(it.messageRes()),
                onRetry = onRetryObservation,
                onDismiss = onDismissObservationError
            )
        }

        balancesObservationError?.let {
            ObservationErrorBanner(
                message = stringResource(R.string.accounts_error_balances),
                onRetry = onRetryObservation,
                onDismiss = onDismissBalancesObservationError
            )
        }

        openingBalancesObservationError?.let {
            ObservationErrorBanner(
                message = stringResource(R.string.accounts_error_opening_balances),
                onRetry = onRetryObservation,
                onDismiss = onDismissOpeningBalancesObservationError
            )
        }

        if (filter == AccountsFilter.ACTIVE) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onAddAccount,
                    modifier = Modifier.testTag("accounts_add_button")
                ) {
                    Text(stringResource(R.string.accounts_action_add))
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(accounts, key = AccountUiModel::id) { account ->
                AccountRow(
                    account = account,
                    canSetOpeningBalance = canSetOpeningBalance,
                    onAccountSelected = onAccountSelected,
                    onAccountActions = onAccountActions,
                    onSetOpeningBalance = onSetOpeningBalance,
                    onRename = onRenameAccount,
                    onArchive = onArchiveAccount,
                    onRestore = onRestoreAccount
                )
            }
        }
    }
}

@Composable
private fun ObservationErrorBanner(
    message: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    StatusBanner(
        message = message,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        onRetry = onRetry,
        onDismiss = onDismiss
    )
}

@Composable
private fun MutationErrorBanner(
    error: AccountsMutationError,
    onDismiss: () -> Unit
) {
    StatusBanner(
        message = stringResource(error.messageRes()),
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        onRetry = null,
        onDismiss = onDismiss
    )
}

@Composable
private fun StatusBanner(
    message: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
    onRetry: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor
            )
            onRetry?.let { retryAction ->
                TextButton(onClick = retryAction) {
                    Text(stringResource(R.string.accounts_action_retry))
                }
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.accounts_action_dismiss))
            }
        }
    }
}

