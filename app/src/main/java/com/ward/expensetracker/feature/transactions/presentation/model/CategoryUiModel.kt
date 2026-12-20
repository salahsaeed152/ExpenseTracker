package com.ward.expensetracker.feature.transactions.presentation.model

import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType

data class CategoryUiModel(
    val id: String,
    val name: String,
    val type: CategoryType
)

internal fun Category.toUiModel() = CategoryUiModel(
    id = id,
    name = name,
    type = type
)
