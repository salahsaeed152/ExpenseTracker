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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.localizedNameWithCode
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
    onCreated: () -> Unit,
    initialCurrency: Currency = Currency.EGP
) {
    var name by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf<AccountType?>(null) }
    var selectedCurrency by remember { mutableStateOf(initialCurrency) }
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
                text = stringResource(R.string.accounts_action_add),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.accounts_field_name_required_label)) },
                singleLine = true,
                isError = name.isNotEmpty() && trimmedName.isEmpty(),
                supportingText = {
                    if (name.isNotEmpty() && trimmedName.isEmpty()) {
                        Text(stringResource(R.string.accounts_field_name_empty_error))
                    }
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { submit() })
            )

            val typePlaceholder = stringResource(R.string.accounts_field_type_placeholder)
            SelectionMenu(
                label = stringResource(R.string.accounts_field_type_required_label),
                selectedLabel = selectedType?.let { stringResource(it.labelRes()) } ?: typePlaceholder,
                expanded = typeMenuExpanded,
                onExpandedChange = { typeMenuExpanded = it },
                contentDescription = typePlaceholder
            ) {
                AccountType.entries.forEach { type ->
                    DropdownMenuItem(
                        text = { Text(stringResource(type.labelRes())) },
                        onClick = {
                            selectedType = type
                            typeMenuExpanded = false
                            focusManager.moveFocus(FocusDirection.Down)
                        }
                    )
                }
            }

            SelectionMenu(
                label = stringResource(R.string.accounts_field_currency_label),
                selectedLabel = selectedCurrency.localizedNameWithCode(),
                expanded = currencyMenuExpanded,
                onExpandedChange = { currencyMenuExpanded = it },
                contentDescription = stringResource(R.string.accounts_field_currency_cd)
            ) {
                Currency.entries.forEach { currency ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = currency.localizedNameWithCode(),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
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
                    Text(stringResource(R.string.accounts_action_cancel))
                }
                Button(
                    onClick = { submit() },
                    enabled = isFormValid && !isMutationActive,
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text(
                        stringResource(
                            if (isMutationActive) {
                                R.string.accounts_action_creating
                            } else {
                                R.string.accounts_action_create
                            }
                        )
                    )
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
                    Text(
                        text = selectedLabel,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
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
            text = stringResource(
                error.messageRes(unexpectedRes = R.string.accounts_error_create_unexpected)
            ),
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.accounts_action_dismiss_error))
        }
    }
}
