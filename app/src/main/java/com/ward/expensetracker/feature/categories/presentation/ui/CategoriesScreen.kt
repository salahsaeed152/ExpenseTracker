package com.ward.expensetracker.feature.categories.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ward.expensetracker.feature.categories.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesViewModel

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(
    viewModel: CategoriesViewModel,
    onBack: () -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var isAddCategoryVisible by remember { mutableStateOf(false) }
    var categoryToRename by remember { mutableStateOf<CategoryUiModel?>(null) }
    var categoryToArchive by remember { mutableStateOf<CategoryUiModel?>(null) }
    var categoryToRestore by remember { mutableStateOf<CategoryUiModel?>(null) }

    CategoriesContent(
        uiState = uiState,
        onBack = onBack,
        onFilterChanged = viewModel::setFilter,
        onAddCategory = {
            viewModel.clearMutationError()
            isAddCategoryVisible = true
        },
        onRenameCategory = {
            viewModel.clearMutationError()
            categoryToRename = it
        },
        onArchiveCategory = {
            viewModel.clearMutationError()
            categoryToArchive = it
        },
        onRestoreCategory = {
            viewModel.clearMutationError()
            categoryToRestore = it
        },
        onRetryObservation = viewModel::retry,
        onDismissMutationError = viewModel::clearMutationError,
        onDismissObservationError = viewModel::clearError
    )

    if (isAddCategoryVisible) {
        AddCategoryDialog(
            uiState = uiState,
            onCreate = { name, type, onSuccess ->
                viewModel.createCategory(name, type, onSuccess)
            },
            onDismissMutationError = viewModel::clearMutationError,
            onDismiss = {
                viewModel.clearMutationError()
                isAddCategoryVisible = false
            },
            onCreated = { isAddCategoryVisible = false }
        )
    }

    categoryToRename?.let { category ->
        RenameCategoryDialog(
            category = category,
            uiState = uiState,
            onUpdateName = { id, name, onSuccess ->
                viewModel.updateCategoryName(id, name, onSuccess)
            },
            onDismissMutationError = viewModel::clearMutationError,
            onDismiss = {
                viewModel.clearMutationError()
                categoryToRename = null
            },
            onUpdated = { categoryToRename = null }
        )
    }

    categoryToArchive?.let { category ->
        ArchiveCategoryDialog(
            category = category,
            uiState = uiState,
            onArchive = { id, onSuccess ->
                viewModel.archiveCategory(id, onSuccess)
            },
            onDismissMutationError = viewModel::clearMutationError,
            onDismiss = {
                viewModel.clearMutationError()
                categoryToArchive = null
            },
            onArchived = { categoryToArchive = null }
        )
    }

    categoryToRestore?.let { category ->
        RestoreCategoryDialog(
            category = category,
            uiState = uiState,
            onRestore = { id, onSuccess ->
                viewModel.restoreCategory(id, onSuccess)
            },
            onDismissMutationError = viewModel::clearMutationError,
            onDismiss = {
                viewModel.clearMutationError()
                categoryToRestore = null
            },
            onRestored = { categoryToRestore = null }
        )
    }
}
