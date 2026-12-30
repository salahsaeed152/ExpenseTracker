package com.ward.expensetracker.feature.accounts.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.localizedNameWithCode
import com.ward.expensetracker.domain.model.Currency
import com.ward.expensetracker.feature.accounts.presentation.model.AccountUiModel
import com.ward.expensetracker.feature.accounts.presentation.model.OpeningBalanceAmountError
import com.ward.expensetracker.feature.accounts.presentation.model.OpeningBalanceAmountResult
import com.ward.expensetracker.feature.accounts.presentation.model.OpeningBalanceFormMapper
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountOperation
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsMutationError
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.AccountsUiState
import com.ward.expensetracker.feature.accounts.presentation.viewmodel.OpeningBalanceMutationError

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

    val saveNameCd = stringResource(R.string.accounts_dialog_rename_save_cd, account.name)

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text(stringResource(R.string.accounts_dialog_rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.accounts_field_name_label)) },
                    singleLine = true,
                    isError = name.isNotEmpty() && !isNameValid,
                    supportingText = {
                        if (name.isNotEmpty() && !isNameValid) {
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
                    contentDescription = saveNameCd
                }
            ) {
                Text(
                    stringResource(
                        if (isMutationActive) {
                            R.string.accounts_action_saving
                        } else {
                            R.string.accounts_action_save
                        }
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isMutationActive) {
                Text(stringResource(R.string.accounts_action_cancel))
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

    val confirmArchiveCd = stringResource(R.string.accounts_dialog_archive_confirm_cd, account.name)

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text(stringResource(R.string.accounts_dialog_archive_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.accounts_dialog_archive_message, account.name))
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
                    contentDescription = confirmArchiveCd
                }
            ) {
                Text(
                    stringResource(
                        if (isMutationActive) {
                            R.string.accounts_action_archiving
                        } else {
                            R.string.accounts_action_archive
                        }
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isMutationActive) {
                Text(stringResource(R.string.accounts_action_cancel))
            }
        }
    )
}

@Composable
fun RestoreAccountDialog(
    account: AccountUiModel,
    uiState: AccountsUiState,
    onRestore: (String, () -> Unit) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismiss: () -> Unit,
    onRestored: () -> Unit
) {
    val isMutationActive = uiState.activeOperation != null
    val message = stringResource(R.string.accounts_dialog_restore_message, account.name)

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text(stringResource(R.string.accounts_dialog_restore_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(message)
                uiState.mutationError?.let { error ->
                    MutationErrorText(error, onDismissMutationError)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onRestore(account.id, onRestored) },
                enabled = !isMutationActive,
                modifier = Modifier.testTag("account_restore_confirm_button")
            ) {
                Text(
                    stringResource(
                        if (isMutationActive) R.string.accounts_action_saving
                        else R.string.accounts_action_restore
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isMutationActive) {
                Text(stringResource(R.string.accounts_action_cancel))
            }
        }
    )
}

@Composable
fun SetOpeningBalanceDialog(
    account: AccountUiModel,
    uiState: AccountsUiState,
    onCreateOpeningBalance: (String, String, () -> Unit) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismiss: () -> Unit,
    onCreated: () -> Unit
) {
    var amountText by remember(account.id) { mutableStateOf("") }
    var validationError by remember(account.id) { mutableStateOf<OpeningBalanceAmountError?>(null) }
    val accountCurrency = remember(account.currencyCode) {
        Currency.entries.firstOrNull { it.code == account.currencyCode }
    }
    val isMutationActive = uiState.activeOperation != null
    val isSubmittingOpeningBalance =
        uiState.activeOperation == AccountOperation.CREATE_OPENING_BALANCE
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val saveCd = stringResource(R.string.opening_balance_action_save_cd, account.name)
    val savingCd = stringResource(R.string.opening_balance_saving_cd)

    fun submit() {
        if (isMutationActive) return
        val currency = accountCurrency ?: return
        when (val result = OpeningBalanceFormMapper.parseAmount(amountText, currency)) {
            is OpeningBalanceAmountResult.Failure -> {
                validationError = result.error
            }

            is OpeningBalanceAmountResult.Success -> {
                validationError = null
                focusManager.clearFocus()
                keyboardController?.hide()
                onCreateOpeningBalance(account.id, amountText, onCreated)
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text(stringResource(R.string.opening_balance_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val currencyLabel = accountCurrency?.localizedNameWithCode()
                    ?: ltrIsolate(account.currencyCode)
                val subtitleText = stringResource(
                    R.string.opening_balance_dialog_subtitle,
                    account.name,
                    currencyLabel
                )
                val subtitleCd = remember(subtitleText) {
                    subtitleText.replace("\u2066", "").replace("\u2069", "")
                }
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { contentDescription = subtitleCd }
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { nextValue ->
                        amountText = nextValue
                        validationError = null
                        if (uiState.openingBalanceMutationError != null) {
                            onDismissMutationError()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("opening_balance_amount_input"),
                    enabled = !isMutationActive && accountCurrency != null,
                    label = { Text(stringResource(R.string.opening_balance_amount_label)) },
                    suffix = {
                        Text(
                            text = ltrIsolate(account.currencyCode),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.semantics {
                                contentDescription = account.currencyCode
                            }
                        )
                    },
                    singleLine = true,
                    isError = validationError != null || accountCurrency == null,
                    supportingText = {
                        val error = validationError
                        when {
                            accountCurrency == null -> Text(
                                stringResource(R.string.opening_balance_error_currency_mismatch)
                            )

                            error != null -> Text(error.message())
                            else -> Text(stringResource(R.string.opening_balance_amount_helper))
                        }
                    },
                    // Text keyboard ensures the minus sign key is available on all Android IMEs.
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
                if (isSubmittingOpeningBalance) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = savingCd },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
                uiState.openingBalanceMutationError?.let { error ->
                    OpeningBalanceMutationErrorText(error, onDismissMutationError)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { submit() },
                enabled = !isMutationActive && accountCurrency != null,
                modifier = Modifier
                    .testTag("opening_balance_save_button")
                    .semantics {
                        contentDescription = saveCd
                    }
            ) {
                Text(
                    stringResource(
                        if (isSubmittingOpeningBalance) {
                            R.string.opening_balance_action_saving
                        } else {
                            R.string.opening_balance_action_save
                        }
                    )
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isMutationActive,
                modifier = Modifier.testTag("opening_balance_cancel_button")
            ) {
                Text(stringResource(R.string.opening_balance_action_cancel))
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
            text = stringResource(error.messageRes()),
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.padding(start = 4.dp)
        ) {
            Text(stringResource(R.string.accounts_action_dismiss))
        }
    }
}

@Composable
private fun OpeningBalanceMutationErrorText(
    error: OpeningBalanceMutationError,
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
            Text(stringResource(R.string.accounts_action_dismiss))
        }
    }
}

@Composable
private fun OpeningBalanceAmountError.message(): String = when (this) {
    OpeningBalanceAmountError.BlankAmount -> stringResource(R.string.opening_balance_error_blank)
    OpeningBalanceAmountError.InvalidDecimal ->
        stringResource(R.string.opening_balance_error_invalid_decimal)
    OpeningBalanceAmountError.AmountRoundsToZero ->
        stringResource(R.string.opening_balance_error_rounds_to_zero)
    OpeningBalanceAmountError.AmountOverflow ->
        stringResource(R.string.opening_balance_error_overflow)
}

@Composable
private fun OpeningBalanceMutationError.message(): String = when (this) {
    OpeningBalanceMutationError.BlankAmount -> stringResource(R.string.opening_balance_error_blank)
    OpeningBalanceMutationError.InvalidDecimal ->
        stringResource(R.string.opening_balance_error_invalid_decimal)
    OpeningBalanceMutationError.AmountRoundsToZero ->
        stringResource(R.string.opening_balance_error_rounds_to_zero)
    OpeningBalanceMutationError.AmountOverflow ->
        stringResource(R.string.opening_balance_error_overflow)
    OpeningBalanceMutationError.DuplicateOpeningBalance ->
        stringResource(R.string.opening_balance_error_duplicate)
    OpeningBalanceMutationError.DuplicateOpeningBalanceForAccount ->
        stringResource(R.string.opening_balance_error_duplicate_for_account)
    OpeningBalanceMutationError.AccountNotFound ->
        stringResource(R.string.opening_balance_error_account_not_found)
    OpeningBalanceMutationError.AccountArchived ->
        stringResource(R.string.opening_balance_error_account_archived)
    OpeningBalanceMutationError.CurrencyMismatch ->
        stringResource(R.string.opening_balance_error_currency_mismatch)
    OpeningBalanceMutationError.Unexpected ->
        stringResource(R.string.opening_balance_error_unexpected)
}
