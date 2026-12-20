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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.ui.components.AccountRow
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsMutationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsObservationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsUiState

@Composable
fun AccountsContent(
    uiState: AccountsUiState,
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
    onAccountSelected: (String) -> Unit,
    onAccountActions: (String) -> Unit,
    onRenameAccount: (AccountUiModel) -> Unit,
    onArchiveAccount: (AccountUiModel) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismissObservationError: () -> Unit,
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
                        EmptyAccountsState(onAddAccount = onAddAccount)
                    }

                else ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        AccountsListState(
                            accounts = uiState.accounts,
                            isLoading = uiState.isLoading,
                            observationError = uiState.observationError,
                            onAddAccount = onAddAccount,
                            onAccountSelected = onAccountSelected,
                            onAccountActions = onAccountActions,
                            onRenameAccount = onRenameAccount,
                            onArchiveAccount = onArchiveAccount,
                            onDismissObservationError = onDismissObservationError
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
                Text("Back")
            }
        }
        Text(
            text = "Accounts",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun InitialLoadingState() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.semantics { contentDescription = "Loading accounts" },
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun InitialObservationErrorState(
    error: AccountsObservationError,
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
            text = observationErrorMessage(error),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onDismiss) {
            Text("Dismiss")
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
            text = "Account data is unavailable.",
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
            text = "No accounts yet",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Add an account to keep your money organized.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAddAccount) {
            Text("Add account")
        }
    }
}

@Composable
private fun AccountsListState(
    accounts: List<AccountUiModel>,
    isLoading: Boolean,
    observationError: AccountsObservationError?,
    onAddAccount: () -> Unit,
    onAccountSelected: (String) -> Unit,
    onAccountActions: (String) -> Unit,
    onRenameAccount: (AccountUiModel) -> Unit,
    onArchiveAccount: (AccountUiModel) -> Unit,
    onDismissObservationError: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Loading accounts" },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }

        observationError?.let {
            ObservationErrorBanner(it, onDismiss = onDismissObservationError)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onAddAccount) {
                Text("Add account")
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
                    onAccountSelected = onAccountSelected,
                    onAccountActions = onAccountActions,
                    onRename = onRenameAccount,
                    onArchive = onArchiveAccount
                )
            }
        }
    }
}

@Composable
private fun ObservationErrorBanner(
    error: AccountsObservationError,
    onDismiss: () -> Unit
) {
    StatusBanner(
        message = observationErrorMessage(error),
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        onDismiss = onDismiss
    )
}

@Composable
private fun MutationErrorBanner(
    error: AccountsMutationError,
    onDismiss: () -> Unit
) {
    StatusBanner(
        message = mutationErrorMessage(error),
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        onDismiss = onDismiss
    )
}

@Composable
private fun StatusBanner(
    message: String,
    containerColor: androidx.compose.ui.graphics.Color,
    contentColor: androidx.compose.ui.graphics.Color,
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
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
            }
        }
    }
}

private fun observationErrorMessage(error: AccountsObservationError): String = when (error) {
    AccountsObservationError.Unexpected -> "Couldn't load accounts."
}

private fun mutationErrorMessage(error: AccountsMutationError): String = when (error) {
    AccountsMutationError.DuplicateAccount -> "This account already exists."
    AccountsMutationError.AccountNotFound -> "This account is no longer available."
    AccountsMutationError.AccountAlreadyArchived -> "This account is already archived."
    AccountsMutationError.Unexpected -> "Couldn't complete the account action."
}
