package com.ward.expensetracker.feature.transactions.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ward.expensetracker.R
import com.ward.expensetracker.core.presentation.resolveCategoryName
import com.ward.expensetracker.feature.transactions.presentation.model.CategoryUiModel
import com.ward.expensetracker.feature.transactions.presentation.model.TransactionFormType
import com.ward.expensetracker.feature.transactions.presentation.viewmodel.AddTransactionObservationError

@Composable
internal fun CategoryChipGrid(
    categories: List<CategoryUiModel>,
    selectedCategoryId: String?,
    enabled: Boolean,
    testTagPrefix: String,
    onCategoryClick: (category: CategoryUiModel, isCurrentlySelected: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        categories.forEach { category ->
            val selected = selectedCategoryId == category.id
            Surface(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .alpha(if (enabled) 1f else 0.6f)
                    .clip(RoundedCornerShape(16.dp))
                    .testTag("${testTagPrefix}${category.id}")
                    .clickable(enabled = enabled) { onCategoryClick(category, selected) },
                shape = RoundedCornerShape(16.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surface
                },
                border = BorderStroke(
                    1.dp,
                    if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clearAndSetSemantics {}
                            .background(
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                shape = CircleShape
                            )
                    )
                    Text(
                        text = resolveCategoryName(category.id, category.name),
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
internal fun CategorySection(
    type: TransactionFormType?,
    categories: List<CategoryUiModel>,
    selectedId: String?,
    isLoading: Boolean,
    observationError: AddTransactionObservationError?,
    enabled: Boolean,
    error: String?,
    errorTestTag: String?,
    onSelected: (String?) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(
                if (type == TransactionFormType.EXPENSE) {
                    R.string.add_transaction_category_required_label
                } else {
                    R.string.add_transaction_category_optional_label
                }
            ),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        if (isLoading && categories.isEmpty()) {
            Text(
                stringResource(R.string.add_transaction_loading_categories),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        } else if (categories.isEmpty()) {
            Text(
                text = stringResource(
                    if (type == TransactionFormType.EXPENSE) {
                        R.string.add_transaction_no_expense_categories
                    } else {
                        R.string.add_transaction_no_income_categories
                    }
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
        } else {
            CategoryChipGrid(
                categories = categories,
                selectedCategoryId = selectedId,
                enabled = enabled,
                testTagPrefix = "transaction_category_",
                onCategoryClick = { category, selected ->
                    onSelected(if (selected) null else category.id)
                }
            )
        }
        if (observationError != null) {
            TransactionObservationMessage(
                message = stringResource(R.string.add_transaction_error_load_categories),
                enabled = enabled,
                onRetry = onRetry
            )
        }
        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .let { if (errorTestTag != null) it.testTag(errorTestTag) else it }
            )
        }
    }
}
