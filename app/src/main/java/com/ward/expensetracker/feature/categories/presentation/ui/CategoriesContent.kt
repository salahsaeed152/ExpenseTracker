package com.ward.expensetracker.feature.categories.presentation.ui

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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.resolveCategoryName
import com.ward.expensetracker.domain.model.CategoryType
import com.ward.expensetracker.feature.categories.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesFilter
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesMutationError
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesObservationError
import com.ward.expensetracker.feature.categories.presentation.viewmodel.CategoriesUiState

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CategoriesContent(
    uiState: CategoriesUiState,
    onBack: () -> Unit,
    onFilterChanged: (CategoriesFilter) -> Unit,
    onAddCategory: () -> Unit,
    onRenameCategory: (CategoryUiModel) -> Unit,
    onArchiveCategory: (CategoryUiModel) -> Unit,
    onRestoreCategory: (CategoryUiModel) -> Unit,
    onRetryObservation: () -> Unit,
    onDismissMutationError: () -> Unit,
    onDismissObservationError: () -> Unit
) {
    val filteredCategories = uiState.categories.filter {
        when (uiState.filter) {
            CategoriesFilter.ACTIVE -> !it.isArchived
            CategoriesFilter.ARCHIVED -> it.isArchived
        }
    }

    val expenseCategories = filteredCategories.filter { it.type == CategoryType.EXPENSE }
    val incomeCategories = filteredCategories.filter { it.type == CategoryType.INCOME }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.categories_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.account_ledger_action_back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = onAddCategory,
                        modifier = Modifier.testTag("add_category_button")
                    ) {
                        Text(stringResource(R.string.categories_action_add))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
        ) {
            uiState.mutationError?.let { error ->
                MutationErrorBanner(error, onDismiss = onDismissMutationError)
            }

            if (uiState.isLoading && !uiState.hasObservedCategories) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    val loadingCd = stringResource(R.string.accounts_loading_cd)
                    CircularProgressIndicator(
                        modifier = Modifier.semantics { contentDescription = loadingCd }
                    )
                }
            } else if (uiState.observationError != null && uiState.categories.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    ObservationErrorState(
                        onRetry = onRetryObservation,
                        onDismiss = onDismissObservationError
                    )
                }
            } else {
                if (uiState.isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val filters = CategoriesFilter.entries
                        filters.forEachIndexed { index, filter ->
                            val label = stringResource(
                                if (filter == CategoriesFilter.ACTIVE) R.string.categories_filter_active
                                else R.string.categories_filter_archived
                            )
                            SegmentedButton(
                                selected = uiState.filter == filter,
                                onClick = { onFilterChanged(filter) },
                                shape = SegmentedButtonDefaults.itemShape(index, filters.size),
                                label = { Text(label) },
                                modifier = Modifier.testTag("categories_filter_${filter.name.lowercase()}")
                            )
                        }
                    }
                }

                if (filteredCategories.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(
                                if (uiState.filter == CategoriesFilter.ACTIVE)
                                    R.string.categories_empty_active
                                else
                                    R.string.categories_empty_archived
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (expenseCategories.isNotEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.categories_section_expense),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            items(expenseCategories, key = CategoryUiModel::id) { category ->
                                CategoryRow(
                                    category = category,
                                    onRename = onRenameCategory,
                                    onArchive = onArchiveCategory,
                                    onRestore = onRestoreCategory
                                )
                            }
                        }

                        if (incomeCategories.isNotEmpty()) {
                            item {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = stringResource(R.string.categories_section_income),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            items(incomeCategories, key = CategoryUiModel::id) { category ->
                                CategoryRow(
                                    category = category,
                                    onRename = onRenameCategory,
                                    onArchive = onArchiveCategory,
                                    onRestore = onRestoreCategory
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(
    category: CategoryUiModel,
    onRename: (CategoryUiModel) -> Unit,
    onArchive: (CategoryUiModel) -> Unit,
    onRestore: (CategoryUiModel) -> Unit
) {
    var expanded by remember(category.id) { mutableStateOf(false) }
    val displayName = resolveCategoryName(category.id, category.name)
    val moreCd = stringResource(R.string.accounts_action_more_cd, displayName)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Box {
                TextButton(
                    onClick = { expanded = true },
                    modifier = Modifier
                        .testTag("category_more_button_${category.id}")
                        .semantics { contentDescription = moreCd }
                ) {
                    Text(stringResource(R.string.accounts_action_more))
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    if (!category.isArchived) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.categories_action_rename)) },
                            onClick = {
                                expanded = false
                                onRename(category)
                            },
                            modifier = Modifier.testTag("category_rename_${category.id}")
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.categories_action_archive)) },
                            onClick = {
                                expanded = false
                                onArchive(category)
                            },
                            modifier = Modifier.testTag("category_archive_${category.id}")
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.categories_action_restore)) },
                            onClick = {
                                expanded = false
                                onRestore(category)
                            },
                            modifier = Modifier.testTag("category_restore_${category.id}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MutationErrorBanner(
    error: CategoriesMutationError,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(error.messageRes()),
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.accounts_action_dismiss))
            }
        }
    }
}

@Composable
private fun ObservationErrorState(
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.transactions_error_categories),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRetry) {
                Text(stringResource(R.string.accounts_action_retry))
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.accounts_action_dismiss))
            }
        }
    }
}
