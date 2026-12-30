package com.ward.expensetracker.feature.categories.presentation.model

import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType

data class CategoryUiModel(
    val id: String,
    val name: String,
    val type: CategoryType,
    val isArchived: Boolean
)

fun Category.toUiModel(): CategoryUiModel = CategoryUiModel(
    id = id,
    name = name,
    type = type,
    isArchived = archivedAt != null
)
