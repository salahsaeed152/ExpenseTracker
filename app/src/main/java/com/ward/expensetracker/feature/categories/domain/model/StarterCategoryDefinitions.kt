package com.ward.expensetracker.feature.categories.domain.model

import com.ward.expensetracker.domain.model.CategoryType

data class StarterCategoryDefinition(
    val id: String,
    val name: String,
    val type: CategoryType
) {
    val categoryType: String get() = type.name
}

/**
 * Canonical starter category definitions shared by database seeding and presentation localization.
 * Kept pure Kotlin without Android resource or Compose dependencies.
 */
object StarterCategoryDefinitions {
    const val EXPENSE_FOOD_ID = "seed-expense-food"
    const val EXPENSE_GROCERIES_ID = "seed-expense-groceries"
    const val EXPENSE_TRANSPORT_ID = "seed-expense-transport"
    const val EXPENSE_BILLS_ID = "seed-expense-bills"
    const val EXPENSE_HEALTH_ID = "seed-expense-health"
    const val EXPENSE_SHOPPING_ID = "seed-expense-shopping"
    const val EXPENSE_FEES_ID = "seed-expense-fees"
    const val EXPENSE_OTHER_ID = "seed-expense-other"

    const val INCOME_SALARY_ID = "seed-income-salary"
    const val INCOME_FREELANCE_ID = "seed-income-freelance"
    const val INCOME_OTHER_ID = "seed-income-other"

    val ALL: List<StarterCategoryDefinition> = listOf(
        StarterCategoryDefinition(EXPENSE_FOOD_ID, "Food & Dining", CategoryType.EXPENSE),
        StarterCategoryDefinition(EXPENSE_GROCERIES_ID, "Groceries", CategoryType.EXPENSE),
        StarterCategoryDefinition(EXPENSE_TRANSPORT_ID, "Transport", CategoryType.EXPENSE),
        StarterCategoryDefinition(EXPENSE_BILLS_ID, "Bills & Utilities", CategoryType.EXPENSE),
        StarterCategoryDefinition(EXPENSE_HEALTH_ID, "Health", CategoryType.EXPENSE),
        StarterCategoryDefinition(EXPENSE_SHOPPING_ID, "Shopping", CategoryType.EXPENSE),
        StarterCategoryDefinition(EXPENSE_FEES_ID, "Fees & Charges", CategoryType.EXPENSE),
        StarterCategoryDefinition(EXPENSE_OTHER_ID, "Other", CategoryType.EXPENSE),
        StarterCategoryDefinition(INCOME_SALARY_ID, "Salary", CategoryType.INCOME),
        StarterCategoryDefinition(INCOME_FREELANCE_ID, "Freelance", CategoryType.INCOME),
        StarterCategoryDefinition(INCOME_OTHER_ID, "Other", CategoryType.INCOME)
    )

    private val byId: Map<String, StarterCategoryDefinition> =
        ALL.associateBy(StarterCategoryDefinition::id)

    fun findExactMatch(id: String?, storedName: String): StarterCategoryDefinition? {
        if (id == null) return null
        val starter = byId[id] ?: return null
        return starter.takeIf { it.name == storedName }
    }
}
