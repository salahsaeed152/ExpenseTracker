package com.ward.expensetracker.core.presentation

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.ward.expensetracker.R
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinition
import com.ward.expensetracker.feature.categories.domain.model.StarterCategoryDefinitions

@StringRes
internal fun StarterCategoryDefinition.labelRes(): Int = when (id) {
    StarterCategoryDefinitions.EXPENSE_FOOD_ID -> R.string.category_expense_food
    StarterCategoryDefinitions.EXPENSE_GROCERIES_ID -> R.string.category_expense_groceries
    StarterCategoryDefinitions.EXPENSE_TRANSPORT_ID -> R.string.category_expense_transport
    StarterCategoryDefinitions.EXPENSE_BILLS_ID -> R.string.category_expense_bills
    StarterCategoryDefinitions.EXPENSE_HEALTH_ID -> R.string.category_expense_health
    StarterCategoryDefinitions.EXPENSE_SHOPPING_ID -> R.string.category_expense_shopping
    StarterCategoryDefinitions.EXPENSE_FEES_ID -> R.string.category_expense_fees
    StarterCategoryDefinitions.EXPENSE_OTHER_ID -> R.string.category_expense_other
    StarterCategoryDefinitions.INCOME_SALARY_ID -> R.string.category_income_salary
    StarterCategoryDefinitions.INCOME_FREELANCE_ID -> R.string.category_income_freelance
    StarterCategoryDefinitions.INCOME_OTHER_ID -> R.string.category_income_other
    else -> error("Unknown starter category id: $id")
}

@StringRes
internal fun starterCategoryLabelRes(categoryId: String?, storedName: String): Int? =
    StarterCategoryDefinitions.findExactMatch(categoryId, storedName)?.labelRes()

@Composable
internal fun resolveCategoryName(categoryId: String?, storedName: String): String =
    starterCategoryLabelRes(categoryId, storedName)?.let { stringResource(it) } ?: storedName
