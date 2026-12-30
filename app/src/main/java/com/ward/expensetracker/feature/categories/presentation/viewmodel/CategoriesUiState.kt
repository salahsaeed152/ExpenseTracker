package com.ward.expensetracker.feature.categories.presentation.viewmodel

import com.ward.expensetracker.R
import com.ward.expensetracker.feature.categories.presentation.model.CategoryUiModel

enum class CategoriesFilter {
    ACTIVE,
    ARCHIVED
}

enum class CategoryOperation {
    CREATE,
    UPDATE_NAME,
    ARCHIVE,
    RESTORE
}

enum class CategoriesMutationError {
    BLANK_NAME,
    DUPLICATE_NAME,
    CATEGORY_NOT_FOUND,
    ALREADY_ARCHIVED,
    NOT_ARCHIVED,
    UNEXPECTED;

    fun messageRes(): Int = when (this) {
        BLANK_NAME -> R.string.categories_error_blank
        DUPLICATE_NAME -> R.string.categories_error_duplicate
        CATEGORY_NOT_FOUND -> R.string.categories_error_not_found
        ALREADY_ARCHIVED -> R.string.categories_error_already_archived
        NOT_ARCHIVED -> R.string.categories_error_not_archived
        UNEXPECTED -> R.string.categories_error_unexpected
    }
}

enum class CategoriesObservationError {
    UNEXPECTED;

    fun messageRes(): Int = when (this) {
        UNEXPECTED -> R.string.transactions_error_categories
    }
}

data class CategoriesUiState(
    val filter: CategoriesFilter = CategoriesFilter.ACTIVE,
    val categories: List<CategoryUiModel> = emptyList(),
    val isLoading: Boolean = true,
    val hasObservedCategories: Boolean = false,
    val observationError: CategoriesObservationError? = null,
    val activeOperation: CategoryOperation? = null,
    val mutationError: CategoriesMutationError? = null
)
