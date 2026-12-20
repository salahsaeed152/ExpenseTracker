package com.ward.expensetracker.feature.categories.data.local

import com.ward.expensetracker.domain.model.Category
import com.ward.expensetracker.domain.model.CategoryType
import java.time.Instant

fun Category.toEntity(): CategoryEntity = CategoryEntity(
    id = id,
    name = name,
    categoryType = type.toStorageValue(),
    createdAtUtc = createdAt.toEpochMilli(),
    updatedAtUtc = updatedAt.toEpochMilli(),
    archivedAtUtc = archivedAt?.toEpochMilli()
)

fun CategoryEntity.toDomain(): Category = Category(
    id = id,
    name = name,
    type = categoryType.toCategoryType(),
    createdAt = Instant.ofEpochMilli(createdAtUtc),
    updatedAt = Instant.ofEpochMilli(updatedAtUtc),
    archivedAt = archivedAtUtc?.let(Instant::ofEpochMilli)
)

private fun CategoryType.toStorageValue(): String = when (this) {
    CategoryType.INCOME -> "INCOME"
    CategoryType.EXPENSE -> "EXPENSE"
}

private fun String.toCategoryType(): CategoryType = when (this) {
    "INCOME" -> CategoryType.INCOME
    "EXPENSE" -> CategoryType.EXPENSE
    else -> error("Unknown persisted category type: '$this'")
}
