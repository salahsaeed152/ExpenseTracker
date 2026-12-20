package com.ward.expensetracker.feature.accounts.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsMutationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsUiState

@Composable
fun RenameAccountDialog(
    account: AccountUiModel,
    uiState: AccountsUiState,
    onUpdateName: (String, String, () -> Unit) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismiss: () -> Unit,
    onUpdated: () -> Unit
) {
    var name by remember(account.id, account.name) { mutableStateOf(account.name) }
    val trimmedName = name.trim()
    val isNameValid = trimmedName.isNotEmpty()
    val isMutationActive = uiState.activeOperation != null
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    fun submit() {
        if (!isNameValid || isMutationActive) return
        focusManager.clearFocus()
        keyboardController?.hide()
        onUpdateName(account.id, trimmedName, onUpdated)
    }

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text("Rename account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Account name") },
                    singleLine = true,
                    isError = name.isNotEmpty() && !isNameValid,
                    supportingText = {
                        if (name.isNotEmpty() && !isNameValid) {
                            Text("Enter an account name.")
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
                uiState.mutationError?.let { error ->
                    MutationErrorText(error, onDismissMutationError)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { submit() },
                enabled = isNameValid && !isMutationActive,
                modifier = Modifier.semantics {
                    contentDescription = "Save name for ${account.name}"
                }
            ) {
                Text(if (isMutationActive) "Saving…" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isMutationActive) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun ArchiveAccountDialog(
    account: AccountUiModel,
    uiState: AccountsUiState,
    onArchive: (String, () -> Unit) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismiss: () -> Unit,
    onArchived: () -> Unit
) {
    val isMutationActive = uiState.activeOperation != null

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text("Archive account?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${account.name} will be removed from your active accounts.")
                uiState.mutationError?.let { error ->
                    MutationErrorText(error, onDismissMutationError)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onArchive(account.id, onArchived) },
                enabled = !isMutationActive,
                modifier = Modifier.semantics {
                    contentDescription = "Confirm archive for ${account.name}"
                }
            ) {
                Text(if (isMutationActive) "Archiving…" else "Archive")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isMutationActive) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun MutationErrorText(
    error: AccountsMutationError,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = error.message(),
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.padding(start = 4.dp)
        ) {
            Text("Dismiss")
        }
    }
}

private fun AccountsMutationError.message(): String = when (this) {
    AccountsMutationError.DuplicateAccount -> "This account already exists."
    AccountsMutationError.AccountNotFound -> "This account is no longer available."
    AccountsMutationError.AccountAlreadyArchived -> "This account is already archived."
    AccountsMutationError.Unexpected -> "Couldn't complete the account action."
}
