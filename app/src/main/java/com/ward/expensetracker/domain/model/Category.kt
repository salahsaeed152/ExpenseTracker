package com.ward.expensetracker.domain.model

import java.time.Instant

enum class CategoryType {
    INCOME,
    EXPENSE
}

data class Category(
    val id: String,
    val name: String,
    val type: CategoryType,
    val createdAt: Instant,
    val updatedAt: Instant,
    val archivedAt: Instant? = null
) {
    init {
        require(id.isNotBlank()) { "Category ID must not be blank" }
        require(name.isNotBlank()) { "Category name must not be blank" }
        require(!updatedAt.isBefore(createdAt)) { "Category updatedAt must not precede createdAt" }
        require(archivedAt == null || !archivedAt.isBefore(createdAt)) {
            "Category archivedAt must not precede createdAt"
        }
        require(archivedAt == null || !archivedAt.isBefore(updatedAt)) {
            "Category archivedAt must not precede updatedAt"
        }
    }
}
