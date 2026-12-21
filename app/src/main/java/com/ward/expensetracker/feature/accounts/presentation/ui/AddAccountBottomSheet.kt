package com.ward.expensetracker.feature.accounts.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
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
import com.ward.expensetracker.domain.model.AccountType
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsMutationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsUiState

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun AddAccountBottomSheet(
    uiState: AccountsUiState,
    onCreateAccount: (String, AccountType, Currency, () -> Unit) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismiss: () -> Unit,
    onCreated: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<AccountType?>(null) }
    var selectedCurrency by remember { mutableStateOf(Currency.EGP) }
    var typeMenuExpanded by remember { mutableStateOf(false) }
    var currencyMenuExpanded by remember { mutableStateOf(false) }
    val isMutationActive = uiState.activeOperation != null
    val trimmedName = name.trim()
    val isFormValid = trimmedName.isNotEmpty() && selectedType != null
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(
            SheetValue.Hidden,
            SheetValue.Expanded
        )
    )

    fun submit() {
        if (!isFormValid || isMutationActive) return
        val accountType = selectedType ?: return
        focusManager.clearFocus()
        keyboardController?.hide()
        onCreateAccount(trimmedName, accountType, selectedCurrency, onCreated)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Add account",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Account name (required)") },
                singleLine = true,
                isError = name.isNotEmpty() && trimmedName.isEmpty(),
                supportingText = {
                    if (name.isNotEmpty() && trimmedName.isEmpty()) {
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

            SelectionMenu(
                label = "Account type (required)",
                selectedLabel = selectedType?.name ?: "Choose account type",
                expanded = typeMenuExpanded,
                onExpandedChange = { typeMenuExpanded = it },
                contentDescription = "Choose account type"
            ) {
                AccountType.entries.forEach { type ->
                    DropdownMenuItem(
                        text = { Text(type.name) },
                        onClick = {
                            selectedType = type
                            typeMenuExpanded = false
                            focusManager.moveFocus(FocusDirection.Down)
                        }
                    )
                }
            }

            SelectionMenu(
                label = "Currency",
                selectedLabel = selectedCurrency.name,
                expanded = currencyMenuExpanded,
                onExpandedChange = { currencyMenuExpanded = it },
                contentDescription = "Choose account currency"
            ) {
                Currency.entries.forEach { currency ->
                    DropdownMenuItem(
                        text = { Text(currency.name) },
                        onClick = {
                            selectedCurrency = currency
                            currencyMenuExpanded = false
                        }
                    )
                }
            }

            uiState.mutationError?.let { error ->
                MutationErrorMessage(error, onDismiss = onDismissMutationError)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isMutationActive
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { submit() },
                    enabled = isFormValid && !isMutationActive,
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text(if (isMutationActive) "Creating…" else "Create account")
                }
            }
        }
    }
}

@Composable
private fun SelectionMenu(
    label: String,
    selectedLabel: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    contentDescription: String,
    menuItems: @Composable () -> Unit
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box {
            OutlinedButton(
                onClick = { onExpandedChange(true) },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { this.contentDescription = contentDescription }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(selectedLabel)
                    Text("▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { onExpandedChange(false) }
            ) {
                menuItems()
            }
        }
    }
}

@Composable
private fun MutationErrorMessage(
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
            text = when (error) {
                AccountsMutationError.DuplicateAccount -> "This account already exists."
                AccountsMutationError.AccountNotFound -> "This account is no longer available."
                AccountsMutationError.AccountAlreadyArchived -> "This account is already archived."
                AccountsMutationError.Unexpected -> "Couldn't create the account."
            },
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(onClick = onDismiss) {
            Text("Dismiss error")
        }
    }
}
