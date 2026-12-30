package com.ward.expensetracker.feature.categories.presentation.ui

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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.ward.expensetracker.core.presentation.resolveCategoryName
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesMutationError
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesUiState
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoryOperation

@Composable
fun AddCategoryDialog(
    uiState: CategoriesUiState,
    onCreate: (String, CategoryType, () -> Unit) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismiss: () -> Unit,
    onCreated: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf(CategoryType.EXPENSE) }
    val trimmedName = name.trim()
    val isNameValid = trimmedName.isNotEmpty()
    val isMutationActive = uiState.activeOperation != null
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    fun submit() {
        if (!isNameValid || isMutationActive) return
        focusManager.clearFocus()
        keyboardController?.hide()
        onCreate(trimmedName, selectedType, onCreated)
    }

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text(stringResource(R.string.categories_dialog_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val types = listOf(CategoryType.EXPENSE, CategoryType.INCOME)
                    types.forEachIndexed { index, type ->
                        val label = stringResource(
                            if (type == CategoryType.EXPENSE) R.string.categories_type_expense
                            else R.string.categories_type_income
                        )
                        SegmentedButton(
                            selected = selectedType == type,
                            onClick = { if (!isMutationActive) selectedType = type },
                            enabled = !isMutationActive,
                            shape = SegmentedButtonDefaults.itemShape(index, types.size),
                            label = { Text(label) },
                            modifier = Modifier.testTag("category_type_${type.name.lowercase()}")
                        )
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (uiState.mutationError != null) onDismissMutationError()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("category_name_input"),
                    label = { Text(stringResource(R.string.categories_field_name_label)) },
                    singleLine = true,
                    isError = name.isNotEmpty() && !isNameValid,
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
                modifier = Modifier.testTag("category_save_button")
            ) {
                Text(
                    stringResource(
                        if (uiState.activeOperation == CategoryOperation.CREATE)
                            R.string.accounts_action_saving
                        else
                            R.string.accounts_action_save
                    )
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isMutationActive,
                modifier = Modifier.testTag("category_cancel_button")
            ) {
                Text(stringResource(R.string.accounts_action_cancel))
            }
        }
    )
}

@Composable
fun RenameCategoryDialog(
    category: CategoryUiModel,
    uiState: CategoriesUiState,
    onUpdateName: (String, String, () -> Unit) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismiss: () -> Unit,
    onUpdated: () -> Unit
) {
    val displayName = resolveCategoryName(category.id, category.name)
    var name by remember(category.id, displayName) { mutableStateOf(displayName) }
    val trimmedName = name.trim()
    val isNameValid = trimmedName.isNotEmpty()
    val isMutationActive = uiState.activeOperation != null
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    fun submit() {
        if (!isNameValid || isMutationActive) return
        focusManager.clearFocus()
        keyboardController?.hide()
        // Avoid overwriting a canonical starter name when saving an unchanged localized display label.
        if (trimmedName == displayName && displayName != category.name) {
            onUpdated()
            return
        }
        onUpdateName(category.id, trimmedName, onUpdated)
    }

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text(stringResource(R.string.categories_dialog_rename_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (uiState.mutationError != null) onDismissMutationError()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("category_rename_input"),
                    label = { Text(stringResource(R.string.categories_field_name_label)) },
                    singleLine = true,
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
                modifier = Modifier.testTag("category_rename_confirm_button")
            ) {
                Text(
                    stringResource(
                        if (uiState.activeOperation == CategoryOperation.UPDATE_NAME)
                            R.string.accounts_action_saving
                        else
                            R.string.accounts_action_save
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
fun ArchiveCategoryDialog(
    category: CategoryUiModel,
    uiState: CategoriesUiState,
    onArchive: (String, () -> Unit) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismiss: () -> Unit,
    onArchived: () -> Unit
) {
    val isMutationActive = uiState.activeOperation != null
    val displayName = resolveCategoryName(category.id, category.name)
    val message = stringResource(R.string.categories_dialog_archive_message, displayName)

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text(stringResource(R.string.categories_dialog_archive_title)) },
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
                onClick = { onArchive(category.id, onArchived) },
                enabled = !isMutationActive,
                modifier = Modifier.testTag("category_archive_confirm_button")
            ) {
                Text(stringResource(R.string.categories_action_archive))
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
fun RestoreCategoryDialog(
    category: CategoryUiModel,
    uiState: CategoriesUiState,
    onRestore: (String, () -> Unit) -> Unit,
    onDismissMutationError: () -> Unit,
    onDismiss: () -> Unit,
    onRestored: () -> Unit
) {
    val isMutationActive = uiState.activeOperation != null
    val displayName = resolveCategoryName(category.id, category.name)
    val message = stringResource(R.string.categories_dialog_restore_message, displayName)

    AlertDialog(
        onDismissRequest = { if (!isMutationActive) onDismiss() },
        title = { Text(stringResource(R.string.categories_dialog_restore_title)) },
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
                onClick = { onRestore(category.id, onRestored) },
                enabled = !isMutationActive,
                modifier = Modifier.testTag("category_restore_confirm_button")
            ) {
                Text(stringResource(R.string.categories_action_restore))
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
private fun MutationErrorText(
    error: CategoriesMutationError,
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
